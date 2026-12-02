package io.github.lucaspihery.apptv.feature.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.lucaspihery.apptv.core.data.live.VirtualCategories
import io.github.lucaspihery.apptv.core.designsystem.theme.ApptvTheme
import kotlinx.coroutines.delay
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.TimeZone

/**
 * Animations de l'écran principal, pilotées à la télécommande (touches simulées), image par
 * image : l'horloge de Compose est arrêtée et avancée de [FRAME_MS] entre deux captures.
 * Les images sont écrites dans `build/previews/frames/<nom>/` ; la CI (workflow « Aperçus »)
 * les assemble en GIF pour le README. Données fictives, pas de réseau, pas de vidéo.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-land-xhdpi")
class ScreenAnimationsTest {
    @get:Rule val compose = createComposeRule()

    @Before
    fun heureDeParis() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
    }

    /** Enregistre les images d'une animation. */
    private inner class Recorder(private val name: String) {
        private var frame = 0

        /** Laisse passer [ms] millisecondes en capturant chaque image. */
        fun play(ms: Long) {
            repeat((ms / FRAME_MS).toInt().coerceAtLeast(1)) {
                compose.mainClock.advanceTimeBy(FRAME_MS)
                shot()
            }
        }

        /** Appui bref sur une touche, puis [then] millisecondes d'animation. */
        fun press(key: Key, then: Long = STEP_MS) {
            compose.onRoot().performKeyInput { pressKey(key) }
            play(then)
        }

        private fun shot() {
            compose.onRoot().captureRoboImage(
                String.format(Locale.ROOT, "build/previews/frames/%s/%04d.png", name, frame++),
                roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
            )
        }
    }

    /**
     * Écran principal avec un état qui réagit comme l'appli : OK lance la chaîne dans le mini
     * lecteur (chargement avec logo, puis image), les catégories changent la liste.
     */
    @Composable
    private fun LiveGuide() {
        var state by remember { mutableStateOf(PreviewFixtures.guideState()) }
        LaunchedEffect(state.playingIndex) {
            if (!state.buffering) return@LaunchedEffect
            delay(TUNING_MS)
            state = state.copy(buffering = false, quality = PreviewFixtures.qualities[state.channel?.key])
        }
        ApptvTheme {
            GuideScreen(
                state = state,
                epg = PreviewFixtures.epg,
                // La chaîne en lecture continue même si elle n'est pas dans la liste affichée.
                preview = { m -> state.channel?.let { FakeVideo(PreviewFixtures.channels.indexOf(it), m) } },
                actions = GuideActions(
                    select = { i ->
                        if (i != state.playingIndex) {
                            val channel = state.channels[i]
                            state = state.copy(channel = channel, playingIndex = i, position = i + 1, buffering = true, quality = null)
                        }
                    },
                    toggleFavorite = { c ->
                        state = state.copy(favorites = if (c.key in state.favorites) state.favorites - c.key else state.favorites + c.key)
                    },
                    selectCategory = { id ->
                        // Une autre liste pour chaque catégorie (ordre différent), comme le vrai catalogue.
                        val all = PreviewFixtures.channels
                        val list = when (id) {
                            VirtualCategories.FAVORITES -> all.filter { it.key in state.favorites }
                            "c" -> all
                            else -> all.shuffled(kotlin.random.Random(id.hashCode())).take(8)
                        }
                        state = state.copy(categoryId = id, channels = list, playingIndex = list.indexOfFirst { it.key == state.channel?.key })
                    },
                ),
            )
        }
    }

    private fun record(name: String, block: Recorder.() -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { LiveGuide() }
        // Premier affichage et focus sur la chaîne en lecture.
        compose.mainClock.advanceTimeBy(600)
        Recorder(name).apply {
            play(HOLD_MS)
            block()
            play(HOLD_MS)
        }
    }

    /** Haut / bas entre les chaînes, gauche / droite entre les programmes (curseur qui glisse). */
    @Test
    fun navigation_dans_le_guide() = record("guide-navigation") {
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        press(Key.DirectionUp)
    }

    /** Gauche au premier programme : les catégories glissent, puis le menu. */
    @Test
    fun panneaux_categories_et_menu() = record("panneaux") {
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        press(Key.DirectionDown, then = 900)
        press(Key.DirectionLeft)
        press(Key.DirectionRight)
        press(Key.DirectionRight, then = 600)
    }

    /** OK sur une chaîne : chargement avec le logo dans le mini lecteur, puis l'image. */
    @Test
    fun apercu_dans_le_mini_lecteur() = record("apercu-zapping") {
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter, then = TUNING_MS + 600)
        press(Key.DirectionDown)
        press(Key.DirectionCenter, then = TUNING_MS + 600)
    }

    /** OK sur un programme à venir : sa fiche glisse, retour la referme. */
    @Test
    fun fiche_programme() = record("fiche-programme") {
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter, then = 1_600)
        press(Key.Back, then = 600)
    }

    private companion object {
        /** 25 images par seconde. */
        const val FRAME_MS = 40L
        const val STEP_MS = 480L
        const val HOLD_MS = 800L
        const val TUNING_MS = 900L
    }
}
