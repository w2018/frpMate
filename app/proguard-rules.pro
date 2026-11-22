# R8 / ProGuard 规则（release 包启用混淆与资源压缩）
#
# 关键点：
#  1. JNI 方法名必须与 C 侧符号一一对应（Java_com_w2018_frpmate_core_FrpcNativeV72_native*），
#     所以内核类名、包名、方法名都不能被混淆或删除。
#  2. Compose / OkHttp / kotlinx 使用反射或注解，保留其必要入口。
#  3. 保留行号，便于线上崩溃定位（堆栈仍可读）。

# ---------- frp 内核 JNI ----------
-keep class com.w2018.frpmate.core.FrpcNativeV72 { *; }
-keep class com.w2018.frpmate.core.FrpcNativeV53 { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# 内核元数据与桥接接口（枚举 + 反射式分发的安全网）
-keep class com.w2018.frpmate.core.Kernel { *; }
-keep class com.w2018.frpmate.core.KernelBridge { *; }
-keep class com.w2018.frpmate.core.Kernels { *; }
-keepclassmembers enum com.w2018.frpmate.core.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ---------- 应用入口 ----------
-keep class com.w2018.frpmate.App { *; }
-keep class com.w2018.frpmate.MainActivity { *; }
-keep class com.w2018.frpmate.service.** { *; }

# ---------- 第三方 ----------
# OkHttp 4 自带 consumer rules，这里补齐平台缺失的告警抑制
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Kotlin 协程
-dontwarn kotlinx.coroutines.**

# 保留注解与泛型签名（Compose 运行时需要）
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*

# 崩溃堆栈可读
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
