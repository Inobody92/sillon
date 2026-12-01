package io.github.inobody92.sillon.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.common.images.WebImage
import com.google.android.gms.cast.MediaMetadata as CastMetadata

/**
 * Traduit les éléments de la file (`sillon://song/…`) en éléments Cast. L'URL de streaming (avec le sid courant) est calculée
 * au moment de l'envoi à l'appareil ; l'élément d'origine voyage dans `customData` pour revenir identique ([CastItemData]).
 * Le Chromecast lit lui-même l'URL : il doit pouvoir joindre le NAS et en accepter le certificat.
 */
@UnstableApi
class SillonCastConverter(
    private val streamUrl: (id: String, ext: String) -> String?,
    private val coverUrl: (id: String) -> String?,
) : MediaItemConverter {

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val data = dataOf(mediaItem)
        val url = streamUrl(data.id, data.ext) ?: UNAVAILABLE_URL
        val meta = CastMetadata(CastMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            putString(CastMetadata.KEY_TITLE, data.title)
            putString(CastMetadata.KEY_ARTIST, data.artist)
            putString(CastMetadata.KEY_ALBUM_TITLE, data.album)
            putString(CastMetadata.KEY_ALBUM_ARTIST, data.albumArtist)
            if (data.track > 0) putInt(CastMetadata.KEY_TRACK_NUMBER, data.track)
            coverUrl(data.id)?.let { addImage(WebImage(Uri.parse(it))) }
        }
        val info = MediaInfo.Builder(url)
            .setContentUrl(url)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(data.mime ?: "audio/mpeg")
            .setMetadata(meta)
            .apply { if (data.durationMs > 0) setStreamDuration(data.durationMs) }
            .setCustomData(data.toJson())
            .build()
        return MediaQueueItem.Builder(info).build()
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val info = mediaQueueItem.media
        val data = CastItemData.fromJson(info?.customData)
        if (data != null) return itemOf(data)
        // Élément ajouté par une autre application : on en garde ce qu'on peut, sans adresse interne.
        val meta = info?.metadata
        return MediaItem.Builder()
            .setMediaId(info?.contentId.orEmpty())
            .setUri(info?.contentUrl ?: info?.contentId.orEmpty())
            .setMimeType(info?.contentType)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(meta?.getString(CastMetadata.KEY_TITLE))
                    .setArtist(meta?.getString(CastMetadata.KEY_ARTIST))
                    .build(),
            )
            .build()
    }

    private fun dataOf(item: MediaItem): CastItemData {
        val md = item.mediaMetadata
        return CastItemData(
            id = item.mediaId,
            uri = item.localConfiguration?.uri?.toString().orEmpty(),
            mime = item.localConfiguration?.mimeType,
            title = md.title?.toString().orEmpty(),
            artist = md.artist?.toString().orEmpty(),
            album = md.albumTitle?.toString().orEmpty(),
            albumArtist = md.albumArtist?.toString().orEmpty(),
            track = md.trackNumber ?: 0,
            durationMs = md.durationMs ?: 0L,
            artwork = md.artworkUri?.toString(),
            parent = md.extras?.getString(MediaItems.EXTRA_PARENT),
            radio = md.extras?.getString(MediaItems.EXTRA_RADIO),
        )
    }

    private fun itemOf(d: CastItemData): MediaItem {
        val extras = Bundle().apply {
            d.parent?.let { putString(MediaItems.EXTRA_PARENT, it) }
            d.radio?.let { putString(MediaItems.EXTRA_RADIO, it) }
        }
        return MediaItem.Builder()
            .setMediaId(d.id)
            .setUri(Uri.parse(d.uri))
            .setMimeType(d.mime)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(d.title).setArtist(d.artist).setAlbumTitle(d.album).setAlbumArtist(d.albumArtist)
                    .setTrackNumber(d.track.takeIf { it > 0 })
                    .setDurationMs(d.durationMs.takeIf { it > 0 })
                    .setArtworkUri(d.artwork?.let(Uri::parse))
                    .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }

    private companion object {
        /** Adresse volontairement inutilisable quand le NAS n'est pas joignable : l'appareil signale une erreur de lecture. */
        const val UNAVAILABLE_URL = "https://sillon.invalid/indisponible"
    }
}
