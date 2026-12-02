package io.github.lucaspihery.apptv.feature.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.lucaspihery.apptv.core.data.live.EpgRepository
import io.github.lucaspihery.apptv.core.data.live.LiveChannel
import io.github.lucaspihery.apptv.core.data.live.Program
import io.github.lucaspihery.apptv.core.data.live.StreamQuality
import io.github.lucaspihery.apptv.core.data.live.VirtualCategories
import io.github.lucaspihery.apptv.core.designsystem.theme.ApptvTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

/**
 * Aperçus des écrans à la taille d'une TV 1080p (960 × 540 dp), rendus sur le PC.
 * Images écrites dans `feature/live/build/previews/`. Données fictives, pas de réseau.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-land-xhdpi")
class ScreenPreviewsTest {
    @get:Rule val compose = createComposeRule()

    private val channels = PreviewFixtures.channels
    private val epg = PreviewFixtures.epg

    @Before
    fun heureDeParis() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
    }

    private val actions = ChannelsActions({}, {}, { 0 }, {}, {}, {}, {}, {}, {})

    private fun state(selected: String? = null, list: List<LiveChannel> = channels, query: String = "") = ChannelsUiState(
        loading = false,
        categories = PreviewFixtures.categories,
        selectedCategoryId = selected,
        channels = list,
        favorites = setOf(channels[0].key, channels[2].key, channels[4].key),
        query = query,
        hasGuide = true,
        qualities = PreviewFixtures.qualities,
    )

    private fun shoot(name: String) = compose.onRoot().captureRoboImage(
        "build/previews/$name.png",
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    )

    @Test
    fun recherche() {
        val found = channels.filter { it.name.contains("o", ignoreCase = true) }.take(4)
        compose.setContent { ApptvTheme { ChannelsScreen(state(SEARCH, found, "o"), epg, actions) } }
        shoot("3-recherche")
    }

    @Test
    fun guide_tv() {
        compose.setContent {
            ApptvTheme {
                GuideScreen(
                    state = guideState(),
                    epg = epg,
                    preview = video,
                    actions = GuideActions({}, {}),
                )
            }
        }
        shoot("4-guide-tv")
    }

    @Test
    fun guide_sans_programmes() {
        // Guide absent pour une partie des chaînes : une seule case discrète par ligne.
        val partial = object : EpgRepository {
            override fun cached(channel: LiveChannel, minCount: Int): List<Program> =
                if ((channel.streamId ?: 0L) % 3L == 0L) epg.cached(channel, minCount).orEmpty() else emptyList()

            override suspend fun programs(channel: LiveChannel, minCount: Int) = cached(channel, minCount)
        }
        compose.setContent {
            ApptvTheme {
                GuideScreen(guideState(), partial, video, GuideActions({}, {}))
            }
        }
        shoot("7-guide-sans-programmes")
    }

    @Test
    fun guide_categories() {
        compose.setContent {
            ApptvTheme {
                GuideScreen(
                    guideState(),
                    epg,
                    video,
                    GuideActions({}, {}),
                    panelAtStart = GuidePanel.CATEGORIES,
                )
            }
        }
        shoot("8-guide-categories")
    }

    @Test
    fun guide_menu() {
        compose.setContent {
            ApptvTheme {
                GuideScreen(
                    guideState(),
                    epg,
                    video,
                    GuideActions({}, {}),
                    panelAtStart = GuidePanel.MENU,
                )
            }
        }
        shoot("9-guide-menu")
    }

    @Test
    fun accueil_sans_chaine_lancee() {
        // Au lancement, avant de choisir une chaîne : pas de cadre vide, les informations à gauche.
        val start = guideState().copy(channel = null, playingIndex = -1, quality = null, categoryId = VirtualCategories.FAVORITES)
        compose.setContent {
            ApptvTheme { GuideScreen(start, epg, { Box(it) }, GuideActions({}, {})) }
        }
        shoot("10-accueil-sans-chaine")
    }

    @Test
    fun mes_chaines_vide() {
        val empty = guideState().copy(channel = null, playingIndex = -1, channels = emptyList(), categoryId = VirtualCategories.FAVORITES)
        compose.setContent {
            ApptvTheme { GuideScreen(empty, epg, { Box(it) }, GuideActions({}, {})) }
        }
        shoot("11-mes-chaines-vide")
    }

    @Test
    fun chaines_indisponibles() {
        val failed = guideState().copy(channel = null, playingIndex = -1, channels = emptyList(), loadError = "Serveur injoignable. OK pour réessayer.")
        compose.setContent {
            ApptvTheme { GuideScreen(failed, epg, { Box(it) }, GuideActions({}, {})) }
        }
        shoot("12-chaines-indisponibles")
    }

    private fun guideState() = PreviewFixtures.guideState()

    /** Mini lecteur : image fictive à la place de la vidéo. */
    private val video: @Composable (Modifier) -> Unit = { FakeVideo(1, it) }

    @Test
    fun bandeau_de_zapping() {
        val channel = channels[1]
        compose.setContent {
            ApptvTheme {
                // Fond gris à la place de la vidéo.
                Box(Modifier.fillMaxSize().background(Color(0xFF2A2F3A)), contentAlignment = Alignment.BottomCenter) {
                    PlayerBanner(
                        PlayerUiState(
                            channel = channel,
                            position = 2,
                            total = 42,
                            buffering = false,
                            programs = epg.cached(channel, 2).orEmpty(),
                            quality = StreamQuality(1080, 50, measured = true),
                        ),
                    )
                }
            }
        }
        shoot("5-bandeau-de-zapping")
    }
}
