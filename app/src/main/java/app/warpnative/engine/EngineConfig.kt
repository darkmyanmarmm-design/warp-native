package app.warpnative.engine

import org.json.JSONArray
import org.json.JSONObject

/** Defaults follow the usque-app README (port 443, SNI speed.cloudflare.com, MTU 1280, Cloudflare DNS). */
data class EngineConfig(
    val endpointHost: String = "162.159.198.2",
    val endpointPort: Int = 443,
    val sni: String = "speed.cloudflare.com",
    val transport: String = "auto",           // HTTP/3 first, then HTTP/2
    val mtu: Int = 1280,
    val addressV4: String = "172.16.0.2",
    val addressV6: String = "fd01:5ca1:ab1e:8a2e::2",
    val dns: List<String> = listOf("1.1.1.1", "2606:4700:4700::1111")
) {
    val endpointLabel: String
        get() = if (endpointHost.contains(':')) "[$endpointHost]:$endpointPort" else "$endpointHost:$endpointPort"

    fun toJson(): String = JSONObject()
        .put("endpointHost", endpointHost).put("endpointPort", endpointPort)
        .put("sni", sni).put("transport", transport).put("mtu", mtu)
        .put("addressV4", addressV4).put("addressV6", addressV6)
        .put("dns", JSONArray(dns))
        .toString()
}
