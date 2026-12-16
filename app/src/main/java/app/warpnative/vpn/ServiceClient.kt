package app.warpnative.vpn

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import androidx.core.content.ContextCompat
import io.github.georgexie2333.usque.LargeIpcPayload
import io.github.georgexie2333.usque.ServiceSnapshotState
import io.github.georgexie2333.usque.UsqueVpnService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.Instant

/** What the UI needs from the engine's snapshot. Phase values are the service's own strings. */
data class VpnStatus(
    val phase: String = "disconnected",
    val transport: String? = null,
    val connectedAtMs: Long? = null,
    val downBps: Long = 0,
    val upBps: Long = 0,
    val exitIpv4: String? = null,
    val exitIpv6: String? = null,
    val exitCity: String? = null,
    val exitCountry: String? = null,
    val killSwitchState: String? = null,
    val warning: String? = null,
    val errorCode: String? = null,
)

/**
 * Talks to UsqueVpnService (separate :vpn process) the way the engine's own UI does:
 * observer binding without BIND_AUTO_CREATE, MSG_REGISTER_EVENTS, and plain Intents to start work.
 */
internal class ServiceClient(context: Context) {
    private val app = context.applicationContext
    private val _status = MutableStateFlow(VpnStatus())
    val status: StateFlow<VpnStatus> = _status.asStateFlow()

    private val replies =
        Messenger(
            Handler(Looper.getMainLooper()) { message ->
                // Large payloads arrive as file handoffs; consume them so they don't linger.
                LargeIpcPayload.inline(LargeIpcPayload.directory(app), message.peekData())
                if (message.what == UsqueVpnService.MSG_EVENT || message.what == UsqueVpnService.MSG_SNAPSHOT) {
                    apply(message.data)
                }
                true
            },
        )

    @Volatile private var service: Messenger? = null
    private var bound = false

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName?,
                binder: IBinder?,
            ) {
                if (binder == null) return
                service = Messenger(binder)
                send(UsqueVpnService.MSG_REGISTER_EVENTS)
                send(UsqueVpnService.MSG_SNAPSHOT)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
                _status.value = VpnStatus()
            }

            override fun onBindingDied(name: ComponentName?) {
                unbind()
                start()
            }

            override fun onNullBinding(name: ComponentName?) = unbind()
        }

    /** Pending until the service starts; it connects as soon as a connection is started. */
    fun start() {
        if (bound) return
        val accepted =
            runCatching {
                app.bindService(
                    Intent(app, UsqueVpnService::class.java).setAction(UsqueVpnService.ACTION_CONTROL),
                    connection,
                    0,
                )
            }.getOrDefault(false)
        bound = true
        if (!accepted) unbind()
    }

    private fun unbind() {
        if (!bound) return
        bound = false
        service = null
        runCatching { app.unbindService(connection) }
    }

    fun close() {
        send(UsqueVpnService.MSG_UNREGISTER_EVENTS)
        unbind()
    }

    /** Starts a connection for a saved profile. The service resolves the full profile by its id. */
    fun connect(profileId: String) {
        ContextCompat.startForegroundService(
            app,
            Intent(app, UsqueVpnService::class.java)
                .setAction(UsqueVpnService.ACTION_CONNECT)
                .putExtra(UsqueVpnService.EXTRA_PROFILE_JSON, JSONObject().put("id", profileId).toString()),
        )
    }

    fun disconnect() {
        if (send(UsqueVpnService.MSG_DISCONNECT)) return
        ContextCompat.startForegroundService(
            app,
            Intent(app, UsqueVpnService::class.java).setAction(UsqueVpnService.ACTION_DISCONNECT),
        )
    }

    private fun send(what: Int): Boolean {
        val target = service ?: return false
        return try {
            target.send(Message.obtain(null, what, 0, 0).apply { replyTo = replies })
            true
        } catch (_: RemoteException) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun number(
        bundle: Bundle,
        key: String,
    ): Long = (bundle.get(key) as? Number)?.toLong() ?: 0L

    private fun apply(bundle: Bundle) {
        val k = ServiceSnapshotState.WireKeys
        val phase = bundle.getString(k.PHASE) ?: return
        _status.value =
            VpnStatus(
                phase = phase,
                transport = bundle.getString(k.TRANSPORT),
                connectedAtMs =
                    bundle.getString(k.CONNECTED_AT)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
                downBps = number(bundle, k.DOWNLOAD_BYTES_PER_SECOND),
                upBps = number(bundle, k.UPLOAD_BYTES_PER_SECOND),
                exitIpv4 = bundle.getString(k.EXIT_IPV4),
                exitIpv6 = bundle.getString(k.EXIT_IPV6),
                exitCity = bundle.getString(k.EXIT_CITY),
                exitCountry = bundle.getString(k.EXIT_COUNTRY),
                killSwitchState = bundle.getString(k.KILL_SWITCH_STATE),
                warning = bundle.getString(k.WARNING),
                errorCode = bundle.getString(k.ERROR_CODE),
            )
    }
}
