# ---- SeedHub ProGuard 规则（release 混淆用）----

# 保留 JSoup（HTML 解析，反射少，但保留稳妥）
-dontwarn org.jsoup.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }

# org.json（平台自带，无需 keep）
-keep class org.json.** { *; }

# Kotlin/协程
-keepclassmembers class kotlin.Metadata { *; }
-dontwarn kotlinx.coroutines.**

# 数据模型：本 App 用到的 data class 无需反射，但保险起见保留 model 包
-keep class com.yg.seedhub.data.model.** { *; }

# ---- junrar（RAR 解压，ASSRT 字幕包）----
# junrar 纯 Java，运行期不需要反射；R8 静态调用其内部类，仅需抑制可选依赖告警。
-dontwarn com.github.junrar.**
-dontwarn org.slf4j.**
-keep class com.github.junrar.** { *; }
# slf4j 运行时仅在 junrar 内部打日志；App 未绑定实现，NOP 即可
-dontwarn org.slf4j.impl.**

# ---- lz4 (net.jpountz) 通过反射加载具体实现类，必须保留 ----
-keep class net.jpountz.lz4.** { *; }
-dontwarn net.jpountz.**
