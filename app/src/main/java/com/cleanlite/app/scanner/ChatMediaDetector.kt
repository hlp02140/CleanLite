package com.cleanlite.app.scanner

/**
 * Identifies files originating from chat records / messaging media folders across
 * QQ, WeChat, Douyin, Telegram, WhatsApp, DingTalk, Feishu, and Xiaohongshu.
 */
object ChatMediaDetector {

    private val qqChatMarkers = listOf(
        "/chatpic/", "/chatimg/", "/chatraw/", "/chatthumb/", "/shortvideo/", "/qqfile_recv/",
        "/ptt/", "/nt_data/", "/nt_qq", "/diskcache/", "/photo/", "/thumb/", "/thumb2/",
        "/qq_favorite/", "/qq_collection/", "/flash_transfer/", "/flash_transfer_cache/",
        "/tencent/audio/", "/pictures/qq/", "/pictures/qq_images/", "/download/qq/",
        "/movies/qq/", "/dcim/qq/"
    )

    private val wechatChatMarkers = listOf(
        "/micromsg/download/", "/micromsg/weixin/", "/image2/", "/image/",
        "/video/", "/voice2/", "/record/", "/sns/", "/attachment/",
        "/failmsgfilecache/", "/thumbvideocache/", "/textstatus/", "/web_preload_image/",
        "/remark/", "/openapi_cache/", "/hbstoryvideo/", "/favorite/", "/fav/",
        "/pictures/weixin/", "/download/weixin/", "/movies/weixin/", "/dcim/weixin/"
    )

    private val douyinChatMarkers = listOf(
        "/im_fresco_cache/", "/im/", "/im_cache/", "/chat/", "/message/",
        "/hangout_history_image_cache/", "/vs_video_offline/", "/files/download/",
        "/files/dcim/", "/movies/douyin/", "/dcim/douyin/", "/pictures/douyin/", "/download/douyin/"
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
