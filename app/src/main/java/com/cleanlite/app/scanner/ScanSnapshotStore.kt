package com.cleanlite.app.scanner

import com.cleanlite.app.model.CleanAdvice
import com.cleanlite.app.model.DuplicateGroup
import com.cleanlite.app.model.DuplicateScopeSnapshot
import com.cleanlite.app.model.FileCategory
import com.cleanlite.app.model.RiskLevel
import com.cleanlite.app.model.ScannedFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class PersistedScanSnapshot(
    val fullScanAtMs: Long,
    val lastMutationAtMs: Long = 0L,
    val deletedSinceScanCount: Int = 0,
    val shizukuIncluded: Boolean = false,
    val clonedUsersScanned: Int = 0,
    val includeHidden: Boolean = true,
    val enableShizukuScan: Boolean = true,
    val files: List<ScannedFile>,
    val duplicateSnapshots: Map<String, DuplicateScopeSnapshot> = emptyMap()
)

/**
 * Compact, atomic binary+GZIP snapshot store for full-disk scan results, duplicate
 * scan results (full-disk + per-app), and their scan timestamps.
 * Uses string & advice pooling so 100k+ files serialize in ~300ms and ~2MB on disk,
 * while deduplicating repeated strings in RAM on restore.
 */
class ScanSnapshotStore(private val snapshotFile: File) {

    companion object {
        private const val MAGIC = 0x434C534E // "CLSN"
        private const val FORMAT_VERSION = 1
        private const val IO_BUFFER_BYTES = 64 * 1024

        private const val FLAG_OWNER_INSTALLED = 1 shl 0
        private const val FLAG_IS_CHAT_MEDIA = 1 shl 1
        private const val FLAG_REQUIRES_SHIZUKU = 1 shl 2
        private const val FLAG_DETECTED_BY_MAGIC = 1 shl 3
        private const val FLAG_IS_HIDDEN = 1 shl 4
        private const val FLAG_NAME_MATCHES_PATH = 1 shl 5

        const val GLOBAL_DUPLICATE_SCOPE_KEY = ""

        fun pruneDuplicateSnapshots(
            snapshots: Map<String, DuplicateScopeSnapshot>,
            removedPaths: Set<String>
        ): Map<String, DuplicateScopeSnapshot> {
            if (snapshots.isEmpty() || removedPaths.isEmpty()) return snapshots
            val updated = LinkedHashMap<String, DuplicateScopeSnapshot>(snapshots.size)
            for ((scopeKey, snap) in snapshots) {
                val prunedGroups = snap.groups.mapNotNull { group ->
                    val kept = group.files.filterNot { it.path in removedPaths }
                    if (kept.size < 2) {
                        null
                    } else {
                        val nextKeep = if (kept.any { it.path == group.keepPath }) {
                            group.keepPath
                        } else {
                            DuplicateScanner.chooseBestKeepPath(kept)
                        }
                        group.copy(files = kept, keepPath = nextKeep)
                    }
                }
                updated[scopeKey] = snap.copy(groups = prunedGroups)
            }
            return updated
        }
    }

    private val writeLock = Any()

    fun save(snapshot: PersistedScanSnapshot): Boolean = synchronized(writeLock) {
        val parent = snapshotFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(snapshotFile.parentFile, "${snapshotFile.name}.tmp")
        try {
            val pool = StringPoolBuilder()
            val advicePool = ArrayList<CleanAdvice>(32)
            val adviceIndexMap = HashMap<CleanAdvice, Int>(32)

            val fileCount = snapshot.files.size
            val parentDirIds = IntArray(fileCount)
            val extIds = IntArray(fileCount)
            val relDirIds = IntArray(fileCount)
            val areaKeyIds = IntArray(fileCount)
            val areaLabelIds = IntArray(fileCount)
            val ownerPkgIds = IntArray(fileCount)
            val ownerAppIds = IntArray(fileCount)
            val userLabelIds = IntArray(fileCount)
            val adviceIds = IntArray(fileCount)
            val flagsArr = ByteArray(fileCount)
            val pathToIndex = HashMap<String, Int>((fileCount * 4) / 3 + 16)

            for (i in 0 until fileCount) {
                val f = snapshot.files[i]
                pathToIndex[f.path] = i
                val slash = f.path.lastIndexOf('/')
                val matchesPath = slash >= 0 && f.path.regionMatches(slash + 1, f.name, 0, f.name.length) &&
                    (f.path.length - slash - 1 == f.name.length)
                val parentDir = if (matchesPath) f.path.substring(0, slash) else ""

                parentDirIds[i] = pool.intern(parentDir)
                extIds[i] = pool.intern(f.extension)
                relDirIds[i] = pool.intern(f.relativeDir)
                areaKeyIds[i] = pool.intern(f.areaKey)
                areaLabelIds[i] = pool.intern(f.areaLabel)
                ownerPkgIds[i] = pool.internNullable(f.ownerPackage)
                ownerAppIds[i] = pool.internNullable(f.ownerAppName)
                userLabelIds[i] = pool.intern(f.userLabel)

                adviceIds[i] = adviceIndexMap.getOrPut(f.advice) {
                    pool.intern(f.advice.summary)
                    pool.intern(f.advice.detail)
                    val idx = advicePool.size
                    advicePool.add(f.advice)
                    idx
                }

                var flags = 0
                if (f.ownerInstalled) flags = flags or FLAG_OWNER_INSTALLED
                if (f.isChatMedia) flags = flags or FLAG_IS_CHAT_MEDIA
                if (f.requiresShizuku) flags = flags or FLAG_REQUIRES_SHIZUKU
                if (f.detectedByMagic) flags = flags or FLAG_DETECTED_BY_MAGIC
                if (f.isHidden) flags = flags or FLAG_IS_HIDDEN
                if (matchesPath) flags = flags or FLAG_NAME_MATCHES_PATH
                flagsArr[i] = flags.toByte()
            }

            FileOutputStream(tmpFile).use { fos ->
                BufferedOutputStream(fos, IO_BUFFER_BYTES).use { bos ->
                    GZIPOutputStream(bos).use { gzos ->
                        DataOutputStream(BufferedOutputStream(gzos, IO_BUFFER_BYTES)).use { out ->
                            out.writeInt(MAGIC)
                            out.writeInt(FORMAT_VERSION)
                            out.writeLong(snapshot.fullScanAtMs)
                            out.writeLong(snapshot.lastMutationAtMs)
                            out.writeInt(snapshot.deletedSinceScanCount)
                            out.writeBoolean(snapshot.shizukuIncluded)
                            out.writeInt(snapshot.clonedUsersScanned)
                            out.writeBoolean(snapshot.includeHidden)
                            out.writeBoolean(snapshot.enableShizukuScan)

                            // String pool
                            val strings = pool.strings
                            out.writeInt(strings.size)
                            for (s in strings) {
                                writeString(out, s)
                            }

                            // Advice pool
                            out.writeInt(advicePool.size)
                            for (adv in advicePool) {
                                out.writeByte(adv.level.ordinal)
                                out.writeInt(pool.intern(adv.summary))
                                out.writeInt(pool.intern(adv.detail))
                            }

                            // Files
                            out.writeInt(fileCount)
                            for (i in 0 until fileCount) {
                                val f = snapshot.files[i]
                                val flags = flagsArr[i].toInt()
                                out.writeByte(flags)
                                out.writeInt(parentDirIds[i])
                                writeString(out, f.name)
                                if ((flags and FLAG_NAME_MATCHES_PATH) == 0) {
                                    writeString(out, f.path)
                                }
                                out.writeInt(extIds[i])
                                out.writeLong(f.sizeBytes)
                                out.writeLong(f.lastModifiedMs)
                                out.writeByte(f.category.ordinal)
                                out.writeInt(relDirIds[i])
                                out.writeInt(areaKeyIds[i])
                                out.writeInt(areaLabelIds[i])
                                out.writeInt(ownerPkgIds[i])
                                out.writeInt(ownerAppIds[i])
                                out.writeInt(f.userId)
                                out.writeInt(userLabelIds[i])
                                out.writeInt(adviceIds[i])
                            }

                            // Duplicate snapshots (full-disk + per-app)
                            val dupScopes = snapshot.duplicateSnapshots.values.toList()
                            out.writeInt(dupScopes.size)
                            for (scope in dupScopes) {
                                writeString(out, scope.scopeKey)
                                writeNullableString(out, scope.scopeTitle)
                                out.writeLong(scope.scannedAtMs)

                                val serializedGroups = scope.groups.mapNotNull { g ->
                                    val indices = g.files.mapNotNull { pathToIndex[it.path] }
                                    if (indices.size < 2) null else g to indices
                                }
                                out.writeInt(serializedGroups.size)
                                for ((g, indices) in serializedGroups) {
                                    writeString(out, g.hash)
                                    out.writeLong(g.sizeBytes)
                                    out.writeByte(g.category.ordinal)
                                    val keepIdx = pathToIndex[g.keepPath] ?: indices.first()
                                    out.writeInt(keepIdx)
                                    out.writeInt(indices.size)
                                    for (idx in indices) {
                                        out.writeInt(idx)
                                    }
                                }
                            }
                            out.flush()
                        }
                    }
                }
            }

            if (!tmpFile.renameTo(snapshotFile)) {
                if (snapshotFile.exists()) {
                    snapshotFile.delete()
                }
                if (!tmpFile.renameTo(snapshotFile)) {
                    tmpFile.delete()
                    return false
                }
            }
            true
        } catch (_: Throwable) {
            tmpFile.delete()
            false
        }
    }

    fun load(): PersistedScanSnapshot? = synchronized(writeLock) {
        if (!snapshotFile.exists() || snapshotFile.length() <= 0L) return null
        return try {
            FileInputStream(snapshotFile).use { fis ->
                BufferedInputStream(fis, IO_BUFFER_BYTES).use { bis ->
                    GZIPInputStream(bis, IO_BUFFER_BYTES).use { gzis ->
                        DataInputStream(BufferedInputStream(gzis, IO_BUFFER_BYTES)).use { input ->
                            val magic = input.readInt()
                            val version = input.readInt()
                            if (magic != MAGIC || version != FORMAT_VERSION) {
                                snapshotFile.delete()
                                return null
                            }

                            val fullScanAtMs = input.readLong()
                            val lastMutationAtMs = input.readLong()
                            val deletedSinceScanCount = input.readInt().coerceAtLeast(0)
                            val shizukuIncluded = input.readBoolean()
                            val clonedUsersScanned = input.readInt().coerceAtLeast(0)
                            val includeHidden = input.readBoolean()
                            val enableShizukuScan = input.readBoolean()

                            val stringCount = input.readInt()
                            if (stringCount < 0 || stringCount > 5_000_000) return null
                            val strings = Array(stringCount) { readString(input) }

                            val riskValues = RiskLevel.entries
                            val adviceCount = input.readInt()
                            if (adviceCount < 0 || adviceCount > 100_000) return null
                            val advices = Array(adviceCount) {
                                val riskOrd = input.readByte().toInt() and 0xFF
                                val risk = riskValues.getOrElse(riskOrd) { RiskLevel.REVIEW }
                                val summary = strings[input.readInt()]
                                val detail = strings[input.readInt()]
                                CleanAdvice(risk, summary, detail)
                            }

                            val catValues = FileCategory.entries
                            val fileCount = input.readInt()
                            if (fileCount < 0 || fileCount > 5_000_000) return null
                            val files = ArrayList<ScannedFile>(fileCount)
                            for (i in 0 until fileCount) {
                                val flags = input.readByte().toInt() and 0xFF
                                val parentDir = strings[input.readInt()]
                                val name = readString(input)
                                val path = if ((flags and FLAG_NAME_MATCHES_PATH) != 0) {
                                    "$parentDir/$name"
                                } else {
                                    readString(input)
                                }
                                val extension = strings[input.readInt()]
                                val sizeBytes = input.readLong()
                                val lastModifiedMs = input.readLong()
                                val catOrd = input.readByte().toInt() and 0xFF
                                val category = catValues.getOrElse(catOrd) { FileCategory.OTHER }
                                val relativeDir = strings[input.readInt()]
                                val areaKey = strings[input.readInt()]
                                val areaLabel = strings[input.readInt()]
                                val ownerPkgId = input.readInt()
                                val ownerPackage = if (ownerPkgId >= 0) strings[ownerPkgId] else null
                                val ownerAppId = input.readInt()
                                val ownerAppName = if (ownerAppId >= 0) strings[ownerAppId] else null
                                val userId = input.readInt()
                                val userLabel = strings[input.readInt()]
                                val advice = advices[input.readInt()]

                                files.add(
                                    ScannedFile(
                                        path = path,
                                        name = name,
                                        extension = extension,
                                        sizeBytes = sizeBytes,
                                        lastModifiedMs = lastModifiedMs,
                                        category = category,
                                        relativeDir = relativeDir,
                                        areaKey = areaKey,
                                        areaLabel = areaLabel,
                                        ownerPackage = ownerPackage,
                                        ownerAppName = ownerAppName,
                                        ownerInstalled = (flags and FLAG_OWNER_INSTALLED) != 0,
                                        userId = userId,
                                        userLabel = userLabel,
                                        isChatMedia = (flags and FLAG_IS_CHAT_MEDIA) != 0,
                                        advice = advice,
                                        requiresShizuku = (flags and FLAG_REQUIRES_SHIZUKU) != 0,
                                        detectedByMagic = (flags and FLAG_DETECTED_BY_MAGIC) != 0,
                                        isHidden = (flags and FLAG_IS_HIDDEN) != 0
                                    )
                                )
                            }

                            val dupScopeCount = input.readInt()
                            if (dupScopeCount < 0 || dupScopeCount > 100_000) return null
                            val dupSnapshots = LinkedHashMap<String, DuplicateScopeSnapshot>(dupScopeCount)
                            for (s in 0 until dupScopeCount) {
                                val scopeKey = readString(input)
                                val scopeTitle = readNullableString(input)
                                val scannedAtMs = input.readLong()
                                val groupCount = input.readInt()
                                if (groupCount < 0 || groupCount > 1_000_000) return null
                                val groups = ArrayList<DuplicateGroup>(groupCount)
                                for (g in 0 until groupCount) {
                                    val hash = readString(input)
                                    val sizeBytes = input.readLong()
                                    val catOrd = input.readByte().toInt() and 0xFF
                                    val category = catValues.getOrElse(catOrd) { FileCategory.OTHER }
                                    val keepIdx = input.readInt()
                                    val memberCount = input.readInt()
                                    if (memberCount < 0 || memberCount > 1_000_000) return null
                                    val members = ArrayList<ScannedFile>(memberCount)
                                    for (m in 0 until memberCount) {
                                        val idx = input.readInt()
                                        if (idx in 0 until files.size) {
                                            members.add(files[idx])
                                        }
                                    }
                                    if (members.size >= 2) {
                                        val keepPath = if (keepIdx in 0 until files.size &&
                                            members.any { it.path == files[keepIdx].path }
                                        ) {
                                            files[keepIdx].path
                                        } else {
                                            DuplicateScanner.chooseBestKeepPath(members)
                                        }
                                        groups.add(
                                            DuplicateGroup(
                                                hash = hash,
                                                sizeBytes = sizeBytes,
                                                category = category,
                                                files = members,
                                                keepPath = keepPath
                                            )
                                        )
                                    }
                                }
                                dupSnapshots[scopeKey] = DuplicateScopeSnapshot(
                                    scopeKey = scopeKey,
                                    scopeTitle = scopeTitle,
                                    scannedAtMs = scannedAtMs,
                                    groups = groups
                                )
                            }

                            PersistedScanSnapshot(
                                fullScanAtMs = fullScanAtMs,
                                lastMutationAtMs = lastMutationAtMs,
                                deletedSinceScanCount = deletedSinceScanCount,
                                shizukuIncluded = shizukuIncluded,
                                clonedUsersScanned = clonedUsersScanned,
                                includeHidden = includeHidden,
                                enableShizukuScan = enableShizukuScan,
                                files = files,
                                duplicateSnapshots = dupSnapshots
                            )
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            snapshotFile.delete()
            null
        }
    }

    fun clear() = synchronized(writeLock) {
        snapshotFile.delete()
        File(snapshotFile.parentFile, "${snapshotFile.name}.tmp").delete()
    }

    private class StringPoolBuilder {
        val strings = ArrayList<String>(256)
        private val indexMap = HashMap<String, Int>(512)

        fun intern(value: String): Int {
            return indexMap.getOrPut(value) {
                val id = strings.size
                strings.add(value)
                id
            }
        }

        fun internNullable(value: String?): Int {
            return if (value == null) -1 else intern(value)
        }
    }

    private fun writeString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.writeInt(bytes.size)
        if (bytes.isNotEmpty()) {
            out.write(bytes)
        }
    }

    private fun writeNullableString(out: DataOutputStream, value: String?) {
        if (value == null) {
            out.writeInt(-1)
        } else {
            writeString(out, value)
        }
    }

    private fun readString(input: DataInputStream): String {
        val len = input.readInt()
        if (len <= 0) return ""
        val bytes = ByteArray(len)
        input.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun readNullableString(input: DataInputStream): String? {
        val len = input.readInt()
        if (len < 0) return null
        if (len == 0) return ""
        val bytes = ByteArray(len)
        input.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }
}
