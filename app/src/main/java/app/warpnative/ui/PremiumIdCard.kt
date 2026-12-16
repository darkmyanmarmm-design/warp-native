package app.warpnative.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.delay

/**
 * Gold ID card. The ID is the engine's local account (profile) ID; the badge and tier come from the
 * stored registration, so the card never shows a status the account doesn't have.
 */
@Composable
fun PremiumIdCard(
    account: AccountUi,
    busy: Boolean,
    error: String?,
    termsAccepted: Boolean,
    onTermsChange: (Boolean) -> Unit,
    onRegister: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }
    val goldBrush = Brush.linearGradient(listOf(GoldLight, Gold, GoldDark))

    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Surface1),
        border = BorderStroke(1.5.dp, goldBrush),
    ) {
        Box(Modifier.background(Brush.verticalGradient(listOf(Gold.copy(alpha = 0.14f), Color.Transparent)))) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WorkspacePremium, null, tint = Gold, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "PREMIUM ID",
                        color = Gold,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    StatusChip(account.registered, account.loaded)
                }

                Text("Account ID", color = Muted, style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        account.profileId.ifBlank { "—" },
                        Modifier.weight(1f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = GoldLight,
                    )
                    IconButton(
                        enabled = account.profileId.isNotBlank(),
                        onClick = {
                            clipboard.setText(AnnotatedString(account.profileId))
                            copied = true
                        },
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            "Copy ID",
                            tint = if (account.profileId.isNotBlank()) Gold else Muted,
                        )
                    }
                }
                if (copied) Text("Copied to clipboard", color = Green, style = MaterialTheme.typography.labelSmall)
                account.tier?.let { Text("Plan: $it", color = Muted, style = MaterialTheme.typography.bodySmall) }

                if (account.loaded && !account.registered && account.error == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = termsAccepted,
                            onCheckedChange = onTermsChange,
                            colors = CheckboxDefaults.colors(checkedColor = Gold, checkmarkColor = Color.Black),
                        )
                        Text(
                            "I accept Cloudflare's terms for WARP",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Button(
                        onClick = onRegister,
                        enabled = !busy && termsAccepted,
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.Black)
                        } else {
                            Text("Register WARP account")
                        }
                    }
                }
                (error ?: account.error)?.let { Text(it, color = Red, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun StatusChip(
    registered: Boolean,
    loaded: Boolean,
) {
    val (text, color) =
        when {
            !loaded -> "Checking…" to Muted
            registered -> "Registered" to Green
            else -> "Not registered" to Muted
        }
    Text(
        text,
        color = color,
        fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
