package io.github.lucaspihery.apptv.feature.live

import androidx.annotation.OptIn
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(UnstableApi::class)
class VideoDisplayTest {
    private val uhd60 = DisplayModeInfo(1, 3840, 2160, 60f)
    private val uhd50 = DisplayModeInfo(2, 3840, 2160, 50f)
    private val uhd24 = DisplayModeInfo(3, 3840, 2160, 24f)
    private val fhd50 = DisplayModeInfo(4, 1920, 1080, 50f)
    private val modes = listOf(uhd60, uhd50, uhd24, fhd50)

    @Test
    fun `une chaîne à 50 ou 25 images par seconde passe l'écran à 50 Hz`() {
        assertEquals(uhd50, pickDisplayMode(modes, uhd60, 50f))
        assertEquals(uhd50, pickDisplayMode(modes, uhd60, 25f))
    }

    @Test
    fun `un film à 23,976 images par seconde passe l'écran à 24 Hz`() {
        assertEquals(uhd24, pickDisplayMode(modes, uhd60, 23.976f))
    }

    @Test
    fun `rien ne change si la fréquence convient déjà`() {
        assertNull(pickDisplayMode(modes, uhd60, 30f))
        assertNull(pickDisplayMode(modes, uhd60, 59.94f))
        assertNull(pickDisplayMode(modes, uhd50, 25f))
    }

    @Test
    fun `jamais de changement de définition ni de mode inexistant`() {
        // 50 Hz n'existe qu'en 1080p : on reste en 4K à 60 Hz.
        assertNull(pickDisplayMode(listOf(uhd60, fhd50), uhd60, 50f))
        assertNull(pickDisplayMode(modes, uhd60, Float.NaN))
    }

    @Test
    fun `à égalité, la fréquence la plus haute`() {
        val uhd100 = DisplayModeInfo(5, 3840, 2160, 100f)
        assertEquals(uhd100, pickDisplayMode(modes + uhd100, uhd60, 50f))
    }

    @Test
    fun `la vidéo garde ses proportions dans l'écran`() {
        assertEquals(1920 to 1080, fitSize(1920, 1080, 16f / 9f))
        assertEquals(1440 to 1080, fitSize(1920, 1080, 4f / 3f))
        assertEquals(1920 to 800, fitSize(1920, 1080, 2.4f))
        assertEquals(1920 to 1080, fitSize(1920, 1080, 0f))
    }

    @Test
    fun `proportions de l'image, pixels non carrés compris`() {
        assertEquals(16f / 9f, displayAspect(VideoSize(1920, 1080)), 0.001f)
        assertEquals(16f / 9f, displayAspect(VideoSize(1440, 1080, 4f / 3f)), 0.001f)
        assertEquals(16f / 9f, displayAspect(VideoSize(720, 576, 64f / 45f)), 0.001f)
        // SD sans forme de pixel : plein écran comme avant.
        assertEquals(0f, displayAspect(VideoSize(720, 576)), 0f)
        assertEquals(0f, displayAspect(VideoSize(0, 0)), 0f)
    }
}
