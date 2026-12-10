package io.github.alexanderwilhelmsenberg.modular.appearance

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeStudioTest {
    private val pack = IconPackRef("example.modular.icons", listOf("a".repeat(64)))
    private val preset = ThemePreset("Violet night", "amoled", ThemeStyle(
        accent = StudioAccent.VIOLET, wallpaperAccent = true, clock = StudioClock.COMPACT,
        text = StudioText.SERIF, iconPack = pack,
    ), showAppIcons = false, systemWallpaper = true, wallpaperDimming = 50)

    @Test fun roundTripsDataOnlyPreset() {
        val encoded = ThemePresetCodec.encode(preset)
        assertEquals(preset, ThemePresetCodec.read(ByteArrayInputStream(encoded.encodeToByteArray())))
        assertTrue("example.modular.icons" in encoded)
        assertFalse("file://" in encoded)
    }

    @Test fun rejectsUnsafeUnboundedOrUnsupportedImport() {
        val encoded = ThemePresetCodec.encode(preset)
        assertThrows(IllegalArgumentException::class.java) {
            ThemePresetCodec.decode(encoded.replace("\"version\":1", "\"version\":2"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ThemePresetCodec.decode(encoded.replace("amoled", "content://other/theme"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ThemePresetCodec.read(ByteArrayInputStream(ByteArray(16_385)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ThemePresetCodec.decode("[".repeat(9) + "]".repeat(9))
        }
    }

    @Test fun identifiesExactPackAndResourceAndBoundsPresetCollection() {
        assertTrue(PackedIconRef(pack, "camera_dark").valid())
        assertFalse(PackedIconRef(pack, "drawable/another").valid())
        assertFalse(pack.copy(signingDigests = emptyList()).valid())
        assertFalse(ThemeStudioBackup(presets = List(2) {
            SavedThemePreset("f419a5a9-4f3e-4ece-9354-b8b21616a6ae", preset)
        }).valid())
    }
}
