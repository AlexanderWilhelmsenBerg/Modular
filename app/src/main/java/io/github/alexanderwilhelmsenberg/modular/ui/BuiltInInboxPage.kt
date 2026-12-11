package io.github.alexanderwilhelmsenberg.modular.ui

import android.view.ContextThemeWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.viewinterop.AndroidView
import io.github.alexanderwilhelmsenberg.modular.addon.notifications.notificationInbox

@Composable
internal fun BuiltInInboxPage(window: Window, active: Boolean, openSettings: () -> Unit) {
    if (!active) return
    val currentOpenSettings by rememberUpdatedState(openSettings)
    val secure = WindowManager.LayoutParams.FLAG_SECURE
    DisposableEffect(window) {
        val wasSecure = window.attributes.flags and secure != 0
        window.addFlags(secure)
        onDispose { if (!wasSecure) window.clearFlags(secure) }
    }
    val style = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        android.R.style.Theme_Material_NoActionBar
    } else {
        android.R.style.Theme_Material_Light_NoActionBar
    }
    key(style) {
        AndroidView(
            factory = { context -> notificationInbox(ContextThemeWrapper(context, style)) { currentOpenSettings() } },
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        )
    }
}
