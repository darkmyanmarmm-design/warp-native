package app.warpnative.vpn

import android.content.Context
import io.github.georgexie2333.usque.CurrentAccountProfile
import io.github.georgexie2333.usque.InitialIdentityCandidate
import io.github.georgexie2333.usque.InitialIdentityCoordinator
import io.github.georgexie2333.usque.NativeEngine
import io.github.georgexie2333.usque.SecureIdentityStore
import io.github.georgexie2333.usque.VpnReconfigure
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

/**
 * Account and profile access in the UI process, using the engine's own storage classes.
 * The registration sequence follows AndroidEngineMethodHandler.registerInitialIdentity.
 * All methods block (JNI, Keystore, network): call them off the main thread.
 */
internal class Accounts(
    private val context: Context,
) {
    data class Info(
        val engineLinked: Boolean,
        val profileId: String = "",
        val registered: Boolean = false,
        val tier: String? = null,
        val error: String? = null,
    )

    data class Plan(
        val profileId: String,
        val registered: Boolean,
        val tunnel: Boolean,
    )

    private val configPath: String by lazy {
        File(context.noBackupFilesDir, "usque_config").mkdirs()
        File(context.noBackupFilesDir, "usque_config/profiles-v2.json").absolutePath
    }
    private val store by lazy { SecureIdentityStore(context) }

    private fun catalog(): JSONObject {
        val text =
            NativeEngine.applyProfileCommand(configPath, """{"command":"list_profiles"}""")
                ?: throw IOException("The native engine is unavailable.")
        return JSONObject(text)
    }

    private fun hasSecret(profileId: String): Boolean {
        val secret = store.get(profileId, SecureIdentityStore.Record.WARP_SECRET)
        return try {
            secret != null
        } finally {
            secret?.fill(0)
        }
    }

    fun read(): Info {
        if (!NativeEngine.isLinked()) return Info(false, error = "The native engine library failed to load.")
        return try {
            val id = catalog().getString("active_profile_id")
            val registered = hasSecret(id)
            Info(true, id, registered, if (registered) tier(id) else null)
        } catch (e: Exception) {
            Info(true, error = e.message ?: e.javaClass.simpleName)
        }
    }

    private fun tier(profileId: String): String {
        val bytes = store.get(profileId, SecureIdentityStore.Record.IDENTITY_METADATA) ?: return "WARP"
        return try {
            val metadata = JSONObject(String(bytes, Charsets.UTF_8))
            when {
                metadata.optString("provider") == "zero_trust" -> "Zero Trust"
                metadata.optString("entitlement") == "warp_plus" -> "WARP+"
                metadata.optString("entitlement") == "free" -> "WARP Free"
                else -> "WARP"
            }
        } catch (_: Exception) {
            "WARP"
        } finally {
            bytes.fill(0)
        }
    }

    fun plan(): Plan {
        val cat = catalog()
        val id = cat.getString("active_profile_id")
        val profile = CurrentAccountProfile.find(cat, id) ?: throw IOException("No active profile was found.")
        val tunnel = runCatching { VpnReconfigure.tunnelFrontendEnabled(profile) }.getOrDefault(false)
        return Plan(id, hasSecret(id), tunnel)
    }

    /** Registers a free consumer account for the active profile. Idempotent: a ready account is reused. */
    fun register() {
        check(NativeEngine.isLinked()) { "The native engine library failed to load." }
        val profileId = catalog().getString("active_profile_id")
        val coordinator =
            InitialIdentityCoordinator(
                command = { request ->
                    JSONObject(
                        NativeEngine.applyProfileCommand(configPath, request.toString())
                            ?: throw InitialIdentityCoordinator.Failure("INITIAL_IDENTITY_STATE_FAILED"),
                    )
                },
                lease = { InitialIdentityCoordinator.acquire(configPath) },
                ready = ::ready,
                hasMaterial = ::hasMaterial,
            )
        val request = InitialIdentityCoordinator.Request(UUID.randomUUID().toString(), profileId, "register", null)
        val state = coordinator.initialize(request) { commit -> registerConsumer(request, commit) }
        if (state["phase"] != "completed") throw InitialIdentityCoordinator.Failure(state["error_code"] as? String ?: "UNKNOWN")
    }

    fun describe(error: Throwable): String =
        when (val code = (error as? InitialIdentityCoordinator.Failure)?.code) {
            null -> error.message ?: error.javaClass.simpleName
            "REGISTRATION_FAILED" -> "Cloudflare registration failed. Check your connection and try again."
            "INITIAL_IDENTITY_BUSY" -> "Another registration is already running."
            "INITIAL_IDENTITY_REPAIR_REQUIRED" -> "Stored account data is inconsistent. Clear this app's storage and retry."
            "IDENTITY_INVALID" -> "The engine rejected the registered identity."
            else -> "Registration failed ($code)."
        }

    // ---- reconstruction of the handler's checks (the handler's own `ready` also reads data I haven't seen)

    private fun ready(
        catalog: JSONObject,
        profileId: String,
    ): Boolean {
        if (catalog.optString("active_profile_id") != profileId) return false
        for (key in listOf(
            "pending_identity_deletions",
            "pending_identity_creations",
            "pending_identity_replacements",
            "armed_identity_replacements",
        )) {
            val entries = catalog.optJSONArray(key) ?: continue
            if ((0 until entries.length()).any { entries.optString(it) == profileId }) return false
        }
        return has(profileId, SecureIdentityStore.Record.WARP_SECRET) &&
            has(profileId, SecureIdentityStore.Record.IDENTITY_METADATA) &&
            !has(profileId, SecureIdentityStore.Record.PENDING_CLEANUP_SECRET)
    }

    private fun has(
        profileId: String,
        record: SecureIdentityStore.Record,
    ): Boolean {
        val bytes = store.get(profileId, record)
        return try {
            bytes != null
        } finally {
            bytes?.fill(0)
        }
    }

    private fun hasMaterial(profileId: String): Boolean =
        SecureIdentityStore.Record.entries.any { record ->
            record != SecureIdentityStore.Record.PROXY_PASSWORD && has(profileId, record)
        }

    private fun registerConsumer(
        request: InitialIdentityCoordinator.Request,
        commit: (JSONObject) -> Unit,
    ) {
        var identity: ByteArray? = null
        var metadata: ByteArray? = null
        var stored = false
        val completion = JSONObject()
        try {
            identity =
                NativeEngine.registerConsumerWarp(Locale.getDefault().toString())
                    ?: throw IllegalStateException("Registration returned no identity")
            metadata = consumerMetadata(identity)
            entitlement(identity)?.let { completion.put("entitlement", it) }
            if (NativeEngine.validateWarpSecret(identity) != NativeEngine.OK) {
                throw InitialIdentityCoordinator.Failure("IDENTITY_INVALID")
            }
            if (hasMaterial(request.profileId)) throw InitialIdentityCoordinator.Failure("INITIAL_IDENTITY_REPAIR_REQUIRED")
            stored = true
            val encoded = InitialIdentityCandidate(request, identity, metadata, null, completion).encode()
            try {
                store.put(request.profileId, SecureIdentityStore.Record.INITIAL_IDENTITY_CANDIDATE, encoded)
            } finally {
                encoded.fill(0)
            }
            store.put(request.profileId, SecureIdentityStore.Record.WARP_SECRET, identity)
            store.put(request.profileId, SecureIdentityStore.Record.IDENTITY_METADATA, metadata)
            commit(completion)
            runCatching { store.delete(request.profileId, SecureIdentityStore.Record.INITIAL_IDENTITY_CANDIDATE) }
        } catch (error: Exception) {
            if ((error as? InitialIdentityCoordinator.Failure)?.uncertain == true) throw error
            if (stored) {
                for (record in listOf(
                    SecureIdentityStore.Record.WARP_SECRET,
                    SecureIdentityStore.Record.IDENTITY_METADATA,
                    SecureIdentityStore.Record.INITIAL_IDENTITY_CANDIDATE,
                )) {
                    runCatching { store.delete(request.profileId, record) }
                }
            }
            throw (error as? InitialIdentityCoordinator.Failure) ?: InitialIdentityCoordinator.Failure("REGISTRATION_FAILED")
        } finally {
            identity?.fill(0)
            metadata?.fill(0)
        }
    }

    private fun entitlement(identityJson: ByteArray): String? =
        runCatching { JSONObject(identityJson.toString(Charsets.UTF_8)).optString("entitlement") }
            .getOrNull()
            ?.takeIf { it == "free" || it == "warp_plus" }

    private fun consumerMetadata(identityJson: ByteArray): ByteArray =
        when (entitlement(identityJson)) {
            "warp_plus" -> """{"version":1,"provider":"consumer","entitlement":"warp_plus"}"""
            "free" -> """{"version":1,"provider":"consumer","entitlement":"free"}"""
            else -> """{"version":1,"provider":"consumer"}"""
        }.toByteArray(Charsets.UTF_8)
}
