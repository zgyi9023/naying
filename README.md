# 纳影 · 私人云影库

一个自用的 Android App：浏览 SeedHub（sidhub.cc，影视/动漫/剧集资源站）的影片与资源，
解析磁力与网盘分享链接（夸克/百度/迅雷/UC/阿里），一键转存到自己的 115 / 夸克网盘，
再用海报墙整理、刮削海报、配字幕。

> 仅供个人自用。资源信息来自互联网，请自行判断合规使用。
> SeedHub 网站为第三方站点，与本项目无关。

## 功能

- 首页即 SeedHub 站点片单：全部/电影/剧集/动漫 + 类型（剧情/喜剧…）+ 标签（语言/年份）筛选，
  近期热门/最近更新/上映时间/豆瓣评分排序；豆瓣发现页签保留
- 全站搜索；详情页资源分标签（磁力/夸克/百度/迅雷/UC/阿里），链接按需解析
- 转存前改名弹窗：建议名为影片中文名，可编辑；115 离线落盘后自动改名，夸克转存后直接改名
- 115 网页登录（短信/扫码/密码，自动抓 Cookie）+ 扫码授权 + 手动 Cookie 三通道
- 夸克一键转存（网页登录抓 Cookie + drive-pc 接口）
- 网盘管理：115/夸克切换浏览、全选/全选视频、推广文件一键清理、
  一键改名（打分匹配 + TMDB 交叉验证，没把握默认不改，可手动输入片名）
- 媒体库海报墙刮削（TMDB / TVmaze / 豆瓣兜底）
- 字幕搜索与上传（ASSRT / SubtitleCat）

## 构建

需要 JDK 17+ 与 Android SDK 34。

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

签名（可选）：把 keystore 放项目根目录命名为 `seedhub-release.jks`，
并设置环境变量 `NAYING_STORE_PASSWORD` / `NAYING_KEY_PASSWORD`（`NAYING_KEY_ALIAS` 默认 `seedhub`）。
未配置时 release 包不签名。

TMDB 海报刮削需要在 App 设置里填自己的 TMDB API Key（仓库内不含默认 key）。

## 说明

- 包名 `com.yg.naying`；内部代码包名沿用 `com.yg.seedhub`
- 站点地址可在 App 内修改（SeedHub 常换域名）
