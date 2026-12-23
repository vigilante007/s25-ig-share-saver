package com.example.igsharesaver

import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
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
    private lateinit var ytQualityLabel: TextView
    private lateinit var qualitySpinner: Spinner
    private var engineReady = false

    private val ytOptions = listOf(
        "4K (2160p)",
        "1080p",
        "720p",
        "MP3 (Ses)"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 48)
        }

        urlInput = EditText(this).apply {
            hint = "YouTube, Instagram veya TikTok bağlantısı"
        }

        ytQualityLabel = TextView(this).apply {
            text = "YouTube Kalite / Format:"
            textSize = 14f
            setPadding(0, 24, 0, 8)
            visibility = View.GONE
        }

        qualitySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                ytOptions
            )
            visibility = View.GONE
        }

        val downloadBtn = Button(this).apply {
            text = "İndir"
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
        root.addView(ytQualityLabel)
        root.addView(qualitySpinner)
        root.addView(downloadBtn)
        root.addView(updateBtn)
        root.addView(statusView)
        setContentView(ScrollView(this).apply { addView(root) })

        val sharedUrl = extractSharedUrl(intent)
        if (sharedUrl.isNotBlank()) {
            urlInput.setText(sharedUrl)
        }
        updateQualityUiVisibility(sharedUrl)

        initEngine(autoStartUrl = sharedUrl)
    }

    private fun isYouTubeUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("youtube.com/") || lower.contains("youtu.be/")
    }

    private fun updateQualityUiVisibility(url: String) {
        val show = isYouTubeUrl(url)
        ytQualityLabel.visibility = if (show) View.VISIBLE else View.GONE
        qualitySpinner.visibility = if (show) View.VISIBLE else View.GONE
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
                    statusView.text = if (isYouTubeUrl(autoStartUrl)) {
                        "YouTube bağlantısı algılandı. Kaliteyi seçip İndir'e basın."
                    } else {
                        "Motor hazır (Reklamsız yt-dlp + FFmpeg)."
                    }
                    if (autoStartUrl.isNotBlank() && !isYouTubeUrl(autoStartUrl)) {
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
        updateQualityUiVisibility(url)
        if (!engineReady) {
            Toast.makeText(this, "Motor henüz hazır değil, birkaç saniye bekleyin.", Toast.LENGTH_SHORT).show()
            return
        }

        val isYt = isYouTubeUrl(url)
        val selectedQuality = ytOptions[qualitySpinner.selectedItemPosition]

        statusView.text = if (isYt) {
            "YouTube indiriliyor ($selectedQuality):\n$url"
        } else {
            "En yüksek kalitede indiriliyor:\n$url"
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val outDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "IGSaver"
                ).apply { mkdirs() }

                val request = YoutubeDLRequest(url).apply {
                    addOption("-o", "${outDir.absolutePath}/%(title).60s_%(id)s.%(ext)s")

                    if (isYt) {
                        when (selectedQuality) {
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
