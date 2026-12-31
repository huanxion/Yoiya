# Gson 泛型与反射序列化保护
-keepattributes Signature,*Annotation*,EnclosingMethod,InnerClasses
-keep class com.yoiya.app.model.** { *; }
-keep class com.yoiya.app.backup.** { *; }
-keep class com.yoiya.app.packs.** { *; }
-keep class com.yoiya.app.sync.** { *; }
-keep class com.yoiya.app.data.** { *; }

# Kuromoji 分词与词典加载
-keep class com.atilika.kuromoji.** { *; }

# Zstd JNI 原生桥接
-keep class com.github.luben.zstd.** { *; }
-dontwarn com.github.luben.zstd.**
