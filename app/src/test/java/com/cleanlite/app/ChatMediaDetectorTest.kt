package com.cleanlite.app

import com.cleanlite.app.scanner.ChatMediaDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMediaDetectorTest {

    @Test
    fun isChatMedia_detectsQqWechatAndDouyinChatDirs() {
        assertTrue(
            ChatMediaDetector.isChatMedia(
                "Android/data/com.tencent.mobileqq/Tencent/MobileQQ/chatpic/chatraw/60b",
                "com.tencent.mobileqq"
            )
        )
        assertTrue(
            ChatMediaDetector.isChatMedia(
                "Android/data/com.tencent.mobileqq/Tencent/QQfile_recv",
                "com.tencent.mobileqq"
            )
        )
        assertTrue(
            ChatMediaDetector.isChatMedia(
                "Android/data/com.tencent.mm/MicroMsg/c03a0ef72b440bde64d7ff9616144197/video",
                "com.tencent.mm"
            )
        )
        assertTrue(
            ChatMediaDetector.isChatMedia(
                "Android/data/com.ss.android.ugc.aweme/cache/picture/im_fresco_cache",
                "com.ss.android.ugc.aweme"
            )
        )
        assertTrue(
            ChatMediaDetector.isChatMedia(
                "Android/data/com.tencent.mobileqq/Tencent/MobileQQ/thumb",
                "com.tencent.mobileqq"
            )
        )
        assertTrue(
            ChatMediaDetector.isChatMedia(
                "Android/data/com.tencent.mm/MicroMsg/c03a0ef72b440bde64d7ff9616144197/textstatus/v2_1234",
                "com.tencent.mm"
            )
        )
        assertTrue(
            ChatMediaDetector.isChatMedia(
                "DCIM/douyin",
                "com.ss.android.ugc.aweme"
            )
        )
        assertFalse(
            ChatMediaDetector.isChatMedia(
                "Android/data/com.tencent.mobileqq/files/qqvip/comic_splash",
                "com.tencent.mobileqq"
            )
        )
    }
}
