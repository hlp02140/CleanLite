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
        private val USER_INFO_REGEX = Regex("UserInfo\\{(\\d+):([^:}]*):")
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
        try {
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

                        if (child.isDirectory) {
                            if (isSymlink(child)) continue
                            if (!skipPackageName.isNullOrEmpty() &&
                                name == skipPackageName &&
                                (dir.name == "data" || dir.name == "obb" || dir.name == "media")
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
                            if ((count and 63) == 0) {
                                writer.flush()
                            }
                        }
                    }
                }
                writer.flush()
            }
        } catch (_: java.io.IOException) {
            // Broken pipe when caller cancels streaming scan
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
        return uninstallPackageForUser(packageName, 0)
    }

    override fun uninstallPackageForUser(packageName: String, userId: Int): Int {
        if (!isValidTargetPackage(packageName) || userId < 0 || userId > 100000) return -1
        return try {
            val cmd = if (userId == 0) {
                listOf("pm", "uninstall", packageName)
            } else {
                listOf("pm", "uninstall", "--user", userId.toString(), packageName)
            }
            val proc = ProcessBuilder(cmd)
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

    override fun listSecondaryUsers(): Array<String> {
        val discovered = LinkedHashMap<Int, String>()
        try {
            val proc = ProcessBuilder("pm", "list", "users")
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
            proc.waitFor(10, TimeUnit.SECONDS)
            for (match in USER_INFO_REGEX.findAll(output)) {
                val id = match.groupValues[1].toIntOrNull() ?: continue
                if (id == 0) continue
                val rawName = match.groupValues[2].trim().ifEmpty { "分身空间" }
                val storageDir = File("/storage/emulated/$id")
                if (storageDir.exists() && storageDir.isDirectory && storageDir.listFiles() != null) {
                    discovered[id] = rawName
                }
            }
        } catch (_: Throwable) {
        }

        // Fallback: inspect /storage/emulated/<numericId> directly if pm list users failed
        try {
            val emulated = File("/storage/emulated")
            emulated.listFiles()?.forEach { child ->
                val id = child.name.toIntOrNull() ?: return@forEach
                if (id > 0 && id !in discovered && child.isDirectory && child.listFiles() != null) {
                    discovered[id] = if (id == 999) "应用分身" else "分身空间($id)"
                }
            }
        } catch (_: Throwable) {
        }

        return discovered.entries.map { (id, name) -> "$id\t$name" }.toTypedArray()
    }

    override fun listUserPackages(userId: Int): Array<String> {
        if (userId < 0 || userId > 100000) return emptyArray()
        val pkgs = runPmListPackages("-3", "--user", userId.toString()).toMutableSet()
        if (pkgs.isEmpty() && userId > 0) {
            // Fallback only if pm failed on an exotic ROM
            try {
                val dataDir = File("/storage/emulated/$userId/Android/data")
                dataDir.listFiles()?.forEach { child ->
                    if (child.isDirectory && PACKAGE_NAME_REGEX.matches(child.name)) {
                        pkgs.add(child.name)
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return pkgs.toTypedArray()
    }

    override fun listPackagesForUser(userId: Int): Array<String> {
        if (userId < 0 || userId > 100000) return emptyArray()
        val uid = userId.toString()
        val pkgFlags = LinkedHashMap<String, Boolean>(256)
        // System apps (includes updated system apps); -3 overrides if ever listed in both
        for (pkg in runPmListPackages("-s", "--user", uid)) {
            pkgFlags[pkg] = true
        }
        for (pkg in runPmListPackages("-3", "--user", uid)) {
            pkgFlags[pkg] = false
        }
        if (pkgFlags.isEmpty()) {
            for (pkg in runPmListPackages("--user", uid)) {
                pkgFlags[pkg] = false
            }
        }
        return pkgFlags.entries.map { (pkg, isSystem) ->
            "$pkg\t${if (isSystem) 1 else 0}"
        }.toTypedArray()
    }

    override fun findMissingPaths(paths: Array<String>): Array<String> {
        val missing = ArrayList<String>()
        for (path in paths) {
            val file = File(path)
            if (!file.exists()) {
                val parent = file.parentFile
                if (parent == null || !parent.exists() || parent.canRead()) {
                    missing.add(path)
                }
            }
        }
        return missing.toTypedArray()
    }

    private fun runPmListPackages(vararg args: String): Set<String> {
        val pkgs = LinkedHashSet<String>()
        try {
            val cmd = ArrayList<String>(3 + args.size).apply {
                add("pm")
                add("list")
                add("packages")
                args.forEach { add(it) }
            }
            val proc = ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
            if (!proc.waitFor(15, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
            }
            output.lineSequence().forEach { line ->
                if (line.startsWith("package:")) {
                    val pkg = line.removePrefix("package:").trim()
                    if (PACKAGE_NAME_REGEX.matches(pkg)) {
                        pkgs.add(pkg)
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return pkgs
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
