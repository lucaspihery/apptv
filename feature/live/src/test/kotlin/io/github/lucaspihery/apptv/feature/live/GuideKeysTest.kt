package io.github.lucaspihery.apptv.feature.live

import io.github.lucaspihery.apptv.core.data.live.LiveChannel
import org.junit.Assert.assertEquals
import org.junit.Test

class GuideKeysTest {
    private fun xtream(id: Long) = LiveChannel("Chaîne $id", null, null, null, null, id, null)

    @Test
    fun `les clés suivent les chaînes`() {
        assertEquals(listOf("x1", "x2", "x3"), uniqueKeys(listOf(xtream(1), xtream(2), xtream(3))))
    }

    @Test
    fun `une chaîne répétée reçoit une clé distincte`() {
        val keys = uniqueKeys(listOf(xtream(1), xtream(2), xtream(1), xtream(1)))
        assertEquals(listOf("x1", "x2", "x1#2", "x1#3"), keys)
        assertEquals(keys.size, keys.toSet().size)
    }
}
