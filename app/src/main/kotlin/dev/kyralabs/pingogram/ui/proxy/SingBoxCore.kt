package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import java.io.File
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy as ReflectProxy
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.UnknownHostException

/**
 * Stage 5.0/5.2: bridge to the sing-box core ported from NekoBoxForAndroid
 * (MatsuriDayo/NekoBoxForAndroid, GPL-3.0; its `libcore/` Go module is
 * vendored in this repo and built into `app/libs/libcore.aar` by
 * `tools/build-libcore.sh` in CI).
 *
 * The AAR is a build artifact, not a committed dependency, so this bridge
 * talks to `libcore.Libcore` reflectively: the app still compiles and runs
 * (proxy page reports the core as missing) in builds without the AAR, and
 * uses the real core whenever CI produced it. gomobile generates the Java
 * API from the Go one with the first letter lowered (`InitCore` ->
 * `initCore`, `UIDByPackageName` -> `uidByPackageName`, `WIFIState` ->
 * `wifiState`, `UseProcFS` -> `useProcFS`, `Success` -> `success`, …);
 * a Go `(value, error)` result becomes a Java return value plus a thrown
 * exception, and an `error`-only result is a void method that throws.
 *
 * Modes (stage 5.2): APP_ONLY is the local-SOCKS pattern — TDLib points at
 * 127.0.0.1:[SOCKS_PORT] and only this app is proxied. GLOBAL/CUSTOM add a
 * TUN inbound: the core calls back into [ProxyVpnService] through
 * `openTun` for the interface and `autoDetectInterfaceControl` to protect
 * its own outbound sockets from the TUN (via the protect server that
 * `setAsMain()` starts; without it the core's sockets loop back into the
 * TUN). Stage 5.0 shipped with logging off, no `setAsMain()` and stub
 * platform callbacks, which together with the missing `done()` in
 * libcore's DNS `Success` made connections hang while latency tests
 * passed; all of that is real now, and every stage is logged to
 * [ProxyLog] (never the config or any credential).
 */
internal object SingBoxCore {
    const val SOCKS_PORT = 20808

    @Volatile private var instance: Any? = null
    @Volatile private var initialised = false
    @Volatile private var appContext: Context? = null

    val isAvailable: Boolean
        get() = runCatching { Class.forName("libcore.Libcore") }.isSuccess

    fun version(): String? = runCatching {
        libcoreClass().getMethod("versionBox").invoke(null) as? String
    }.getOrNull()

    val isRunning: Boolean get() = instance != null

    /**
     * Starts (or restarts) the core with [configJson]; throws on failure.
     * When [expectSocks] the local SOCKS inbound must accept a connection
     * within ~3s of start, otherwise the core is closed again and this
     * throws — a core that "started" but never listens is exactly the
     * silent failure stage 5.0 shipped.
     */
    @Synchronized
    fun start(context: Context, configJson: String, expectSocks: Boolean = true) {
        ProxyLog.log("core", "核心启动中（expectSocks=$expectSocks）")
        stopLocked()
        ensureInit(context)
        val box = try {
            libcoreClass()
                .getMethod(
                    "newSingBoxInstance",
                    String::class.java,
                    Class.forName("libcore.LocalDNSTransport"),
                )
                .invoke(null, configJson, localDnsProxy())
        } catch (e: InvocationTargetException) {
            throw unwrap(e, "创建核心实例失败")
        }
        try {
            box.javaClass.getMethod("start").invoke(box)
        } catch (e: InvocationTargetException) {
            runCatching { box.javaClass.getMethod("close").invoke(box) }
            throw unwrap(e, "核心 start 失败")
        }
        instance = box
        // Starts the protect server (libcore goServeProtect): the core hands
        // every outbound socket fd to it, and it calls back into
        // autoDetectInterfaceControl below to VpnService.protect() it.
        try {
            box.javaClass.getMethod("setAsMain").invoke(box)
        } catch (e: InvocationTargetException) {
            stopLocked()
            throw unwrap(e, "核心 setAsMain 失败")
        }
        ProxyLog.log("core", "核心已启动，protect server 已就绪")
        if (expectSocks) {
            if (!waitForSocks()) {
                stopLocked()
                throw IllegalStateException(
                    "本地 SOCKS 入站未监听（127.0.0.1:$SOCKS_PORT），核心可能启动失败，详见日志",
                )
            }
            ProxyLog.log("core", "本地 SOCKS 入站可连（127.0.0.1:$SOCKS_PORT）")
        }
        ProxyLog.refreshCoreLog(context)
    }

    @Synchronized
    fun stop() = stopLocked()

    private fun stopLocked() {
        val box = instance ?: return
        instance = null
        runCatching { box.javaClass.getMethod("close").invoke(box) }
            .onFailure { ProxyLog.log("core", "核心 close 异常：${it.message ?: it.javaClass.simpleName}") }
        ProxyLog.log("core", "核心已停止")
    }

    private fun waitForSocks(): Boolean {
        val deadline = System.currentTimeMillis() + 3_000
        while (System.currentTimeMillis() < deadline) {
            val connected = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 300) }
            }.isSuccess
            if (connected) return true
            Thread.sleep(100)
        }
        return false
    }

    private fun ensureInit(context: Context) {
        appContext = context.applicationContext
        if (initialised) return
        ProxyLog.log("core", "初始化核心（日志开启，maxLogSizeKb=1024）")
        val cache = File(context.cacheDir, "sing-box").apply { mkdirs() }
        val assets = File(context.filesDir, "sing-box").apply { mkdirs() }
        try {
            libcoreClass().getMethod(
                "initCore",
                String::class.java, String::class.java, String::class.java, String::class.java,
                Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
                Class.forName("libcore.NB4AInterface"),
                Class.forName("libcore.BoxPlatformInterface"),
                Class.forName("libcore.LocalDNSTransport"),
            ).invoke(
                null,
                context.packageName, cache.absolutePath, assets.absolutePath,
                assets.absolutePath + File.separator, 1024, true,
                nb4aProxy(), platformProxy(), localDnsProxy(),
            )
        } catch (e: InvocationTargetException) {
            throw unwrap(e, "核心 initCore 失败")
        }
        initialised = true
        ProxyLog.log("core", "核心初始化完成，版本：${version()?.lineSequence()?.firstOrNull() ?: "未知"}")
    }

    // --- gomobile interface implementations (dynamic proxies) ---

    // Dispatch is on the lower-cased method name: gomobile's casing of
    // initialisms (UID/WIFI/ProcFS) is a generator detail, and a mismatch
    // must not silently fall through to a stub value.
    private fun nb4aProxy(): Any = platformProxy("libcore.NB4AInterface") { method, _ ->
        when (method.name.lowercase()) {
            // No bundled geoip/geosite assets; configs must not reference them.
            "useofficialassets" -> false
            // Selector outbound is not used (single "proxy" outbound).
            "selector_onproxyselected" -> null
            else -> defaultValue(method.returnType)
        }
    }

    private fun platformProxy(): Any = platformProxy("libcore.BoxPlatformInterface") { method, args ->
        when (method.name.lowercase()) {
            "autodetectinterfacecontrol" -> {
                val fd = (args?.get(0) as? Number)?.toInt() ?: -1
                when {
                    ProxyVpnService.protectFd(fd) -> null
                    // APP_ONLY: no TUN exists, so there is nothing to bypass
                    // and the socket may go out directly.
                    ProxyVpnService.instance == null -> null
                    else -> {
                        ProxyLog.log("core", "protect socket 失败（fd=$fd），出站可能回环进 TUN")
                        throw IllegalStateException("protect socket 失败")
                    }
                }
            }
            "opentun" -> ProxyVpnService.openTun(
                args?.get(0) as? String ?: "{}",
                args?.get(1) as? String ?: "{}",
            )
            "useprocfs" -> false
            // No location permission is requested for the proxy, so the SSID
            // is never read; libcore splits this on ',' into SSID,BSSID.
            "wifistate" -> ","
            "uidbypackagename" -> {
                val packageName = args?.get(0) as? String ?: ""
                try {
                    requireContext().packageManager
                        .getApplicationInfo(packageName, 0).uid
                } catch (e: PackageManager.NameNotFoundException) {
                    throw IllegalStateException("找不到应用包名：$packageName")
                }
            }
            "packagenamebyuid" -> {
                val uid = (args?.get(0) as? Number)?.toInt() ?: -1
                requireContext().packageManager.getPackagesForUid(uid)?.firstOrNull()
                    ?: throw IllegalStateException("找不到 uid=$uid 对应的包名")
            }
            "findconnectionowner" -> findConnectionOwner(args)
            else -> {
                ProxyLog.log("core", "未实现的平台回调：${method.name}")
                defaultValue(method.returnType)
            }
        }
    }

    private fun findConnectionOwner(args: Array<out Any?>?): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return -1
        val values = args ?: return -1
        val protocol = (values.getOrNull(0) as? Number)?.toInt() ?: return -1
        val sourceAddress = values.getOrNull(1) as? String ?: return -1
        val sourcePort = (values.getOrNull(2) as? Number)?.toInt() ?: return -1
        val destinationAddress = values.getOrNull(3) as? String ?: return -1
        val destinationPort = (values.getOrNull(4) as? Number)?.toInt() ?: return -1
        return runCatching {
            val connectivity =
                requireContext().getSystemService(ConnectivityManager::class.java)
                    ?: return -1
            connectivity.getConnectionOwnerUid(
                protocol,
                InetSocketAddress(InetAddress.getByName(sourceAddress), sourcePort),
                InetSocketAddress(InetAddress.getByName(destinationAddress), destinationPort),
            )
        }.getOrDefault(-1)
    }

    private fun localDnsProxy(): Any = platformProxy("libcore.LocalDNSTransport") { method, args ->
        when (method.name) {
            // Raw DNS exchange needs a Network handle we do not track; the
            // lookup path below (system resolver) is what libcore then uses.
            "raw" -> false
            "networkHandle" -> 0L
            "lookup" -> {
                lookup(args?.get(0), args?.get(1) as? String, args?.get(2) as? String)
                null
            }
            "exchange" -> throw UnsupportedOperationException("raw DNS not supported")
            else -> defaultValue(method.returnType)
        }
    }

    /**
     * Platform local resolver for the core (node-server domains via
     * `default_domain_resolver`). Blocking; Go calls this off the main
     * thread. Answers through the ExchangeContext callbacks — `success`
     * with newline-separated addresses, `errorCode` with an RCODE —
     * filtered to the requested family. The domain itself is never logged
     * (it can be the node server's).
     */
    private fun lookup(exchangeContext: Any?, network: String?, domain: String?) {
        val host = domain?.trim()?.removeSuffix(".").orEmpty()
        if (exchangeContext == null || host.isEmpty()) {
            exchangeContext?.let { callExchange(it, "errorCode", 2) }
            return
        }
        try {
            val addresses = InetAddress.getAllByName(host)
                .filter {
                    when (network) {
                        "ip4" -> it is Inet4Address
                        "ip6" -> it is Inet6Address
                        else -> true
                    }
                }
                .mapNotNull { it.hostAddress?.substringBefore('%') }
                .filter { it.isNotBlank() }
            if (addresses.isEmpty()) {
                ProxyLog.log("dns", "本地 DNS 无 ${network ?: "ip"} 结果（域名已隐藏）")
                callExchange(exchangeContext, "errorCode", 3)
            } else {
                callExchange(exchangeContext, "success", addresses.joinToString("\n"))
            }
        } catch (e: UnknownHostException) {
            ProxyLog.log("dns", "本地 DNS 解析失败：域名不存在（域名已隐藏）")
            callExchange(exchangeContext, "errorCode", 3)
        } catch (e: Exception) {
            ProxyLog.log("dns", "本地 DNS 解析失败：${e.javaClass.simpleName}")
            callExchange(exchangeContext, "errorCode", 2)
        }
    }

    private fun callExchange(exchangeContext: Any, name: String, value: Any) {
        runCatching {
            val parameterType = if (value is String) {
                String::class.java
            } else {
                Int::class.javaPrimitiveType
            }
            exchangeContext.javaClass.getMethod(name, parameterType)
                .invoke(exchangeContext, value)
        }.onFailure {
            ProxyLog.log("dns", "DNS 回调 $name 失败：${it.message ?: it.javaClass.simpleName}")
        }
    }

    private fun requireContext(): Context =
        appContext ?: throw IllegalStateException("核心尚未初始化（无 Context）")

    private fun unwrap(e: InvocationTargetException, stage: String): Throwable {
        val cause = e.targetException ?: e
        ProxyLog.log("core", "$stage：${cause.message ?: cause.javaClass.simpleName}")
        return cause
    }

    private fun libcoreClass(): Class<*> = Class.forName("libcore.Libcore")

    private fun platformProxy(
        interfaceName: String,
        handler: (Method, Array<out Any?>?) -> Any?,
    ): Any {
        val iface = Class.forName(interfaceName)
        lateinit var self: Any
        val invocation = InvocationHandler { _, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(self)
                "equals" -> args?.firstOrNull() === self
                "toString" -> interfaceName
                else -> handler(method, args)
            }
        }
        self = ReflectProxy.newProxyInstance(iface.classLoader, arrayOf(iface), invocation)
        return self
    }

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Double::class.javaPrimitiveType -> 0.0
        Float::class.javaPrimitiveType -> 0f
        String::class.java -> ""
        else -> null
    }
}
