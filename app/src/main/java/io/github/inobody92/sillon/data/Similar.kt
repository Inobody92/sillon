package io.github.inobody92.sillon.data

import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

/** Réglages de la lecture « à la suite » d'un titre. */
object SimilarTuning {
    const val BATCH = 30            // titres ajoutés après un titre lancé seul
    const val POOL = 300            // les plus proches parmi lesquels on tire
    const val MAX_PER_ARTIST = 3    // pas plus de N titres du même artiste dans la série
    const val GENRE_SAME = 3.0      // même genre à l'identique
    const val GENRE_PART = 2.2      // une partie du genre en commun (« Rock/Pop » ~ « Pop »)
    const val GENRE_WORD = 1.2      // un mot en commun (« Hard Rock » ~ « Rock »)
    const val ERA_MAX = 2.5         // même année ; décroît avec l'écart
    const val ERA_SCALE = 8.0       // années : 8 ans d'écart = environ 37 % du bonus
    const val ERA_UNKNOWN = 0.3     // année absente d'un des deux titres : ni bonus ni pénalité forte
    const val ARTIST_SAME = 1.5
    const val NEIGHBOR = 1.5        // écouté juste avant ou juste après le titre de départ
    const val RELATED_ARTIST = 3.0  // artiste proche selon Deezer, selon son rang (de 100 % à 40 % de ce bonus)
}

private val GENRE_SEPARATORS = Regex("[/,;&]")

/** Parties d'un genre (« Rock/Pop » → rock, pop). */
internal fun genreParts(genre: String): Set<String> =
    genre.split(GENRE_SEPARATORS).map(::normalizeKey).filter { it.isNotEmpty() }.toSet()

/** Mots d'un genre, de trois lettres ou plus (« Hard Rock » → hard, rock). */
internal fun genreWords(genre: String): Set<String> =
    genreParts(genre).flatMap { it.split(' ') }.filter { it.length >= 3 }.toSet()

/**
 * Proximité de [candidate] avec [seed] : genre, époque, artiste, et titres enchaînés à l'écoute ([neighbors]).
 * Plus c'est grand, plus c'est proche ; 0 = rien en commun.
 */
fun similarity(seed: Song, candidate: Song, neighbors: Set<String> = emptySet()): Double {
    var score = 0.0
    if (seed.genre.isNotBlank() && candidate.genre.isNotBlank()) {
        score += when {
            genreKey(seed) == genreKey(candidate) -> SimilarTuning.GENRE_SAME
            genreParts(seed.genre).intersect(genreParts(candidate.genre)).isNotEmpty() -> SimilarTuning.GENRE_PART
            genreWords(seed.genre).intersect(genreWords(candidate.genre)).isNotEmpty() -> SimilarTuning.GENRE_WORD
            else -> 0.0
        }
    }
    score += if (seed.year > 0 && candidate.year > 0) {
        SimilarTuning.ERA_MAX * exp(-abs(seed.year - candidate.year) / SimilarTuning.ERA_SCALE)
    } else {
        SimilarTuning.ERA_UNKNOWN
    }
    if (artistKey(seed).isNotEmpty() && artistKey(seed) == artistKey(candidate)) score += SimilarTuning.ARTIST_SAME
    if (candidate.id in neighbors) score += SimilarTuning.NEIGHBOR
    return score
}

/** Titres écoutés juste avant et juste après [id] dans l'historique (du plus récent au plus ancien). */
fun neighborsInHistory(ordered: List<String>, id: String): Set<String> {
    val i = ordered.indexOf(id)
    if (i < 0) return emptySet()
    return setOfNotNull(ordered.getOrNull(i - 1), ordered.getOrNull(i + 1))
}

/**
 * Une série de titres proches de [seed] à enchaîner derrière lui. On garde les [SimilarTuning.POOL] plus proches puis on
 * tire au sort parmi eux, plus souvent les plus proches et ceux que tu aimes ([taste] : goût, titres récents déjà écoutés),
 * pour que la série varie d'une fois sur l'autre sans s'éloigner.
 */
fun similarSongs(
    seed: Song,
    candidates: Collection<Song>,
    count: Int = SimilarTuning.BATCH,
    random: Random = Random,
    neighbors: Set<String> = emptySet(),
    boost: Map<String, Double> = emptyMap(),
    taste: (Song) -> Double = { 1.0 },
): List<Song> {
    val scored = candidates.asSequence()
        .filter { it.id != seed.id }
        .map { it to similarity(seed, it, neighbors) + (boost[it.id] ?: 0.0) }
        .sortedByDescending { it.second }
        .take(SimilarTuning.POOL)
        .toList()
    if (scored.isEmpty()) return emptyList()
    val byId = scored.associate { it.first.id to it.second }
    return weightedSample(
        scored.map { it.first }, count, random,
        weight = { s -> (byId.getValue(s.id) + 0.2).let { it * it } * taste(s) },
        group = ::artistKey, maxPerGroup = SimilarTuning.MAX_PER_ARTIST,
    )
}
