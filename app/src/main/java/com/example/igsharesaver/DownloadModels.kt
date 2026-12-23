package com.example.igsharesaver

import java.util.UUID

enum class DownloadStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED
}

data class DownloadTaskItem(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val platform: String,
    val ytQuality: String = "1080p",
    val progress: Int = 0,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val message: String = "Kuyrukta",
    val filePath: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

object PlatformResolver {
    fun detectPlatform(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("instagram.com/") -> "Instagram"
            lower.contains("tiktok.com/") || lower.contains("vm.tiktok.com/") -> "TikTok"
            lower.contains("youtube.com/") || lower.contains("youtu.be/") -> "YouTube"
            else -> "Other"
        }
    }

    fun isYouTube(url: String): Boolean = detectPlatform(url) == "YouTube"
}
