package app.warpnative.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import app.warpnative.engine.UsqueNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException

private val Context.warpStore: DataStore<Preferences> by preferencesDataStore("warp_native")

data class VpnSettings(val killSwitch: Boolean = true, val autoReconnect: Boolean = true)

/** Non-secret account facts. Credentials stay inside the engine's own storage. */
data class Account(
    val deviceId: String = "",
    val accountType: String = "",
    val addressV4: String = "",
    val addressV6: String = ""
) {
    val registered: Boolean get() = deviceId.isNotBlank()

    companion object {
        fun fromRegisterJson(json: String): Account {
            val o = try { JSONObject(json) } catch (e: Exception) { throw IOException("Unreadable registration reply") }
            if (!o.optBoolean("ok")) throw IOException(o.optString("error").ifBlank { "Registration failed" })
            val id = o.optString("deviceId")
            if (id.isBlank()) throw IOException("Registration returned no device id")
            return Account(id, o.optString("accountType"), o.optString("addressV4"), o.optString("addressV6"))
        }
    }
}

class AppStore(context: Context) {
    private val ds = context.applicationContext.warpStore

    private object K {
        val KILL = booleanPreferencesKey("kill_switch")
        val RECONNECT = booleanPreferencesKey("auto_reconnect")
        val DEVICE = stringPreferencesKey("device_id")
        val TYPE = stringPreferencesKey("account_type")
        val V4 = stringPreferencesKey("addr_v4")
        val V6 = stringPreferencesKey("addr_v6")
    }

    private val prefs: Flow<Preferences> = ds.data.catch {
        if (it is IOException) emit(emptyPreferences()) else throw it
    }

    val settings: Flow<VpnSettings> = prefs.map {
        VpnSettings(killSwitch = it[K.KILL] ?: true, autoReconnect = it[K.RECONNECT] ?: true)
    }.distinctUntilChanged()

    val account: Flow<Account> = prefs.map {
        Account(it[K.DEVICE].orEmpty(), it[K.TYPE].orEmpty(), it[K.V4].orEmpty(), it[K.V6].orEmpty())
    }.distinctUntilChanged()

    suspend fun setKillSwitch(on: Boolean) { ds.edit { it[K.KILL] = on } }
    suspend fun setAutoReconnect(on: Boolean) { ds.edit { it[K.RECONNECT] = on } }

    suspend fun saveAccount(a: Account) {
        ds.edit {
            it[K.DEVICE] = a.deviceId; it[K.TYPE] = a.accountType
            it[K.V4] = a.addressV4; it[K.V6] = a.addressV6
        }
    }
}

/** Initialises the engine and registers (or loads) the WARP account. Shared by the service and Settings. */
object AccountRegistrar {
    suspend fun ensure(ctx: Context, store: AppStore, licenseKey: String = ""): Account =
        withContext(Dispatchers.IO) {
            check(UsqueNative.isAvailable()) { UsqueNative.MISSING }
            check(UsqueNative.nativeInit(ctx.filesDir.absolutePath)) { "Native engine initialisation failed" }
            val account = Account.fromRegisterJson(UsqueNative.nativeRegister(licenseKey))
            store.saveAccount(account)
            account
        }
}
