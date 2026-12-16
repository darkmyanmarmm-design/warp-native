package com.mhwarpvip.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

private enum class Dest { Home, Settings, Premium }

@Composable
fun AppRoot(vm: MainViewModel = viewModel()) {
    val startup by vm.startup.collectAsStateWithLifecycle()
    var dest by rememberSaveable { mutableStateOf(Dest.Home) }

    if (startup.phase != StartupPhase.Ready) {
        SplashScreen(startup, onRegister = vm::registerOnSplash, onRetry = vm::retryStartup)
    } else {
        BackHandler(enabled = dest != Dest.Home) { dest = Dest.Home }
        when (dest) {
            Dest.Premium -> PremiumScreen(vm, onBack = { dest = Dest.Home })

            else ->
                Scaffold(
                    containerColor = Bg,
                    bottomBar = {
                        NavigationBar(containerColor = Surface1) {
                            NavigationBarItem(
                                selected = dest == Dest.Home,
                                onClick = { dest = Dest.Home },
                                icon = { Icon(Icons.Rounded.Home, "Home") },
                                label = { Text("Home") },
                            )
                            NavigationBarItem(
                                selected = dest == Dest.Settings,
                                onClick = { dest = Dest.Settings },
                                icon = { Icon(Icons.Rounded.Settings, "Settings") },
                                label = { Text("Settings") },
                            )
                        }
                    },
                ) { pad ->
                    Box(Modifier.padding(pad)) {
                        if (dest == Dest.Settings) {
                            SettingsScreen(vm)
                        } else {
                            HomeScreen(vm, onOpenPremium = { dest = Dest.Premium })
                        }
                    }
                }
        }
    }
}
