package com.cleanlite.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.cleanlite.app.MainActivity
import com.cleanlite.app.R

/**
 * Lightweight ForegroundService displaying live scan / duplicate-detection progress
 * in the notification bar so long scans keep running reliably in the background.
 */
class ScanForegroundService : Service() {

    companion object {
        private const val CHANNEL_PROGRESS = "cleanlite_scan_progress"
        private const val CHANNEL_RESULT = "cleanlite_scan_result"
        private const val NOTIF_ID_PROGRESS = 1001
        private const val NOTIF_ID_RESULT = 1002

        private const val ACTION_START = "com.cleanlite.app.action.SCAN_START"
        private const val ACTION_STOP = "com.cleanlite.app.action.SCAN_STOP"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_TEXT = "extra_text"

        @Volatile
        private var isRunning = false
        @Volatile
        private var lastUpdateMs = 0L

        fun start(context: Context, title: String, text: String) {
            ensureChannels(context)
            val intent = Intent(context, ScanForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TEXT, text)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
                isRunning = true
            } catch (_: Throwable) {
                // Fallback: post non-foreground progress notification if background launch is restricted
                updateProgress(context, title, text, 0, 0, true, force = true)
            }
        }

        fun updateProgress(
            context: Context,
            title: String,
            text: String,
            current: Int,
            max: Int,
            indeterminate: Boolean,
            force: Boolean = false
        ) {
            val now = System.currentTimeMillis()
            if (!force && now - lastUpdateMs < 450L) return
            lastUpdateMs = now
            ensureChannels(context)
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                nm.notify(
                    NOTIF_ID_PROGRESS,
                    buildProgressNotification(context, title, text, current, max, indeterminate)
                )
            } catch (_: Throwable) {
            }
        }

        fun stop(context: Context, completionTitle: String? = null, completionText: String? = null) {
            if (isRunning) {
                isRunning = false
                try {
                    context.stopService(Intent(context, ScanForegroundService::class.java))
                } catch (_: Throwable) {
                }
            }
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIF_ID_PROGRESS)
                if (!completionTitle.isNullOrBlank() && !completionText.isNullOrBlank()) {
                    ensureChannels(context)
                    val doneNotif = NotificationCompat.Builder(context, CHANNEL_RESULT)
                        .setSmallIcon(R.drawable.ic_launcher_foreground)
                        .setContentTitle(completionTitle)
                        .setContentText(completionText)
                        .setAutoCancel(true)
                        .setContentIntent(createLaunchPendingIntent(context))
                        .build()
                    nm?.notify(NOTIF_ID_RESULT, doneNotif)
                }
            } catch (_: Throwable) {
            }
        }

        private fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_PROGRESS) == null) {
                val ch = NotificationChannel(
                    CHANNEL_PROGRESS,
                    "后台扫描与查重进度",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "全盘扫描或重复文件检测时在状态栏显示实时进度"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
            if (nm.getNotificationChannel(CHANNEL_RESULT) == null) {
                val ch = NotificationChannel(
                    CHANNEL_RESULT,
                    "扫描完成提醒",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "后台扫描或查重完成时的通知提示"
                }
                nm.createNotificationChannel(ch)
            }
        }

        private fun buildProgressNotification(
            context: Context,
            title: String,
            text: String,
            current: Int,
            max: Int,
            indeterminate: Boolean
        ): Notification {
            return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setProgress(max, current, indeterminate)
                .setContentIntent(createLaunchPendingIntent(context))
                .build()
        }

        private fun createLaunchPendingIntent(context: Context): PendingIntent {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            return PendingIntent.getActivity(context, 0, launchIntent, flags)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            isRunning = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "全盘清 · 后台任务进行中"
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: "正在扫描存储文件..."
        ensureChannels(this)
        val notif = buildProgressNotification(this, title, text, 0, 0, true)
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIF_ID_PROGRESS, notif, fgType)
            isRunning = true
        } catch (_: Throwable) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }
}
