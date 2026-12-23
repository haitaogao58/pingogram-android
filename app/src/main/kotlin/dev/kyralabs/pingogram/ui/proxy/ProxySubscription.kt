package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stage 5.0: airport subscription parsing for the Proxy tab, modelled on
 * NekoBoxForAndroid's subscription flow (fetch -> node list -> sing-box
 * outbound config). The subscription URL and node credentials are only
 * ever kept in [ProxySubscriptionStore] (AndroidKeyStore AES-GCM) and are
 * never logged: [ProxyNode.toString] redacts them.
 */
/** Stage 5.2: which traffic the proxy carries. */
internal enum class ProxyMode {
    /** Only this app: local SOCKS inbound + TDLib proxy (stage 5.0 path). */
    APP_ONLY,

    /** Everything: VpnService TUN, all apps (this app still via SOCKS, excluded from TUN). */
    GLOBAL,

    /** Chosen apps via TUN include list; this app only if the user ticked it. */
    CUSTOM,
}

internal data class ProxyNode(
    val name: String,
    val protocol: String,
    val server: String,
    val port: Int,
    /** sing-box outbound JSON for this node (tag rewritten at start). */
    val outboundJson: String,
    /** SOCKS5/MTProto nodes can go straight through TDLib without the core. */
    val tdlibKind: String? = null,
    val username: String = "",
    val password: String = "",
    val secret: String = "",
) {
    override fun toString() = "ProxyNode(protocol=$protocol, …)"
}

internal object SubscriptionParser {
    /** Parses sing-box JSON, Clash YAML, base64 URI list or a plain URI list. */
    fun parse(body: String): List<ProxyNode> {
        val text = body.trim()
        parseSingBoxJson(text)?.let { if (it.isNotEmpty()) return it }
        if (text.contains("proxies:")) parseClashYaml(text).let { if (it.isNotEmpty()) return it }
        val decoded = runCatching {
            String(Base64.decode(text, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull()
        val lines = (decoded?.takeIf { it.contains("://") } ?: text).lines()
        return lines.mapNotNull { parseUri(it.trim()) }
    }

    private fun parseSingBoxJson(text: String): List<ProxyNode>? {
        if (!text.startsWith("{")) return null
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val outbounds = root.optJSONArray("outbounds") ?: return null
        val skip = setOf("direct", "block", "dns", "selector", "urltest", "fallback")
        val nodes = mutableListOf<ProxyNode>()
        for (i in 0 until outbounds.length()) {
            val ob = outbounds.optJSONObject(i) ?: continue
            val type = ob.optString("type")
            if (type in skip || type.isEmpty()) continue
            nodes += ProxyNode(
                name = ob.optString("tag").ifBlank { type },
                protocol = type,
                server = ob.optString("server"),
                port = ob.optInt("server_port"),
                outboundJson = ob.toString(),
            )
        }
        return nodes
    }

    /**
     * Clash `proxies:` reader with full outbound conversion (stage 5.9,
     * external review #5: previously only name/type/server/port were read
     * and every non-SOCKS5 Clash node imported but could never connect).
     * Supports block entries with nested maps (ws-opts / grpc-opts /
     * reality-opts flattened as `parent.key`) and one-line flow entries
     * (`- {name: …, type: vless, …}`).
     */
    private fun parseClashYaml(text: String): List<ProxyNode> {
        val nodes = mutableListOf<ProxyNode>()
        var current = mutableMapOf<String, String>()
        var parentKey = ""
        fun flush() {
            clashNodeOf(current)?.let { nodes += it }
            current = mutableMapOf()
            parentKey = ""
        }
        var inProxies = false
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.startsWith("proxies:")) { inProxies = true; continue }
            if (inProxies && line.isNotEmpty() && !raw.startsWith(" ") && !line.startsWith("-")) break
            if (!inProxies || line.isEmpty()) continue
            val indent = raw.length - raw.trimStart().length
            when {
                line.startsWith("- {") -> {
                    flush()
                    parseYamlFlow(line.removePrefix("- ").trim(), current)
                    flush()
                }
                line.startsWith("- ") -> {
                    flush()
                    parseYamlPair(line.removePrefix("- "), current, "")
                }
                // Nested map under e.g. ws-opts: (deeper indent than entry keys)
                indent >= 6 && parentKey.isNotEmpty() ->
                    parseYamlPair(line, current, parentKey)
                else -> {
                    val key = line.substringBefore(':').trim()
                    if (line.substringAfter(':', "").trim().isEmpty()) {
                        parentKey = key
                    } else {
                        parentKey = ""
                        parseYamlPair(line, current, "")
                    }
                }
            }
        }
        flush()
        return nodes
    }

    private fun parseYamlPair(line: String, into: MutableMap<String, String>, parent: String) {
        val idx = line.indexOf(':')
        if (idx <= 0) return
        val key = line.substring(0, idx).trim()
        val value = line.substring(idx + 1).trim().trim('"', '\'')
        into[if (parent.isEmpty()) key else "$parent.$key"] = value
    }

    /** One-line flow entry: {name: x, type: vless, ws-opts: {path: /a}, …} (one nesting level). */
    private fun parseYamlFlow(flow: String, into: MutableMap<String, String>) {
        val body = flow.trim().removePrefix("{").removeSuffix("}")
        var depth = 0
        var start = 0
        val parts = mutableListOf<String>()
        for (i in body.indices) {
            when (body[i]) {
                '{' -> depth++
                '}' -> depth--
                ',' -> if (depth == 0) { parts += body.substring(start, i); start = i + 1 }
            }
        }
        parts += body.substring(start)
        for (part in parts) {
            val idx = part.indexOf(':')
            if (idx <= 0) continue
            val key = part.substring(0, idx).trim()
            val value = part.substring(idx + 1).trim()
            if (value.startsWith("{")) {
                value.removePrefix("{").removeSuffix("}").split(',')
                    .forEach { parseYamlPair(it.trim(), into, key) }
            } else {
                into[key] = value.trim('"', '\'')
            }
        }
    }

    /** A Clash entry as a sing-box outbound; null for unsupported types. */
    private fun clashNodeOf(m: Map<String, String>): ProxyNode? {
        val rawType = m["type"]?.lowercase() ?: return null
        val server = m["server"] ?: return null
        val port = m["port"]?.toIntOrNull() ?: return null
        val name = m["name"] ?: rawType
        fun bool(key: String) = m[key]?.lowercase() in setOf("true", "1")
        val type = when (rawType) {
            "ss" -> "shadowsocks"
            "hy2" -> "hysteria2"
            "socks5", "socks" -> return ProxyNode(
                name, "socks5", server, port, "",
                tdlibKind = "socks5",
                username = m["username"] ?: "", password = m["password"] ?: "",
            )
            "vless", "vmess", "trojan", "hysteria2", "shadowsocks" -> rawType
            else -> return null
        }
        val ob = JSONObject().put("type", type).put("tag", name)
            .put("server", server).put("server_port", port)
        when (type) {
            "vless" -> {
                ob.put("uuid", m["uuid"] ?: "")
                m["flow"]?.takeIf { it.isNotBlank() }?.let { ob.put("flow", it) }
            }
            "vmess" -> {
                ob.put("uuid", m["uuid"] ?: "")
                ob.put("security", m["cipher"] ?: "auto")
                ob.put("alter_id", m["alterId"]?.toIntOrNull() ?: 0)
            }
            "trojan", "hysteria2" -> ob.put("password", m["password"] ?: "")
            "shadowsocks" -> {
                ob.put("method", m["cipher"] ?: "")
                ob.put("password", m["password"] ?: "")
            }
        }
        if (type == "hysteria2") {
            m["up"]?.toIntOrNull()?.let { ob.put("up_mbps", it) }
            m["down"]?.toIntOrNull()?.let { ob.put("down_mbps", it) }
            m["obfs"]?.takeIf { it.isNotBlank() }?.let {
                ob.put(
                    "obfs",
                    JSONObject().put("type", it).put("password", m["obfs-password"] ?: ""),
                )
            }
        }
        val tlsWanted = type == "hysteria2" || bool("tls") || m.containsKey("reality-opts.public-key")
        if (tlsWanted) {
            val tls = JSONObject().put("enabled", true)
            val sni = m["servername"] ?: m["sni"]
            if (!sni.isNullOrBlank()) tls.put("server_name", sni)
            if (bool("skip-cert-verify")) tls.put("insecure", true)
            val alpn = m["alpn"]?.trim('[', ']')?.split(',')
                ?.map { it.trim().trim('"', '\'') }?.filter { it.isNotEmpty() }
            if (!alpn.isNullOrEmpty()) tls.put("alpn", JSONArray(alpn))
            m["client-fingerprint"]?.takeIf { it.isNotBlank() }?.let {
                tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", it))
            }
            m["reality-opts.public-key"]?.takeIf { it.isNotBlank() }?.let { key ->
                tls.put(
                    "reality",
                    JSONObject().put("enabled", true).put("public_key", key)
                        .put("short_id", m["reality-opts.short-id"] ?: ""),
                )
            }
            ob.put("tls", tls)
        }
        when (m["network"]?.lowercase()) {
            "ws" -> ob.put(
                "transport",
                JSONObject().put("type", "ws")
                    .put("path", m["ws-opts.path"] ?: "/")
                    .put(
                        "headers",
                        JSONObject().put(
                            "Host",
                            m["ws-opts.headers.Host"] ?: m["ws-opts.headers.host"] ?: server,
                        ),
                    ),
            )
            "grpc" -> ob.put(
                "transport",
                JSONObject().put("type", "grpc")
                    .put("service_name", m["grpc-opts.grpc-service-name"] ?: ""),
            )
            "h2" -> ob.put(
                "transport",
                JSONObject().put("type", "http")
                    .put("path", m["h2-opts.path"] ?: "/")
                    .put("host", JSONArray().put(m["h2-opts.host"] ?: server)),
            )
        }
        return ProxyNode(name, type, server, port, ob.toString())
    }

    private fun parseUri(line: String): ProxyNode? {
        if (!line.contains("://")) return null
        val uri = runCatching { Uri.parse(line) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val name = uri.fragment?.let { Uri.decode(it) } ?: scheme
        return when (scheme) {
            "vless", "trojan", "hysteria2", "hy2" -> {
                val server = uri.host ?: return null
                val port = if (uri.port > 0) uri.port else 443
                val type = if (scheme == "hy2") "hysteria2" else scheme
                val ob = JSONObject()
                    .put("type", type).put("tag", name)
                    .put("server", server).put("server_port", port)
                when (type) {
                    "vless" -> {
                        ob.put("uuid", Uri.decode(uri.userInfo ?: ""))
                        uri.getQueryParameter("flow")?.let { ob.put("flow", it) }
                    }
                    "trojan" -> ob.put("password", Uri.decode(uri.userInfo ?: ""))
                    "hysteria2" -> ob.put("password", Uri.decode(uri.userInfo ?: ""))
                }
                val security = uri.getQueryParameter("security")
                val sni = uri.getQueryParameter("sni") ?: uri.getQueryParameter("peer")
                if (type != "hysteria2" && security != "none" || type == "hysteria2") {
                    val tls = JSONObject().put("enabled", true)
                    if (!sni.isNullOrBlank()) tls.put("server_name", sni)
                    if (uri.getQueryParameter("allowInsecure") == "1" ||
                        uri.getQueryParameter("insecure") == "1"
                    ) tls.put("insecure", true)
                    uri.getQueryParameter("fp")?.let {
                        tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", it))
                    }
                    if (security == "reality") {
                        tls.put(
                            "reality",
                            JSONObject().put("enabled", true)
                                .put("public_key", uri.getQueryParameter("pbk") ?: "")
                                .put("short_id", uri.getQueryParameter("sid") ?: ""),
                        )
                    }
                    ob.put("tls", tls)
                }
                when (uri.getQueryParameter("type")) {
                    "ws" -> ob.put(
                        "transport",
                        JSONObject().put("type", "ws")
                            .put("path", uri.getQueryParameter("path") ?: "/")
                            .put(
                                "headers",
                                JSONObject().put("Host", uri.getQueryParameter("host") ?: server),
                            ),
                    )
                    "grpc" -> ob.put(
                        "transport",
                        JSONObject().put("type", "grpc")
                            .put("service_name", uri.getQueryParameter("serviceName") ?: ""),
                    )
                }
                ProxyNode(name, type, server, port, ob.toString())
            }
            "vmess" -> {
                val json = runCatching {
                    JSONObject(
                        String(
                            Base64.decode(line.removePrefix("vmess://"), Base64.DEFAULT),
                            Charsets.UTF_8,
                        ),
                    )
                }.getOrNull() ?: return null
                val server = json.optString("add")
                val port = json.optInt("port", 443)
                val ob = JSONObject().put("type", "vmess").put("tag", json.optString("ps", name))
                    .put("server", server).put("server_port", port)
                    .put("uuid", json.optString("id"))
                    .put("security", json.optString("scy", "auto"))
                    .put("alter_id", json.optInt("aid", 0))
                if (json.optString("tls") == "tls") {
                    ob.put(
                        "tls",
                        JSONObject().put("enabled", true)
                            .put("server_name", json.optString("sni", json.optString("host"))),
                    )
                }
                if (json.optString("net") == "ws") {
                    ob.put(
                        "transport",
                        JSONObject().put("type", "ws").put("path", json.optString("path", "/"))
                            .put("headers", JSONObject().put("Host", json.optString("host", server))),
                    )
                }
                ProxyNode(json.optString("ps", name), "vmess", server, port, ob.toString())
            }
            "ss" -> {
                // ss://base64(method:password)@host:port#name (SIP002) or legacy whole-base64.
                val rest = line.removePrefix("ss://").substringBefore('#')
                val decoded = if (rest.contains('@')) {
                    val user = runCatching {
                        String(Base64.decode(rest.substringBefore('@'), Base64.DEFAULT), Charsets.UTF_8)
                    }.getOrNull() ?: return null
                    user + "@" + rest.substringAfter('@')
                } else {
                    runCatching {
                        String(Base64.decode(rest, Base64.DEFAULT), Charsets.UTF_8)
                    }.getOrNull() ?: return null
                }
                val creds = decoded.substringBefore('@')
                val hostPort = decoded.substringAfter('@').substringBefore('?')
                val server = hostPort.substringBeforeLast(':')
                val port = hostPort.substringAfterLast(':').toIntOrNull() ?: return null
                val ob = JSONObject().put("type", "shadowsocks").put("tag", name)
                    .put("server", server).put("server_port", port)
                    .put("method", creds.substringBefore(':'))
                    .put("password", creds.substringAfter(':', ""))
                ProxyNode(name, "shadowsocks", server, port, ob.toString())
            }
            "socks", "socks5" -> {
                val server = uri.host ?: return null
                val port = if (uri.port > 0) uri.port else 1080
                val userInfo = uri.userInfo?.let { Uri.decode(it) } ?: ""
                ProxyNode(
                    name, "socks5", server, port, "",
                    tdlibKind = "socks5",
                    username = userInfo.substringBefore(':'),
                    password = userInfo.substringAfter(':', ""),
                )
            }
            else -> null
        }
    }

    /**
     * sing-box config for [node] in [mode] (stage 5.2).
     *
     * APP_ONLY: local SOCKS inbound only, TDLib points at it.
     * GLOBAL/CUSTOM: TUN inbound (auto_route) plus the same SOCKS inbound so
     * this app can stay out of the TUN (no routing loop for the core's own
     * sockets) while Telegram still goes through the node via TDLib.
     * CUSTOM puts [customApps] (minus this app) in the TUN include list;
     * GLOBAL excludes only this app.
     *
     * DNS: node-server domains resolve through the platform local resolver
     * (route.default_domain_resolver); in TUN modes app DNS is hijacked and
     * answered remotely through the node so it cannot leak or stall on the
     * local resolver.
     */
    fun buildConfig(
        node: ProxyNode,
        socksPort: Int,
        mode: ProxyMode = ProxyMode.APP_ONLY,
        customApps: Set<String> = emptySet(),
        ownPackage: String = "",
        socksUser: String = "",
        socksPassword: String = "",
    ): String {
        val outbound = JSONObject(node.outboundJson).put("tag", "proxy")
        val tunMode = mode != ProxyMode.APP_ONLY
        val dnsServers = JSONArray()
            .put(JSONObject().put("tag", "dns-local").put("type", "local"))
        if (tunMode) {
            dnsServers.put(
                JSONObject().put("tag", "dns-remote").put("type", "https")
                    .put("server", "1.1.1.1").put("detour", "proxy"),
            )
        }
        val socksInbound = JSONObject().put("type", "socks").put("tag", "socks-in")
            .put("listen", "127.0.0.1").put("listen_port", socksPort)
        // Stage 5.9 (review #6): random per-connect credential (see
        // ProxyEngine) so other apps cannot borrow the local inbound.
        if (socksUser.isNotBlank()) {
            socksInbound.put(
                "users",
                JSONArray().put(
                    JSONObject().put("username", socksUser).put("password", socksPassword),
                ),
            )
        }
        val inbounds = JSONArray().put(socksInbound)
        if (tunMode) {
            val tun = JSONObject()
                .put("type", "tun").put("tag", "tun-in")
                .put("address", JSONArray().put("172.19.0.1/30").put("fdfe:dcba:9876::1/126"))
                .put("mtu", 9000)
                .put("auto_route", true)
                .put("strict_route", true)
                .put("stack", "gvisor")
            when (mode) {
                ProxyMode.GLOBAL ->
                    if (ownPackage.isNotBlank()) {
                        tun.put("exclude_package", JSONArray().put(ownPackage))
                    }
                ProxyMode.CUSTOM -> {
                    val include = JSONArray()
                    customApps.filter { it != ownPackage }.sorted().forEach { include.put(it) }
                    tun.put("include_package", include)
                }
                ProxyMode.APP_ONLY -> Unit
            }
            inbounds.put(tun)
        }
        val rules = JSONArray()
            .put(JSONObject().put("action", "sniff"))
        if (tunMode) {
            rules.put(JSONObject().put("protocol", "dns").put("action", "hijack-dns"))
            rules.put(JSONObject().put("ip_is_private", true).put("outbound", "direct"))
        }
        val root = JSONObject()
            .put("log", JSONObject().put("level", "info").put("timestamp", true))
            .put(
                "dns",
                JSONObject()
                    .put("servers", dnsServers)
                    .put("final", if (tunMode) "dns-remote" else "dns-local"),
            )
            .put("inbounds", inbounds)
            .put(
                "outbounds",
                JSONArray().put(outbound)
                    .put(JSONObject().put("type", "direct").put("tag", "direct")),
            )
            .put(
                "route",
                JSONObject()
                    .put("rules", rules)
                    .put("final", "proxy")
                    .put("default_domain_resolver", JSONObject().put("server", "dns-local")),
            )
        return root.toString()
    }
}

internal object SubscriptionFetcher {
    /**
     * Fetches a subscription. Asks as sing-box first: many panels then
     * return a ready sing-box JSON config whose outbounds parse directly
     * (NekoBox relies on the same UA negotiation); falls back to the
     * default base64 URI list. The URL is never logged.
     */
    fun fetch(url: String): List<ProxyNode> {
        for (ua in listOf("sing-box", "clash.meta", "v2rayNG/1.8.0")) {
            val body = runCatching { get(url, ua) }.getOrNull() ?: continue
            val nodes = SubscriptionParser.parse(body)
            if (nodes.isNotEmpty()) return nodes
        }
        return emptyList()
    }

    private fun get(url: String, userAgent: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("User-Agent", userAgent)
        try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

/** Encrypted private storage for the subscription URL + nodes + selection. */
internal class ProxySubscriptionStore(context: Context) {
    private val prefs = context.getSharedPreferences("proxy_subscription", Context.MODE_PRIVATE)

    data class Saved(
        val url: String,
        val nodes: List<ProxyNode>,
        val selectedName: String?,
        val mode: ProxyMode = ProxyMode.APP_ONLY,
        val customApps: Set<String> = emptySet(),
        /** True when the user left the proxy connected (stage 5.2). */
        val connected: Boolean = false,
        /**
         * Stage 7.5: the user's explicit opt-in to reconnecting that left-on connection on process start.
         * Default off — without it a process start (app launch, keep-connected wake) never starts the core,
         * never takes the VPN slot from an external proxy app, and clears any stale TDLib proxy entry instead.
         */
        val autoRestore: Boolean = false,
        /** Last measured latency per node name; null value = timed out. Drives auto-sort. */
        val latencies: Map<String, Int?> = emptyMap(),
    )

    /**
     * Saves the whole proxy state. Null [mode]/[customApps]/[connected]/
     * [autoRestore]/[latencies] keep the previously saved values, so callers
     * that only touch the subscription cannot wipe the connection state.
     */
    fun save(
        url: String,
        nodes: List<ProxyNode>,
        selectedName: String?,
        mode: ProxyMode? = null,
        customApps: Set<String>? = null,
        connected: Boolean? = null,
        autoRestore: Boolean? = null,
        latencies: Map<String, Int?>? = null,
    ) {
        val previous = load()
        val arr = JSONArray()
        nodes.forEach { n ->
            arr.put(
                JSONObject().put("name", n.name).put("protocol", n.protocol)
                    .put("server", n.server).put("port", n.port)
                    .put("outbound", n.outboundJson).put("tdlibKind", n.tdlibKind ?: "")
                    .put("username", n.username).put("password", n.password)
                    .put("secret", n.secret),
            )
        }
        val latencyJson = JSONObject()
        (latencies ?: previous?.latencies ?: emptyMap()).forEach { (name, ms) ->
            latencyJson.put(name, ms ?: JSONObject.NULL)
        }
        val plain = JSONObject().put("url", url).put("nodes", arr)
            .put("selected", selectedName ?: "")
            .put("mode", (mode ?: previous?.mode ?: ProxyMode.APP_ONLY).name)
            .put(
                "customApps",
                JSONArray((customApps ?: previous?.customApps ?: emptySet()).toList()),
            )
            .put("connected", connected ?: previous?.connected ?: false)
            .put("autoRestore", autoRestore ?: previous?.autoRestore ?: false)
            .put("latencies", latencyJson)
            .toString()
        prefs.edit().putString(KEY, encrypt(plain)).apply()
    }

    fun load(): Saved? {
        val cipherText = prefs.getString(KEY, null) ?: return null
        val plain = runCatching { decrypt(cipherText) }.getOrNull() ?: return null
        val root = runCatching { JSONObject(plain) }.getOrNull() ?: return null
        val arr = root.optJSONArray("nodes") ?: JSONArray()
        val nodes = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            ProxyNode(
                name = o.optString("name"), protocol = o.optString("protocol"),
                server = o.optString("server"), port = o.optInt("port"),
                outboundJson = o.optString("outbound"),
                tdlibKind = o.optString("tdlibKind").ifBlank { null },
                username = o.optString("username"), password = o.optString("password"),
                secret = o.optString("secret"),
            )
        }
        val apps = root.optJSONArray("customApps") ?: JSONArray()
        val latencyJson = root.optJSONObject("latencies") ?: JSONObject()
        val latencies = latencyJson.keys().asSequence().associateWith { name ->
            if (latencyJson.isNull(name)) null else latencyJson.optInt(name)
        }
        return Saved(
            url = root.optString("url"),
            nodes = nodes,
            selectedName = root.optString("selected").ifBlank { null },
            mode = runCatching { ProxyMode.valueOf(root.optString("mode")) }
                .getOrDefault(ProxyMode.APP_ONLY),
            customApps = (0 until apps.length()).mapNotNull { apps.optString(it).ifBlank { null } }
                .toSet(),
            connected = root.optBoolean("connected"),
            autoRestore = root.optBoolean("autoRestore"),
            latencies = latencies,
        )
    }

    fun clear() = prefs.edit().remove(KEY).apply()

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(body, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val (iv64, body64) = stored.split(":", limit = 2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, secretKey(),
            GCMParameterSpec(128, Base64.decode(iv64, Base64.NO_WRAP)),
        )
        return String(cipher.doFinal(Base64.decode(body64, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    private companion object {
        const val KEY = "subscription_v1"
        const val ALIAS = "pingogram_proxy_subscription"
    }
}
