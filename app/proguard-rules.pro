# 通用注解与泛型签名
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations

# 桌面小组件 AppWidgetProvider 与 RemoteViews 反射入口
-keep class com.zzu.zhizai.widget.** { *; }

# WorkManager 后台 Worker 构造函数
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Rive JNI / 原生动画绑定
-keep class app.rive.** { *; }
-dontwarn app.rive.**

# kotlinx.serialization 序列化器与字段
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keepclassmembers class com.zzu.zhizai.** {
    *** Companion;
}
-keepclasseswithmembers class com.zzu.zhizai.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.zzu.zhizai.**$$serializer { *; }

# Room 数据库实体与 DAO
-keep class com.zzu.zhizai.data.db.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# OkHttp / Okio / Jsoup 常见无害警告抑制
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.jsoup.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
