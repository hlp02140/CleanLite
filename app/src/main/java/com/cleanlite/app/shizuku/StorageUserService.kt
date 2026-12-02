package com.cleanlite.app.shizuku

import android.content.Context
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.annotation.Keep
import com.cleanlite.app.scanner.FileClassifier
import com.cleanlite.app.scanner.FileHasher
import com.cleanlite.app.scanner.MagicSniffer
import com.cleanlite.app.scanner.RawScannedEntry
import com.cleanlite.app.scanner.ScanLineCodec
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged (shell/root) process to traverse, hash,
 * clean, and manage Android/data & Android/obb directories restricted on Android 11+.
 */
class StorageUserService : IStorageUserService.Stub {

    companion object {
        private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$")
        private val PROTECTED_PACKAGES = setOf("com.cleanlite.app", "android")
    }

    @Suppress("unused")
    constructor()

    @Suppress("unused")
    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context)

    override fun destroy() {
        exitProcess(0)
    }

    override fun scanDirectoriesToFd(
        rootPaths: Array<String>,
        outputFd: ParcelFileDescriptor,
        includeHidden: Boolean,
        skipPackageName: String?
    ): Int {
        var count = 0
        ParcelFileDescriptor.AutoCloseOutputStream(outputFd).bufferedWriter(Charsets.UTF_8).use { writer ->
            val stack = ArrayDeque<File>()
            for (root in rootPaths) {
                val dir = File(root)
                if (dir.exists() && dir.isDirectory) {
                    stack.addLast(dir)
                }
            }

            while (stack.isNotEmpty()) {
                val dir = stack.removeLast()
                val children = dir.listFiles() ?: continue
                for (child in children) {
                    val name = child.name
                    if (!includeHidden && name.startsWith(".")) continue
                    if (isSymlink(child)) continue

                    if (child.isDirectory) {
                        if (!skipPackageName.isNullOrEmpty() &&
                            name == skipPackageName &&
                            (dir.name == "data" || dir.name == "obb")
                        ) {
                            continue
                        }
                        stack.addLast(child)
                    } else if (child.isFile) {
                        val size = child.length()
                        if (size == 0L && name.equals(".nomedia", ignoreCase = true)) continue

                        val ext = FileClassifier.extractExtension(name)
                        val magicExt = if (MagicSniffer.shouldSniff(ext, size)) {
                            MagicSniffer.sniffFile(child).orEmpty()
                        } else {
                            ""
                        }

                        writer.write(
                            ScanLineCodec.encode(
                                RawScannedEntry(
                                    path = child.absolutePath,
                                    sizeBytes = size,
                                    lastModifiedMs = child.lastModified(),
                                    magicExtension = magicExt
                                )
                            )
                        )
                        writer.newLine()
                        count++
                    }
                }
            }
            writer.flush()
        }
        return count
    }

    override fun deletePaths(paths: Array<String>): Array<String> {
        val deleted = ArrayList<String>(paths.size)
        for (path in paths) {
            val file = File(path)
            if (file.exists() && !file.isDirectory && file.delete()) {
                deleted.add(path)
            }
        }
        return deleted.toTypedArray()
    }

    override fun openFileReadOnly(path: String): ParcelFileDescriptor? {
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (_: Throwable) {
            null
        }
    }

    override fun computeHashes(paths: Array<String>, fullHash: Boolean): Array<String> {
        return Array(paths.size) { idx ->
            val file = File(paths[idx])
            if (file.exists() && file.isFile) {
                FileHasher.compute(file, fullHash).orEmpty()
            } else {
                ""
            }
        }
    }

    override fun deleteAppExternalDirs(
        storageRoot: String,
        packageName: String,
        cacheOnly: Boolean
    ): Boolean {
        if (!isValidTargetPackage(packageName)) return false
        val root = storageRoot.trimEnd('/')
        if (root.isEmpty() || !root.startsWith("/")) return false

        val targets = if (cacheOnly) {
            listOf(
                File("$root/Android/data/$packageName/cache"),
                File("$root/Android/data/$packageName/code_cache")
            )
        } else {
            listOf(
                File("$root/Android/data/$packageName"),
                File("$root/Android/obb/$packageName"),
                File("$root/Android/media/$packageName")
            )
        }

        var anyDeleted = false
        for (dir in targets) {
            if (dir.exists() && !isSymlink(dir)) {
                if (deleteTreeSafely(dir)) {
                    anyDeleted = true
                }
            }
        }
        return anyDeleted
    }

    override fun uninstallPackage(packageName: String): Int {
        if (!isValidTargetPackage(packageName)) return -1
        return try {
            val proc = ProcessBuilder("pm", "uninstall", packageName)
                .redirectErrorStream(true)
                .start()
            val finished = proc.waitFor(30, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                -2
            } else {
                proc.exitValue()
            }
        } catch (_: Throwable) {
            -3
        }
    }

    private fun isValidTargetPackage(pkg: String): Boolean {
        return pkg.length <= 160 &&
            pkg !in PROTECTED_PACKAGES &&
            PACKAGE_NAME_REGEX.matches(pkg)
    }

    private fun deleteTreeSafely(rootDir: File): Boolean {
        var success = true
        val stack = ArrayDeque<Pair<File, Boolean>>()
        stack.addLast(rootDir to false)
        while (stack.isNotEmpty()) {
            val (current, visited) = stack.removeLast()
            if (isSymlink(current)) {
                current.delete()
                continue
            }
            if (!visited && current.isDirectory) {
                stack.addLast(current to true)
                val children = current.listFiles() ?: continue
                for (child in children) {
                    stack.addLast(child to false)
                }
            } else {
                if (!current.delete()) {
                    success = false
                }
            }
        }
        return success
    }

    private fun isSymlink(file: File): Boolean {
        return try {
            val stat = Os.lstat(file.absolutePath)
            OsConstants.S_ISLNK(stat.st_mode)
        } catch (_: Throwable) {
            false
        }
    }
}
