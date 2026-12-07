package com.isiteki.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.isiteki.app.R
import com.isiteki.app.ui.AppViewModelProvider
import com.isiteki.app.ui.screens.character.CharacterScreen
import com.isiteki.app.ui.screens.month.MonthScreen
import com.isiteki.app.ui.screens.onboarding.OnboardingScreen
import com.isiteki.app.ui.screens.review.MorningReviewScreen
import com.isiteki.app.ui.screens.review.MorningReviewViewModel
import com.isiteki.app.ui.screens.today.TodayScreen
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors

private object Routes {
    const val ONBOARDING = "onboarding"
    const val TODAY = "today"
    const val MONTH = "month"
    const val CHARACTER = "character"
    const val REVIEW = "review/{${MorningReviewViewModel.TARGET_ARG}}"

    fun review(target: kotlinx.datetime.LocalDate) = "review/$target"
}

private enum class Tab(val route: String, val label: String, @DrawableRes val icon: Int) {
    TODAY(Routes.TODAY, "HOY", R.drawable.ic_tab_today),
    MONTH(Routes.MONTH, "MES", R.drawable.ic_tab_month),
    CHARACTER(Routes.CHARACTER, "PERSONAJE", R.drawable.ic_tab_character),
}

/** Onboarding, revisión matutina y 3 pestañas (Hoy, Mes, Personaje). */
@Composable
fun IsitekiNavHost(rootViewModel: RootViewModel = viewModel(factory = AppViewModelProvider.Factory)) {
    val rootState by rootViewModel.state.collectAsStateWithLifecycle()
    if (rootState == RootState.LOADING) {
        // Fondo negro mientras se lee el perfil: sin parpadeo de la pantalla equivocada.
        Box(Modifier.fillMaxSize().background(IsitekiColors.Black))
        return
    }
    // La ruta inicial se decide una sola vez; después manda la navegación.
    val start = remember { if (rootState == RootState.READY) Routes.TODAY else Routes.ONBOARDING }
    IsitekiScaffold(startDestination = start)
}

@Composable
private fun IsitekiScaffold(startDestination: String, navController: NavHostController = rememberNavController()) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar = Tab.entries.any { tab -> currentDestination?.hierarchy?.any { it.route == tab.route } == true }

    Scaffold(
        containerColor = IsitekiColors.Black,
        bottomBar = {
            if (showBottomBar) {
                IsitekiBottomBar(
                    isSelected = { tab -> currentDestination?.hierarchy?.any { it.route == tab.route } == true },
                    onSelect = { tab ->
                        navController.navigate(tab.route) {
                            // HOY es siempre la raíz tras el onboarding (que sale de la pila).
                            popUpTo(Routes.TODAY) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(
                    onFinished = {
                        navController.navigate(Routes.TODAY) {
                            popUpTo(Routes.ONBOARDING) { inclusive = true }
                        }
                    },
                )
            }
            composable(Routes.TODAY) {
                TodayScreen(onOpenReview = { target -> navController.navigate(Routes.review(target)) { launchSingleTop = true } })
            }
            composable(Routes.MONTH) { MonthScreen() }
            composable(Routes.CHARACTER) { CharacterScreen() }
            composable(Routes.REVIEW) {
                MorningReviewScreen(onClose = { navController.popBackStack(Routes.TODAY, inclusive = false) })
            }
        }
    }
}

@Composable
private fun IsitekiBottomBar(
    isSelected: (Tab) -> Boolean,
    onSelect: (Tab) -> Unit,
) {
    Column {
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        NavigationBar(containerColor = IsitekiColors.Black, tonalElevation = 0.dp) {
            Tab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = isSelected(tab),
                    onClick = { onSelect(tab) },
                    icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = IsitekiColors.White,
                        selectedTextColor = IsitekiColors.White,
                        unselectedIconColor = IsitekiColors.Muted,
                        unselectedTextColor = IsitekiColors.Muted,
                        indicatorColor = Color.Transparent,
                    ),
                )
            }
        }
    }
}
