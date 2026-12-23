package com.example.igsharesaver

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

class DownloadForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "ig_saver_downloads"
        const val NOTIF_ID = 1001
        const val ACTION_START_QUEUE = "com.example.igsharesaver.ACTION_START_QUEUE"

        fun enqueueAndStart(context: Context, url: String, ytQuality: String) {
            DownloadQueueManager.init(context)
            DownloadQueueManager.enqueue(url, ytQuality)

            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_START_QUEUE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var isProcessing = false
    private var engineInitialized = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DownloadQueueManager.init(applicationContext)
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification("İndirme kuyruğu hazır", 0, indeterminate = true))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isProcessing) {
            processQueue()
        }
        return START_STICKY
    }

    private fun processQueue() {
        isProcessing = true
        serviceScope.launch {
            try {
                if (!engineInitialized) {
                    YoutubeDL.getInstance().init(applicationContext)
                    FFmpeg.getInstance().init(applicationContext)
                    engineInitialized = true
                }

                while (true) {
                    val task = DownloadQueueManager.nextQueuedItem() ?: break
                    runSingleTask(task)
                }
            } finally {
                isProcessing = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun runSingleTask(task: DownloadTaskItem) {
        DownloadQueueManager.updateTask(
            id = task.id,
            progress = 0,
            status = DownloadStatus.RUNNING,
            message = "Başlatılıyor..."
        )
        updateNotification("${task.platform} indiriliyor", 0, indeterminate = true)

        val platformDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "IGSaver/${task.platform}"
        ).apply { mkdirs() }

        val beforeFiles = platformDir.listFiles()?.map { it.absolutePath }?.toSet() ?: emptySet()

        try {
            val request = YoutubeDLRequest(task.url).apply {
                addOption("-o", "${platformDir.absolutePath}/%(title).60s_%(id)s.%(ext)s")

                if (task.platform == "YouTube") {
                    when (task.ytQuality) {
                        "4K (2160p)" -> {
                            addOption("-f", "bestvideo[height<=2160]+bestaudio/best[height<=2160]/best")
                            addOption("--merge-output-format", "mp4")
                        }
                        "1080p" -> {
                            addOption("-f", "bestvideo[height<=1080]+bestaudio/best[height<=1080]/best")
                            addOption("--merge-output-format", "mp4")
                        }
                        "720p" -> {
                            addOption("-f", "bestvideo[height<=720]+bestaudio/best[height<=720]/best")
                            addOption("--merge-output-format", "mp4")
                        }
                        "MP3 (Ses)" -> {
                            addOption("-f", "bestaudio/best")
                            addOption("-x")
                            addOption("--audio-format", "mp3")
                            addOption("--audio-quality", "0")
                        }
                    }
                } else {
                    addOption("-f", "bestvideo+bestaudio/best")
                    addOption("--merge-output-format", "mp4")
                }
            }

            YoutubeDL.getInstance().execute(request) { progress, _, line ->
                val pct = progress.toInt().coerceIn(0, 100)
                if (progress >= 0) {
                    DownloadQueueManager.updateTask(
                        id = task.id,
                        progress = pct,
                        status = DownloadStatus.RUNNING,
                        message = line.take(80)
                    )
                    updateNotification("${task.platform} (%$pct)", pct, indeterminate = false)
                }
            }

            val afterFiles = platformDir.listFiles()?.toList().orEmpty()
            val newFile = afterFiles.firstOrNull { it.absolutePath !in beforeFiles }
                ?: afterFiles.maxByOrNull { it.lastModified() }

            newFile?.let { file ->
                MediaScannerConnection.scanFile(
                    applicationContext,
                    arrayOf(file.absolutePath),
                    null,
                    null
                )
            }

            DownloadQueueManager.updateTask(
                id = task.id,
                progress = 100,
                status = DownloadStatus.COMPLETED,
                message = "Tamamlandı",
                filePath = newFile?.absolutePath ?: platformDir.absolutePath
            )
        } catch (e: Exception) {
            DownloadQueueManager.updateTask(
                id = task.id,
                status = DownloadStatus.FAILED,
                message = e.localizedMessage ?: "Hata oluştu"
            )
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "İndirme Kuyruğu",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String, progress: Int, indeterminate: Boolean): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("IG Saver")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, progress, indeterminate)
            .build()
    }

    private fun updateNotification(text: String, progress: Int, indeterminate: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(text, progress, indeterminate))
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
