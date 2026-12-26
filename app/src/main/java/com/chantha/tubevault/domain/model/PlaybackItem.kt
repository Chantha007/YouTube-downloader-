package com.chantha.tubevault.domain.model

/**
 * Lightweight target passed into the Media3 ExoPlayer screen.
 */
data class PlaybackItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val uri: String,
    val thumbnailUrl: String?,
    val isAudioOnly: Boolean,
    val isRemoteStream: Boolean,
    val initialPositionMs: Long = 0L,
    val downloadItemId: String? = null
)
