package app.warpnative.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.warpnative.vpn.Phase
import app.warpnative.vpn.UsqueVpnService
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun HomeScreen(vm: MainViewModel) {
    val s by vm.vpn.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    // VpnService.prepare() -> system dialog -> RESULT_OK -> start the service. Denial is shown in the UI.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) UsqueVpnService.start(ctx) else vm.onPermissionDenied()
    }

    fun requestConnect() {
        val consent = runCatching { VpnService.prepare(ctx) }.getOrElse { vm.onPermissionDenied(); return }
        if (consent == null) {
            UsqueVpnService.start(ctx)
        } else {
            try { launcher.launch(consent) } catch (e: ActivityNotFoundException) { vm.onPermissionDenied() }
        }
    }

    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1000) }
    }
    val elapsed = s.since?.let { format((now - it).coerceAtLeast(0) / 1000) } ?: "00:00:00"

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text("WARP Native", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Gold)
        StatusBadge(s.phase)

        ConnectButton(s.phase) {
            when (s.phase) {
                Phase.Disconnected, Phase.Blocked -> requestConnect()
                Phase.Connecting, Phase.Connected -> UsqueVpnService.stop(ctx)
            }
        }
        Text(elapsed, fontFamily = FontFamily.Monospace, fontSize = 36.sp, fontWeight = FontWeight.Light)

        if (s.phase == Phase.Blocked) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { requestConnect() }) { Text("Reconnect") }
                OutlinedButton(onClick = { UsqueVpnService.stop(ctx) }) { Text("Release block") }
            }
        }

        s.error?.let {
            Card(
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Surface1),
                border = BorderStroke(1.dp, Red.copy(alpha = 0.6f))
            ) {
                Text(it, Modifier.padding(14.dp), color = Red, style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(
            Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Surface1),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Connection", style = MaterialTheme.typography.titleMedium)
                InfoRow("Endpoint", s.endpoint.ifBlank { "—" })
                InfoRow("Protocol", s.protocol)
                InfoRow("Download", speed(s.rxBps))
                InfoRow("Upload", speed(s.txBps))
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(12.dp))
        Text(value, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End,
            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun StatusBadge(phase: Phase) {
    val (text, color) = when (phase) {
        Phase.Connected -> "Connected" to Green
        Phase.Connecting -> "Connecting…" to Cyan
        Phase.Blocked -> "Blocked" to Red
        Phase.Disconnected -> "Disconnected" to Muted
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f)).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(text, color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ConnectButton(phase: Phase, onClick: () -> Unit) {
    val busy = phase == Phase.Connecting
    val accent by animateColorAsState(
        when (phase) {
            Phase.Connected -> Gold
            Phase.Connecting -> Cyan
            Phase.Blocked -> Red
            Phase.Disconnected -> Muted
        }, tween(400), label = "accent"
    )
    val t = rememberInfiniteTransition(label = "fx")
    val sweep by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "sweep")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "pulse")

    Box(
        Modifier.size(210.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val disk = r * 0.78f
            if (phase == Phase.Connected) {
                drawCircle(accent.copy(alpha = (1f - pulse) * 0.3f), radius = r * (0.78f + 0.22f * pulse))
            }
            drawCircle(accent.copy(alpha = 0.12f), radius = disk)
            drawCircle(accent, radius = disk, style = Stroke(4.dp.toPx()))
            if (busy) {
                drawArc(
                    accent, startAngle = sweep, sweepAngle = 90f, useCenter = false,
                    topLeft = Offset(center.x - disk, center.y - disk), size = Size(disk * 2, disk * 2),
                    style = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Icon(
            Icons.Rounded.PowerSettingsNew,
            contentDescription = if (phase == Phase.Connected || busy) "Disconnect" else "Connect",
            tint = accent, modifier = Modifier.size(72.dp)
        )
    }
}

private fun format(s: Long) = String.format(Locale.US, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)

private fun speed(bps: Long) =
    if (bps >= 1_048_576) String.format(Locale.US, "%.2f MB/s", bps / 1_048_576.0)
    else String.format(Locale.US, "%.1f KB/s", bps / 1024.0)
