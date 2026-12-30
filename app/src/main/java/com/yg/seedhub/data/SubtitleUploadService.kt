package com.yg.seedhub.data

import com.yg.seedhub.data.net.P115Client
import com.yg.seedhub.data.net.P115Uploader

/**
 * 面向业务的字幕上传服务。
 *
 * 需求：用户下字幕时，把字幕文件直接上传到「该视频所在的 115 文件夹」，并重命名为
 * **与视频同名**（同扩展名 .srt/.ass），这样播放器能按同名自动挂载字幕。
 *
 * 关键：115 同目录同名文件已存在时可能秒传复用旧文件或生成副本，因此上传前必须先在目标
 * cid 里把同名旧文件删掉（进回收站，可恢复），再上传，才能保证「精确同名」。
 */
object SubtitleUploadService {

    /**
     * 把 [bytes] 上传到视频所在目录 [videoParentCid]，文件名 = 视频去扩展名 + 按内容判定的字幕扩展名。
     *
     * @param client         115 客户端（仅用 listCloudFiles / deleteFiles 两个公开方法）
     * @param uploader       115 上传器
     * @param videoParentCid 视频所在文件夹的 cid（"0"=根）
     * @param videoName      视频文件名（含扩展名，如 "电影.2020.mkv"）
     * @param bytes          字幕文件字节
     * @return 上传成功 true；发生异常/失败返回 false
     */
    suspend fun uploadToVideoDir(
        client: P115Client,
        uploader: P115Uploader,
        videoParentCid: String,
        videoName: String,
        bytes: ByteArray,
    ): Boolean {
        return try {
            val ext = SubtitleService.subtitleExt(bytes)          // "ass" 或 "srt"
            val newName = MediaNaming.stem(videoName) + "." + ext  // 视频去扩展名 + 字幕扩展名

            // 先查目标目录是否存在同名文件 → 有则删掉（避免秒传复用旧文件/生成副本）
            val siblings = client.listCloudFiles(videoParentCid)
            val dupIds = siblings
                .filter { !it.isDir && it.name == newName }
                .map { it.id }
            if (dupIds.isNotEmpty()) {
                client.deleteFiles(dupIds)
            }

            // 再上传，落库到 target cid，文件名精确同名
            uploader.uploadTo(videoParentCid, newName, bytes)
            true
        } catch (_: Exception) {
            false
        }
    }
}
