package com.example.igsharesaver

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object DownloadQueueManager {
    private const val PREFS_NAME = "ig_saver_queue_prefs"
    private const val KEY_ITEMS = "items_json"

    private val _items = MutableStateFlow<List<DownloadTaskItem>>(emptyList())
    val items: StateFlow<List<DownloadTaskItem>> = _items.asStateFlow()

    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        loadFromDisk()
    }

    fun enqueue(url: String, ytQuality: String): DownloadTaskItem {
        val item = DownloadTaskItem(
            url = url,
            platform = PlatformResolver.detectPlatform(url),
            ytQuality = ytQuality,
            status = DownloadStatus.QUEUED,
            message = "Kuyrukta"
        )
        _items.value = listOf(item) + _items.value
        saveToDisk()
        return item
    }

    fun nextQueuedItem(): DownloadTaskItem? {
        return _items.value.lastOrNull { it.status == DownloadStatus.QUEUED }
    }

    fun updateTask(
        id: String,
        progress: Int? = null,
        status: DownloadStatus? = null,
        message: String? = null,
        filePath: String? = null
    ) {
        _items.value = _items.value.map { item ->
            if (item.id == id) {
                item.copy(
                    progress = progress ?: item.progress,
                    status = status ?: item.status,
                    message = message ?: item.message,
                    filePath = filePath ?: item.filePath
                )
            } else {
                item
            }
        }
        saveToDisk()
    }

    fun clearCompleted() {
        _items.value = _items.value.filterNot { it.status == DownloadStatus.COMPLETED }
        saveToDisk()
    }

    private fun saveToDisk() {
        val ctx = appContext ?: return
        val arr = JSONArray()
        _items.value.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("url", item.url)
                put("platform", item.platform)
                put("ytQuality", item.ytQuality)
                put("progress", item.progress)
                put("status", item.status.name)
                put("message", item.message)
                put("filePath", item.filePath)
                put("createdAt", item.createdAt)
            })
        }
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, arr.toString())
            .apply()
    }

    private fun loadFromDisk() {
        val ctx = appContext ?: return
        val raw = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, null) ?: return

        runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<DownloadTaskItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val rawStatus = obj.optString("status", DownloadStatus.QUEUED.name)
                val normalizedStatus = when (rawStatus) {
                    DownloadStatus.RUNNING.name -> DownloadStatus.QUEUED
                    else -> DownloadStatus.valueOf(rawStatus)
                }
                list.add(
                    DownloadTaskItem(
                        id = obj.getString("id"),
                        url = obj.getString("url"),
                        platform = obj.optString("platform", "Other"),
                        ytQuality = obj.optString("ytQuality", "1080p"),
                        progress = obj.optInt("progress", 0),
                        status = normalizedStatus,
                        message = if (rawStatus == DownloadStatus.RUNNING.name) "Yeniden kuyrukta" else obj.optString("message", ""),
                        filePath = obj.optString("filePath", ""),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            _items.value = list
        }
    }
}
