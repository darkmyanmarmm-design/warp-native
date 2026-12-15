package app.warpnative.vpn

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.warpnative.MainActivity
import app.warpnative.R
import app.warpnative.data.AccountRegistrar
import app.warpnative.data.AppStore
import app.warpnative.engine.EngineConfig
import app.warpnative.engine.UsqueNative
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * Owns the TUN interface and the native engine.
 * The UI must run VpnService.prepare() first (see HomeScreen); this service re-checks it.
 * Note: usque-app runs its VPN in a separate process; this app keeps it in-process to share state simply.
 */
class UsqueVpnService : VpnService() {

    companion object {
        private const val TAG = "UsqueVpnService"
        private const val ACTION_START = "app.warpnative.START"
        private const val ACTION_STOP = "app.warpnative.STOP"
        private const val CHANNEL = "vpn_status"
        private const val NOTIF_ID = 1
        private const val MAX_RETRIES = 5

        @Volatile private var instance: UsqueVpnService? = null

        /** Used by UsqueNative.protectFd (called from Rust). */
        fun protectFd(fd: Int): Boolean = instance?.protect(fd) ?: false

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, UsqueVpnService::class.java).setAction(ACTION_START))
        }

        fun stop(ctx: Context) {
            if (VpnController.state.value.phase == Phase.Disconnected) return
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, UsqueVpnService::class.java).setAction(ACTION_STOP))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var tun: ParcelFileDescriptor? = null
    @Volatile private var handle = 0L
    @Volatile private var userStopped = false

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Must follow startForegroundService() promptly.
        ServiceCompat.startForeground(
            this, NOTIF_ID, notification("Working…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (intent?.action == ACTION_STOP) disconnect() else connect(0)
        return START_NOT_STICKY
    }

    // ------------------------------------------------------------------ connect

    private fun connect(attempt: Int) {
        job?.cancel()
        userStopped = false
        job = scope.launch {
            var wasUp = false
            try {
                VpnController.update {
                    it.copy(phase = Phase.Connecting, error = null, permissionDenied = false, rxBps = 0, txBps = 0)
                }
                check(UsqueNative.isAvailable()) { UsqueNative.MISSING }
                check(VpnService.prepare(this@UsqueVpnService) == null) {
                    "VPN permission not granted. Open the app and approve the VPN request."
                }

                val store = AppStore(applicationContext)
                val settings = store.settings.first()
                var account = store.account.first()
                if (!account.registered) account = AccountRegistrar.ensure(applicationContext, store)
                else withContext(Dispatchers.IO) { UsqueNative.nativeInit(filesDir.absolutePath) }

                stopEngine(); closeTun()
                val d = EngineConfig()
                val cfg = d.copy(
                    addressV4 = account.addressV4.ifBlank { d.addressV4 },
                    addressV6 = account.addressV6.ifBlank { d.addressV6 }
                )

                val pfd = buildTun(cfg) ?: error("Could not establish the VPN interface")
                tun = pfd
                val h = withContext(Dispatchers.IO) { UsqueNative.nativeStart(pfd.fd, cfg.toJson()) }
                if (h == 0L) throw IOException(UsqueNative.nativeLastError(0L) ?: "The engine failed to start")
                handle = h
                wasUp = true

                VpnController.update {
                    it.copy(phase = Phase.Connected, endpoint = cfg.endpointLabel,
                        since = System.currentTimeMillis(), error = null)
                }
                updateNotification("Connected · ${cfg.endpointLabel}")

                var lastRx = 0L; var lastTx = 0L; var primed = false
                while (isActive) {
                    delay(1000)
                    val st = UsqueNative.nativeStats(h)?.takeIf { it.size >= 2 } ?: break   // null = engine died
                    if (primed) {
                        VpnController.update {
                            it.copy(rxBps = (st[0] - lastRx).coerceAtLeast(0), txBps = (st[1] - lastTx).coerceAtLeast(0))
                        }
                    }
                    lastRx = st[0]; lastTx = st[1]; primed = true
                }
                throw IOException(UsqueNative.nativeLastError(h) ?: "The tunnel dropped")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFailure(e, wasUp, attempt)
            }
        }
    }

    private fun buildTun(cfg: EngineConfig): ParcelFileDescriptor? {
        val b = Builder().setSession(getString(R.string.app_name)).setMtu(cfg.mtu)
        runCatching { b.addAddress(cfg.addressV4, 32) }.onFailure { Log.w(TAG, "bad v4 address", it) }
        runCatching { b.addAddress(cfg.addressV6, 128) }.onFailure { Log.w(TAG, "bad v6 address", it) }
        cfg.dns.forEach { runCatching { b.addDnsServer(it) } }
        b.addRoute("0.0.0.0", 0)
        b.addRoute("::", 0)
        // The engine's own sockets also go through protectFd(); this is belt and braces.
        runCatching { b.addDisallowedApplication(packageName) }
        return try { b.establish() } catch (e: Exception) { Log.e(TAG, "establish failed", e); null }
    }

    private suspend fun onFailure(e: Exception, wasUp: Boolean, attempt: Int) {
        Log.e(TAG, "tunnel failed", e)
        stopEngine()
        if (userStopped) return
        val settings = AppStore(applicationContext).settings.first()
        val reason = e.message ?: e.javaClass.simpleName

        if (wasUp && settings.autoReconnect && attempt < MAX_RETRIES) {
            VpnController.update { it.copy(phase = Phase.Connecting, error = "Reconnecting… ($reason)", since = null) }
            delay(2_000L * (attempt + 1))
            connect(attempt + 1)
            return
        }
        if (wasUp && settings.killSwitch && tun != null) {
            // The TUN stays up with nobody reading it, so device traffic is dropped.
            VpnController.update { it.copy(phase = Phase.Blocked, error = reason, since = null, rxBps = 0, txBps = 0) }
            updateNotification("Kill switch active · traffic blocked")
        } else {
            VpnController.update { it.copy(error = reason) }
            teardown()
        }
    }

    // ------------------------------------------------------------------ disconnect

    private fun disconnect() {
        userStopped = true
        job?.cancel()
        scope.launch(Dispatchers.IO) {          // nativeStop may block, so keep it off the main thread
            stopEngine()
            VpnController.update { it.copy(error = null) }
            teardown()
        }
    }

    private fun teardown() {
        closeTun()
        VpnController.update {
            it.copy(phase = Phase.Disconnected, since = null, rxBps = 0, txBps = 0)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopEngine() {
        val h = handle
        handle = 0L
        if (h != 0L) runCatching { UsqueNative.nativeStop(h) }
    }

    private fun closeTun() {
        runCatching { tun?.close() }
        tun = null
    }

    override fun onRevoke() {
        // The user turned the VPN off in system settings: intentional, so no kill switch.
        disconnect()
        super.onRevoke()
    }

    override fun onDestroy() {
        scope.cancel()
        stopEngine()
        closeTun()
        instance = null
        VpnController.update { it.copy(phase = Phase.Disconnected, since = null, rxBps = 0, txBps = 0) }
        super.onDestroy()
    }

    // ------------------------------------------------------------------ notification

    private fun notification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "VPN status", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getForegroundService(
            this, 1, Intent(this, UsqueVpnService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, "Disconnect", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification(text: String) =
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(text))
}
