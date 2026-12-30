package io.github.inobody92.sillon.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Ascenseur alphabétique à droite d'une liste : on touche ou on glisse sur une lettre pour y sauter. Les lettres sans
 * entrée sont estompées (et mènent à la suivante). Une bulle montre la lettre pendant le geste.
 */
@Composable
fun AlphabetRail(present: Set<String>, onLetter: (String) -> Unit, modifier: Modifier = Modifier) {
    var active by remember { mutableStateOf<String?>(null) }
    Box(modifier.fillMaxHeight().width(28.dp), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier
                .fillMaxHeight()
                .width(28.dp)
                .padding(vertical = 4.dp)
                .pointerInput(present) {
                    awaitEachGesture {
                        fun pick(y: Float) {
                            val letter = targetLetter(present, ALPHABET[letterIndexAt(y, size.height.toFloat())]) ?: return
                            if (letter != active) onLetter(letter)
                            active = letter
                        }
                        val down = awaitFirstDown()
                        down.consume()
                        pick(down.position.y)
                        do {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull()?.let { change ->
                                pick(change.position.y)
                                change.consume()
                            }
                        } while (event.changes.any { it.pressed })
                        active = null
                    }
                },
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ALPHABET.forEach { l ->
                Text(
                    l,
                    fontSize = 11.sp,
                    // Sans hauteur de ligne explicite, chaque lettre hérite de 24 sp : 27 lettres débordent d'une zone peu haute.
                    lineHeight = 14.sp,
                    fontWeight = if (l in present) FontWeight.Medium else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.alpha(if (l in present) 1f else 0.3f),
                )
            }
        }
        active?.let { letter ->
            // Bulle à gauche de la colonne, tant que le doigt est dessus.
            Surface(
                shape = CircleShape, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 40.dp).size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(letter, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
}
