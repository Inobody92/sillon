package io.github.inobody92.sillon.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowShapeTest {
    @Test fun phonePortraitStaysStacked() {
        assertFalse(isSideBySide(360, 800))
        assertFalse(isSideBySide(412, 915))
    }

    @Test fun phoneLandscapeIsSideBySide() {
        assertTrue(isSideBySide(800, 360))
        assertTrue(isSideBySide(480, 320)) // petit téléphone en paysage : comme avant, quelle que soit la largeur
    }

    @Test fun foldInnerScreenIsSideBySideInBothOrientations() {
        assertTrue(isSideBySide(750, 832)) // annoncé « portrait » mais presque carré
        assertTrue(isSideBySide(832, 750))
        assertTrue(isSideBySide(690, 829))
    }

    @Test fun foldCoverScreenStaysStacked() {
        assertFalse(isSideBySide(412, 960))
    }

    @Test fun tallTabletStaysStackedButWideOneDoesNot() {
        assertFalse(isSideBySide(800, 1280))
        assertTrue(isSideBySide(1280, 800))
    }

    @Test fun narrowSplitScreenWindowStaysStacked() {
        assertFalse(isSideBySide(360, 400)) // 360 dp : trop étroit pour deux colonnes
    }
}
