package io.github.alexanderwilhelmsenberg.modular.appearance

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.util.TypedValue
import io.github.alexanderwilhelmsenberg.modular.apps.AppKey
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import org.xmlpull.v1.XmlPullParser

internal data class InstalledIconPack(val ref: IconPackRef, val label: String)

/** Support installed ADW, Apex and Nova packs declaring drawable and res/xml/appfilter metadata. */
internal class AndroidIconPacks(context: Context) {
    private val manager = context.applicationContext.packageManager
    private val indices = LruCache<IconPackRef, PackIndex>(4)
    private val indexLock = Any()
    private var indexRevision = 0L

    fun installed(): List<InstalledIconPack> = DISCOVERY_ACTIONS.flatMap { action ->
        @Suppress("DEPRECATION")
        manager.queryIntentActivities(Intent(action), 0).map { it.activityInfo.applicationInfo }
    }.distinctBy { it.packageName }.take(64).mapNotNull { app ->
        val ref = reference(app.packageName) ?: return@mapNotNull null
        if (index(ref) == null) return@mapNotNull null
        InstalledIconPack(ref, manager.getApplicationLabel(app).toString().take(100).ifBlank { app.packageName })
    }.sortedBy { it.label.lowercase() }

    fun names(pack: IconPackRef): List<String> = index(pack)?.drawables.orEmpty()

    fun load(key: AppKey, pack: IconPackRef?, override: StudioIconOverride?, size: Int): Drawable? {
        val icon = (if (override != null) override.icon else pack?.let { selected ->
            val activity = ComponentName(key.packageName, key.activityName).flattenToString()
            index(selected)?.activities?.get(activity)?.let { PackedIconRef(selected, it) }
        }) ?: return null
        return load(icon, size)
    }

    fun load(icon: PackedIconRef, size: Int): Drawable? {
        if (!icon.valid()) return null
        val index = index(icon.pack) ?: return null
        if (icon.drawableName !in index.names) return null
        val resources = index.resources
        val id = resources.getIdentifier(icon.drawableName, "drawable", icon.pack.packageName)
        if (id == 0) return null
        val value = TypedValue()
        resources.getValue(id, value, true)
        if (value.resourceId != id) return null
        return when (value.string?.toString()?.substringAfterLast('.')) {
            "png", "webp", "jpg", "jpeg" -> decodeRaster(resources, id, size)
            "xml" -> resources.getXml(id).use { xml ->
                if (boundedVector(xml)) resources.getDrawable(id, null) else null
            }
            else -> null
        }
    }

    fun invalidate(packageName: String?) = synchronized(indexLock) {
        indexRevision++
        for (ref in indices.snapshot().keys) {
            if (packageName == null || ref.packageName == packageName) indices.remove(ref)
        }
    }

    private fun index(ref: IconPackRef): PackIndex? {
        if (!ref.valid()) return null
        val revision = synchronized(indexLock) {
            indices.get(ref)?.let { return it }
            indexRevision
        }
        if (reference(ref.packageName) != ref) return null
        return runCatching {
            val resources = manager.getResourcesForApplication(ref.packageName)
            val dictionary = resources.getIdentifier("appfilter", "xml", ref.packageName)
            if (dictionary == 0) return null
            val activities = LinkedHashMap<String, String>()
            val names = LinkedHashSet<String>()
            resources.getXml(dictionary).use { xml ->
                var events = 0
                while (xml.next() != XmlPullParser.END_DOCUMENT && ++events <= MAX_XML_EVENTS) {
                    if (xml.eventType != XmlPullParser.START_TAG || xml.name != "item") continue
                    val name = xml.getAttributeValue(null, "drawable") ?: continue
                    if (!iconResourcePattern.matches(name)) continue
                    if (names.size >= MAX_PACK_NAMES && name !in names) continue
                    names += name
                    val raw = xml.getAttributeValue(null, "component") ?: continue
                    if (raw.length > 512 || !raw.startsWith("ComponentInfo{") || !raw.endsWith('}')) continue
                    val component = ComponentName.unflattenFromString(raw.substring(14, raw.length - 1)) ?: continue
                    activities.putIfAbsent(component.flattenToString(), name)
                }
            }
            if (names.isEmpty()) return null
            // The optional standard drawable list also contributes icons with no assigned activity.
            val extras = resources.getIdentifier("drawable", "xml", ref.packageName)
            if (extras != 0) resources.getXml(extras).use { xml ->
                var events = 0
                while (xml.next() != XmlPullParser.END_DOCUMENT && ++events <= MAX_XML_EVENTS) {
                    if (xml.eventType != XmlPullParser.START_TAG || xml.name != "item") continue
                    val name = xml.getAttributeValue(null, "drawable") ?: continue
                    if (names.size < MAX_PACK_NAMES && iconResourcePattern.matches(name)) names += name
                }
            }
            val loaded = PackIndex(resources, activities, names, names.sorted())
            synchronized(indexLock) { if (revision == indexRevision) indices.put(ref, loaded) }
            loaded
        }.getOrNull()
    }

    private fun decodeRaster(resources: Resources, id: Int, size: Int): Drawable? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resources.openRawResource(id).use { BitmapFactory.decodeStream(LimitedIconStream(it), null, bounds) }
        if (bounds.outWidth !in 1..MAX_RASTER_SIDE || bounds.outHeight !in 1..MAX_RASTER_SIDE) return null
        var sample = 1
        val target = size.coerceIn(32, 256)
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > target * 2) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inScaled = false }
        return resources.openRawResource(id).use { stream ->
            BitmapFactory.decodeStream(LimitedIconStream(stream), null, options)?.let { BitmapDrawable(resources, it) }
        }
    }

    /** Avoid external styles, arbitrary drawables and expensive or deep vector path hierarchies. */
    private fun boundedVector(xml: XmlPullParser): Boolean {
        if (xml.nextTag() != XmlPullParser.START_TAG || xml.name != "vector") return false
        var attributes = 0
        var events = 0
        do {
            if (++events > 512 || xml.depth > 12) return false
            if (xml.eventType != XmlPullParser.START_TAG) continue
            if (xml.name !in VECTOR_TAGS || xml.attributeCount > 32) return false
            for (index in 0 until xml.attributeCount) {
                val value = xml.getAttributeValue(index)
                attributes += value.length
                if (attributes > 32_768 || value.startsWith('@') || value.startsWith('?')) return false
            }
        } while (xml.next() != XmlPullParser.END_DOCUMENT)
        return true
    }

    private class LimitedIconStream(input: InputStream) : FilterInputStream(input) {
        private var left = 16 * 1024 * 1024

        override fun read(): Int {
            if (left == 0) return -1
            return super.read().also { if (it != -1) left-- }
        }

        override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
            if (left == 0 && count > 0) return -1
            return super.read(buffer, offset, minOf(count, left)).also { if (it > 0) left -= it }
        }

        override fun skip(count: Long): Long =
            super.skip(count.coerceIn(0, left.toLong())).also { left -= it.toInt() }
    }

    @Suppress("DEPRECATION")
    private fun reference(packageName: String): IconPackRef? = runCatching {
        val info = manager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signatures = info.signingInfo?.apkContentsSigners.orEmpty()
        val hashes = signatures.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
        }.distinct().sorted()
        IconPackRef(packageName, hashes).takeIf { it.valid() }
    }.getOrNull()

    private data class PackIndex(val resources: Resources, val activities: Map<String, String>, val names: Set<String>,
        val drawables: List<String>)

    private companion object {
        const val MAX_XML_EVENTS = 20_000
        const val MAX_PACK_NAMES = 4_096
        const val MAX_RASTER_SIDE = 8_192
        val VECTOR_TAGS = setOf("vector", "group", "path", "clip-path")
        val DISCOVERY_ACTIONS = listOf("org.adw.launcher.THEMES", "com.anddoes.launcher.THEME",
            "com.teslacoilsw.launcher.THEME", "com.novalauncher.THEME")
    }
}
