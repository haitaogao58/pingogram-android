package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import java.io.File
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy as ReflectProxy
import java.net.InetAddress

/**
 * Stage 5.0: bridge to the sing-box core ported from NekoBoxForAndroid
 * (MatsuriDayo/NekoBoxForAndroid, GPL-3.0; its `libcore/` Go module is
 * vendored in this repo and built into `app/libs/libcore.aar` by
 * `tools/build-libcore.sh` in CI).
 *
 * The AAR is a build artifact, not a committed dependency, so this bridge
 * talks to `libcore.Libcore` reflectively: the app still compiles and runs
 * (proxy page reports the core as missing) in builds without the AAR, and
 * uses the real core whenever CI produced it. Only the SOCKS-inbound mode
 * is used — no VpnService/TUN: TDLib is pointed at 127.0.0.1:[SOCKS_PORT]
 * and sing-box forwards through the selected node, so only this app's
 * Telegram traffic is proxied (the NekoBox "local SOCKS" pattern).
 */
internal object SingBoxCore {
    const val SOCKS_PORT = 20808

    @Volatile private var instance: Any? = null
    @Volatile private var initialised = false

    val isAvailable: Boolean
        get() = runCatching { Class.forName("libcore.Libcore") }.isSuccess

    fun version(): String? = runCatching {
        libcoreClass().getMethod("versionBox").invoke(null) as? String
    }.getOrNull()

    /** Starts (or restarts) the core with [configJson]; throws on failure. */
    @Synchronized
    fun start(context: Context, configJson: String) {
        stopLocked()
        ensureInit(context)
        val localDns = platformProxy("libcore.LocalDNSTransport") { method, args ->
            when (method.name) {
                "raw" -> false
                "networkHandle" -> 0L
                "lookup" -> {
                    // Blocking system resolver; Go calls this off the main thread.
                    val ctx = args!![0]
                    val domain = args[2] as String
                    runCatching {
                        val addresses = InetAddress.getAllByName(domain)
                            .mapNotNull { it.hostAddress }.joinToString("\n")
                        ctx?.javaClass?.getMethod("success", String::class.java)
                            ?.invoke(ctx, addresses)
                    }.onFailure {
                        runCatching {
                            ctx?.javaClass?.getMethod("errorCode", Int::class.javaPrimitiveType)
                                ?.invoke(ctx, 3)
                        }
                    }
                    null
                }
                "exchange" -> throw UnsupportedOperationException("raw DNS not supported")
                else -> defaultValue(method.returnType)
            }
        }
        val box = try {
            libcoreClass()
                .getMethod(
                    "newSingBoxInstance",
                    String::class.java,
                    Class.forName("libcore.LocalDNSTransport"),
                )
                .invoke(null, configJson, localDns)
        } catch (e: InvocationTargetException) {
            throw e.targetException ?: e
        }
        try {
            box.javaClass.getMethod("start").invoke(box)
        } catch (e: InvocationTargetException) {
            runCatching { box.javaClass.getMethod("close").invoke(box) }
            throw e.targetException ?: e
        }
        instance = box
    }

    @Synchronized
    fun stop() = stopLocked()

    val isRunning: Boolean get() = instance != null

    private fun stopLocked() {
        val box = instance ?: return
        instance = null
        runCatching { box.javaClass.getMethod("close").invoke(box) }
    }

    private fun ensureInit(context: Context) {
        if (initialised) return
        val nb4a = platformProxy("libcore.NB4AInterface") { method, _ ->
            when (method.name) {
                "useOfficialAssets" -> false
                else -> defaultValue(method.returnType)
            }
        }
        val platform = platformProxy("libcore.BoxPlatformInterface") { method, _ ->
            when (method.name) {
                // No TUN in SOCKS mode: nothing to protect, openTun never called
                // by a config without a tun inbound.
                "autoDetectInterfaceControl" -> null
                "openTun" -> throw UnsupportedOperationException("TUN not used")
                "useProcFS" -> false
                "wifiState" -> ","
                "uidByPackageName" -> 0
                "packageNameByUid" -> "android"
                "findConnectionOwner" -> -1
                else -> defaultValue(method.returnType)
            }
        }
        val localDns = platformProxy("libcore.LocalDNSTransport") { method, _ ->
            when (method.name) {
                "raw" -> false
                "networkHandle" -> 0L
                else -> defaultValue(method.returnType)
            }
        }
        val cache = File(context.cacheDir, "sing-box").apply { mkdirs() }
        val assets = File(context.filesDir, "sing-box").apply { mkdirs() }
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
            assets.absolutePath + File.separator, 512, false, nb4a, platform, localDns,
        )
        initialised = true
    }

    private fun libcoreClass(): Class<*> = Class.forName("libcore.Libcore")

    private fun platformProxy(
        interfaceName: String,
        handler: (Method, Array<out Any?>?) -> Any?,
    ): Any {
        val iface = Class.forName(interfaceName)
        val invocation = InvocationHandler { _, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(this)
                "equals" -> false
                "toString" -> interfaceName
                else -> handler(method, args)
            }
        }
        return ReflectProxy.newProxyInstance(iface.classLoader, arrayOf(iface), invocation)
    }

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        String::class.java -> ""
        else -> null
    }
}
