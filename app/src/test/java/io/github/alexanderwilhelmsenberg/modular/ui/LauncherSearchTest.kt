package io.github.alexanderwilhelmsenberg.modular.ui

import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import io.github.alexanderwilhelmsenberg.modular.organization.FolderDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LauncherSearchTest {
    private fun app(label: String, pkg: String) = LaunchableApp(AppKey(pkg, "$pkg.Main", 0),
        label, 0, true, null)

    @Test fun matchesNumericAndAccentedNamesBeforeAliasesAndPackageMatches() {
        val exact = app("Écho", "example.exact")
        val prefix = app("Echo Studio", "example.prefix")
        val packageOnly = app("Music", "example.echo")
        val number = app("12", "example.number")
        val search = LauncherSearchIndex(listOf(packageOnly, prefix, exact, number),
            listOf(FolderDefinition("talk", "Écho recordings")))
        val match = search.find("echo", mapOf(packageOnly.key to 10.0), false)
        assertEquals(listOf("Écho", "Écho recordings", "Echo Studio", "Music"), match.map { it.label })
        assertEquals(number, (search.find("12", emptyMap(), false).single() as LauncherSearchResult.App).app)
    }

    @Test fun calculatorIsExplicitBoundedAndRejectsBadExpressions() {
        assertNull(calculateLauncherExpression("12"))
        assertNull(calculateLauncherExpression("= 12 / 0"))
        assertNull(calculateLauncherExpression("= 2^3"))
        assertNull(calculateLauncherExpression("=" + "9".repeat(120)))
        assertEquals("8", calculateLauncherExpression("= (12 + 4) / 2"))
        assertEquals("-1.5", calculateLauncherExpression("= -1 × 1.5"))
    }

    @Test fun webIsOptInAndLocalHistoryOnlyBreaksTies() {
        val first = app("Maps", "first.maps")
        val second = app("Maps", "second.maps")
        val search = LauncherSearchIndex(listOf(first, second), emptyList())
        val results = search.find("maps", mapOf(second.key to 7.0), true)
        assertEquals(second, (results.first() as LauncherSearchResult.App).app)
        assertEquals(LauncherSearchResult.Web, results.last())
        assertEquals(emptyList<LauncherSearchResult>(), search.find("unmatched", emptyMap(), false))
    }
}
