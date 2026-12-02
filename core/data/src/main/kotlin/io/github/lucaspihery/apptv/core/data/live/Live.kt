package io.github.lucaspihery.apptv.core.data.live

data class LiveCategory(val id: String, val name: String)

/**
 * Chaîne du direct. Aucun identifiant ici, sauf pour M3U où l'URL de la playlist est
 * la seule source du flux : [url] est alors masquée par `toString`.
 */
data class LiveChannel(
    val name: String,
    val number: Long?,
    val logo: String?,
    val categoryId: String?,
    val epgId: String?,
    /** Xtream : identifiant du flux. */
    val streamId: Long?,
    /** M3U : URL du flux, à ne jamais journaliser. */
    val url: String?,
) {
    /** Identifiant stable (favoris, cache du guide), sans secret. */
    val key: String
        get() = streamId?.let { "x$it" } ?: "m${url.hashCode()}:$name"

    override fun toString(): String =
        "LiveChannel(name=$name, number=$number, categoryId=$categoryId, streamId=$streamId, " +
            "url=${if (url == null) "null" else "***"})"
}

/** Programme du guide. Début et fin en secondes Unix. */
data class Program(val title: String, val description: String?, val start: Long, val end: Long) {
    fun isOnAir(nowSeconds: Long): Boolean = nowSeconds in start until end

    /** Avancement 0..1 du programme. */
    fun progress(nowSeconds: Long): Float =
        if (end <= start) 0f else ((nowSeconds - start).toFloat() / (end - start)).coerceIn(0f, 1f)
}

/** Catégories virtuelles de la colonne de gauche. */
object VirtualCategories {
    /** « Mes chaînes » : les favoris. */
    const val FAVORITES = "@fav"

    /** « Historique » : chaînes regardées, la plus récente en premier. */
    const val HISTORY = "@hist"
}

data class LiveCatalog(val categories: List<LiveCategory>, val channels: List<LiveChannel>) {
    /** Chaînes d'une catégorie, ou toutes si [categoryId] vaut `null`. */
    fun channelsOf(categoryId: String?): List<LiveChannel> =
        if (categoryId == null) channels else channels.filter { it.categoryId == categoryId }

    /**
     * Liste de zapping : une catégorie, toutes les chaînes, les favoris ou l'historique.
     * Favoris dans l'ordre choisi ([favoriteOrder]), ceux qui n'y sont pas ensuite, dans l'ordre du catalogue.
     */
    fun playlist(
        categoryId: String?,
        favorites: Set<String>,
        history: List<String> = emptyList(),
        favoriteOrder: List<String> = emptyList(),
    ): List<LiveChannel> =
        when (categoryId) {
            VirtualCategories.FAVORITES -> orderedFavorites(favorites, favoriteOrder)
            VirtualCategories.HISTORY -> historyChannels(history)
            else -> channelsOf(categoryId)
        }

    /** Favoris : d'abord dans l'ordre choisi, puis les autres dans l'ordre du catalogue. */
    fun orderedFavorites(favorites: Set<String>, order: List<String>): List<LiveChannel> {
        if (favorites.isEmpty()) return emptyList()
        val inCatalog = channels.filter { it.key in favorites }
        if (order.isEmpty()) return inCatalog
        val rank = HashMap<String, Int>(order.size * 2)
        order.forEachIndexed { i, k -> rank.putIfAbsent(k, i) }
        // Tri stable : à rang égal (absents de l'ordre), l'ordre du catalogue est gardé.
        return inCatalog.sortedBy { rank[it.key] ?: Int.MAX_VALUE }
    }

    /** Chaînes de l'historique dans son ordre ; celles disparues du catalogue sont ignorées. */
    fun historyChannels(history: List<String>): List<LiveChannel> {
        if (history.isEmpty()) return emptyList()
        val byKey = HashMap<String, LiveChannel>(history.size * 2)
        val wanted = history.toHashSet()
        for (c in channels) if (c.key in wanted) byKey.putIfAbsent(c.key, c)
        return history.mapNotNull { byKey[it] }
    }
}
