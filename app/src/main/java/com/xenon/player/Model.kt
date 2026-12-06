package com.xenon.player

import android.net.Uri

enum class Kind { MOVIE, SERIES, OTHER }

/** A movie, a series (with episodes) or a loose video, plus its optional artwork. */
data class Media(
    val title: String,
    val image: Uri?,
    val backdrop: Uri?,
    val desc: String,
    val kind: Kind,
    val episodes: List<VideoItem>
)

object Library {
    var movies: List<Media> = emptyList()
    var series: List<Media> = emptyList()
    var others: List<Media> = emptyList()
    var selected: Media? = null
}
