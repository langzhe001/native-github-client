package com.prism.githubclient.download

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.core.DownloadLogic
import com.prism.githubclient.core.DownloadStatus

/**
 * 下载前台服务：后台下载保活 + 通知栏进度。
 * 无活跃任务时自动停止；通知权限被拒时通知不显示但服务照常运行（降级）。
 */
class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    private val listener = DownloadManager.Listener {
        // 管理器回调可能在工作线程，通知更新本身线程安全
        runCatching { updateNotification() }
    }

    override fun onCreate() {
        super.onCreate()
        DownloadManager.init(this)
        DownloadManager.addListener(listener)
    }

    override fun onDestroy() {
        DownloadManager.removeListener(listener)
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DownloadManager.init(this)
        if (intent?.action == ACTION_PAUSE_ALL) {
            DownloadManager.records().filter { it.isActive }
                .forEach { DownloadManager.pause(it.id) }
        }
        updateNotification()
        return START_NOT_STICKY
    }

    private fun updateNotification() {
        val active = DownloadManager.records().filter { it.isActive }
        if (active.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        DownloadManager.ensureChannel(this)
        val current = active.firstOrNull { it.status == DownloadStatus.DOWNLOADING }
            ?: active.first()
        val pct = DownloadLogic.percent(current.doneBytes, current.totalBytes)
        val speed = DownloadLogic.fmtSpeed(DownloadManager.speedOf(current.id))
        val text = buildString {
            append(current.fileName)
            if (pct != null) append(" · $pct%")
            if (speed.isNotEmpty()) append(" · $speed")
            if (active.size > 1) append(" · 共 ${active.size} 个任务")
        }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pauseIntent = Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE_ALL)
        val notif = Notification.Builder(this, DownloadManager.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("正在下载")
            .setContentText(text)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 7001, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .setProgress(100, pct ?: 0, pct == null)
            .addAction(
                Notification.Action.Builder(
                    null, "全部暂停",
                    PendingIntent.getService(
                        this, 7003, pauseIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                ).build()
            )
            .build()
        // 后台启动限制/dataSync 时长上限下 startForeground 可能抛异常，
        // 降级停服务不崩进程；下载本身在管理器队列里，用户回前台可续。
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }.isSuccess
        if (!started) stopSelf()
    }

    companion object {
        private const val NOTIF_ID = 7000
        private const val ACTION_PAUSE_ALL = "com.prism.githubclient.PAUSE_ALL_DOWNLOADS"

        fun start(ctx: Context) {
            val intent = Intent(ctx, DownloadService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent)
            else ctx.startService(intent)
        }

        /** 有活跃任务时确保服务在跑；收尾由服务自身的监听器处理。 */
        fun refresh(ctx: Context) {
            if (DownloadManager.activeCount() > 0) runCatching { start(ctx) }
        }
    }
}
