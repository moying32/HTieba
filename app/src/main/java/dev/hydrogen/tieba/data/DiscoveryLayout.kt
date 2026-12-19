package dev.hydrogen.tieba.data

import android.content.SharedPreferences
import org.json.JSONObject

enum class HomeTab(val title: String) { Feed("刷帖"), Browse("逛吧"), Compose("发帖"), Messages("消息"), Profile("我的") }

internal enum class DiscoveryOption(val key: String, val default: Boolean = false) {
    Recommendation("show_feed_recommendation", true), Following("show_feed_following", true),
    UserLookup("show_feed_uid"), HotEntry("show_feed_hot"), FloatingRefresh("feed_floating_refresh"),
    ForumGrid("followed_forum_grid"), Wallpaper("wallpaper_colors"), ColoredHeader("colored_header"),
}

/** Only global layout options are portable. Forum pins contain account IDs. */
internal data class DiscoveryLayout(
    val navigation: List<HomeTab>,
    val hidden: Set<HomeTab>,
    val options: Map<DiscoveryOption, Boolean>,
) {
    init {
        require(navigation.size == HomeTab.entries.size && navigation.containsAll(HomeTab.entries))
        require(options.keys.containsAll(DiscoveryOption.entries))
        require(options.getValue(DiscoveryOption.Recommendation) || options.getValue(DiscoveryOption.Following))
    }

    fun selectFollowing(current: Boolean): Boolean = !options.getValue(DiscoveryOption.Recommendation) ||
        (current && options.getValue(DiscoveryOption.Following))

    fun preferences(): Map<String, Any> = buildMap {
        put(Order, navigation.joinToString(",") { it.name })
        put(Hidden, hidden.map { it.name }.toSet())
        options.forEach { (option, enabled) -> put(option.key, enabled) }
    }

    fun json(): JSONObject = JSONObject(preferences())

    companion object {
        const val Order = "navigation_order"
        const val Hidden = "hidden_navigation"

        fun load(prefs: SharedPreferences): DiscoveryLayout {
            val saved = prefs.getString(Order, "").orEmpty().split(',').mapNotNull { name ->
                HomeTab.entries.firstOrNull { it.name == name }
            }
            val hidden = prefs.getStringSet(Hidden, emptySet()).orEmpty()
            val flags = DiscoveryOption.entries.associateWith { prefs.getBoolean(it.key, it.default) }.toMutableMap()
            if (!flags.getValue(DiscoveryOption.Following)) flags[DiscoveryOption.Recommendation] = true
            return DiscoveryLayout((saved + HomeTab.entries).distinct(), HomeTab.entries.filter { it.name in hidden }.toSet(), flags)
        }

        fun parse(source: JSONObject): DiscoveryLayout {
            val options = DiscoveryOption.entries.associateWith { source.get(it.key) as Boolean }
            require(source.length() == options.size + 2)
            val order = source.stringField(Order, 128).split(',').map(HomeTab::valueOf)
            val rows = source.getJSONArray(Hidden)
            require(rows.length() <= HomeTab.entries.size)
            val hidden = List(rows.length()) { HomeTab.valueOf(rows.get(it) as String) }.toSet()
            require(hidden.size == rows.length())
            return DiscoveryLayout(order, hidden, options)
        }
    }
}
