package com.example.ui.components

import org.junit.Assert.*
import org.junit.Test

class StudioLayoutPolicyTest {
    @Test fun usesSideBySideOnlyWhenThereIsUsefulHorizontalSpace() {
        assertFalse(StudioLayoutPolicy.wide(360f, 780f))
        assertFalse(StudioLayoutPolicy.wide(420f, 320f))
        assertTrue(StudioLayoutPolicy.wide(780f, 360f))
        assertTrue(StudioLayoutPolicy.wide(1000f, 660f))
    }
    @Test fun dockHeightUsesAvailableSpaceInsteadOfFixedPortraitHeight() {
        assertEquals(192f, StudioLayoutPolicy.panelHeight(360f, true), .001f)
        assertTrue(StudioLayoutPolicy.panelHeight(300f, false) < 100f)
        assertEquals(420f, StudioLayoutPolicy.panelHeight(1000f, true), .001f)
    }
}
