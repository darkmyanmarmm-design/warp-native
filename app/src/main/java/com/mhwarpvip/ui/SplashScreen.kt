package com.mhwarpvip.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Shown until the WARP account is registered and the engine is ready. */
@Composable
fun SplashScreen(
    startup: StartupUi,
    onRegister: (termsAccepted: Boolean) -> Unit,
    onRetry: () -> Unit,
) {
    var terms by rememberSaveable { mutableStateOf(false) }

    Box(
        Modifier.fillMaxSize().background(Bg).systemBarsPadding().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Icon(Icons.Rounded.VerifiedUser, null, tint = Gold, modifier = Modifier.size(64.dp))
            Text("WARP Native", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Gold)

            when (startup.phase) {
                StartupPhase.Checking, StartupPhase.Ready -> {
                    CircularProgressIndicator(color = Gold)
                    Text("Checking WARP account…", color = Muted, style = MaterialTheme.typography.bodyMedium)
                }

                StartupPhase.Registering -> {
                    CircularProgressIndicator(color = Gold)
                    Text("Registering with Cloudflare…", color = Muted, style = MaterialTheme.typography.bodyMedium)
                }

                StartupPhase.NeedsRegistration -> {
                    Text(
                        "A free WARP account is created on this device the first time you start the app.",
                        textAlign = TextAlign.Center,
                        color = Muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = terms,
                            onCheckedChange = { terms = it },
                            colors = CheckboxDefaults.colors(checkedColor = Gold, checkmarkColor = Color.Black),
                        )
                        Text(
                            "I accept Cloudflare's terms for WARP",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Button(
                        onClick = { onRegister(terms) },
                        enabled = terms,
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black),
                    ) { Text("Register WARP account") }
                    startup.error?.let {
                        Text(it, color = Red, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                    }
                }

                StartupPhase.Failed -> {
                    Text(
                        startup.error ?: "The WARP engine could not be started.",
                        color = Red,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black),
                    ) { Text("Retry") }
                }
            }
        }
    }
}
