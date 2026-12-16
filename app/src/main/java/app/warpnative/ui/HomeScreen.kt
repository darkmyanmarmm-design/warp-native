package app.warpnative.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.warpnative.vpn.VpnStatus
import kotlinx.coroutines.delay
import java.util.Locale

private enum class Ui { Disconnected, Connecting, Connected, Degraded, Blocked, Disconnecting }

private fun VpnStatus.ui(): Ui =
    when {
        phase == "error" && killSwitchState == "active" -> Ui.Blocked
        phase == "connected" -> Ui.Connected
        phase == "degraded" -> Ui.Degraded
        phase in setOf("preparing", "connectingH3", "connectingH2", "reconnecting") -> Ui.Connecting
        phase == "disconnecting" -> Ui.Disconnecting
        else -> Ui.Disconnected
    }

@Composable
fun HomeScreen(vm: MainViewModel) {
    val s by vm.status.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val ui = s.ui()

    // VpnService.prepare() -> system dialog -> RESULT_OK -> start the engine service.
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) vm.startConnection() else vm.onPermissionDenied()
        }

    fun requestVpn() {
        val consent = runCatching { VpnService.prepare(ctx) }.getOrElse { vm.onPermissionDenied(); return }
        if (consent == null) {
            vm.startConnection()
        } else {
            try {
                launcher.launch(consent)
            } catch (_: ActivityNotFoundException) {
                vm.onPermissionDenied()
            }
        }
    }

    fun connect() = vm.onConnectClicked { needsVpn -> if (needsVpn) requestVpn() else vm.startConnection() }

    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    val elapsed = s.connectedAtMs?.let { format(((now - it) / 1000).coerceAtLeast(0)) } ?: "00:00:00"
    val failure = if (s.phase == "error") (s.warning ?: s.errorCode) else null

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text("WARP Native", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Gold)
        StatusBadge(ui)

        ConnectButton(ui) {
            when (ui) {
                Ui.Disconnected, Ui.Blocked -> connect()
                Ui.Connecting, Ui.Connected, Ui.Degraded -> vm.disconnect()
                Ui.Disconnecting -> Unit
            }
        }
        Text(elapsed, fontFamily = FontFamily.Monospace, fontSize = 36.sp, fontWeight = FontWeight.Light)

        if (ui == Ui.Blocked) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { connect() }) { Text("Reconnect") }
                OutlinedButton(onClick = { vm.disconnect() }) { Text("Release block") }
            }
        }

        val message = notice ?: failure
        if (message != null) {
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Surface1),
                border = BorderStroke(1.dp, Red.copy(alpha = 0.6f)),
            ) {
                Text(message, Modifier.padding(14.dp), color = Red, style = MaterialTheme.typography.bodySmall)
            }
        } else if (ui == Ui.Degraded && s.warning != null) {
            Text(s.warning.orEmpty(), color = Cyan, style = MaterialTheme.typography.bodySmall)
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Surface1),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Connection", style = MaterialTheme.typography.titleMedium)
                InfoRow("Protocol", "MASQUE" + (s.transport?.let { " · ${it.uppercase()}" } ?: ""))
                InfoRow("Exit", listOfNotNull(s.exitCity, s.exitCountry).joinToString(", ").ifBlank { "—" })
                InfoRow("Exit IPv4", s.exitIpv4 ?: "—")
                InfoRow("Exit IPv6", s.exitIpv6 ?: "—")
                InfoRow("Download", speed(s.downBps))
                InfoRow("Upload", speed(s.upBps))
            }
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            Modifier.weight(1f),
            textAlign = TextAlign.End,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun StatusBadge(ui: Ui) {
    val (text, color) =
        when (ui) {
            Ui.Connected -> "Connected" to Green
            Ui.Degraded -> "Connected (limited)" to Cyan
            Ui.Connecting -> "Connecting…" to Cyan
            Ui.Disconnecting -> "Disconnecting…" to Cyan
            Ui.Blocked -> "Blocked" to Red
            Ui.Disconnected -> "Disconnected" to Muted
        }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f)).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(text, color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ConnectButton(
    ui: Ui,
    onClick: () -> Unit,
) {
    val busy = ui == Ui.Connecting || ui == Ui.Disconnecting
    val accent by animateColorAsState(
        when (ui) {
            Ui.Connected -> Gold
            Ui.Degraded -> Gold
            Ui.Connecting, Ui.Disconnecting -> Cyan
            Ui.Blocked -> Red
            Ui.Disconnected -> Muted
        },
        tween(400),
        label = "accent",
    )
    val transition = rememberInfiniteTransition(label = "fx")
    val sweep by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "sweep")
    val pulse by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "pulse")

    Box(
        Modifier.size(210.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val disk = radius * 0.78f
            if (ui == Ui.Connected || ui == Ui.Degraded) {
                drawCircle(accent.copy(alpha = (1f - pulse) * 0.3f), radius = radius * (0.78f + 0.22f * pulse))
            }
            drawCircle(accent.copy(alpha = 0.12f), radius = disk)
            drawCircle(accent, radius = disk, style = Stroke(4.dp.toPx()))
            if (busy) {
                drawArc(
                    accent,
                    startAngle = sweep,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(center.x - disk, center.y - disk),
                    size = Size(disk * 2, disk * 2),
                    style = Stroke(8.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Icon(
            Icons.Rounded.PowerSettingsNew,
            contentDescription = if (ui == Ui.Disconnected || ui == Ui.Blocked) "Connect" else "Disconnect",
            tint = accent,
            modifier = Modifier.size(72.dp),
        )
    }
}

private fun format(seconds: Long) = String.format(Locale.US, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)

private fun speed(bytesPerSecond: Long) =
    if (bytesPerSecond >= 1_048_576) {
        String.format(Locale.US, "%.2f MB/s", bytesPerSecond / 1_048_576.0)
    } else {
        String.format(Locale.US, "%.1f KB/s", bytesPerSecond / 1024.0)
    }
