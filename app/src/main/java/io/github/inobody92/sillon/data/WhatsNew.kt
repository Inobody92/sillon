package io.github.inobody92.sillon.data

import android.content.Context

/** Pictogramme d'une nouveauté ; l'interface choisit l'icône correspondante. */
enum class WhatsNewIcon { CAST, DOWNLOAD, OFFLINE, ALPHABET, FOLDABLE, VINYL, HISTORY, PASSWORD, DISCOVER }

data class WhatsNewItem(val title: String, val text: String, val icon: WhatsNewIcon = WhatsNewIcon.DISCOVER)

/**
 * [withPrevious] : quand cette entrée est annoncée, celle de la version d'avant l'est aussi, même si elle a déjà été vue. Pour la
 * première version qui porte cette fenêtre : la version précédente n'a jamais pu l'annoncer.
 */
data class WhatsNewEntry(val version: String, val items: List<WhatsNewItem>, val withPrevious: Boolean = false)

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
            "1.13.5",
            listOf(
                WhatsNewItem("La lecture passe en premier", "Quand tu lances un titre, tout le reste attend : pochettes, listes, préchargements et téléchargements hors ligne cèdent la bande passante jusqu'à ce que la musique démarre.", WhatsNewIcon.DOWNLOAD),
                WhatsNewItem("Pépites : des raisons qui tiennent", "Une pépite cite maintenant un de tes artistes, plus un artiste qu'on te propose et que tu peux refuser. Les deux pépites viennent de favoris différents.", WhatsNewIcon.DISCOVER),
                WhatsNewItem("NAS lent : moins de hors-ligne à tort", "L'application attend le NAS plus longtemps avant de passer en mode hors ligne, et garde un journal de ses échecs réseau pour mieux comprendre les lenteurs.", WhatsNewIcon.OFFLINE),
            ),
        ),
        WhatsNewEntry(
            "1.13.4",
            listOf(
                WhatsNewItem("Mix du jour : lecture immédiate", "Le début des deux premiers titres du mix est préparé dès son affichage : « Écouter » démarre en une fraction de seconde, même en 5G.", WhatsNewIcon.DISCOVER),
                WhatsNewItem("Un démarrage plus fluide", "Les titres suivants se préchargent un à un, une fois le titre en cours prêt, pour ne plus lui prendre de débit. Le calcul du mix ne fige plus l'écran.", WhatsNewIcon.DOWNLOAD),
            ),
        ),
        WhatsNewEntry(
            "1.13.3",
            listOf(
                WhatsNewItem("Réduire le lecteur d'un glissement", "Sur la platine, glisse vers le bas pour refermer l'écran de lecture. Le bras garde la main pour avancer dans le titre.", WhatsNewIcon.VINYL),
                WhatsNewItem("Widget : la musique continue", "Quand rien ne suit le titre en cours, le bouton lecture du widget enchaîne sur le mix du jour au lieu de s'arrêter.", WhatsNewIcon.DISCOVER),
                WhatsNewItem("Aléatoire hors ligne et en voiture", "Un bouton Aléatoire sur chaque collection téléchargée, et dans Android Auto « Tout en aléatoire » ainsi qu'une lecture aléatoire en tête de chaque playlist.", WhatsNewIcon.OFFLINE),
            ),
        ),
        WhatsNewEntry(
            "1.13.2",
            listOf(
                WhatsNewItem("Vitesse du vinyle", "Dans les réglages, choisis la vitesse de rotation de la platine : 33, 45 ou 78 tours.", WhatsNewIcon.VINYL),
                WhatsNewItem("Lecteur : boutons à leur taille", "Avec un titre sur deux lignes ou un écran peu haut, les boutons du bas ne sont plus écrasés : la pochette prend la place restante.", WhatsNewIcon.VINYL),
                WhatsNewItem("Téléchargements hors ligne relancés", "La file d'attente reprend à chaque ouverture de l'application, et un titre en erreur n'arrête plus tout le reste.", WhatsNewIcon.OFFLINE),
            ),
        ),
        WhatsNewEntry(
            "1.13.1",
            listOf(
                WhatsNewItem("Plus de gel sur le compte Deezer", "L'écran « Importer mon compte Deezer » ne fige plus l'application : le calcul de ce qui est déjà dans ta bibliothèque est beaucoup plus rapide et ne bloque plus l'écran.", WhatsNewIcon.DOWNLOAD),
                WhatsNewItem("Tout cocher / tout décocher", "Un bouton par section (playlists, albums favoris) pour tout sélectionner ou tout désélectionner d'un coup.", WhatsNewIcon.DOWNLOAD),
            ),
        ),
        WhatsNewEntry(
            "1.13.0",
            listOf(
                WhatsNewItem("Compte Deezer retenu", "Le compte analysé est gardé : l'import le rouvre tout de suite, sans relire Deezer. « Actualiser » le relit, « Changer de compte » l'oublie.", WhatsNewIcon.DOWNLOAD),
            ),
        ),
        WhatsNewEntry(
            "1.12.1",
            listOf(
                WhatsNewItem("Téléchargements hors ligne débloqués", "Les titres que le NAS ne connaît plus ne bloquent plus la file de téléchargement : ils ne sont plus épinglés, et ceux déjà enregistrés sont retirés au lancement.", WhatsNewIcon.OFFLINE),
            ),
        ),
        WhatsNewEntry(
            "1.12.0",
            listOf(
                WhatsNewItem("Tes propres radios", "Accueil › Mes radios › Créer une radio : un nom, des genres, une période et des artistes de départ. Sur la page d'un artiste, un bouton Radio lance une radio dans son style.", WhatsNewIcon.DISCOVER),
                WhatsNewItem("Fermer le lecteur d'un balayage", "Balaye le mini-lecteur vers la droite pour arrêter la musique et le faire disparaître.", WhatsNewIcon.OFFLINE),
                WhatsNewItem("Lecture aléatoire des playlists", "Un bouton Aléatoire à côté de Lecture.", WhatsNewIcon.DISCOVER),
                WhatsNewItem("Playlists plus robustes", "Les titres que le NAS ne connaît plus sont signalés et peuvent être retirés d'un geste, et l'index de la bibliothèque se reconstruit après un nouveau scan du NAS.", WhatsNewIcon.OFFLINE),
            ),
        ),
        WhatsNewEntry(
            "1.11.0",
            listOf(
                WhatsNewItem("Des titres proches à la suite", "Un titre lancé seul est suivi de 30 titres de ta bibliothèque proches par le genre, l'époque, ton goût et les artistes que Deezer juge proches. Désactivable dans Réglages.", WhatsNewIcon.DISCOVER),
            ),
        ),
        WhatsNewEntry(
            "1.10.1",
            listOf(
                WhatsNewItem("Tout le cache visible hors ligne", "Tous les titres écoutés en entier sont listés hors ligne, même quand le NAS a renuméroté sa bibliothèque, et quelle que soit la qualité Wi-Fi ou mobile.", WhatsNewIcon.OFFLINE),
            ),
        ),
        WhatsNewEntry(
            "1.10.0",
            listOf(
                WhatsNewItem("Importer mon compte Deezer", "Favoris, playlists et albums d'un profil public, à relire et cocher avant tout téléchargement (Réglages).", WhatsNewIcon.DOWNLOAD),
                WhatsNewItem("Hors ligne automatique", "Réseau trop faible pour le NAS : l'application passe seule en hors ligne, puis revient quand il répond.", WhatsNewIcon.OFFLINE),
                WhatsNewItem("Titres en cache hors ligne", "Les titres déjà écoutés en entier apparaissent aussi dans Artistes et Albums.", WhatsNewIcon.OFFLINE),
                WhatsNewItem("Playlists sans attendre le NAS", "Titres likés et playlists téléchargées s'ouvrent tout de suite, même avec un réseau lent.", WhatsNewIcon.OFFLINE),
            ),
        ),
        WhatsNewEntry(
            "1.9.1",
            listOf(
                WhatsNewItem("Nouveautés à chaque mise à jour", "Cette fenêtre s'ouvre une fois après une mise à jour. Retrouve-la dans Réglages › Mises à jour.", WhatsNewIcon.DISCOVER),
            ),
            withPrevious = true, // la 1.9.0 n'avait pas cette fenêtre : on la rattrape ici
        ),
        WhatsNewEntry(
            "1.9.0",
            // Les plus marquantes d'abord : la fenêtre n'en montre d'abord que quelques-unes (le reste est derrière « Tout voir »).
            listOf(
                WhatsNewItem("Télécharger un artiste", "Un bouton sur sa page copie tous ses titres sur le téléphone.", WhatsNewIcon.DOWNLOAD),
                WhatsNewItem("Hors ligne mieux rangé", "Onglets Artistes et Albums pour les titres téléchargés.", WhatsNewIcon.OFFLINE),
                WhatsNewItem("Diffusion Chromecast", "Envoie la file du lecteur sur un Chromecast du réseau.", WhatsNewIcon.CAST),
                WhatsNewItem("Écran de veille", "La platine tourne en plein écran pendant la charge (Réglages › Affichage).", WhatsNewIcon.VINYL),
                WhatsNewItem("Pliables et tablettes", "Navigation sur le côté, lecteur et égaliseur sur deux colonnes.", WhatsNewIcon.FOLDABLE),
                WhatsNewItem("Artistes : recherche et lettres", "Une barre de recherche et un défileur alphabétique.", WhatsNewIcon.ALPHABET),
                WhatsNewItem("Recherche : historique", "Les 5 dernières recherches quand tu touches le champ.", WhatsNewIcon.HISTORY),
                WhatsNewItem("Mot de passe visible", "Un œil sur l'écran de connexion pour l'afficher ou le masquer.", WhatsNewIcon.PASSWORD),
                WhatsNewItem("Découvertes plus propres", "Plus de concerts, lives ni compilations proposés comme nouveautés.", WhatsNewIcon.DISCOVER),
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
        // Une entrée « withPrevious » entraîne la suivante (la version d'avant), même déjà vue.
        val last = newer.lastOrNull()
        val withOlder = if (last != null && last.withPrevious) entries.getOrNull(entries.indexOf(last) + 1)?.let { newer + it } ?: newer else newer
        return withOlder.take(max)
    }

    /** Les [max] premières nouveautés, toutes versions confondues, dans l'ordre ; les versions sans nouveauté retenue disparaissent. */
    fun compact(entries: List<WhatsNewEntry>, max: Int): List<WhatsNewEntry> {
        var left = max
        val out = mutableListOf<WhatsNewEntry>()
        for (e in entries) {
            if (left <= 0) break
            val items = e.items.take(left)
            left -= items.size
            out += e.copy(items = items)
        }
        return out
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
