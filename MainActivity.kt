package com.example.igsharesaver

import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var statusView: TextView
    private lateinit var tokenInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("ig_saver_prefs", MODE_PRIVATE)
        val savedToken = prefs.getString("access_token", "").orEmpty()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 48)
        }

        tokenInput = EditText(this).apply {
            hint = "Instagram Graph API Access Token"
            setText(savedToken)
        }

        val saveBtn = Button(this).apply {
            text = "Token Kaydet"
            setOnClickListener {
                prefs.edit().putString("access_token", tokenInput.text.toString().trim()).apply()
                Toast.makeText(this@MainActivity, "Token kaydedildi", Toast.LENGTH_SHORT).show()
            }
        }

        statusView = TextView(this).apply {
            textSize = 15f
            setPadding(0, 32, 0, 0)
        }

        root.addView(tokenInput)
        root.addView(saveBtn)
        root.addView(statusView)
        setContentView(ScrollView(this).apply { addView(root) })

        val sharedText = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        } else {
            ""
        }

        val url = Regex("""https?://\S+""").find(sharedText)?.value.orEmpty()
        if (url.isBlank()) {
            statusView.text = "Token'ı kaydedip Instagram'da bir gönderide Paylaş > IG Saver seçin."
            return
        }

        val token = tokenInput.text.toString().trim()
        if (token.isBlank()) {
            statusView.text = "Yakalanan link:\n$url\n\nÖnce Graph API Access Token girip kaydedin."
            return
        }

        statusView.text = "Yakalanan link:\n$url\n\nHesap medyaları kontrol ediliyor..."
        fetchAndDownloadMatchingMedia(url, token)
    }

    private fun extractShortcode(url: String): String? {
        val match = Regex("""/(?:p|reel|tv)/([A-Za-z0-9_-]+)""").find(url)
        return match?.groupValues?.getOrNull(1)
    }

    private fun fetchAndDownloadMatchingMedia(sharedUrl: String, token: String) {
        val shortcode = extractShortcode(sharedUrl)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val endpoint = "https://graph.instagram.com/me/media?fields=id,media_type,media_url,permalink,children{media_type,media_url}&access_token=$token"
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 15000
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val data = JSONObject(body).optJSONArray("data")

                val targets = mutableListOf<Pair<String, String>>()
                if (data != null) {
                    for (i in 0 until data.length()) {
                        val item = data.getJSONObject(i)
                        val permalink = item.optString("permalink")
                        val matches = (shortcode != null && permalink.contains("/$shortcode/")) ||
                            sharedUrl.contains(permalink.trimEnd('/'))

                        if (matches) {
                            val children = item.optJSONObject("children")?.optJSONArray("data")
                            if (children != null && children.length() > 0) {
                                for (c in 0 until children.length()) {
                                    val child = children.getJSONObject(c)
                                    val cUrl = child.optString("media_url")
                                    val cType = child.optString("media_type")
                                    if (cUrl.isNotBlank()) {
                                        val ext = if (cType == "VIDEO") "mp4" else "jpg"
                                        targets.add("ig_${shortcode ?: "media"}_${c + 1}.$ext" to cUrl)
                                    }
                                }
                            } else {
                                val mUrl = item.optString("media_url")
                                val mType = item.optString("media_type")
                                if (mUrl.isNotBlank()) {
                                    val ext = if (mType == "VIDEO") "mp4" else "jpg"
                                    targets.add("ig_${shortcode ?: "media"}.$ext" to mUrl)
                                }
                            }
                            break
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    if (targets.isEmpty()) {
                        statusView.text = "Eşleşen gönderi bulunamadı. Token yetkilerini veya gönderinin kendi hesabına ait olduğunu kontrol edin."
                    } else {
                        targets.forEach { (name, mediaUrl) -> enqueueDownload(mediaUrl, name) }
                        statusView.text = "${targets.size} adet medya İndirilenler klasörüne kuyruklandı."
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    statusView.text = "API hatası: ${e.localizedMessage ?: "Bilinmeyen hata"}"
                }
            }
        }
    }

    private fun enqueueDownload(mediaUrl: String, fileName: String) {
        val request = DownloadManager.Request(Uri.parse(mediaUrl))
            .setTitle(fileName)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

        val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        dm.enqueue(request)
        Toast.makeText(this, "İndirme başlatıldı: $fileName", Toast.LENGTH_SHORT).show()
    }
}
