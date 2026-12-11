package io.github.alexanderwilhelmsenberg.modular.ui

import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import io.github.alexanderwilhelmsenberg.modular.apps.ContactSearchMatch
import io.github.alexanderwilhelmsenberg.modular.capabilities.ProviderSearchAction
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import io.github.alexanderwilhelmsenberg.modular.organization.FolderDefinition
import java.math.BigDecimal
import java.math.MathContext
import java.text.Normalizer
import java.util.Locale

internal sealed interface LauncherSearchResult {
    val key: String
    val label: String
    val detail: String?

    data class App(val app: LaunchableApp) : LauncherSearchResult {
        override val key = "app:${app.key.stableId}"
        override val label = app.label
        override val detail: String? = null
    }

    data class Folder(val folder: FolderDefinition) : LauncherSearchResult {
        override val key = "folder:${folder.id}"
        override val label = folder.name
        override val detail = "Folder"
    }

    data class Destination(
        val page: SettingsPage,
        override val label: String,
        val keywords: String,
    ) : LauncherSearchResult {
        override val key = "settings:$page"
        override val detail = "Settings"
    }

    data class Calculation(val value: String) : LauncherSearchResult {
        override val key = "calculator"
        override val label = value
        override val detail = "Copy result"
    }

    data class Contact(val match: ContactSearchMatch) : LauncherSearchResult {
        override val key = "contact:${match.lookupUri}"
        override val label = match.name
        override val detail = "Contact"
    }

    data class Provider(val action: ProviderSearchAction) : LauncherSearchResult {
        override val key = "provider:${action.source.stableId}:${action.row.id}"
        override val label = action.row.title
        override val detail = action.source.name
    }

    data object Web : LauncherSearchResult {
        override val key = "web"
        override val label = "Search the web"
        override val detail: String? = null
    }
}

private val destinations = listOf(
    LauncherSearchResult.Destination(SettingsPage.PRODUCTIVITY, "Productivity", "categories folders app order"),
    LauncherSearchResult.Destination(SettingsPage.HOME, "Home", "screens widgets quick action"),
    LauncherSearchResult.Destination(SettingsPage.NOTIFICATIONS, "Notifications & Media", "quiet hours digest now playing inbox"),
    LauncherSearchResult.Destination(SettingsPage.HOME_GRID, "Home grid", "padding columns rows resize"),
    LauncherSearchResult.Destination(SettingsPage.APPEARANCE, "Appearance", "wallpaper theme hidden apps icons"),
    LauncherSearchResult.Destination(SettingsPage.ADDONS, "Add-ons", "modules providers"),
    LauncherSearchResult.Destination(SettingsPage.UPDATES, "Updates", "download release debug"),
    LauncherSearchResult.Destination(SettingsPage.BACKUP, "Backup & restore", "import export downloads"),
    LauncherSearchResult.Destination(SettingsPage.ADVANCED, "Advanced", "diagnostics launcher role"),
    LauncherSearchResult.Destination(SettingsPage.QUICK_ACTION, "Quick action", "home button shortcut pop-up"),
    LauncherSearchResult.Destination(SettingsPage.SEARCH, "Search", "calculator web browser sources contacts"),
)

private val combiningMarks = Regex("\\p{M}+")
internal fun searchText(value: String): String = combiningMarks.replace(
    Normalizer.normalize(value.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD), "",
)

internal class LauncherSearchIndex(apps: List<LaunchableApp>, folders: List<FolderDefinition>) {
    private data class Entry(val result: LauncherSearchResult, val label: String, val keywords: String)
    private val entries = (apps.map(LauncherSearchResult::App) + folders.map(LauncherSearchResult::Folder) + destinations)
        .map { result ->
            val keywords = when (result) {
                is LauncherSearchResult.App -> result.app.key.packageName.lowercase(Locale.ROOT)
                is LauncherSearchResult.Destination -> searchText(result.keywords)
                else -> ""
            }
            Entry(result, searchText(result.label), keywords)
        }

    fun find(
        query: String,
        scores: Map<AppKey, Double>,
        web: Boolean,
        contacts: List<ContactSearchMatch> = emptyList(),
    ): List<LauncherSearchResult> {
        val needle = searchText(query)
        if (needle.isEmpty()) return emptyList()
        val calculation = calculateLauncherExpression(query)
        val contactEntries = contacts.map { match ->
            Entry(LauncherSearchResult.Contact(match), searchText(match.name), "")
        }
        val matches = (entries + contactEntries).mapNotNull { entry ->
            val rank = when {
                entry.label == needle -> if (entry.result is LauncherSearchResult.Destination) 1 else 0
                entry.label.startsWith(needle) -> 2
                needle in entry.label -> 3
                entry.keywords.startsWith(needle) -> 4
                needle in entry.keywords -> 5
                entry.result is LauncherSearchResult.Contact -> 6
                else -> return@mapNotNull null
            }
            rank to entry
        }.sortedWith(compareBy<Pair<Int, Entry>> { it.first }
            .thenByDescending { (_, entry) -> (entry.result as? LauncherSearchResult.App)?.let { scores[it.app.key] } ?: 0.0 }
            .thenBy { it.second.label }.thenBy { it.second.result.key })
        return buildList {
            if (calculation != null) add(LauncherSearchResult.Calculation(calculation))
            matches.take(100).forEach { add(it.second.result) }
            if (web) add(LauncherSearchResult.Web)
        }
    }
}

internal fun calculateLauncherExpression(input: String): String? {
    val query = input.trim()
    if (!query.startsWith('=') || query.length !in 2..120) return null
    return runCatching {
        Arithmetic(query.drop(1)).parse().stripTrailingZeros().toPlainString()
    }.getOrNull()
}

/** Bounded arithmetic with precedence. Only known operators and decimal literals are accepted. */
private class Arithmetic(private val input: String) {
    private var offset = 0
    private val precision = MathContext.DECIMAL64

    fun parse(): BigDecimal {
        val value = sum()
        skipSpaces()
        require(offset == input.length && value.precision() - value.scale() <= 120)
        return value
    }

    private fun sum(): BigDecimal {
        var value = product()
        while (true) value = when {
            take('+') -> value.add(product(), precision)
            take('-') -> value.subtract(product(), precision)
            else -> return value
        }
    }

    private fun product(): BigDecimal {
        var value = operand()
        while (true) value = when {
            take('*') || take('×') -> value.multiply(operand(), precision)
            take('/') || take('÷') -> value.divide(operand(), precision)
            else -> return value
        }
    }

    private fun operand(): BigDecimal {
        val negative = take('-')
        if (!negative) take('+')
        val value = if (take('(')) {
            sum().also { require(take(')')) }
        } else {
            val start = offset
            while (offset < input.length && (input[offset] in '0'..'9' || input[offset] == '.')) offset++
            input.substring(start, offset).toBigDecimal(precision)
        }
        return if (negative) value.negate() else value
    }

    private fun take(token: Char): Boolean {
        skipSpaces()
        if (input.getOrNull(offset) != token) return false
        offset++
        return true
    }

    private fun skipSpaces() {
        while (offset < input.length && input[offset].isWhitespace()) offset++
    }
}
