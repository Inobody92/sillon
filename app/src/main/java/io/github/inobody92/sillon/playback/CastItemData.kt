package io.github.inobody92.sillon.playback

import org.json.JSONObject

/**
 * Ce que la file d'attente garde d'un titre quand il part vers un Chromecast. L'appareil lit une vraie URL de streaming, mais
 * le reste de l'application (sauvegarde de la file, radio, titres masqués) raisonne sur l'élément d'origine
 * (`sillon://song/<id>.<ext>`) : on le joint à l'élément envoyé (`customData`) pour le retrouver à l'identique quand la
 * file revient du Chromecast.
 */
data class CastItemData(
    val id: String,
    /** Adresse interne `sillon://song/<id>.<ext>?id=<id>`. */
    val uri: String,
    val mime: String?,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val track: Int,
    val durationMs: Long,
    val artwork: String?,
    val parent: String?,
    val radio: String?,
) {
    val ext: String get() = uri.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("uri", uri).put("mime", mime ?: JSONObject.NULL)
        .put("title", title).put("artist", artist).put("album", album).put("albumArtist", albumArtist)
        .put("track", track).put("durationMs", durationMs)
        .put("artwork", artwork ?: JSONObject.NULL).put("parent", parent ?: JSONObject.NULL).put("radio", radio ?: JSONObject.NULL)

    companion object {
        /** Relit ce que [toJson] a écrit ; null si le JSON vient d'ailleurs (autre application) ou est incomplet. */
        fun fromJson(o: JSONObject?): CastItemData? = runCatching {
            if (o == null || !o.has("id") || !o.has("uri")) return null
            fun str(key: String) = if (o.isNull(key)) null else o.optString(key).takeIf { it.isNotBlank() }
            CastItemData(
                id = o.getString("id"), uri = o.getString("uri"), mime = str("mime"),
                title = o.optString("title"), artist = o.optString("artist"), album = o.optString("album"), albumArtist = o.optString("albumArtist"),
                track = o.optInt("track"), durationMs = o.optLong("durationMs"),
                artwork = str("artwork"), parent = str("parent"), radio = str("radio"),
            )
        }.getOrNull()
    }
}
