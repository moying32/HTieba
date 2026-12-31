package dev.hydrogen.tieba.data

import java.io.InputStream
import java.nio.ByteBuffer
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Bound bytes and nesting before invoking the platform JSON parser. */
internal fun InputStream.backupBytes(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val size = read(buffer)
        if (size < 0) break
        require(size > 0 && output.size() + size <= limit) { "文件过大或无法读取" }
        output.write(buffer, 0, size)
    }
    return output.toByteArray()
}

internal fun backupJson(bytes: ByteArray, maxDepth: Int = 8): JSONObject {
    val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    var quoted = false
    var escaped = false
    val stack = ArrayDeque<Char>()
    for (char in text) {
        if (quoted) {
            when {
                escaped -> escaped = false
                char == '\\' -> escaped = true
                char == '"' -> quoted = false
                else -> require(char.code >= 32)
            }
        } else when (char) {
            '"' -> quoted = true
            '{', '[' -> {
                require(stack.size < maxDepth)
                stack.addLast(if (char == '{') '}' else ']')
            }
            '}', ']' -> require(stack.removeLastOrNull() == char)
            '\'', '/', '#', '\u0000' -> error("无效文件")
        }
    }
    require(!quoted && stack.isEmpty())
    val parser = JSONTokener(text)
    val root = parser.nextValue() as JSONObject
    require(parser.nextClean() == '\u0000')
    return root
}

internal fun JSONObject.onlyKeys(vararg names: String) = require(keys().asSequence().all { it in names })
internal fun JSONObject.stringField(key: String, max: Int) = (get(key) as String).also { require(it.length <= max) }
internal fun JSONObject.rows(key: String, max: Int): List<JSONObject> {
    val array = getJSONArray(key)
    require(array.length() <= max)
    return List(array.length()) { array.getJSONObject(it) }
}

internal val MotionSpeedRange = .1f..2f
internal fun normalizedMotionSpeed(value: Float) =
    if (value.isFinite()) value.coerceIn(MotionSpeedRange) else 1f

internal data class AppearanceBackup(
    val values: Map<String, Any>,
    val themes: List<ThemePack>,
    val active: String?,
    val accents: Map<String, String>,
    val layout: DiscoveryLayout? = null,
) {
    fun preferenceChanges(): Map<String, Any?> = buildMap {
        put("navigation_fade_transparency", null)
        putAll(this@AppearanceBackup.values)
        put("custom_theme", active)
        accents.forEach { (id, value) -> put("theme_accent:$id", value) }
        layout?.let { putAll(it.preferences()) }
    }

    val styleName: String get() = themes.firstOrNull { it.id == active }?.name
        ?: VisualStyle.valueOf(values.getValue("visual_style") as String).label

    fun additions(existing: List<ThemePack>): List<ThemePack> {
        val local = existing.associateBy { it.id }
        require(themes.none { local[it.id] != null && local[it.id] != it }) { "同名标识的主题内容不同，请先检查本机主题" }
        return themes.filterNot { it.id in local }.also { require(it.size + existing.size <= 20) { "自制主题数量将超过 20 个" } }
    }
}

/** Never enumerate SharedPreferences for settings. Only the keys below can enter a file or a restore edit. */
internal object AppearanceCodec {
    private const val Format = "dev.hydrogen.tieba.appearance"
    private const val Limit = 1024 * 1024
    private val flags = setOf("large_text", "rich_effects", "navigation_fade_enabled", "reduce_motion",
        "auto_hide_navigation", "show_decorative_badges")
    private val colors = VisualStyle.entries.map { it.accentPreferenceKey }
    private val color = Regex("[0-9a-fA-F]{6}")
    private val optional = setOf("motion_speed", "navigation_fade_transparency", "app_font_chinese", "app_font_latin")
    private val required = flags + colors + setOf("theme", "visual_style", "glass_palette", "glass_transparency",
        "text_scale", "interface_scale", "image_quality", "feed_image_quality", "recommendation_lines", "recommendation_media_percent")

    fun encode(data: AppearanceBackup): ByteArray {
        val result = JSONObject().put("format", Format).put("version", if (data.layout == null) 1 else 2)
            .put("layout", data.layout?.json()).put("settings", JSONObject(data.values))
            .put("themes", JSONArray().apply { data.themes.forEach { put(ThemePackCodec.json(it)) } })
            .put("active", data.active).put("accents", JSONObject(data.accents))
            .toString().toByteArray()
        read(result.inputStream())
        return result
    }

    fun read(input: InputStream): AppearanceBackup {
        val root = backupJson(input.backupBytes(Limit))
        root.onlyKeys("format", "version", "settings", "themes", "active", "accents", "layout")
        require(root.get("format") == Format)
        val layout = when (root.get("version")) {
            1 -> { require(!root.has("layout")); null }
            2 -> DiscoveryLayout.parse(root.getJSONObject("layout"))
            else -> error("不支持的设置版本")
        }
        val settings = root.getJSONObject("settings")
        val keys = settings.keys().asSequence().toSet()
        // v1 predates Pixel. Missing theme colors must not overwrite local customizations.
        val missing = required - keys
        require(missing.isEmpty() || (layout == null && missing == setOf(VisualStyle.Pixel.accentPreferenceKey) &&
            settings.get("visual_style") != VisualStyle.Pixel.name))
        require((keys - required).all { it in optional })
        val values = keys.associateWith { key ->
            val value = settings.get(key)
            when (key) {
                in flags -> value as Boolean
                in colors -> (value as String).also { require(color.matches(it)) }
                "theme" -> ThemeMode.valueOf(value as String).name
                "visual_style" -> VisualStyle.valueOf(value as String).name
                "glass_palette" -> GlassPalette.valueOf(value as String).name
                "image_quality", "feed_image_quality" -> ImageQuality.valueOf(value as String).name
                "app_font_chinese", "app_font_latin" -> AppFont.valueOf(value as String).name
                "recommendation_lines" -> (value as Int).also { require(it in 2..6) }
                "recommendation_media_percent" -> (value as Int).also { require(it in 50..100) }
                "motion_speed" -> (value as Number).toFloat().also { require(it in MotionSpeedRange) }
                "text_scale", "interface_scale" -> (value as Number).toFloat().also { require(it in .5f..1.5f) }
                "glass_transparency", "navigation_fade_transparency" -> (value as Number).toFloat().also { require(it in 0f..1f) }
                else -> error("未知设置")
            }
        }
        val packs = root.rows("themes", 20).map(ThemePackCodec::parse)
        val ids = packs.map { it.id }.toSet()
        require(ids.size == packs.size)
        val active = if (root.has("active")) root.get("active") as String else null
        require(active == null || active in ids)
        val accents = root.getJSONObject("accents")
        require(accents.keys().asSequence().toSet() == ids)
        return AppearanceBackup(values, packs, active, ids.associateWith { id ->
            (accents.get(id) as String).also { require(color.matches(it)) }
        }, layout)
    }
}
