package io.github.inobody92.sillon.data

/**
 * Décide quand basculer en mode hors ligne, et quand revenir. Une sonde isolée qui échoue (tunnel, changement de
 * cellule) ne suffit pas : il en faut [downAfter] de suite pour partir, et [upAfter] réussies de suite pour revenir,
 * de façon à ne pas osciller quand le réseau est instable.
 */
class NasWatchdog(private val downAfter: Int = 2, private val upAfter: Int = 2) {

    private var bad = 0
    private var good = 0

    /** Résultat d'une sonde pendant qu'on est en ligne. Vrai : il est temps de passer en hors ligne. */
    fun onlineProbe(ok: Boolean): Boolean {
        good = 0
        if (ok) { bad = 0; return false }
        bad++
        if (bad < downAfter) return false
        bad = 0
        return true
    }

    /** Résultat d'une sonde pendant qu'on est hors ligne. Vrai : le NAS répond de façon stable, on peut se reconnecter. */
    fun offlineProbe(ok: Boolean): Boolean {
        bad = 0
        if (!ok) { good = 0; return false }
        good++
        if (good < upAfter) return false
        good = 0
        return true
    }

    fun reset() { bad = 0; good = 0 }
}
