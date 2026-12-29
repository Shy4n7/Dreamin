package com.shyan.dreamin.data.model

import androidx.compose.runtime.Immutable

/** The parts of Home, in the order they have until someone moves them. [key] is what gets saved. */
enum class HomeSection(val key: String) {
    Playlists("playlists"),
    TopSongs("top_songs"),
    RecentlyPlayed("recently_played"),
    ForYou("for_you"),
    Trending("trending")
}

/** The order of Home's parts, and which of them are hidden. At least one always stays. */
@Immutable
data class HomeLayout(
    val order: List<HomeSection> = HomeSection.entries,
    val hidden: Set<HomeSection> = emptySet()
) {
    val shown: List<HomeSection> get() = order.filterNot { it in hidden }

    /** The top songs stand next to the first playlist when they come right after the playlists. */
    val hasTopSongsNextToPlaylists: Boolean
        get() = shown.let { parts -> parts.indexOf(HomeSection.TopSongs).let { it > 0 && parts[it - 1] == HomeSection.Playlists } }

    val showsCharts: Boolean get() = HomeSection.ForYou !in hidden || HomeSection.Trending !in hidden

    fun canHide(section: HomeSection): Boolean = section !in hidden && shown.size > 1

    fun hide(section: HomeSection): HomeLayout = if (canHide(section)) copy(hidden = hidden + section) else this

    fun show(section: HomeSection): HomeLayout = copy(hidden = hidden - section)

    /** The order as one line, with a minus in front of what is hidden. */
    fun toSaved(): String = order.joinToString(",") { if (it in hidden) "-${it.key}" else it.key }

    companion object {
        /** A part that Home had until 1.6. It is only in orders that were saved before. */
        private const val JUMP_BACK_IN = "jump_back_in"

        /** Reads [toSaved]. A part that a newer version added goes after the one it follows by default. */
        fun fromSaved(saved: String?): HomeLayout {
            val names = saved.orEmpty().split(",")
            val entries = names.mapNotNull { entry ->
                HomeSection.entries.find { it.key == entry.removePrefix("-") }?.let { it to entry.startsWith("-") }
            }.distinctBy { it.first }
            val order = entries.map { it.first }.toMutableList()
            HomeSection.entries.forEachIndexed { index, section ->
                if (section !in order) {
                    order.add(if (index == 0) 0 else order.indexOf(HomeSection.entries[index - 1]) + 1, section)
                }
            }
            // The last songs came before the top songs by default then. Whoever left them there gets the new order.
            if (names.any { it.removePrefix("-") == JUMP_BACK_IN }) {
                val at = order.indexOf(HomeSection.Playlists)
                val oldOrder = listOf(HomeSection.Playlists, HomeSection.RecentlyPlayed, HomeSection.TopSongs)
                if (order.drop(at).take(oldOrder.size) == oldOrder) {
                    order.remove(HomeSection.TopSongs)
                    order.add(at + 1, HomeSection.TopSongs)
                }
            }
            val hidden = entries.filter { it.second }.map { it.first }.toSet()
            return HomeLayout(order, if (hidden.size < order.size) hidden else emptySet())
        }
    }
}
