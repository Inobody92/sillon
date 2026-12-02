package io.github.inobody92.sillon.data

import android.content.Context

data class WhatsNewItem(val title: String, val text: String)

data class WhatsNewEntry(val version: String, val items: List<WhatsNewItem>)

/**
 * « Nouveautés » : notes rédigées à la main pour l'utilisateur (pas les notes générées de GitHub, qui sont une liste de commits).
 * Une fenêtre s'ouvre au premier lancement après une mise à jour, une seule fois ; jamais sur une installation neuve.
 * Pour une prochaine version : ajouter une entrée EN TÊTE de [entries].
 */
object WhatsNew {
    const val MAX_SHOWN = 3
    private const val PREFS = "sillon_whatsnew"
    private const val KEY_SEEN = "lastSeen"

    /** La plus récente en premier. */
    val entries: List<WhatsNewEntry> = listOf(
        WhatsNewEntry(
            "1.9.0",
            listOf(
                WhatsNewItem("Diffusion Chromecast", "Un bouton dans le lecteur envoie la file sur un Chromecast du réseau."),
                WhatsNewItem("Télécharger un artiste", "Sur la page d'un artiste, « Télécharger » copie tous ses titres sur le téléphone, à côté de Lecture et Aléatoire."),
                WhatsNewItem("Hors ligne mieux rangé", "Le mode hors ligne a maintenant des onglets Artistes et Albums, pour s'y retrouver même avec beaucoup de titres téléchargés."),
                WhatsNewItem("Artistes : recherche et lettres", "Une barre de recherche et un défileur alphabétique à droite pour sauter directement à une lettre."),
                WhatsNewItem("Pliables et tablettes", "La mise en page s'adapte à la place disponible : navigation sur le côté, lecteur et égaliseur sur deux colonnes."),
                WhatsNewItem("Écran de veille", "Pendant la charge, la platine vinyle tourne en plein écran. À activer dans Réglages › Affichage › Économiseur d'écran › Sillon."),
                WhatsNewItem("Recherche : historique", "Les 5 dernières recherches s'affichent quand tu touches le champ."),
                WhatsNewItem("Mot de passe visible", "Un œil sur l'écran de connexion pour afficher ou masquer le mot de passe."),
                WhatsNewItem("Découvertes plus propres", "Les concerts, lives, compilations et remix ne sont plus proposés comme nouveautés."),
            ),
        ),
    )

    /**
     * Entrées à montrer à quelqu'un qui a vu [lastSeen] : celles qui lui sont postérieures, au plus [max]. Jamais vu (null) ou
     * version inconnue : seulement la plus récente, pour ne pas déverser tout l'historique.
     */
    fun unseen(entries: List<WhatsNewEntry>, lastSeen: String?, max: Int = MAX_SHOWN): List<WhatsNewEntry> {
        val newer = when {
            lastSeen == null -> entries
            else -> entries.indexOfFirst { it.version == lastSeen }.let { i -> if (i < 0) entries.take(1) else entries.take(i) }
        }
        return newer.take(max)
    }

    /**
     * À appeler au lancement. Renvoie ce qu'il faut annoncer, ou rien : installation neuve (la version est alors simplement
     * notée comme vue), ou déjà vu. Le message ne se redemande qu'après [markSeen].
     */
    fun pendingAtLaunch(context: Context): List<WhatsNewEntry> {
        val newest = entries.firstOrNull()?.version ?: return emptyList()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getString(KEY_SEEN, null)
        if (seen == newest) return emptyList()
        if (seen == null && isFreshInstall(context)) {
            prefs.edit().putString(KEY_SEEN, newest).apply()
            return emptyList()
        }
        return unseen(entries, seen)
    }

    fun markSeen(context: Context) {
        val newest = entries.firstOrNull()?.version ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SEEN, newest).apply()
    }

    /** Première installation : la date d'installation est aussi celle de la dernière mise à jour. */
    private fun isFreshInstall(context: Context): Boolean = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.firstInstallTime == info.lastUpdateTime
    } catch (_: Exception) {
        false
    }
}
