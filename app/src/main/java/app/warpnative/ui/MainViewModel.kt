package app.warpnative.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.warpnative.vpn.Accounts
import app.warpnative.vpn.ServiceClient
import app.warpnative.vpn.VpnStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AccountUi(
    val loaded: Boolean = false,
    val registered: Boolean = false,
    val profileId: String = "",
    val tier: String? = null,
    val error: String? = null,
)

data class RegUi(
    val busy: Boolean = false,
    val error: String? = null,
)

class MainViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val client = ServiceClient(app).also { it.start() }
    private val accounts = Accounts(app)

    val status: StateFlow<VpnStatus> = client.status

    private val _account = MutableStateFlow(AccountUi())
    val account: StateFlow<AccountUi> = _account.asStateFlow()

    private val _reg = MutableStateFlow(RegUi())
    val reg: StateFlow<RegUi> = _reg.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private var pendingProfile: String? = null

    init {
        refreshAccount()
    }

    fun refreshAccount() {
        viewModelScope.launch(Dispatchers.IO) {
            val info = accounts.read()
            _account.value = AccountUi(true, info.registered, info.profileId, info.tier, info.error)
        }
    }

    fun register(termsAccepted: Boolean) {
        if (!termsAccepted) {
            _reg.value = RegUi(error = "Accept Cloudflare's terms to register.")
            return
        }
        if (_reg.value.busy) return
        viewModelScope.launch {
            _reg.value = RegUi(busy = true)
            val outcome = withContext(Dispatchers.IO) { runCatching { accounts.register() } }
            _reg.value = outcome.fold({ RegUi() }, { RegUi(error = accounts.describe(it)) })
            refreshAccount()
        }
    }

    /** Checks account and profile first. [onReady] runs on the main thread with "needs VPN consent". */
    fun onConnectClicked(onReady: (needsVpn: Boolean) -> Unit) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { runCatching { accounts.plan() } }
            val plan = outcome.getOrElse {
                _notice.value = it.message ?: "Could not read the active profile."
                return@launch
            }
            if (!plan.registered) {
                _notice.value = "Register your WARP account first (Settings tab)."
                return@launch
            }
            _notice.value = null
            pendingProfile = plan.profileId
            onReady(plan.tunnel)
        }
    }

    fun startConnection() {
        val id = pendingProfile ?: return
        _notice.value = null
        client.connect(id)
    }

    fun onPermissionDenied() {
        _notice.value = "VPN permission was denied. The tunnel can't start without it."
    }

    fun disconnect() = client.disconnect()

    override fun onCleared() {
        client.close()
        super.onCleared()
    }
}
