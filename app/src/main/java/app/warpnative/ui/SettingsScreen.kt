package app.warpnative.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val account by vm.account.collectAsStateWithLifecycle()
    val reg by vm.reg.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var terms by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.refreshAccount() }

    val killSwitch =
        when (status.killSwitchState) {
            "active" -> "Active: traffic is blocked if the tunnel fails"
            "inactive" -> "Off for the current connection"
            else -> "Shown while connected in VPN mode"
        }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        PremiumIdCard(
            account = account,
            busy = reg.busy,
            error = reg.error,
            termsAccepted = terms,
            onTermsChange = { terms = it },
            onRegister = { vm.register(terms) },
        )

        Text("VPN", style = MaterialTheme.typography.titleMedium)
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Surface1),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Kill switch", style = MaterialTheme.typography.bodyLarge)
                Text(killSwitch, style = MaterialTheme.typography.bodySmall, color = Muted)
                OutlinedButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("System VPN settings") }
                Text(
                    "For protection that survives an app crash, turn on \"Always-on VPN\" and " +
                        "\"Block connections without VPN\" for this app in system settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }
    }
}
