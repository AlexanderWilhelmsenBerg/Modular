package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.compose.ui.unit.dp
import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerReachabilityTest {
    @Test fun railReservesTheChosenPhysicalEdge() {
        val left = drawerGeometry(400.dp, AlphabetSide.LEFT, false, 1f, null, null)
        val right = drawerGeometry(400.dp, AlphabetSide.RIGHT, false, 1f, null, null)

        assertEquals(56.dp, left.left.left)
        assertEquals(0.dp, right.left.left)
        assertEquals(right.left.width, left.left.width)
        assertEquals(1, right.columns)
    }

    @Test fun foldingFeatureSeparatesColumnsAndNarrowPanesFallBack() {
        val spread = drawerGeometry(900.dp, AlphabetSide.LEFT, true, 1f, 435.dp, 465.dp)
        val twoLanes = spread.right
        assertNotNull(twoLanes)
        assertTrue(spread.left.left + spread.left.width <= 435.dp)
        assertTrue(checkNotNull(twoLanes).left >= 465.dp)

        val constrained = drawerGeometry(900.dp, AlphabetSide.LEFT, true, 1f, 212.dp, 242.dp)
        assertNull(constrained.right)
        assertTrue(constrained.left.left >= 242.dp)
    }

    @Test fun narrowWindowsOrLargeTextKeepOneColumn() {
        assertEquals(1, drawerGeometry(600.dp, AlphabetSide.RIGHT, true, 1f, null, null).columns)
        assertEquals(1, drawerGeometry(950.dp, AlphabetSide.RIGHT, true, 1.5f, null, null).columns)
        assertEquals(1, drawerGeometry(950.dp, AlphabetSide.RIGHT, false, 1f, null, null).columns)
        assertEquals(2, drawerGeometry(950.dp, AlphabetSide.RIGHT, true, 1f, null, null).columns)
    }

    @Test fun hingeCanIntersectTheRailOrDivideTheWindowHorizontally() {
        val drawer = drawerGeometry(400.dp, AlphabetSide.LEFT, true, 1f, 40.dp, 74.dp)
        assertEquals(74.dp, drawer.left.left)
        assertEquals(DrawerVerticalInsets(top = 300.dp), drawerVerticalInsets(720.dp, 280.dp, 300.dp))
        assertEquals(DrawerVerticalInsets(bottom = 290.dp), drawerVerticalInsets(720.dp, 430.dp, 450.dp))
        assertEquals(DrawerVerticalInsets(), drawerVerticalInsets(720.dp, null, null))
    }

    @Test fun pairedDrawerRowsKeepAlphabetAndFeaturedBoundaries() {
        val alpha = HomeListEntry.Header("A")
        val beta = HomeListEntry.Header("B")
        val a = app("a")
        val b = app("b")
        val secondB = app("secondB")
        val featured = app("pinned", featured = true)
        val entries = listOf(featured, alpha, a, beta, b, secondB, HomeListEntry.Actions)

        val wide = drawerRows(entries, columns = 2)
        assertEquals(listOf(featured, alpha, a, beta, b, HomeListEntry.Actions), wide.map { it.first })
        assertEquals(listOf(secondB), wide.mapNotNull { it.second })
        assertEquals(entries, wide.flatMap { listOfNotNull(it.first, it.second) })
        assertEquals(entries, drawerRows(entries, columns = 1).map { it.first })
    }

    private fun app(label: String, featured: Boolean = false) = HomeListEntry.App(
        LaunchableApp(AppKey("test.$label", "Main", 0), label, 0, true, null), featured,
    )
}
