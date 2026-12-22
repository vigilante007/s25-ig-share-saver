package com.example.igsharesaver

import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var statusView: TextView
    private lateinit var urlInput: EditText
    private var engineReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 48)
        }

        urlInput = EditText(this).apply {
            hint = "Instagram veya TikTok bağlantısı yapıştırın"
        }

        val downloadBtn = Button(this).apply {
            text = "En Yüksek Kalitede İndir"
            setOnClickListener {
                val url = urlInput.text.toString().trim()
                if (url.isNotBlank()) startDownload(url)
            }
        }

        val updateBtn = Button(this).apply {
            text = "İndirme Motorunu Güncelle (yt-dlp)"
            setOnClickListener { updateEngine() }
        }

        statusView = TextView(this).apply {
            textSize = 14f
            setPadding(0, 32, 0, 0)
            text = "Motor hazırlanıyor..."
        }

        root.addView(urlInput)
        root.addView(downloadBtn)
        root.addView(updateBtn)
        root.addView(statusView)
        setContentView(ScrollView(this).apply { addView(root) })

        val sharedUrl = extractSharedUrl(intent)
        if (sharedUrl.isNotBlank()) {
            urlInput.setText(sharedUrl)
        }

        initEngine(autoStartUrl = sharedUrl)
    }

    private fun extractSharedUrl(intent: Intent?): String {
        val text = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        } else {
            ""
        }
        return Regex("""https?://\S+""").find(text)?.value.orEmpty()
    }

    private fun initEngine(autoStartUrl: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                YoutubeDL.getInstance().init(applicationContext)
                FFmpeg.getInstance().init(applicationContext)
                engineReady = true
                withContext(Dispatchers.Main) {
                    statusView.text = "Motor hazır (Reklamsız yt-dlp + FFmpeg)."
                    if (autoStartUrl.isNotBlank()) {
                        startDownload(autoStartUrl)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    statusView.text = "Motor başlatma hatası: ${e.localizedMessage}"
                }
            }
        }
    }

    private fun updateEngine() {
        statusView.text = "yt-dlp güncelleniyor..."
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val status = YoutubeDL.getInstance().updateYoutubeDL(
                    applicationContext,
                    YoutubeDL.UpdateChannel._STABLE
                )
                withContext(Dispatchers.Main) {
                    statusView.text = "Güncelleme durumu: $status"
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    statusView.text = "Güncelleme hatası: ${e.localizedMessage}"
                }
            }
        }
    }

    private fun startDownload(url: String) {
        if (!engineReady) {
            Toast.makeText(this, "Motor henüz hazır değil, birkaç saniye bekleyin.", Toast.LENGTH_SHORT).show()
            return
        }

        statusView.text = "Çözümleniyor ve indiriliyor:\n$url"
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val outDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "IGSaver"
                ).apply { mkdirs() }

                val request = YoutubeDLRequest(url).apply {
                    addOption("-o", "${outDir.absolutePath}/%(title).60s_%(id)s.%(ext)s")
                    addOption("-f", "bestvideo+bestaudio/best")
                    addOption("--merge-output-format", "mp4")
                }

                YoutubeDL.getInstance().execute(request) { progress, _, line ->
                    runOnUiThread {
                        if (progress >= 0) {
                            statusView.text = "İndiriliyor: %${progress.toInt()}\n$line"
                        }
                    }
                }

                outDir.listFiles()?.forEach { file ->
                    MediaScannerConnection.scanFile(
                        applicationContext,
                        arrayOf(file.absolutePath),
                        null,
                        null
                    )
                }

                withContext(Dispatchers.Main) {
                    statusView.text = "Tamamlandı! Dosya konumu:\nDownload/IGSaver"
                    Toast.makeText(this@MainActivity, "İndirme tamamlandı!", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    statusView.text = "İndirme hatası:\n${e.localizedMessage}"
                }
            }
        }
    }
}
