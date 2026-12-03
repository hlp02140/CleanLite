package com.cleanlite.app.scanner

data class FolderAttribution(
    val relativeDir: String,
    val areaKey: String,
    val areaLabel: String,
    val ownerPackage: String?,
    val ownerAppName: String?,
    val isHidden: Boolean
)

/**
 * Maps any storage file path to a human-readable storage region and owning app package
 * so users immediately know which folder block and which software owns every file.
 */
object FolderMapper {

    val knownPackages = mapOf(
        "com.tencent.mm" to "微信",
        "com.tencent.mobileqq" to "QQ",
        "com.tencent.tim" to "TIM",
        "com.tencent.wework" to "企业微信",
        "tv.danmaku.bili" to "哔哩哔哩",
        "com.bilibili.app.in" to "哔哩哔哩国际版",
        "com.ss.android.ugc.aweme" to "抖音",
        "com.ss.android.ugc.aweme.lite" to "抖音极速版",
        "com.ss.android.ugc.lifeservices" to "抖音生活服务",
        "com.smile.gifmaker" to "快手",
        "com.xingin.xhs" to "小红书",
        "com.quark.browser" to "夸克",
        "com.baidu.netdisk" to "百度网盘",
        "com.alicloud.databox" to "阿里云盘",
        "com.xunlei.downloadprovider" to "迅雷",
        "com.UCMobile" to "UC浏览器",
        "com.tencent.mtt" to "QQ浏览器",
        "com.android.chrome" to "Chrome",
        "com.microsoft.emmx" to "Edge",
        "org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram",
        "org.thunderdog.challegram" to "Telegram X",
        "com.whatsapp" to "WhatsApp",
        "com.netease.cloudmusic" to "网易云音乐",
        "com.tencent.qqmusic" to "QQ音乐",
        "com.kugou.android" to "酷狗音乐",
        "com.zhihu.android" to "知乎",
        "com.sina.weibo" to "微博",
        "com.taobao.taobao" to "淘宝",
        "com.taobao.idlefish" to "闲鱼",
        "com.jingdong.app.mall" to "京东",
        "com.xunmeng.pinduoduo" to "拼多多",
        "com.sankuai.meituan" to "美团",
        "com.shizhuang.duapp" to "得物",
        "com.eg.android.AlipayGphone" to "支付宝",
        "cn.wps.moffice_eng" to "WPS Office",
        "com.dragon.read" to "番茄小说",
        "com.ss.android.article.news" to "今日头条",
        "com.alibaba.android.rimet" to "钉钉",
        "com.ss.android.lark" to "飞书",
        "com.google.android.youtube" to "YouTube",
        "com.twitter.android" to "X (Twitter)",
        "com.instagram.android" to "Instagram",
        "com.lemon.lv" to "剪映"
    )

    fun resolveAppName(packageName: String, packageLabelResolver: (String) -> String?): String {
        return knownPackages[packageName] ?: packageLabelResolver(packageName) ?: packageName
    }

    fun attribute(
        absolutePath: String,
        storageRoot: String,
        packageLabelResolver: (String) -> String? = { null },
        userId: Int = 0,
        userLabel: String = ""
    ): FolderAttribution {
        val base = attributeInternal(absolutePath, storageRoot, packageLabelResolver)
        if (userId == 0) return base
        val tag = userLabel.ifBlank { "分身$userId" }
        return base.copy(
            areaKey = "u$userId:${base.areaKey}",
            areaLabel = "$tag · ${base.areaLabel}",
            ownerAppName = base.ownerAppName?.let { "$it (分身)" }
        )
    }

    private fun attributeInternal(
        absolutePath: String,
        storageRoot: String,
        packageLabelResolver: (String) -> String?
    ): FolderAttribution {
        val normalizedRoot = storageRoot.trimEnd('/')
        val normalizedPath = absolutePath.replace('\\', '/')
        val relativePath = when {
            normalizedPath.startsWith("$normalizedRoot/") ->
                normalizedPath.removePrefix("$normalizedRoot/")
            normalizedPath.startsWith("/") -> normalizedPath.removePrefix("/")
            else -> normalizedPath
        }

        val lastSlash = relativePath.lastIndexOf('/')
        val relativeDir = if (lastSlash > 0) relativePath.substring(0, lastSlash) else ""
        val segments = if (relativeDir.isEmpty()) emptyList() else relativeDir.split('/')
        val fileName = if (lastSlash >= 0) relativePath.substring(lastSlash + 1) else relativePath
        val isHidden = fileName.startsWith(".") || segments.any { it.startsWith(".") }

        if (segments.isEmpty()) {
            return FolderAttribution(
                relativeDir = "内部存储根目录",
                areaKey = "root",
                areaLabel = "内部存储根目录",
                ownerPackage = null,
                ownerAppName = "系统存储",
                isHidden = isHidden
            )
        }

        val first = segments[0]
        val second = segments.getOrNull(1)
        val third = segments.getOrNull(2)

        // Android/data/<pkg> and Android/obb/<pkg>
        if (first.equals("Android", ignoreCase = true) &&
            (second.equals("data", ignoreCase = true) || second.equals("obb", ignoreCase = true)) &&
            !third.isNullOrBlank()
        ) {
            val scopeTag = if (second.equals("obb", ignoreCase = true)) "数据包" else "应用数据"
            val appName = knownPackages[third] ?: packageLabelResolver(third)
            val label = if (!appName.isNullOrBlank()) {
                "$appName · $scopeTag"
            } else {
                "$scopeTag · $third"
            }
            return FolderAttribution(
                relativeDir = relativeDir,
                areaKey = "android_${second!!.lowercase()}:$third",
                areaLabel = label,
                ownerPackage = third,
                ownerAppName = appName ?: third,
                isHidden = isHidden
            )
        }

        // Android/media/<pkg>
        if (first.equals("Android", ignoreCase = true) &&
            second.equals("media", ignoreCase = true) &&
            !third.isNullOrBlank()
        ) {
            val appName = knownPackages[third] ?: packageLabelResolver(third) ?: third
            return FolderAttribution(
                relativeDir = relativeDir,
                areaKey = "android_media:$third",
                areaLabel = "$appName · 媒体目录",
                ownerPackage = third,
                ownerAppName = appName,
                isHidden = isHidden
            )
        }

        // Pictures sub-attributions
        if (first.equals("Pictures", ignoreCase = true)) {
            return when {
                second.equals("WeiXin", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:weixin_pic", "微信 · 保存图片", "com.tencent.mm", "微信", isHidden
                )
                second.equals("QQ", ignoreCase = true) || second.equals("QQ_Images", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:qq_pic", "QQ · 保存图片", "com.tencent.mobileqq", "QQ", isHidden
                )
                second.equals("Telegram", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:tg_pic", "Telegram · 保存图片", "org.telegram.messenger", "Telegram", isHidden
                )
                second.equals("Xiaohongshu", ignoreCase = true) || second.equals("RedBook", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:xhs_pic", "小红书 · 保存图片", "com.xingin.xhs", "小红书", isHidden
                )
                second.equals("Weibo", ignoreCase = true) || second.equals("sina", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:weibo_pic", "微博 · 保存图片", "com.sina.weibo", "微博", isHidden
                )
                second.equals("Bilibili", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:bili_pic", "哔哩哔哩 · 保存图片", "tv.danmaku.bili", "哔哩哔哩", isHidden
                )
                second.equals("douyin", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:dy_pic", "抖音 · 保存图片", "com.ss.android.ugc.aweme", "抖音", isHidden
                )
                second.equals("Kuaishou", ignoreCase = true) || second.equals("kwai", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:ks_pic", "快手 · 保存图片", "com.smile.gifmaker", "快手", isHidden
                )
                second.equals("Pindd", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:pdd_pic", "拼多多 · 保存图片", "com.xunmeng.pinduoduo", "拼多多", isHidden
                )
                second.equals("Taobao", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:tb_pic", "淘宝 · 保存图片", "com.taobao.taobao", "淘宝", isHidden
                )
                second.equals("Quark", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:quark_pic", "夸克 · 保存图片", "com.quark.browser", "夸克", isHidden
                )
                second.equals("Screenshots", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "dir:screenshots", "系统截图 (Screenshots)", null, "系统截图", isHidden
                )
                else -> FolderAttribution(
                    relativeDir, "dir:Pictures", "图库目录 (Pictures)", null, "系统图库", isHidden
                )
            }
        }

        // Download sub-attributions
        if (first.equals("Download", ignoreCase = true) || first.equals("Downloads", ignoreCase = true)) {
            return when {
                second.equals("WeiXin", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:weixin_dl", "微信 · 下载文件", "com.tencent.mm", "微信", isHidden
                )
                second.equals("QQ", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:qq_dl", "QQ · 下载文件", "com.tencent.mobileqq", "QQ", isHidden
                )
                second.equals("Telegram", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:tg_dl", "Telegram · 下载文件", "org.telegram.messenger", "Telegram", isHidden
                )
                second.equals("Quark", ignoreCase = true) || second.equals("QuarkDownloads", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:quark_dl", "夸克 · 下载文件", "com.quark.browser", "夸克", isHidden
                )
                second.equals("BaiduNetdisk", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:baidu_dl", "百度网盘 · 下载文件", "com.baidu.netdisk", "百度网盘", isHidden
                )
                second.equals("UCDownloads", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:uc_dl", "UC浏览器 · 下载文件", "com.UCMobile", "UC浏览器", isHidden
                )
                second.equals("douyin", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:dy_dl", "抖音 · 下载文件", "com.ss.android.ugc.aweme", "抖音", isHidden
                )
                second.equals("Bilibili", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:bili_dl", "哔哩哔哩 · 下载文件", "tv.danmaku.bili", "哔哩哔哩", isHidden
                )
                second.equals("DingTalk", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:ding_dl", "钉钉 · 下载文件", "com.alibaba.android.rimet", "钉钉", isHidden
                )
                second.equals("Feishu", ignoreCase = true) || second.equals("Lark", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:lark_dl", "飞书 · 下载文件", "com.ss.android.lark", "飞书", isHidden
                )
                else -> FolderAttribution(
                    relativeDir, "dir:Download", "系统下载 (Download)", null, "系统下载", isHidden
                )
            }
        }

        // DCIM
        if (first.equals("DCIM", ignoreCase = true)) {
            return when {
                second.equals("Screenshots", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "dir:screenshots", "系统截图 (Screenshots)", null, "系统截图", isHidden
                )
                second.equals("Camera", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "dir:dcim_camera", "相机拍摄 (DCIM/Camera)", null, "系统相机", isHidden
                )
                second.equals("ScreenRecorder", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "dir:screen_rec", "系统录屏 (ScreenRecorder)", null, "系统录屏", isHidden
                )
                second.equals("douyin", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:dy_dcim", "抖音 · 保存视频", "com.ss.android.ugc.aweme", "抖音", isHidden
                )
                second.equals("JianYing", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:jy_dcim", "剪映 · 导出视频", "com.lemon.lv", "剪映", isHidden
                )
                second.equals("Pindd", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:pdd_dcim", "拼多多 · 保存图片", "com.xunmeng.pinduoduo", "拼多多", isHidden
                )
                second.equals("WeiXin", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:wx_dcim", "微信 · 保存媒体", "com.tencent.mm", "微信", isHidden
                )
                second.equals("QQ", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:qq_dcim", "QQ · 保存媒体", "com.tencent.mobileqq", "QQ", isHidden
                )
                second.equals("Xiaohongshu", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:xhs_dcim", "小红书 · 保存媒体", "com.xingin.xhs", "小红书", isHidden
                )
                second.equals("Kuaishou", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:ks_dcim", "快手 · 保存媒体", "com.smile.gifmaker", "快手", isHidden
                )
                else -> FolderAttribution(
                    relativeDir, "dir:DCIM", "相册目录 (DCIM)", null, "系统相册", isHidden
                )
            }
        }

        // Movies sub-attributions
        if (first.equals("Movies", ignoreCase = true)) {
            return when {
                second.equals("bilibili", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:bili_vid", "哔哩哔哩 · 缓存视频", "tv.danmaku.bili", "哔哩哔哩", isHidden
                )
                second.equals("douyin", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:dy_vid", "抖音 · 保存视频", "com.ss.android.ugc.aweme", "抖音", isHidden
                )
                second.equals("Telegram", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:tg_vid", "Telegram · 保存视频", "org.telegram.messenger", "Telegram", isHidden
                )
                second.equals("QQ", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:qq_vid", "QQ · 保存视频", "com.tencent.mobileqq", "QQ", isHidden
                )
                second.equals("WeiXin", ignoreCase = true) || second.equals("WeChat", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:wx_vid", "微信 · 保存视频", "com.tencent.mm", "微信", isHidden
                )
                second.equals("JianYing", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:jy_vid", "剪映 · 导出视频", "com.lemon.lv", "剪映", isHidden
                )
                second.equals("Kuaishou", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:ks_vid", "快手 · 保存视频", "com.smile.gifmaker", "快手", isHidden
                )
                second.equals("Xiaohongshu", ignoreCase = true) -> FolderAttribution(
                    relativeDir, "app_shared:xhs_vid", "小红书 · 保存视频", "com.xingin.xhs", "小红书", isHidden
                )
                else -> FolderAttribution(
                    relativeDir, "dir:Movies", "视频目录 (Movies)", null, "系统视频", isHidden
                )
            }
        }

        // Legacy & third-party root directories
        if (first.equals("Tencent", ignoreCase = true)) {
            val isWechat = second.equals("MicroMsg", ignoreCase = true)
            val pkg = if (isWechat) "com.tencent.mm" else "com.tencent.mobileqq"
            val appName = if (isWechat) "微信" else "QQ"
            return FolderAttribution(
                relativeDir = relativeDir,
                areaKey = if (isWechat) "legacy:tencent_wx" else "legacy:tencent_qq",
                areaLabel = "$appName · 旧版目录 (Tencent)",
                ownerPackage = pkg,
                ownerAppName = appName,
                isHidden = isHidden
            )
        }

        val mapped: Triple<String, String, Pair<String?, String?>> = when (first.lowercase()) {
            "music" -> Triple("dir:Music", "音乐目录 (Music)", null to "系统音乐")
            "documents" -> Triple("dir:Documents", "文档目录 (Documents)", null to "文档目录")
            "recordings", "sounds" -> Triple("dir:Recordings", "录音目录 ($first)", null to "系统录音")
            "miui" -> Triple("dir:MIUI", "系统扩展目录 (MIUI)", null to "系统目录")
            "quark" -> Triple("dir:Quark", "夸克目录 (Quark)", "com.quark.browser" to "夸克")
            "baidunetdisk" -> Triple("dir:BaiduNetdisk", "百度网盘 (BaiduNetdisk)", "com.baidu.netdisk" to "百度网盘")
            "telegram" -> Triple("dir:Telegram", "Telegram", "org.telegram.messenger" to "Telegram")
            "netease" -> Triple("dir:Netease", "网易云音乐 (netease)", "com.netease.cloudmusic" to "网易云音乐")
            "qqmusic" -> Triple("dir:QQMusic", "QQ音乐 (qqmusic)", "com.tencent.qqmusic" to "QQ音乐")
            "kugou" -> Triple("dir:Kugou", "酷狗音乐 (kugou)", "com.kugou.android" to "酷狗音乐")
            "ucdownloads" -> Triple("dir:UCDownloads", "UC浏览器下载", "com.UCMobile" to "UC浏览器")
            "ringtones", "alarms", "notifications" -> Triple("dir:SystemAudio", "系统提示音 ($first)", null to "系统提示音")
            "android" -> Triple("dir:Android", "Android 系统目录", null to "Android 系统")
            else -> if (first.startsWith(".")) {
                Triple("hidden:$first", "隐藏目录 · $first", null to "隐藏目录")
            } else {
                Triple("dir:$first", "文件夹 · $first", null to first)
            }
        }

        return FolderAttribution(
            relativeDir = relativeDir,
            areaKey = mapped.first,
            areaLabel = mapped.second,
            ownerPackage = mapped.third.first,
            ownerAppName = mapped.third.second,
            isHidden = isHidden
        )
    }
}
