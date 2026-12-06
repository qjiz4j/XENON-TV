package com.xenon.player

import android.net.Uri

data class VideoItem(val uri: Uri, val title: String, val durationMs: Long, val size: Long)

/** Shared playlist handed from the browser screen to the player. */
object Playlist {
    var items: List<VideoItem> = emptyList()
}
