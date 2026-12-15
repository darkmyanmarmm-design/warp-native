package app.warpnative.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

enum class Phase { Disconnected, Connecting, Connected, Blocked }

data class VpnUi(
    val phase: Phase = Phase.Disconnected,
    val endpoint: String = "",
    val protocol: String = "MASQUE / HTTP3",
    val since: Long? = null,
    val rxBps: Long = 0,
    val txBps: Long = 0,
    val error: String? = null,
    val permissionDenied: Boolean = false
)

/** Process-wide VPN state written by UsqueVpnService and read by the UI. */
object VpnController {
    val state = MutableStateFlow(VpnUi())
    fun update(t: (VpnUi) -> VpnUi) = state.update(t)
}
