package io.github.lucaspihery.apptv.core.data.live

import io.github.lucaspihery.apptv.core.data.crypto.AesGcmCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class CatalogCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private val catalog = LiveCatalog(
        categories = listOf(LiveCategory("1", "Sport"), LiveCategory("2", "Films é")),
        channels = listOf(
            LiveChannel("Sport 1 FHD", 1, "http://logo/1.png", "1", "sport1.fr", 101, null),
            LiveChannel("Film", null, null, "2", null, null, "http://h/live/user/MotDePasse/2.ts"),
            LiveChannel("Sans catégorie", 3, null, null, null, 103, null),
        ),
    )

    @Test
    fun `aller-retour du catalogue`() {
        val cache = CatalogCache(tmp.root.resolve("c.bin"), AesGcmCipher { key })
        cache.write("XTREAM.http://s.tv.alice", catalog)
        assertEquals(catalog, cache.read("XTREAM.http://s.tv.alice"))
    }

    @Test
    fun `autre compte, fichier absent ou abîmé`() {
        val file = tmp.root.resolve("c.bin")
        val cache = CatalogCache(file, AesGcmCipher { key })
        assertNull(cache.read("a"))
        cache.write("a", catalog)
        assertNull(cache.read("b"))
        file.writeBytes(file.readBytes().copyOf(40))
        assertNull(cache.read("a"))
    }

    @Test
    fun `les URL ne sont jamais en clair sur le disque`() {
        val file = tmp.root.resolve("c.bin")
        CatalogCache(file, AesGcmCipher { key }).write("a", catalog)
        assertFalse(file.readText(Charsets.ISO_8859_1).contains("MotDePasse"))
    }

    @Test
    fun `clé du Keystore perdue`() {
        val file = tmp.root.resolve("c.bin")
        CatalogCache(file, AesGcmCipher { key }).write("a", catalog)
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertNull(CatalogCache(file, AesGcmCipher { other }).read("a"))
    }

    @Test
    fun `Mes chaînes dans l'ordre choisi, les autres ensuite`() {
        val keys = catalog.channels.map { it.key }
        val favs = keys.toSet()
        // Aucun ordre enregistré : ordre du catalogue.
        assertEquals(keys, catalog.orderedFavorites(favs, emptyList()).map { it.key })
        // Ordre partiel : la chaîne non classée garde sa place relative, après les autres.
        assertEquals(listOf(keys[2], keys[0], keys[1]), catalog.orderedFavorites(favs, listOf(keys[2], keys[0])).map { it.key })
        // Une clé de l'ordre qui n'est plus favorite est ignorée.
        assertEquals(listOf(keys[1]), catalog.orderedFavorites(setOf(keys[1]), listOf(keys[2], keys[1])).map { it.key })
    }
}
