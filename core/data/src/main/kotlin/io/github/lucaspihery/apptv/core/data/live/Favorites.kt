package io.github.lucaspihery.apptv.core.data.live

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.lucaspihery.apptv.core.data.account.AccountRepository
import io.github.lucaspihery.apptv.core.data.account.SavedAccount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Préférences de liste du compte actif, gardées entre deux connexions : chaînes favorites
 * (« Mes chaînes ») et leur ordre, catégories masquées.
 */
interface FavoritesRepository {
    /** Clés ([LiveChannel.key]) des favoris du compte actif. */
    val favorites: Flow<Set<String>>

    /** Ordre choisi pour « Mes chaînes » (clés). Les favoris absents vont à la fin. */
    val order: Flow<List<String>> get() = flowOf(emptyList())

    /** Identifiants des catégories masquées (menus et recherche). */
    val hiddenCategories: Flow<Set<String>> get() = flowOf(emptySet())

    suspend fun toggle(channel: LiveChannel)

    suspend fun saveOrder(keys: List<String>) {}

    suspend fun setCategoryHidden(categoryId: String, hidden: Boolean) {}
}

@Singleton
class DefaultFavoritesRepository @Inject constructor(
    @param:Named(STORE) private val store: DataStore<Preferences>,
    private val accounts: AccountRepository,
) : FavoritesRepository {

    private val prefs = store.data.catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }

    @OptIn(ExperimentalCoroutinesApi::class)
    override val favorites: Flow<Set<String>> =
        combine(accounts.account, prefs) { account, p ->
            account?.let { p[keyOf(it)] }.orEmpty()
        }.distinctUntilChanged()

    override val order: Flow<List<String>> =
        combine(accounts.account, prefs) { account, p ->
            account?.let { p[orderKey(it)] }?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
        }.distinctUntilChanged()

    override val hiddenCategories: Flow<Set<String>> =
        combine(accounts.account, prefs) { account, p -> account?.let { p[hiddenKey(it)] }.orEmpty() }
            .distinctUntilChanged()

    override suspend fun toggle(channel: LiveChannel) {
        val account = accounts.account.first() ?: return
        val key = keyOf(account)
        val orderKey = orderKey(account)
        edit { p ->
            val current = p[key].orEmpty()
            val order = p[orderKey]?.split('\n')?.filter { it.isNotEmpty() && it != channel.key }.orEmpty()
            if (channel.key in current) {
                p[key] = current - channel.key
                p[orderKey] = order.joinToString("\n")
            } else {
                // Nouveau favori : à la fin de « Mes chaînes ».
                p[key] = current + channel.key
                p[orderKey] = (order + channel.key).joinToString("\n")
            }
        }
    }

    override suspend fun saveOrder(keys: List<String>) {
        val account = accounts.account.first() ?: return
        edit { it[orderKey(account)] = keys.joinToString("\n") }
    }

    override suspend fun setCategoryHidden(categoryId: String, hidden: Boolean) {
        val account = accounts.account.first() ?: return
        val key = hiddenKey(account)
        edit { p ->
            val current = p[key].orEmpty()
            p[key] = if (hidden) current + categoryId else current - categoryId
        }
    }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        try {
            store.edit { block(it) }
        } catch (_: IOException) {
            // Non enregistré : l'écran garde l'état précédent, rien d'incohérent.
        }
    }

    /** Une liste par compte : serveur + identifiant (jamais le mot de passe). */
    private fun keyOf(a: SavedAccount): Preferences.Key<Set<String>> =
        stringSetPreferencesKey("fav.${a.type}.${a.server}.${a.username.orEmpty()}")

    private fun orderKey(a: SavedAccount) = stringPreferencesKey("favorder.${a.type}.${a.server}.${a.username.orEmpty()}")

    private fun hiddenKey(a: SavedAccount) = stringSetPreferencesKey("hidden.${a.type}.${a.server}.${a.username.orEmpty()}")

    companion object {
        const val STORE = "favorites"
    }
}
