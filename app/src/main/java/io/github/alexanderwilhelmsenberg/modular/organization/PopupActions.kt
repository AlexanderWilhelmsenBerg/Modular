package io.github.alexanderwilhelmsenberg.modular.organization

import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface PopupOwner {
    @Serializable @SerialName("app")
    data class App(val key: AppKey) : PopupOwner
    @Serializable @SerialName("folder")
    data class Folder(val id: String) : PopupOwner
}

@Serializable
data class LauncherShortcut(val app: AppKey, val id: String, val lastLabel: String)

@Serializable
sealed interface PopupItem {
    @Serializable @SerialName("app")
    data class App(val key: AppKey) : PopupItem
    @Serializable @SerialName("shortcut")
    data class Shortcut(val value: LauncherShortcut) : PopupItem
}

@Serializable
data class LauncherPopup(val owner: PopupOwner, val items: List<PopupItem>) {
    companion object {
        const val MAX_SAVED = 128
        const val MAX_ITEMS = 24
    }
}

@Serializable
sealed interface QuickAction {
    @Serializable @SerialName("item")
    data class Item(val item: PopupItem) : QuickAction
    @Serializable @SerialName("popup")
    data class Popup(val owner: PopupOwner) : QuickAction
    @Serializable @SerialName("module")
    data class Module(val placementId: String) : QuickAction
}
