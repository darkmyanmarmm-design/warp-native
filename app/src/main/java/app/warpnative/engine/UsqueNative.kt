package app.warpnative.engine

import app.warpnative.vpn.UsqueVpnService

/**
 * JNI contract with libusque_bridge.so (see the table in the guide).
 * Externals are @JvmStatic, so the Rust side receives a jclass, not an instance.
 */
object UsqueNative {
    const val LIBRARY = "usque_bridge"
        const val MISSING =
        "The native engine (lib$LIBRARY.so) isn't bundled in this build yet. " +
            "Add the Rust bridge crate at native/usque_bridge and let the native CI job build it."
    @Volatile private var loaded: Boolean? = null

    fun isAvailable(): Boolean {
        loaded?.let { return it }
        synchronized(this) {
            loaded?.let { return it }
            val ok = try { System.loadLibrary(LIBRARY); true } catch (e: UnsatisfiedLinkError) { false }
            loaded = ok
            return ok
        }
    }

    @JvmStatic external fun nativeInit(storageDir: String): Boolean
    @JvmStatic external fun nativeRegister(licenseKey: String): String
    @JvmStatic external fun nativeStart(tunFd: Int, configJson: String): Long
    @JvmStatic external fun nativeStop(handle: Long)
    @JvmStatic external fun nativeStats(handle: Long): LongArray?
    @JvmStatic external fun nativeLastError(handle: Long): String?

    /** Called from Rust: exempts a socket fd from the VPN so it cannot loop into the TUN. */
    @JvmStatic
    fun protectFd(fd: Int): Boolean = UsqueVpnService.protectFd(fd)
}
