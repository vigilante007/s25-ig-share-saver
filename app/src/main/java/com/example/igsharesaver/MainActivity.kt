package com.example.igsharesaver

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.tabs.TabLayout
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var urlInput: EditText
    private lateinit var ytQualityLabel: TextView
    private lateinit var qualitySpinner: Spinner
    private lateinit var tabLayout: TabLayout
    private lateinit var listContainer: LinearLayout
    private lateinit var clearCompletedBtn: Button

    private var selectedTabIndex = 0

    private val ytOptions = listOf(
        "4K (2160p)",
        "1080p",
        "720p",
        "MP3 (Ses)"
    )

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DownloadQueueManager.init(applicationContext)
        requestNotificationPermissionIfNeeded()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 72, 40, 40)
        }

        urlInput = EditText(this).apply {
            hint = "YouTube, Instagram veya TikTok bağlantısı"
        }

        ytQualityLabel = TextView(this).apply {
            text = "YouTube Kalite / Format:"
            textSize = 14f
            setPadding(0, 16, 0, 6)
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
            text = "Download"
            setOnClickListener {
                val url = urlInput.text.toString().trim()
                if (url.isNotBlank()) {
                    queueUrl(url)
                }
            }
        }

        val updateBtn = Button(this).apply {
            text = "Update Download Engine"
            setOnClickListener { updateEngine() }
        }

        tabLayout = TabLayout(this).apply {
            addTab(newTab().setText("İndirme Listesi"))
            addTab(newTab().setText("Tamamlananlar"))
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab?) {
                    selectedTabIndex = tab?.position ?: 0
                    renderList(DownloadQueueManager.items.value)
                }
                override fun onTabUnselected(tab: TabLayout.Tab?) = Unit
                override fun onTabReselected(tab: TabLayout.Tab?) = Unit
            })
        }

        clearCompletedBtn = Button(this).apply {
            text = "Tamamlananları Temizle"
            visibility = View.GONE
            setOnClickListener { DownloadQueueManager.clearCompleted() }
        }

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 0)
        }

        root.addView(urlInput)
        root.addView(ytQualityLabel)
        root.addView(qualitySpinner)
        root.addView(downloadBtn)
        root.addView(updateBtn)
        root.addView(tabLayout)
        root.addView(clearCompletedBtn)
        root.addView(listContainer)

        setContentView(ScrollView(this).apply { addView(root) })

        handleIncomingIntent(intent)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                DownloadQueueManager.items.collect { items ->
                    renderList(items)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val text = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        } else {
            ""
        }
        val url = Regex("""https?://\S+""").find(text)?.value.orEmpty()
        if (url.isNotBlank()) {
            urlInput.setText(url)
            val isYt = PlatformResolver.isYouTube(url)
            ytQualityLabel.visibility = if (isYt) View.VISIBLE else View.GONE
            qualitySpinner.visibility = if (isYt) View.VISIBLE else View.GONE
            if (!isYt) {
                queueUrl(url)
            }
        }
    }

    private fun queueUrl(url: String) {
        val quality = ytOptions[qualitySpinner.selectedItemPosition]
        DownloadForegroundService.enqueueAndStart(applicationContext, url, quality)
        Toast.makeText(this, "Kuyruğa eklendi", Toast.LENGTH_SHORT).show()
    }

    private fun updateEngine() {
        Toast.makeText(this, "Motor güncelleniyor...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                YoutubeDL.getInstance().init(applicationContext)
                YoutubeDL.getInstance().updateYoutubeDL(
                    applicationContext,
                    YoutubeDL.UpdateChannel._STABLE
                )
            }
            withContext(Dispatchers.Main) {
                val msg = result.fold(
                    onSuccess = { "Güncelleme: $it" },
                    onFailure = { "Hata: ${it.localizedMessage}" }
                )
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun renderList(allItems: List<DownloadTaskItem>) {
        val isCompletedTab = selectedTabIndex == 1
        clearCompletedBtn.visibility = if (isCompletedTab && allItems.any { it.status == DownloadStatus.COMPLETED }) {
            View.VISIBLE
        } else {
            View.GONE
        }

        val filtered = if (isCompletedTab) {
            allItems.filter { it.status == DownloadStatus.COMPLETED }
        } else {
            allItems.filter { it.status != DownloadStatus.COMPLETED }
        }

        listContainer.removeAllViews()
        if (filtered.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = if (isCompletedTab) "Henüz tamamlanmış indirme yok." else "Kuyrukta bekleyen veya inen içerik yok."
                setPadding(0, 16, 0, 16)
            })
            return
        }

        filtered.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 16, 0, 24)
            }

            val title = TextView(this).apply {
                text = "[${item.platform}] ${item.status.name} — %${item.progress}"
                textSize = 14f
            }
            card.addView(title)

            if (!isCompletedTab) {
                val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = item.progress
                    isIndeterminate = item.status == DownloadStatus.QUEUED
                }
                card.addView(bar)
            }

            val detail = TextView(this).apply {
                text = if (isCompletedTab) item.filePath else "${item.message}\n${item.url}"
                textSize = 12f
            }
            card.addView(detail)

            if (isCompletedTab && item.filePath.isNotBlank()) {
                val openBtn = Button(this).apply {
                    text = "Dosyayı Göster"
                    setOnClickListener { openFileLocation(item.filePath) }
                }
                card.addView(openBtn)
            }

            listContainer.addView(card)
        }
    }

    private fun openFileLocation(path: String) {
        val file = File(path)
        val target = if (file.isDirectory) file else file.parentFile ?: file
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.fromFile(target), "*/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
            .onFailure {
                Toast.makeText(this, "Klasör: Download/IGSaver", Toast.LENGTH_LONG).show()
            }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
