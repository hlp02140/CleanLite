package com.cleanlite.app.scanner

/**
 * Identifies files originating from chat records / messaging media folders across
 * QQ, WeChat, Douyin, Telegram, WhatsApp, DingTalk, Feishu, and Xiaohongshu.
 */
object ChatMediaDetector {

    private val qqChatMarkers = listOf(
        "/chatpic/", "/chatimg/", "/chatraw/", "/shortvideo/", "/qqfile_recv/",
        "/ptt/", "/nt_data/", "/nt_qq", "/diskcache/", "/photo/", "/pictures/qq/",
        "/pictures/qq_images/", "/download/qq/"
    )

    private val wechatChatMarkers = listOf(
        "/micromsg/download/", "/micromsg/weixin/", "/image2/", "/image/",
        "/video/", "/voice2/", "/record/", "/sns/", "/attachment/",
        "/failmsgfilecache/", "/thumbvideocache/", "/pictures/weixin/", "/download/weixin/"
    )

    private val douyinChatMarkers = listOf(
        "/im_fresco_cache/", "/im/", "/im_cache/", "/chat/", "/message/",
        "/hangout_history_image_cache/", "/vs_video_offline/", "/files/download/",
        "/files/dcim/", "/movies/douyin/"
    )

    private val genericChatMarkers = listOf(
        "/telegram/", "/whatsapp/", "/chat/", "/chatpic/", "/chatimg/",
        "/im/", "/message/", "/messages/", "/voice/", "/voice2/", "/ptt/", "/record/"
    )

    fun isChatMedia(relativeDir: String, ownerPackage: String?): Boolean {
        val dir = "/${relativeDir.lowercase().trim('/')}/"
        return when (ownerPackage) {
            "com.tencent.mobileqq", "com.tencent.tim" ->
                qqChatMarkers.any { dir.contains(it) }
            "com.tencent.mm", "com.tencent.wework" ->
                wechatChatMarkers.any { dir.contains(it) }
            "com.ss.android.ugc.aweme", "com.ss.android.ugc.aweme.lite" ->
                douyinChatMarkers.any { dir.contains(it) }
            "org.telegram.messenger", "org.telegram.messenger.web",
            "org.thunderdog.challegram", "com.whatsapp",
            "com.alibaba.android.rimet", "com.ss.android.lark" -> true
            else -> genericChatMarkers.any { dir.contains(it) }
        }
    }
}
