package app.warpnative.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.warpnative.data.Account
import kotlinx.coroutines.delay

/**
 * Gold ID card. The ID is the WARP device id returned by the engine's registration, and the badge shows
 * the real registration state, so it never claims a status the account doesn't have.
 */
@Composable
fun PremiumIdCard(account: Account, busy: Boolean, error: String?, onRegister: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }

    val goldBrush = Brush.linearGradient(listOf(GoldLight, Gold, GoldDark))

    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Surface1),
        border = BorderStroke(1.5.dp, goldBrush)
    ) {
        Box(Modifier.background(Brush.verticalGradient(listOf(Gold.copy(alpha = 0.14f), Color.Transparent)))) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WorkspacePremium, null, tint = Gold, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("PREMIUM ID", color = Gold, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    StatusChip(account.registered)
                }

                Text("Device ID", color = Muted, style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        account.deviceId.ifBlank { "—" },
                        Modifier.weight(1f),
                        fontFamily = FontFamily.Monospace, fontSize = 15.sp, color = GoldLight
                    )
                    IconButton(
                        enabled = account.registered,
                        onClick = { clipboard.setText(AnnotatedString(account.deviceId)); copied = true }
                    ) {
                        Icon(Icons.Rounded.ContentCopy, "Copy ID", tint = if (account.registered) Gold else Muted)
                    }
                }
                if (copied) Text("Copied to clipboard", color = Green, style = MaterialTheme.typography.labelSmall)

                if (account.accountType.isNotBlank()) {
                    Text("Account: ${account.accountType}", color = Muted, style = MaterialTheme.typography.bodySmall)
                }

                if (!account.registered) {
                    Button(
                        onClick = onRegister, enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black)
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.Black)
                        else Text("Register WARP account")
                    }
                }
                error?.let { Text(it, color = Red, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun StatusChip(registered: Boolean) {
    val (text, color) = if (registered) "Registered" to Green else "Not registered" to Muted
    Text(
        text, color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}
