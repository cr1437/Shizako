package moe.shizuku.manager.download

/**
 * F-Droid 版不内置第三方 APK 下载清单或镜像地址。
 * 推荐应用入口由 FdroidBuild.allowOneClickInject 单独关闭；空清单是第二道保险。
 */
internal object RecommendedAppPresets {
    val ALL: List<RecommendedApp> = emptyList()
}
