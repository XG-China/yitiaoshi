# 本工程未开启反射序列化，主要防止 R8 把数据模型裁掉
-keep class com.yitiaoshi.core.model.** { *; }
-keep class com.yitiaoshi.app.data.** { *; }
-keepattributes Signature
-keepattributes *Annotation*

# 三方库的可选依赖，缺失时不要报错
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
