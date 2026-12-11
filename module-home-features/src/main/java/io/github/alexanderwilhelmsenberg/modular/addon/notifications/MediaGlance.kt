package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import android.app.PendingIntent
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Action
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Icon
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Kind
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Snapshot
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.State
import io.github.alexanderwilhelmsenberg.modular.modulesdk.GlanceEndpoint
import io.github.alexanderwilhelmsenberg.modular.modulesdk.ModuleInstanceContext
import io.github.alexanderwilhelmsenberg.modular.modulesdk.glanceActivityIntent
import java.util.UUID

internal class MediaGlance(
    private val context: Context,
    instance: ModuleInstanceContext,
) : GlanceEndpoint(instance) {
    private var session: Pair<android.media.session.MediaSession.Token, String>? = null

    @Synchronized
    override fun snapshot(): Snapshot {
        val prefs = NotificationPreferences(context)
        if (!prefs.media || !NotificationAccess.notificationAccessGranted(context)) {
            return Snapshot(Kind.NOW_PLAYING, State.SETUP_REQUIRED, "Set up Now Playing",
                "Enable media and notification access", Icon.MUSIC,
                listOf(Action("setup", "Set up", Icon.OPEN)))
        }
        val controller = eligibleController(context) ?:
            return Snapshot(Kind.NOW_PLAYING, State.EMPTY, "Nothing playing", icon = Icon.MUSIC, refreshAfterMillis = 5_000L)
        val state = controller.playbackState ?: return Snapshot(Kind.NOW_PLAYING, State.EMPTY, "Nothing playing",
            icon = Icon.MUSIC, refreshAfterMillis = 5_000L)
        val lease = session?.takeIf { it.first == controller.sessionToken }?.second ?: UUID.randomUUID().toString()
        session = controller.sessionToken to lease
        val appLabel = cleanMediaText(context.applicationLabel(controller.packageName)) ?: "Player"
        val title = cleanMediaText(controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)) ?: appLabel
        val subtitle = listOfNotNull(
            cleanMediaText(controller.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)), appLabel,
        ).joinToString(" · ").take(150)
        val actions = buildList {
            val playing = state.state == PlaybackState.STATE_PLAYING || state.state == PlaybackState.STATE_BUFFERING
            if (state.actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L)
                add(Action("${lease}_previous", "Previous", Icon.PREVIOUS))
            val flag = if (playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
            if (state.actions and (flag or PlaybackState.ACTION_PLAY_PAUSE) != 0L)
                add(if (playing) Action("${lease}_pause", "Pause", Icon.PAUSE)
                    else Action("${lease}_play", "Play", Icon.PLAY))
            if (state.actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L)
                add(Action("${lease}_next", "Next", Icon.NEXT))
            add(Action("${lease}_open", "Open player", Icon.OPEN))
        }
        return Snapshot(Kind.NOW_PLAYING, State.READY, title, subtitle, Icon.MUSIC, actions, refreshAfterMillis = 5_000L)
    }

    @Synchronized
    override fun perform(actionId: String): PendingIntent? {
        if (actionId == "setup") {
            return glanceActivityIntent(context, 2, Intent(context, NotificationsActivity::class.java)
                .putExtra(NotificationsActivity.EXTRA_SETUP, true))
        }
        val controller = checkNotNull(eligibleController(context)) { "Media session changed" }
        val current = checkNotNull(session) { "Media session changed" }
        check(current.first == controller.sessionToken && current.second == actionId.substringBeforeLast('_')) {
            "Media session changed"
        }
        val controls = controller.transportControls
        when (actionId.substringAfterLast('_')) {
            "previous" -> controls.skipToPrevious()
            "pause" -> controls.pause()
            "play" -> controls.play()
            "next" -> controls.skipToNext()
            "open" -> return glanceActivityIntent(context, 1, Intent(context, MediaOpenActivity::class.java)
                .setIdentifier(UUID.randomUUID().toString()).putExtra(MediaOpenActivity.PLAYER, controller.packageName))
        }
        return null
    }
}

class MediaOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(PLAYER)
        if (pkg != null && eligibleController(this)?.packageName == pkg) {
            packageManager.getLaunchIntentForPackage(pkg)?.let { runCatching { startActivity(it) } }
        }
        finish()
    }

    internal companion object { const val PLAYER = "player" }
}

internal fun eligibleController(context: Context): MediaController? {
    val prefs = NotificationPreferences(context)
    if (!prefs.media || !NotificationAccess.available(context)) return null
    val manager = context.getSystemService(MediaSessionManager::class.java)
    val access = ComponentName(context, ModularNotificationListener::class.java)
    return runCatching { manager.getActiveSessions(access) }.getOrNull().orEmpty()
        .filter { it.packageName in prefs.allowed && it.playbackState?.state in playableStates }
        .maxByOrNull { if (it.playbackState?.state == PlaybackState.STATE_PLAYING) 1 else 0 }
}

private val playableStates = setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_PAUSED, PlaybackState.STATE_BUFFERING)

private fun cleanMediaText(value: String?): String? =
    value?.replace(Regex("[\\p{Cc}\\p{Cf}]+"), " ")?.trim()?.take(100)?.takeIf(String::isNotBlank)
