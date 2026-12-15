package app.warpnative.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.warpnative.data.Account
import app.warpnative.data.AccountRegistrar
import app.warpnative.data.AppStore
import app.warpnative.data.VpnSettings
import app.warpnative.vpn.VpnController
import app.warpnative.vpn.VpnUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RegUi(val busy: Boolean = false, val error: String? = null)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AppStore(app)

    val vpn: StateFlow<VpnUi> = VpnController.state
    val account: StateFlow<Account> =
        store.account.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Account())
    val settings: StateFlow<VpnSettings> =
        store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VpnSettings())

    private val _reg = MutableStateFlow(RegUi())
    val reg: StateFlow<RegUi> = _reg

    fun register() {
        if (_reg.value.busy) return
        viewModelScope.launch {
            _reg.value = RegUi(busy = true)
            _reg.value = try {
                AccountRegistrar.ensure(getApplication(), store)
                RegUi()
            } catch (e: Exception) {
                RegUi(error = e.message ?: "Registration failed")
            }
        }
    }

    fun onPermissionDenied() = VpnController.update {
        it.copy(permissionDenied = true, error = "VPN permission was denied. The tunnel can't start without it.")
    }

    fun setKillSwitch(on: Boolean) { viewModelScope.launch { store.setKillSwitch(on) } }
    fun setAutoReconnect(on: Boolean) { viewModelScope.launch { store.setAutoReconnect(on) } }
}
