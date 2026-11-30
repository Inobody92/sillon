package io.github.inobody92.sillon.data

private val URL = Regex("""https?://\S+""")
private val INTRO = Regex(
    """^(?:i\s+(?:just\s+)?(?:used|discovered)\s+shazam\s+to\s+discover|j['’]ai\s+(?:d[ée]couvert|identifi[ée])|listen\s+to|[ée]coute)\s+""",
    RegexOption.IGNORE_CASE,
)
private val OUTRO = Regex("""\s+(?:avec|with|on|sur|via|using)\s+shazam\b.*$""", RegexOption.IGNORE_CASE)
private val SHAZAM_WORD = Regex("""\bshazam\b""", RegexOption.IGNORE_CASE)
private val QUOTES = Regex("""[«»"“”„]""")
private val SEPARATOR = Regex("""\s(?:by|de|par|-|–|—)\s""", RegexOption.IGNORE_CASE)

const val SHARED_QUERY_MAX = 120

/**
 * Texte de recherche tiré d'un texte partagé vers l'application (Shazam, ou toute appli qui partage « Titre - Artiste »).
 * Retire les liens et les formules (« J'ai découvert … avec Shazam »), garde titre et artiste ; null s'il ne reste rien
 * (un lien seul ne dit pas de quel morceau il s'agit).
 */
fun searchQueryFromShare(text: String?): String? {
    var t = text.orEmpty().replace(URL, " ").replace(Regex("""\s+"""), " ").trim()
    t = INTRO.replace(t, "")
    t = OUTRO.replace(t, "")
    t = SHAZAM_WORD.replace(t, " ").replace(QUOTES, " ")
    t = t.trim().trimEnd('.', '!', ':', ',', ' ')
    // « Titre par Artiste » : l'artiste est après le dernier séparateur ; la recherche cherche les deux mots, pas le séparateur.
    SEPARATOR.findAll(t).lastOrNull()?.let { m -> t = t.replaceRange(m.range, " ") }
    t = t.replace(Regex("""\s+"""), " ").trim()
    return t.takeIf { it.length >= 2 }?.take(SHARED_QUERY_MAX)
}
