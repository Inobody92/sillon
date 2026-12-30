package io.github.inobody92.sillon.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Place dont dispose l'application (la fenêtre, pas l'écran : écran partagé et pliables comptent), en dp.
 *
 * L'orientation ne suffit pas : l'écran intérieur d'un pliable est presque carré (~750 × 830 dp). Il est annoncé « portrait »
 * mais il est large, et une mise en page pensée pour un téléphone debout y déborde. On décide donc sur les dimensions.
 */
@Immutable
data class WindowShape(val widthDp: Int, val heightDp: Int) {
    /**
     * Les commandes se rangent à côté du contenu (navigation sur le côté, lecteur sur deux colonnes) plutôt qu'en dessous.
     * Vrai dès que la fenêtre est plus large que haute (téléphone en paysage, comme avant), ou quand elle est assez large
     * (600 dp) et pas franchement haute et étroite : écran intérieur d'un pliable, tablette.
     */
    val sideBySide: Boolean get() = isSideBySide(widthDp, heightDp)
}

fun isSideBySide(widthDp: Int, heightDp: Int): Boolean =
    widthDp > heightDp || (widthDp >= 600 && widthDp * 4 >= heightDp * 3)

@Composable
fun rememberWindowShape(): WindowShape {
    val c = LocalConfiguration.current
    return WindowShape(c.screenWidthDp, c.screenHeightDp)
}
