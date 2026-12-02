package io.github.lucaspihery.apptv.feature.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import io.github.lucaspihery.apptv.core.data.live.EpgRepository
import io.github.lucaspihery.apptv.core.data.live.LiveChannel
import io.github.lucaspihery.apptv.core.data.live.Program
import io.github.lucaspihery.apptv.core.data.live.StreamQuality
import io.github.lucaspihery.apptv.core.data.live.VirtualCategories

/**
 * Données fictives des aperçus (captures et GIF du README) : chaînes, programmes, catégories.
 * Aucune donnée réelle, pas de réseau.
 */
internal object PreviewFixtures {
    val now = System.currentTimeMillis() / 1000
    private val slot = now / 1800 * 1800

    private val names = listOf(
        "France Info", "Arte HD", "Sport Live 1 FHD", "Cinéma Premier 4K", "Documentaires",
        "Musique Hits", "Jeunesse SD", "Météo", "Séries Plus", "Histoire", "Cuisine TV", "Voyage",
    )
    val channels = names.mapIndexed { i, n -> LiveChannel(n, i + 1L, null, "c", null, 100L + i, null) }

    private val titles = listOf(
        "Journal", "Le grand débat", "Match en direct", "Film : La traversée", "Planète océans",
        "Top 50", "Dessins animés", "Bulletin météo", "Épisode 4", "Les grandes batailles", "Recettes du soir", "Carnets de route",
    )

    val epg = object : EpgRepository {
        override fun cached(channel: LiveChannel, minCount: Int): List<Program> {
            val i = (channel.streamId ?: 100L).toInt() - 100
            val offset = (i * 7 % 5) * 600L
            return (0 until 8).map { k ->
                val start = slot - 1800 + offset + k * 2700L
                Program(
                    title = if (k == 0) titles[i % titles.size] else "${titles[(i + k) % titles.size]} (${k + 1})",
                    description = "Résumé du programme : présentation, invités et reportages.",
                    start = start,
                    end = start + 2700L,
                )
            }
        }

        override suspend fun programs(channel: LiveChannel, minCount: Int) = cached(channel, minCount)
    }

    val categories = listOf(
        CategoryItem(VirtualCategories.FAVORITES, FAVORITES_NAME, 3),
        CategoryItem(null, ALL, 28_844),
        CategoryItem("c", "France | TNT", 42),
        CategoryItem("s", "Sport", 116),
        CategoryItem("m", "Cinéma", 230),
        CategoryItem("d", "Documentaires", 58),
        CategoryItem("k", "Jeunesse", 31),
    )

    val favorites = setOf(channels[0].key, channels[2].key)

    /** Qualités « vues par le lecteur » ; les autres pastilles viennent du nom. */
    val qualities = mapOf(
        channels[0].key to StreamQuality(1080, 50, measured = true),
        channels[1].key to StreamQuality(1080, 50, measured = true),
        channels[2].key to StreamQuality(1080, 50, measured = true),
        channels[3].key to StreamQuality(2160, 24, measured = true),
        channels[4].key to StreamQuality(720, 25, measured = true),
    )

    /** Écran principal : Arte HD en lecture dans le mini lecteur, catégorie France | TNT. */
    fun guideState() = PlayerUiState(
        channel = channels[1],
        position = 2,
        total = channels.size,
        buffering = false,
        quality = qualities[channels[1].key],
        channels = channels,
        playingIndex = 1,
        favorites = favorites,
        ready = true,
        categories = categories.filter { it.id != null },
        categoryId = "c",
    )
}

/**
 * Image fictive à la place de la vidéo (pas d'ExoPlayer sur le PC) : un dégradé dont la teinte
 * dépend de la chaîne, pour que le changement de chaîne se voie.
 */
@Composable
internal fun FakeVideo(index: Int, modifier: Modifier) {
    val hue = (200f + index * 47f) % 360f
    Box(
        modifier.background(
            Brush.linearGradient(
                listOf(
                    Color.hsv(hue, 0.55f, 0.75f),
                    Color.hsv((hue + 40f) % 360f, 0.6f, 0.35f),
                    Color.hsv((hue + 80f) % 360f, 0.5f, 0.15f),
                ),
            ),
        ),
    )
}
