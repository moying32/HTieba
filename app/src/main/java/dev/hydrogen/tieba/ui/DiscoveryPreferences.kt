package dev.hydrogen.tieba.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.DiscoveryLayout
import dev.hydrogen.tieba.data.DiscoveryOption
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

internal class DiscoveryPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("reading", Context.MODE_PRIVATE)
    var layout by mutableStateOf(DiscoveryLayout.load(prefs))
        private set
    val navigation get() = layout.navigation
    val hidden get() = layout.hidden
    val visibleTabs get() = navigation.filterNot { it in hidden }
    var recommendation by option(DiscoveryOption.Recommendation)
    var following by option(DiscoveryOption.Following)
    var userLookup by option(DiscoveryOption.UserLookup)
    var hotEntry by option(DiscoveryOption.HotEntry)
    var floatingRefresh by option(DiscoveryOption.FloatingRefresh)
    var forumGrid by option(DiscoveryOption.ForumGrid)
    var wallpaper by option(DiscoveryOption.Wallpaper)
    var coloredHeader by option(DiscoveryOption.ColoredHeader)
    private var pins by mutableStateOf(prefs.getStringSet("pinned_followed_forums", emptySet()).orEmpty().toSet())

    private fun option(option: DiscoveryOption) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = layout.options.getValue(option)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            // Two rapid taps can arrive before the other switch has recomposed as disabled.
            if (!value && ((option == DiscoveryOption.Following && !layout.options.getValue(DiscoveryOption.Recommendation)) ||
                    (option == DiscoveryOption.Recommendation && !layout.options.getValue(DiscoveryOption.Following)))) return
            layout = layout.copy(options = layout.options + (option to value))
            prefs.edit().putBoolean(option.key, value).apply()
        }
    }

    fun setVisible(tab: HomeTab, visible: Boolean) {
        layout = layout.copy(hidden = if (visible) hidden - tab else hidden + tab)
        prefs.edit().putStringSet(DiscoveryLayout.Hidden, hidden.map { it.name }.toSet()).apply()
    }

    fun move(tab: HomeTab, offset: Int) {
        val index = navigation.indexOf(tab)
        val destination = index + offset
        if (destination !in navigation.indices) return
        layout = layout.copy(navigation = navigation.toMutableList().apply { removeAt(index); add(destination, tab) })
        prefs.edit().putString(DiscoveryLayout.Order, navigation.joinToString(",") { it.name }).apply()
    }

    fun togglePin(owner: String, name: String) {
        val key = "$owner:$name"
        pins = if (key in pins) pins - key else pins + key
        prefs.edit().putStringSet("pinned_followed_forums", pins).apply()
    }

    fun pinned(owner: String, name: String) = "$owner:$name" in pins
}

@Composable
internal fun DiscoveryPreferenceRows(model: TiebaViewModel) {
    val preferences = model.discoveryPreferences
    SectionLabel("底栏项目")
    preferences.navigation.forEachIndexed { index, tab ->
        PreferenceSwitch(tab.title, "显示在底栏", tab !in preferences.hidden) { preferences.setVisible(tab, it) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.End) {
            BubbleTextButton(onClick = { preferences.move(tab, -1) }, enabled = index > 0) { Text("${tab.title}前移") }
            BubbleTextButton(onClick = { preferences.move(tab, 1) }, enabled = index < preferences.navigation.lastIndex) { Text("${tab.title}后移") }
        }
    }
    SectionLabel("动态页")
    PreferenceSwitch("推荐入口", "在动态页显示推荐内容", preferences.recommendation, preferences.following) {
        preferences.recommendation = it
        if (!it && !model.followingSelected) model.selectFeed(true)
    }
    PreferenceSwitch("关注入口", "在动态页显示关注吧帖子", preferences.following, preferences.recommendation) {
        preferences.following = it
        if (!it && model.followingSelected) model.selectFeed(false)
    }
    PreferenceSwitch("按 UID 查人", "在动态页加入查人入口", preferences.userLookup) { preferences.userLookup = it }
    PreferenceSwitch("热榜入口", "在动态页顶部显示热门快捷入口", preferences.hotEntry) { preferences.hotEntry = it }
    PreferenceSwitch("悬浮刷新", "在动态页右下角显示刷新按钮", preferences.floatingRefresh) { preferences.floatingRefresh = it }
}
