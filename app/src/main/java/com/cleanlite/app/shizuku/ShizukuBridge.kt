package com.cleanlite.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import com.cleanlite.app.BuildConfig
import com.cleanlite.app.model.SecondaryUserProfile
import com.cleanlite.app.model.ShizukuStatus
import com.cleanlite.app.scanner.InstalledAppResolver
import com.cleanlite.app.scanner.RawScannedEntry
import com.cleanlite.app.scanner.ScanLineCodec
import com.cleanlite.app.scanner.ShizukuPackageRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Manages Shizuku binder availability, permission checks, and lazy binding
 * to [StorageUserService].
 */
class ShizukuBridge(private val appContext: Context) {

    companion object {
        private const val SHIZUKU_MANAGER_PKG = "moe.shizuku.privileged.api"
        private const val PERMISSION_REQUEST_CODE = 10042
        private const val DELETE_BATCH_SIZE = 200
        private const val HASH_BATCH_SIZE = 100
        private const val BIND_TIMEOUT_MS = 5_000L
    }

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val bindMutex = Mutex()
    @Volatile
    private var service: IStorageUserService? = null
    @Volatile
    private var pendingBind: CompletableDeferred<IStorageUserService?>? = null

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, StorageUserService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("storage_service")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val resolved = if (binder != null && binder.isBinderAlive) {
                IStorageUserService.Stub.asInterface(binder)
            } else {
                null
            }
            service = resolved
            pendingBind?.complete(resolved)
            pendingBind = null
            refreshStatus()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            pendingBind?.complete(null)
            pendingBind = null
            refreshStatus()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        pendingBind?.complete(null)
        pendingBind = null
        refreshStatus()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == PERMISSION_REQUEST_CODE) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    refreshStatus()
                } else {
                    _status.value = ShizukuStatus.PERMISSION_REQUIRED
                }
            }
        }

    fun init() {
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        refreshStatus()
    }

    fun refreshStatus(): ShizukuStatus {
        val next = computeStatus()
        _status.value = next
        return next
    }

    private fun computeStatus(): ShizukuStatus {
        if (!Shizuku.pingBinder()) {
            return if (isShizukuInstalled()) {
                ShizukuStatus.NOT_RUNNING
            } else {
                ShizukuStatus.NOT_INSTALLED
            }
        }
        if (Shizuku.isPreV11()) {
            return ShizukuStatus.UNSUPPORTED_VERSION
        }
        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        return if (granted) ShizukuStatus.READY else ShizukuStatus.PERMISSION_REQUIRED
    }

    fun requestPermission(): Boolean {
        if (!Shizuku.pingBinder() || Shizuku.isPreV11()) {
            refreshStatus()
            return false
        }
        return try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refreshStatus()
                true
            } else {
                Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
                false
            }
        } catch (_: Throwable) {
            refreshStatus()
            false
        }
    }

    suspend fun ensureService(): IStorageUserService? = withContext(Dispatchers.IO) {
        val existing = service
        if (existing != null && existing.asBinder().isBinderAlive) {
            return@withContext existing
        }
        if (refreshStatus() != ShizukuStatus.READY) {
            return@withContext null
        }

        bindMutex.withLock {
            val current = service
            if (current != null && current.asBinder().isBinderAlive) {
                return@withLock current
            }
            _status.value = ShizukuStatus.CONNECTING
            val deferred = CompletableDeferred<IStorageUserService?>()
            pendingBind = deferred
            try {
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            } catch (_: Throwable) {
                pendingBind = null
                refreshStatus()
                return@withLock null
            }
            val bound = withTimeoutOrNull(BIND_TIMEOUT_MS) { deferred.await() }
            if (bound == null) {
                pendingBind = null
                refreshStatus()
            }
            bound
        }
    }

    suspend fun scanProtectedDirsStreaming(
        rootPaths: List<String>,
        includeHidden: Boolean,
        onEntry: (RawScannedEntry) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val svc = ensureService() ?: return@withContext 0
        val pipe = try {
            ParcelFileDescriptor.createPipe()
        } catch (_: Throwable) {
            return@withContext 0
        }
        val readFd = pipe[0]
        val writeFd = pipe[1]
        var count = 0
        coroutineScope {
            val producer = launch(Dispatchers.IO) {
                try {
                    svc.scanDirectoriesToFd(
                        rootPaths.toTypedArray(),
                        writeFd,
                        includeHidden,
                        appContext.packageName
                    )
                } catch (_: Throwable) {
                    // Broken pipe on cancel or remote IPC failure
                } finally {
                    try {
                        writeFd.close()
                    } catch (_: Throwable) {
                    }
                }
            }
            try {
                ParcelFileDescriptor.AutoCloseInputStream(readFd)
                    .bufferedReader(Charsets.UTF_8)
                    .use { reader ->
                        while (true) {
                            ensureActive()
                            val line = reader.readLine() ?: break
                            val decoded = ScanLineCodec.decode(line)
                            if (decoded != null) {
                                onEntry(decoded)
                                count++
                            }
                        }
                    }
            } catch (ce: CancellationException) {
                producer.cancel()
                throw ce
            } catch (_: Throwable) {
            } finally {
                try {
                    readFd.close()
                } catch (_: Throwable) {
                }
            }
            producer.join()
        }
        count
    }

    suspend fun findMissingPaths(paths: List<String>): Set<String> = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext emptySet()
        val svc = ensureService() ?: return@withContext emptySet()
        val missing = HashSet<String>(paths.size)
        for (chunk in paths.chunked(DELETE_BATCH_SIZE)) {
            try {
                val res = svc.findMissingPaths(chunk.toTypedArray())
                if (res != null) {
                    missing.addAll(res)
                }
            } catch (_: Throwable) {
            }
        }
        missing
    }

    suspend fun deletePaths(paths: List<String>): Set<String> = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext emptySet()
        val svc = ensureService() ?: return@withContext emptySet()
        val deleted = HashSet<String>(paths.size)
        for (chunk in paths.chunked(DELETE_BATCH_SIZE)) {
            try {
                val ok = svc.deletePaths(chunk.toTypedArray())
                if (ok != null) {
                    deleted.addAll(ok)
                }
            } catch (_: Throwable) {
                // Continue remaining batches so partial failures do not block cleanup
            }
        }
        deleted
    }

    suspend fun openReadOnlyFd(path: String): ParcelFileDescriptor? = withContext(Dispatchers.IO) {
        val svc = ensureService() ?: return@withContext null
        try {
            svc.openFileReadOnly(path)
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun computeHashes(paths: List<String>, fullHash: Boolean): Map<String, String> =
        withContext(Dispatchers.IO) {
            if (paths.isEmpty()) return@withContext emptyMap()
            val svc = ensureService() ?: return@withContext emptyMap()
            val result = HashMap<String, String>(paths.size)
            for (chunk in paths.chunked(HASH_BATCH_SIZE)) {
                try {
                    val hashes = svc.computeHashes(chunk.toTypedArray(), fullHash) ?: continue
                    for (i in chunk.indices) {
                        val h = hashes.getOrNull(i)
                        if (!h.isNullOrEmpty()) {
                            result[chunk[i]] = h
                        }
                    }
                } catch (_: Throwable) {
                    // Continue remaining chunks if a single batch fails
                }
            }
            result
        }

    suspend fun deleteAppExternalDirs(
        storageRoot: String,
        packageName: String,
        cacheOnly: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val svc = ensureService() ?: return@withContext false
        try {
            svc.deleteAppExternalDirs(storageRoot, packageName, cacheOnly)
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun uninstallPackage(packageName: String, userId: Int = 0): Boolean =
        withContext(Dispatchers.IO) {
            val svc = ensureService() ?: return@withContext false
            try {
                if (userId == 0) {
                    svc.uninstallPackage(packageName) == 0
                } else {
                    svc.uninstallPackageForUser(packageName, userId) == 0
                }
            } catch (_: Throwable) {
                false
            }
        }

    suspend fun listSecondaryUsers(): List<SecondaryUserProfile> = withContext(Dispatchers.IO) {
        val svc = ensureService() ?: return@withContext emptyList()
        try {
            val raw = svc.listSecondaryUsers() ?: return@withContext emptyList()
            raw.mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) return@mapNotNull null
                val id = line.substring(0, tab).toIntOrNull() ?: return@mapNotNull null
                val label = line.substring(tab + 1).trim().ifEmpty { "应用分身" }
                SecondaryUserProfile(
                    userId = id,
                    label = label,
                    storageRoot = "/storage/emulated/$id"
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun listUserPackages(userId: Int): Set<String> = withContext(Dispatchers.IO) {
        val svc = ensureService() ?: return@withContext emptySet()
        try {
            svc.listUserPackages(userId)?.toSet() ?: emptySet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    suspend fun listPackagesForUser(userId: Int): List<ShizukuPackageRecord> = withContext(Dispatchers.IO) {
        val svc = ensureService() ?: return@withContext emptyList()
        try {
            val raw = svc.listPackagesForUser(userId) ?: return@withContext emptyList()
            raw.mapNotNull { InstalledAppResolver.parseShizukuPackageLine(it) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun isShizukuInstalled(): Boolean {
        return try {
            appContext.packageManager.getPackageInfo(SHIZUKU_MANAGER_PKG, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
