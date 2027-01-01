package com.dshrelay.app.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dshrelay.app.AppViewModel
import com.dshrelay.app.R
import com.dshrelay.app.ui.detail.SessionDetailScreen
import com.dshrelay.app.ui.home.HomeScreen
import com.dshrelay.app.ui.home.HomeViewModel
import com.dshrelay.app.ui.pairing.PairingScreen
import com.dshrelay.app.ui.pairing.PairingViewModel
import com.dshrelay.app.ui.theme.DSHRelayTheme
import com.dshrelay.app.ui.theme.DeviceNameStore
import com.dshrelay.app.ui.theme.DshTheme
import com.dshrelay.app.ui.theme.ThemeMode
import com.dshrelay.app.ui.theme.ThemePreferenceStore
import com.dshrelay.app.ui.theme.resolveDark
import com.dshrelay.core.data.ConnectionState
import com.dshrelay.core.data.RelayRepository

/** Root composable: picks pairing / home / detail from repository state and applies the theme. */
@Composable
fun RelayApp(
    repository: RelayRepository,
    themeStore: ThemePreferenceStore,
    deviceNameStore: DeviceNameStore,
    defaultDeviceName: String,
) {
    val appViewModel: AppViewModel = viewModel(
        factory = viewModelFactory { initializer { AppViewModel(repository, themeStore) } },
    )
    val pairingViewModel: PairingViewModel = viewModel(
        key = "pairing",
        factory = viewModelFactory { initializer { PairingViewModel(repository, deviceNameStore, defaultDeviceName) } },
    )
    val homeViewModel: HomeViewModel = viewModel(
        key = "home",
        factory = viewModelFactory { initializer { HomeViewModel(repository) } },
    )

    val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val darkTheme = themeMode.resolveDark(systemDark)

    DSHRelayTheme(darkTheme = darkTheme) {
        val connection by appViewModel.connection.collectAsStateWithLifecycle()
        val server by appViewModel.server.collectAsStateWithLifecycle()
        val bootstrapped by appViewModel.bootstrapped.collectAsStateWithLifecycle()
        val selectedSessionId by appViewModel.selectedSessionId.collectAsStateWithLifecycle()
        val pairingNotice by appViewModel.pairingNotice.collectAsStateWithLifecycle()
        val paired = server != null && connection !is ConnectionState.Unpaired

        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val activity = view.context as? Activity ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(activity.window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }

        Box(Modifier.fillMaxSize().background(DshTheme.colors.canvas)) {
            when {
                !bootstrapped -> SplashScreen()
                !paired -> PairingScreen(
                    viewModel = pairingViewModel,
                    notice = pairingNotice,
                    onDismissNotice = appViewModel::dismissPairingNotice,
                )
                selectedSessionId != null -> SessionDetailScreen(
                    appViewModel = appViewModel,
                    repository = repository,
                    sessionId = selectedSessionId.orEmpty(),
                    onBack = appViewModel::closeSession,
                )
                else -> HomeScreen(
                    appViewModel = appViewModel,
                    homeViewModel = homeViewModel,
                    onOpenSession = appViewModel::openSession,
                )
            }
        }
    }
}

@Composable
private fun SplashScreen() {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    Column(
        modifier = Modifier.fillMaxSize().background(colors.canvas),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(CircleShape).background(colors.ink),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_tab_task_needle),
                contentDescription = null,
                tint = colors.onInk,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("DSH Relay", style = type.brand, color = colors.ink)
        Spacer(Modifier.height(20.dp))
        CircularProgressIndicator(Modifier.size(22.dp), color = colors.ink2, strokeWidth = 2.dp)
    }
}
