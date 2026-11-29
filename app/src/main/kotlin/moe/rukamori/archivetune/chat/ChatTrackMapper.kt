package moe.rukamori.archivetune.chat

import moe.rukamori.archivetune.models.MediaMetadata

fun MediaMetadata.toChatTrack() = ChatTrack(
    id = id,
    title = title,
    artists = artists.map { it.name },
    duration = duration,
    thumbnailUrl = thumbnailUrl,
    albumTitle = album?.title,
    albumId = album?.id,
    isMusicVideo = isMusicVideo,
    isPodcast = isPodcast,
)

fun ChatTrack.toMediaMetadata() = MediaMetadata(
    id = id,
    title = title,
    artists = artists.map { MediaMetadata.Artist(id = null, name = it) },
    duration = duration,
    thumbnailUrl = thumbnailUrl,
    album = albumId?.let { MediaMetadata.Album(it, albumTitle.orEmpty()) },
    isMusicVideo = isMusicVideo,
    isPodcast = isPodcast,
)
