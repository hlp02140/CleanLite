package com.cleanlite.app

import com.cleanlite.app.scanner.FolderMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderMapperTest {

    private val root = "/storage/emulated/0"

    @Test
    fun attribute_mapsKnownAppsInAndroidDataAndObb() {
        val wx = FolderMapper.attribute(
            "$root/Android/data/com.tencent.mm/MicroMsg/Download/video.mp4",
            root
        )
        assertEquals("微信 · 应用数据", wx.areaLabel)
        assertEquals("com.tencent.mm", wx.ownerPackage)
        assertEquals("微信", wx.ownerAppName)
        assertEquals("Android/data/com.tencent.mm/MicroMsg/Download", wx.relativeDir)
        assertFalse(wx.isHidden)

        val biliObb = FolderMapper.attribute(
            "$root/Android/obb/tv.danmaku.bili/main.obb",
            root
        )
        assertEquals("哔哩哔哩 · 数据包", biliObb.areaLabel)
    }

    @Test
    fun attribute_usesPackageLabelResolverForUnknownApp() {
        val custom = FolderMapper.attribute(
            "$root/Android/data/com.demo.player/files/movie.mkv",
            root,
            packageLabelResolver = { pkg -> if (pkg == "com.demo.player") "演示播放器" else null }
        )
        assertEquals("演示播放器 · 应用数据", custom.areaLabel)
    }

    @Test
    fun attribute_mapsSharedFoldersAndHiddenDirectories() {
        val wxPic = FolderMapper.attribute("$root/Pictures/WeiXin/img_01.jpg", root)
        assertEquals("微信 · 保存图片", wxPic.areaLabel)

        val dl = FolderMapper.attribute("$root/Download/archive.zip", root)
        assertEquals("系统下载 (Download)", dl.areaLabel)

        val hidden = FolderMapper.attribute("$root/.secret_cache/12345", root)
        assertEquals("隐藏目录 · .secret_cache", hidden.areaLabel)
        assertTrue(hidden.isHidden)

        val qqVid = FolderMapper.attribute("$root/Movies/QQ/clip.mp4", root)
        assertEquals("com.tencent.mobileqq", qqVid.ownerPackage)
        assertEquals("QQ · 保存视频", qqVid.areaLabel)

        val dyDcim = FolderMapper.attribute("$root/DCIM/douyin/v1.mp4", root)
        assertEquals("com.ss.android.ugc.aweme", dyDcim.ownerPackage)

        val ucDl = FolderMapper.attribute("$root/Download/UCDownloads/a.zip", root)
        assertEquals("com.UCMobile", ucDl.ownerPackage)

        val rootFile = FolderMapper.attribute("$root/notes.txt", root)
        assertEquals("内部存储根目录", rootFile.areaLabel)
    }

    @Test
    fun attribute_separatesClonedUserAppsIndependently() {
        val cloneRoot = "/storage/emulated/999"
        val cloneWx = FolderMapper.attribute(
            absolutePath = "$cloneRoot/Android/data/com.tencent.mm/MicroMsg/Download/a.pdf",
            storageRoot = cloneRoot,
            userId = 999,
            userLabel = "应用分身"
        )
        assertEquals("u999:android_data:com.tencent.mm", cloneWx.areaKey)
        assertEquals("应用分身 · 微信 · 应用数据", cloneWx.areaLabel)
        assertEquals("微信 (分身)", cloneWx.ownerAppName)
        assertEquals("com.tencent.mm", cloneWx.ownerPackage)
    }
}
