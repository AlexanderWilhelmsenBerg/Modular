package io.github.alexanderwilhelmsenberg.modular.ui

import android.content.SharedPreferences
import android.view.KeyEvent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class AlphabetSide { RIGHT, LEFT }

internal data class DrawerPreferences(
    val alphabetSide: AlphabetSide = AlphabetSide.RIGHT,
    val twoColumns: Boolean = false,
) {
    fun save(store: SharedPreferences) {
        store.edit().putString("alphabet_side", alphabetSide.name)
            .putBoolean("wide_drawer_columns", twoColumns).apply()
    }

    companion object {
        fun load(store: SharedPreferences) = DrawerPreferences(
            alphabetSide = if (store.getString("alphabet_side", null) == AlphabetSide.LEFT.name)
                AlphabetSide.LEFT else AlphabetSide.RIGHT,
            twoColumns = store.getBoolean("wide_drawer_columns", false),
        )
    }
}

/** A separating feature in physical window coordinates. */
data class DrawerHinge(
    val leftPx: Int,
    val topPx: Int,
    val rightPx: Int,
    val bottomPx: Int,
    val vertical: Boolean,
)

internal data class DrawerVerticalInsets(val top: Dp = 0.dp, val bottom: Dp = 0.dp)

internal fun drawerVerticalInsets(height: Dp, hingeTop: Dp?, hingeBottom: Dp?): DrawerVerticalInsets {
    if (hingeTop == null || hingeBottom == null ||
        hingeBottom < 0.dp || hingeTop > height || hingeBottom < hingeTop) return DrawerVerticalInsets()
    val above = hingeTop.coerceIn(0.dp, height)
    val below = height - hingeBottom.coerceIn(0.dp, height)
    return if (above >= below) DrawerVerticalInsets(bottom = height - above)
    else DrawerVerticalInsets(top = height - below)
}
internal data class DrawerLane(val left: Dp, val width: Dp)
internal data class DrawerGeometry(
    val left: DrawerLane,
    val right: DrawerLane? = null,
    val section: DrawerLane = right?.takeIf { it.width > left.width } ?: left,
) {
    val columns: Int get() = if (right == null) 1 else 2
}

private val railGutter = 56.dp
private val minimumPaneWidth = 264.dp
private val minimumWideWidth = 680.dp

internal fun drawerGeometry(
    width: Dp,
    railSide: AlphabetSide?,
    twoColumns: Boolean,
    fontScale: Float,
    hingeStart: Dp?,
    hingeEnd: Dp?,
): DrawerGeometry {
    val gutter = if (width >= 250.dp) railGutter else 0.dp
    val left = if (railSide == AlphabetSide.LEFT) gutter else 0.dp
    val right = if (railSide == AlphabetSide.RIGHT) width - gutter else width
    fun centered(start: Dp, end: Dp, maximum: Dp): DrawerLane {
        val size = (end - start).coerceIn(0.dp, maximum)
        return DrawerLane(start + (end - start - size) / 2, size)
    }
    val wide = twoColumns && fontScale <= 1.35f && right - left >= minimumWideWidth
    if (hingeStart != null && hingeEnd != null && hingeStart <= right && hingeEnd >= left && hingeEnd >= hingeStart) {
        val first = centered(left, hingeStart.coerceIn(left, right), 600.dp)
        val second = centered(hingeEnd.coerceIn(left, right), right, 600.dp)
        if (wide && first.width >= minimumPaneWidth && second.width >= minimumPaneWidth)
            return DrawerGeometry(first, second)
        return DrawerGeometry(maxOf(first, second, compareBy(DrawerLane::width)))
    }
    if (!wide) return DrawerGeometry(centered(left, right, 600.dp))
    val content = centered(left, right, 1_044.dp)
    val columnGap = 16.dp
    val columnWidth = (content.width - columnGap) / 2
    return DrawerGeometry(
        DrawerLane(content.left, columnWidth),
        DrawerLane(content.left + columnWidth + columnGap, columnWidth),
        section = content,
    )
}

internal sealed interface DrawerKeyboardAction {
    data object Search : DrawerKeyboardAction
    data class Jump(val section: String) : DrawerKeyboardAction
}

internal fun drawerKeyboardAction(event: KeyEvent): DrawerKeyboardAction? {
    if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return null
    val key = event.keyCode
    return when {
        key == KeyEvent.KEYCODE_F && event.hasModifiers(KeyEvent.META_CTRL_ON) ->
            DrawerKeyboardAction.Search
        key == KeyEvent.KEYCODE_SEARCH && event.hasNoModifiers() -> DrawerKeyboardAction.Search
        key in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z && event.hasModifiers(KeyEvent.META_ALT_ON) ->
            DrawerKeyboardAction.Jump(('A' + (key - KeyEvent.KEYCODE_A)).toString())
        else -> null
    }
}

@Composable
internal fun DrawerReachabilitySettings(
    preferences: DrawerPreferences,
    onChange: (DrawerPreferences) -> Unit,
) {
    var options by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        "Alphabet side", if (preferences.alphabetSide == AlphabetSide.RIGHT) "Right" else "Left",
        SettingsIcon.APPS, Modifier.testTag("alphabet-side-setting"), onClick = { options = true },
    )
    SettingsRow(
        "Wide app drawer", if (preferences.twoColumns) "Two columns on wide screens" else "Centered list",
        SettingsIcon.APPS, Modifier.testTag("wide-drawer-setting"),
        onClick = { onChange(preferences.copy(twoColumns = !preferences.twoColumns)) },
        trailing = { Switch(checked = preferences.twoColumns, onCheckedChange = null) },
    )
    if (options) AlertDialog(
        onDismissRequest = { options = false },
        title = { Text("Alphabet side") },
        text = {
            androidx.compose.foundation.layout.Column {
                AlphabetSide.entries.forEach { side ->
                    val label = if (side == AlphabetSide.RIGHT) "Right" else "Left"
                    TextButton(onClick = { onChange(preferences.copy(alphabetSide = side)); options = false },
                        modifier = Modifier.testTag("alphabet-side:${side.name}")) {
                        Text(if (preferences.alphabetSide == side) "$label (current)" else label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { options = false }) { Text("Cancel") } },
    )
}
