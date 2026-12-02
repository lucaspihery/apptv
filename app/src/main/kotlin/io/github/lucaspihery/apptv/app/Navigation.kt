package io.github.lucaspihery.apptv.app

import android.app.Activity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.lucaspihery.apptv.core.designsystem.glass.GlassBackground
import io.github.lucaspihery.apptv.feature.live.ChannelsRoute
import io.github.lucaspihery.apptv.feature.live.PlayerRoute
import io.github.lucaspihery.apptv.feature.onboarding.LoginRoute
import kotlinx.serialization.Serializable

/** Destinations typées (Navigation Compose + kotlinx.serialization). */
sealed interface Route {
    @Serializable data object Login : Route
    /** Écran d'arrivée une fois connecté : le guide avec mini lecteur. */
    @Serializable data object Home : Route

    /** Recherche (liste des chaînes, ouverte sur le champ de recherche). */
    @Serializable data object Search : Route

    /** Lecture : position [index] dans la liste de la catégorie [categoryId] (null = toutes). */
    @Serializable data class Player(val categoryId: String?, val index: Int) : Route

    /** Guide avec mini lecteur pour une catégorie (null = toutes), sans chaîne lancée au départ. */
    @Serializable data class Guide(val categoryId: String?) : Route
}

@Composable
fun ApptvNavHost(viewModel: StartViewModel = hiltViewModel()) {
    val start by viewModel.startRoute.collectAsStateWithLifecycle()
    val route = start
    if (route == null) {
        // Lecture du compte enregistré (quelques ms) : fond seul, sans clignotement.
        GlassBackground { Box(Modifier.fillMaxSize()) }
        return
    }
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = route) {
        composable<Route.Login> {
            LoginRoute(onLoggedIn = {
                nav.navigate(Route.Home) { popUpTo<Route.Login> { inclusive = true } }
            })
        }
        composable<Route.Home> {
            // Écran principal : le guide (mini lecteur, grille, catégories à gauche).
            val activity = LocalContext.current as? Activity
            PlayerRoute(
                onExit = { activity?.finish() },
                onSearch = { nav.navigate(Route.Search) },
                onLoggedOut = { nav.navigate(Route.Login) { popUpTo<Route.Home> { inclusive = true } } },
            )
        }
        composable<Route.Search> {
            ChannelsRoute(
                onPlay = { categoryId, index -> nav.navigate(Route.Player(categoryId, index)) },
                onOpenGuide = { nav.popBackStack() },
                onLoggedOut = {
                    nav.navigate(Route.Login) { popUpTo<Route.Home> { inclusive = true } }
                },
                startInSearch = true,
            )
        }
        composable<Route.Guide> {
            PlayerRoute(onExit = { nav.popBackStack() }, onSearch = { nav.navigate(Route.Search) })
        }
        composable<Route.Player> {
            PlayerRoute(
                onExit = { nav.popBackStack() },
                onSearch = { nav.navigate(Route.Search) },
                onLoggedOut = { nav.navigate(Route.Login) { popUpTo<Route.Home> { inclusive = true } } },
            )
        }
    }
}
