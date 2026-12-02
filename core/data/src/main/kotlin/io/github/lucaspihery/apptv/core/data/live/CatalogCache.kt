package io.github.lucaspihery.apptv.core.data.live

import io.github.lucaspihery.apptv.core.data.crypto.SecretCipher
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

/**
 * Catalogue du direct enregistré sur la TV, pour ouvrir l'appli sans attendre le serveur.
 *
 * Un fichier binaire compressé, lu d'un bloc (30 000 chaînes : quelques Mo, lus en une
 * fraction de seconde), plutôt qu'une base : on relit toujours le catalogue entier.
 *
 * Chiffré, car les chaînes d'une playlist M3U portent leur URL, souvent avec les
 * identifiants : AES-256-GCM avec une clé tirée à chaque écriture, elle-même chiffrée par la
 * clé d'Android Keystore ([SecretCipher]). Le gros du travail reste en mémoire (rapide), une
 * seule petite opération passe par le Keystore.
 *
 * Fichier : `MAGIC` · jeton de la clé · IV · données chiffrées (catalogue compressé).
 */
class CatalogCache(private val file: File, private val cipher: SecretCipher) {

    /** Catalogue enregistré pour [accountId], ou `null` (absent, autre compte, illisible). */
    fun read(accountId: String): LiveCatalog? = try {
        if (!file.isFile) {
            null
        } else {
            DataInputStream(file.inputStream().buffered()).use { input ->
                if (input.readInt() != MAGIC) return null
                val token = input.readUTF()
                val key = cipher.decrypt(token)?.let { Base64.decode(it) } ?: return null
                val iv = ByteArray(IV_SIZE).also { input.readFully(it) }
                val sealed = input.readBytes()
                val aes = Cipher.getInstance(TRANSFORMATION)
                aes.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
                val plain = aes.doFinal(sealed)
                DataInputStream(GZIPInputStream(ByteArrayInputStream(plain)).buffered()).use { decode(it, accountId) }
            }
        }
    } catch (_: IOException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Remplace le catalogue enregistré. Écriture dans un fichier temporaire puis renommage. */
    fun write(accountId: String, catalog: LiveCatalog) {
        try {
            val bytes = ByteArrayOutputStream(catalog.channels.size * 64)
            DataOutputStream(GZIPOutputStream(bytes).buffered()).use { encode(it, accountId, catalog) }
            val key = ByteArray(KEY_SIZE).also { random.nextBytes(it) }
            val aes = Cipher.getInstance(TRANSFORMATION)
            aes.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            val iv = aes.iv
            val sealed = aes.doFinal(bytes.toByteArray())
            val token = cipher.encrypt(Base64.encode(key))
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            DataOutputStream(tmp.outputStream().buffered()).use { out ->
                out.writeInt(MAGIC)
                out.writeUTF(token)
                out.write(iv)
                out.write(sealed)
            }
            if (!tmp.renameTo(file)) tmp.delete()
        } catch (_: IOException) {
            // Pas de cache : l'appli attendra le serveur au prochain lancement, rien de plus.
        } catch (_: GeneralSecurityException) {
        }
    }

    fun clear() {
        file.delete()
    }

    private val random = SecureRandom()

    internal companion object {
        /** « ATV » + version du format. */
        const val MAGIC = 0x41545601
        const val KEY_SIZE = 32
        const val IV_SIZE = 12
        const val TAG_BITS = 128
        const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun encode(out: DataOutputStream, accountId: String, c: LiveCatalog) {
            out.writeStr(accountId)
            out.writeInt(c.categories.size)
            for (cat in c.categories) {
                out.writeStr(cat.id)
                out.writeStr(cat.name)
            }
            out.writeInt(c.channels.size)
            for (ch in c.channels) {
                out.writeStr(ch.name)
                out.writeOptLong(ch.number)
                out.writeOptStr(ch.logo)
                out.writeOptStr(ch.categoryId)
                out.writeOptStr(ch.epgId)
                out.writeOptLong(ch.streamId)
                out.writeOptStr(ch.url)
            }
        }

        /** `null` si le fichier est celui d'un autre compte. */
        fun decode(input: DataInputStream, accountId: String): LiveCatalog? {
            if (input.readStr() != accountId) return null
            val categories = List(input.readCount()) {
                LiveCategory(input.readStr(), input.readStr())
            }
            val channels = List(input.readCount()) {
                LiveChannel(
                    name = input.readStr(),
                    number = input.readOptLong(),
                    logo = input.readOptStr(),
                    categoryId = input.readOptStr(),
                    epgId = input.readOptStr(),
                    streamId = input.readOptLong(),
                    url = input.readOptStr(),
                )
            }
            return LiveCatalog(categories, channels)
        }

        private const val MAX_ITEMS = 2_000_000

        private fun DataInputStream.readCount(): Int {
            val n = readInt()
            if (n < 0 || n > MAX_ITEMS) throw IOException("taille invalide")
            return n
        }

        // Chaînes en longueur + UTF-8 (writeUTF est limité à 64 Ko).
        private fun DataOutputStream.writeStr(s: String) {
            val b = s.toByteArray(Charsets.UTF_8)
            writeInt(b.size)
            write(b)
        }

        private fun DataInputStream.readStr(): String {
            val n = readInt()
            if (n < 0 || n > MAX_STRING) throw IOException("chaîne invalide")
            val b = ByteArray(n)
            readFully(b)
            return String(b, Charsets.UTF_8)
        }

        private fun DataOutputStream.writeOptStr(s: String?) {
            writeBoolean(s != null)
            if (s != null) writeStr(s)
        }

        private fun DataInputStream.readOptStr(): String? = if (readBoolean()) readStr() else null

        private fun DataOutputStream.writeOptLong(v: Long?) {
            writeBoolean(v != null)
            if (v != null) writeLong(v)
        }

        private fun DataInputStream.readOptLong(): Long? = if (readBoolean()) readLong() else null

        private const val MAX_STRING = 1 shl 20
    }
}
