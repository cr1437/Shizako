package moe.shizuku.manager.download

import moe.shizuku.manager.R

/**
 * GitHub 版的推荐应用下载清单。
 *
 * F-Droid 构建会在 manager/build.gradle 中排除本文件并改用
 * src/fdroid/java 下的空清单，避免把第三方 APK 分发地址编进产物。
 */
internal object RecommendedAppPresets {

    private const val MIRROR = "https://github.com/cr1437/apk-mirror/releases/download/v1.0.0"

    val ALL: List<RecommendedApp> = listOf(
        RecommendedApp(
            nameRes = R.string.download_app_brevent,
            descRes = R.string.download_app_brevent_desc,
            packageName = "me.piebridge.brevent",
            apkUrl = "$MIRROR/me.piebridge.brevent.apk",
            iconRes = R.drawable.app_icon_brevent,
        ),
        RecommendedApp(
            nameRes = R.string.download_app_stopapp,
            descRes = R.string.download_app_stopapp_desc,
            packageName = "web1n.stopapp",
            apkUrl = "$MIRROR/web1n.stopapp.apk",
            iconRes = R.drawable.app_icon_stopapp,
        ),
        RecommendedApp(
            nameRes = R.string.download_app_icebox,
            descRes = R.string.download_app_icebox_desc,
            packageName = "com.catchingnow.icebox",
            apkUrl = "$MIRROR/com.catchingnow.icebox.apk",
            iconRes = R.drawable.app_icon_icebox_fg,
            iconBackgroundRes = R.drawable.app_icon_icebox_bg,
        ),
        RecommendedApp(
            nameRes = R.string.download_app_island,
            descRes = R.string.download_app_island_desc,
            packageName = "com.oasisfeng.island",
            apkUrl = "$MIRROR/com.oasisfeng.island.apk",
            iconRes = R.drawable.app_icon_island_fg,
            iconBackgroundRes = R.drawable.app_icon_island_bg,
        ),
        RecommendedApp(
            nameRes = R.string.download_app_scene,
            descRes = R.string.download_app_scene_desc,
            packageName = "com.omarea.vtools",
            apkUrl = "$MIRROR/com.omarea.vtools.apk",
            iconRes = R.drawable.app_icon_scene,
        ),
        RecommendedApp(
            nameRes = R.string.download_app_hail,
            descRes = R.string.download_app_hail_desc,
            packageName = "com.aistra.hail",
            apkUrl = "$MIRROR/com.aistra.hail.apk",
            iconRes = R.drawable.app_icon_hail_fg,
            iconBackgroundRes = R.drawable.app_icon_hail_bg,
        ),
    )
}
