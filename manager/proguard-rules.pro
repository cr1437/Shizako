-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
	public static void check*(...);
	public static void throw*(...);
}

-assumenosideeffects class java.util.Objects{
    ** requireNonNull(...);
}

-keepnames class moe.shizuku.api.BinderContainer

# BlurView is inflated from XML; keep its view constructors and facade
# (https://github.com/Dimezis/BlurView)
-keep class moe.shizuku.blurview.** { *; }

# Material navigation views are inflated from XML by LayoutInflater
# reflection; R8 inlines/strips their (Context, AttributeSet) constructors
# (NavigationBarView crash: NoSuchMethodException). Keep the whole
# package, same as BlurView above.
-keep class com.google.android.material.navigation.** { *; }
-keep class com.google.android.material.bottomnavigation.BottomNavigationView { *; }

# Missing class android.app.IProcessObserver$Stub
# Missing class android.app.IUidObserver$Stub
-keepclassmembers class rikka.hidden.compat.adapter.ProcessObserverAdapter {
    <methods>;
}

-keepclassmembers class rikka.hidden.compat.adapter.UidObserverAdapter {
    <methods>;
}

# Entrance of Shizuku service
-keep class rikka.shizuku.server.ShizukuService {
    public static void main(java.lang.String[]);
}

# Entrance of user service starter
-keep class moe.shizuku.starter.ServiceStarter {
    public static void main(java.lang.String[]);
}

# Entrance of shell
-keep class moe.shizuku.manager.shell.Shell {
    public static void main(java.lang.String[], java.lang.String, android.os.IBinder, android.os.Handler);
}

-assumenosideeffects class android.util.Log {
    public static *** d(...);
}

-assumenosideeffects class moe.shizuku.manager.utils.Logger {
    public *** d(...);
}

#noinspection ShrinkerUnresolvedReference
-assumenosideeffects class rikka.shizuku.server.util.Logger {
    public *** d(...);
}

-allowaccessmodification
-repackageclasses rikka.shizuku
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# androidx.window 的可选折叠屏 / sidecar 系统扩展接口（由 OEM 系统运行时提供，未打进编译 classpath；
# 新版 Compose 传递引入 androidx.window 后 R8 需要忽略这些可选扩展类的 dontwarn）。
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**
