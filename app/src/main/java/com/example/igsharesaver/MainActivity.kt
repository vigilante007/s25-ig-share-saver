package com.example.igsharesaver

import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val statusView = TextView(this).apply {
            textSize = 15f
            setPadding(48, 80, 48, 48)
        }
        setContentView(ScrollView(this).apply { addView(statusView) })

        val sharedText = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        } else {
            ""
        }

        val url = Regex("""https?://\S+""").find(sharedText)?.value.orEmpty()
        if (url.isBlank()) {
            statusView.text = "Instagram'da bir gönderide Paylaş > IG Saver seçin."
            return
        }

        statusView.text = "Yakalanan bağlantı:\n$url\n\n" +
            "Not: Doğrudan medya URL'si çözücü henüz bağlı değil. " +
            "Kendi hesabın için Graph API veya oturumlu çözümleyici eklendiğinde " +
            "enqueueDownload(...) ile Downloads klasörüne inecek."
    }

    private fun enqueueDownload(mediaUrl: String, fileName: String) {
        val request = DownloadManager.Request(Uri.parse(mediaUrl))
            .setTitle(fileName)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

        val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        dm.enqueue(request)
        Toast.makeText(this, "İndirme başlatıldı", Toast.LENGTH_SHORT).show()
    }
}
