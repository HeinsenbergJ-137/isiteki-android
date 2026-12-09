package com.isiteki.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.isiteki.app.Features
import com.isiteki.app.ui.theme.BorderWidth
import com.isiteki.app.ui.theme.IsitekiColors
import com.isiteki.app.ui.theme.JetBrainsMono

/**
 * Cáscara de la app: recorre el registro `Features` para los destinos y las pestañas.
 *
 * @param openRoute pantalla que pide abrir una notificación de aviso (D-029): se abre encima de Hoy
 * y se avisa con [onRouteOpened].
 */
@Composable
fun IsitekiNavHost(
    openRoute: String? = null,
    onRouteOpened: () -> Unit = {},
    rootViewModel: RootViewModel = viewModel(factory = RootViewModel.Factory),
) {
    val rootState by rootViewModel.state.collectAsStateWithLifecycle()
    if (rootState == RootState.LOADING) {
        // Fondo negro mientras se lee el perfil: sin parpadeo de la pantalla equivocada.
        Box(Modifier.fillMaxSize().background(IsitekiColors.Black))
        return
    }
    // La ruta inicial se decide una sola vez; después manda la navegación.
    val start = remember { if (rootState == RootState.READY) Routes.TODAY else Routes.ONBOARDING }
    val banner by rootViewModel.testBanner.collectAsStateWithLifecycle()
    val overlays = remember { Features.mapNotNull { it.overlay } }
    Box(Modifier.fillMaxSize()) {
        IsitekiScaffold(startDestination = start, testBanner = banner, openRoute = openRoute, onRouteOpened = onRouteOpened)
        // Encima de todo, también de la barra inferior y de la franja del modo prueba.
        overlays.forEach { it() }
    }
}

/**
 * Franja fija del modo prueba: 20 dp, fondo blanco y texto negro. Es la única vez que se invierte
 * el color, para que sea imposible confundir los datos de prueba con los reales (D-019).
 */
@Composable
private fun TestModeBanner(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(IsitekiColors.White)
            .statusBarsPadding()
            .height(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = IsitekiColors.Black,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 11.sp, lineHeight = 14.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun IsitekiScaffold(
    startDestination: String,
    testBanner: String?,
    openRoute: String?,
    onRouteOpened: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val navigator = remember(navController) { Navigator(navController) }
    val tabs = remember { Features.mapNotNull { it.tab } }
    // Una pestaña puede registrarse con argumentos opcionales (`month?focus={focus}`): cuenta su base.
    val onTab = { tab: Tab -> currentDestination?.hierarchy?.any { it.route?.substringBefore('?') == tab.route } == true }
    val showBottomBar = tabs.any(onTab)

    Scaffold(
        containerColor = IsitekiColors.Black,
        topBar = { testBanner?.let { TestModeBanner(it) } },
        bottomBar = {
            if (showBottomBar) {
                IsitekiBottomBar(
                    tabs = tabs,
                    isSelected = onTab,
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
            Features.forEach { it.register(this, navigator) }
        }
    }

    LaunchedEffect(openRoute) {
        val route = openRoute ?: return@LaunchedEffect
        // Sin perfil (onboarding) no hay avisos que abrir.
        if (startDestination == Routes.TODAY) {
            if (route == Routes.TODAY) navigator.backTo(Routes.TODAY) else navigator.open(route)
        }
        onRouteOpened()
    }
}

@Composable
private fun IsitekiBottomBar(
    tabs: List<Tab>,
    isSelected: (Tab) -> Boolean,
    onSelect: (Tab) -> Unit,
) {
    Column {
        HorizontalDivider(thickness = BorderWidth, color = IsitekiColors.Line)
        NavigationBar(containerColor = IsitekiColors.Black, tonalElevation = 0.dp) {
            tabs.forEach { tab ->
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
