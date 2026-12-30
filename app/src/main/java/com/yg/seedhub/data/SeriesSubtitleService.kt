package com.yg.seedhub.data

import android.content.Context
import com.yg.seedhub.data.model.CloudFile
import com.yg.seedhub.data.model.SubtitleCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 整剧一键字幕：给定一组分集 [CloudFile] 与搜索词（剧名），逐集取字幕，
 * 下载/解压后「改成与视频同名」保存到本机（Download/SeedHub字幕/）。
 *
 * 数据源（v5.3 起）：统一走 [SubtitleSource] —— **优先国内 ASSRT（有 token 时）→ 兜底 SubtitleCat**。
 *
 * 说明：115 网盘无法由本 App 直传字幕到视频同目录，故字幕落本机；文件名 = 视频去扩展名 + "." + 语言 + "." + 扩展名，
 * 保证与视频同名可被播放器自动加载。
 *
 * 特性：
 *  - 逐集**串行**处理，每集回调进度；
 *  - 单集失败（搜不到/下载异常）不影响其它集，失败原因写入 [EpResult.msg]；成功时 msg 记录来源（ASSRT/SubtitleCat）；
 *  - **绝不拿别的集硬凑**：ASSRT/SubtitleCat 命中后都要校验集号是否属于本集；找不到如实标注失败。
 */
object SeriesSubtitleService {

    data class EpResult(
        val episode: CloudFile,
        val ok: Boolean,
        val savedName: String?,
        val msg: String?,
    )

    /**
     * 对每集拉取字幕。
     *
     * @param ctx         上下文（用于字幕落盘，同时用于读取 ASSRT Token）
     * @param episodes    分集列表（通常是一整季的视频文件）
     * @param seriesQuery 搜索词（如剧名），中英文都试
     * @param onProgress  进度回调 (已完成集数, 总集数)
     */
    suspend fun fetchForSeries(
        ctx: Context,
        episodes: List<CloudFile>,
        seriesQuery: String,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        uploadHook: (suspend (ep: CloudFile, bytes: ByteArray) -> String?)? = null,
    ): List<EpResult> = withContext(Dispatchers.IO) {
        // ASSRT Token 从 Settings 读取（为空则 SubtitleSource 自动跳过 ASSRT，退回 SubtitleCat）
        val assrtToken = try {
            Settings(ctx).assrtToken
        } catch (_: Exception) {
            null
        }

        val total = episodes.size
        val out = ArrayList<EpResult>(total)
        var done = 0
        for (ep in episodes) {
            val r = try {
                fetchOne(ctx, ep, seriesQuery, assrtToken, uploadHook)
            } catch (e: Exception) {
                EpResult(ep, false, null, e.message ?: "字幕获取失败")
            }
            out.add(r)
            android.util.Log.d("SeriesSub", "${ep.name.take(28)} -> ${if (r.ok) "OK "+(r.savedName?:"")+" ["+(r.msg?:"")+"]" else "FAIL "+(r.msg?:"")}")
            done++
            onProgress(done, total)
        }
        out
    }

    /**
     * 单集处理：**按「剧名 + 本集集号(SxxExx)」走 [SubtitleSource]**（优先 ASSRT，兜底 SubtitleCat）。
     * 两源返回都已按集号校验：ASSRT 候选若含集号则必须与本集一致（冲突跳过→退回 SubtitleCat）；
     * 不含集号的整季合集可用但记警告。SubtitleCat 有精确集号过滤。
     * 找不到本集字幕时如实返回失败（不拿别的集硬凑）。
     */
    private suspend fun fetchOne(
        ctx: Context,
        ep: CloudFile,
        seriesQuery: String,
        assrtToken: String?,
        uploadHook: (suspend (ep: CloudFile, bytes: ByteArray) -> String?)? = null,
    ): EpResult {
        val (season, episode) = parseEpisode(ep.name)
        val tag = if (season != null && episode != null) "S%02dE%02d".format(season, episode) else null

        // 候选基名：整串剧名 + 去年代版本（ASSRT/SubtitleCat 对干净剧名命中更好）
        val bases = LinkedHashSet<String>()
        val full = seriesQuery.trim()
        if (full.isNotEmpty()) bases.add(full)
        val noYear = seriesQuery.replace(Regex("\\b(19|20)\\d{2}\\b"), " ").replace(Regex("\\s+"), " ").trim()
        if (noYear.isNotEmpty()) bases.add(noYear)
        if (tag == null) candidateQueries(seriesQuery).forEach { bases.add(it) }

        var lastErr: String? = null
        for (base in bases) {
            val q = if (tag != null) "$base $tag" else base
            val res = try {
                SubtitleSource.fetch(ctx, q, assrtToken, season, episode)
            } catch (e: Exception) {
                lastErr = "字幕获取异常：${e.message}"
                null
            }
            if (res == null || res.bytes.isEmpty()) continue

            val lang = res.lang.ifBlank { "srt" }
            val ext = SubtitleService.subtitleExt(res.bytes) // srt / ass
            val saveName = MediaNaming.stem(ep.name) + "." + lang + "." + ext
            return try {
                val saved = SubtitleService.saveBytes(ctx, res.bytes, saveName)
                var msg = if (res.warning.isNullOrBlank()) res.source else "${res.source}（${res.warning}）"
                if (uploadHook != null) {
                    val note = try { uploadHook(ep, res.bytes) } catch (e: Exception) { "上传115失败：${e.message}" }
                    if (!note.isNullOrBlank()) msg = "$msg · $note"
                }
                EpResult(ep, true, saved.fileName, msg)
            } catch (e: Exception) {
                lastErr = "落盘失败：${e.message}"
                EpResult(ep, false, null, lastErr)
            }
        }

        val msg = when {
            lastErr != null -> lastErr
            tag == null -> "未找到字幕"
            else -> "未找到第 $tag 集字幕（ASSRT/SubtitleCat 均无该集）"
        }
        return EpResult(ep, false, null, msg)
    }

    /** 从文件名解析 (季, 集)：支持 S01E02 / s1e2 / 1x02。 */
    internal fun parseEpisode(name: String): Pair<Int?, Int?> {
        Regex("(?i)S(\\d{1,2})\\s*E(\\d{1,3})").find(name)?.let {
            return it.groupValues[1].toIntOrNull() to it.groupValues[2].toIntOrNull()
        }
        Regex("(?i)(?:^|[^a-z0-9])(\\d{1,2})x(\\d{1,3})").find(name)?.let {
            return it.groupValues[1].toIntOrNull() to it.groupValues[2].toIntOrNull()
        }
        return null to null
    }

    /** 候选标题是否属于指定 季/集。 */
    internal fun matchesEpisode(title: String, season: Int, episode: Int): Boolean {
        Regex("(?i)S(\\d{1,2})\\s*E(\\d{1,3})").find(title)?.let {
            val s = it.groupValues[1].toIntOrNull(); val e = it.groupValues[2].toIntOrNull()
            if (s != null && e != null) return s == season && e == episode
        }
        Regex("(?i)(?:^|[^a-z0-9])(\\d{1,2})x(\\d{1,3})").find(title)?.let {
            val s = it.groupValues[1].toIntOrNull(); val e = it.groupValues[2].toIntOrNull()
            if (s != null && e != null) return s == season && e == episode
        }
        // 标题无季集号 → 不能判定属于本集
        return false
    }

    /** 生成候选搜索词：整串 → 纯中文段 → 纯拉丁段（去重、去空）。 */
    internal fun candidateQueries(seriesQuery: String): List<String> {
        val full = seriesQuery.trim()
        if (full.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        out.add(full)
        val cjk = Regex("[\\u4e00-\\u9fff]+").findAll(full).map { it.value }.joinToString(" ").trim()
        if (cjk.isNotEmpty()) out.add(cjk)
        val latin = full.replace(Regex("[\\u4e00-\\u9fff]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (latin.isNotEmpty()) out.add(latin)
        return out.toList()
    }

    /** 从候选中挑一条：中文优先，其次保持原顺序（search 已按语言排序）。 */
    internal fun pickBest(candidates: List<SubtitleCandidate>): SubtitleCandidate {
        val zh = candidates.firstOrNull { isChineseLang(it.lang) }
        return zh ?: candidates.first()
    }

    private fun isChineseLang(lang: String): Boolean = when (lang.lowercase()) {
        "zh", "zh-cn", "zh-tw", "chi", "chs", "cht", "cn", "zh-hans", "zh-hant" -> true
        else -> false
    }
}
