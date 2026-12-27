package com.maconnect

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class SavedMacStore(context: Context) {
    private val prefs = context.getSharedPreferences("maconnect_devices", Context.MODE_PRIVATE)
    private val _devices = MutableStateFlow(loadAll())
    val devices: StateFlow<List<MacDevice>> = _devices.asStateFlow()

    fun save(device: MacDevice, replaceRemote: Boolean = false, replaceAll: Boolean = false) {
        val current = _devices.value.toMutableList()
        val idx = current.indexOfFirst {
            it.id == device.id ||
                (it.primaryMac.isNotEmpty() && it.primaryMac.equals(device.primaryMac, ignoreCase = true)) ||
                (it.host.isNotBlank() && it.host == device.host && it.port == device.port) ||
                (it.remoteHost.isNotBlank() && it.remoteHost.equals(device.remoteHost, ignoreCase = true) && it.effectiveRemotePort == device.effectiveRemotePort)
        }
        val merged = if (idx >= 0) {
            val old = current[idx]
            if (replaceAll) {
                device.copy(
                    id = old.id,
                    token = device.token.ifEmpty { old.token }
                )
            } else {
                val keepRemoteHost = if (replaceRemote) device.remoteHost else device.remoteHost.ifBlank { old.remoteHost }
                val keepRemotePort = if (replaceRemote) device.remotePort else if (device.remoteHost.isNotBlank()) device.remotePort else old.remotePort
                val keepRemoteTls = if (replaceRemote) device.remoteUseTls else if (device.remoteHost.isNotBlank()) device.remoteUseTls else old.remoteUseTls
                device.copy(
                    id = if (device.primaryMac.isNotEmpty()) device.primaryMac.lowercase() else old.id,
                    host = device.host.ifBlank { old.host },
                    port = if (device.host.isNotBlank()) device.port else old.port,
                    remoteHost = keepRemoteHost,
                    remotePort = keepRemotePort,
                    remoteUseTls = keepRemoteTls,
                    token = device.token.ifEmpty { old.token },
                    macs = (device.macs + old.macs).map { it.lowercase() }.distinct(),
                    broadcast = device.broadcast.ifBlank { old.broadcast }
                )
            }
        } else {
            device
        }
        if (idx >= 0) current[idx] = merged else current.add(0, merged)
        persist(current)
        _devices.value = current
    }

    fun remove(id: String) {
        val next = _devices.value.filterNot { it.id == id }
        persist(next)
        _devices.value = next
    }

    private fun loadAll(): List<MacDevice> {
        val raw = prefs.getString("saved_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val macsArr = o.optJSONArray("macs") ?: JSONArray()
                    val macs = buildList {
                        for (j in 0 until macsArr.length()) {
                            val m = macsArr.optString(j, "")
                            if (m.isNotBlank()) add(m)
                        }
                    }
                    add(
                        MacDevice(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            host = o.optString("host"),
                            port = o.optInt("port", 8765),
                            remoteHost = o.optString("remoteHost", ""),
                            remotePort = o.optInt("remotePort", 0),
                            remoteUseTls = o.optBoolean("remoteUseTls", false),
                            token = o.optString("token", ""),
                            macs = macs,
                            broadcast = o.optString("broadcast", "255.255.255.255"),
                            version = o.optString("version", ""),
                            online = false
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<MacDevice>) {
        val arr = JSONArray()
        list.forEach { d ->
            val macs = JSONArray()
            d.macs.forEach { macs.put(it) }
            arr.put(
                JSONObject()
                    .put("id", d.id)
                    .put("name", d.name)
                    .put("host", d.host)
                    .put("port", d.port)
                    .put("remoteHost", d.remoteHost)
                    .put("remotePort", d.remotePort)
                    .put("remoteUseTls", d.remoteUseTls)
                    .put("token", d.token)
                    .put("macs", macs)
                    .put("broadcast", d.broadcast)
                    .put("version", d.version)
            )
        }
        prefs.edit().putString("saved_json", arr.toString()).apply()
    }
}

class MacDiscovery(context: Context) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private val _discovered = MutableStateFlow<List<MacDevice>>(emptyList())
    val discovered: StateFlow<List<MacDevice>> = _discovered.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    fun start() {
        stop()
        runCatching {
            multicastLock = wifiManager?.createMulticastLock("maconnect_mdns")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                _scanning.value = false
            }

            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
                _scanning.value = false
            }

            override fun onDiscoveryStarted(serviceType: String?) {
                _scanning.value = true
            }

            override fun onDiscoveryStopped(serviceType: String?) {
                _scanning.value = false
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                resolveService(serviceInfo)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val lostName = serviceInfo.serviceName
                _discovered.value = _discovered.value.filterNot { it.name == lostName }
            }
        }
        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices("_maconnect._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            _scanning.value = false
        }
    }

    fun stop() {
        discoveryListener?.let {
            runCatching { nsdManager.stopServiceDiscovery(it) }
        }
        discoveryListener = null
        _scanning.value = false
        runCatching { multicastLock?.release() }
        multicastLock = null
    }

    @Suppress("DEPRECATION")
    private fun resolveService(service: NsdServiceInfo) {
        runCatching {
            nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}

                override fun onServiceResolved(info: NsdServiceInfo) {
                    val attrs = info.attributes ?: emptyMap()
                    fun attr(k: String): String = attrs[k]?.let { String(it, Charsets.UTF_8) }.orEmpty()

                    val host = info.host?.hostAddress ?: attr("ip")
                    if (host.isBlank()) return
                    val port = if (info.port > 0) info.port else attr("port").toIntOrNull() ?: 8765
                    val name = attr("name").ifBlank { info.serviceName }
                    val macs = attr("macs")
                        .split(",")
                        .map { it.trim().lowercase() }
                        .filter { it.isNotBlank() }
                        .ifEmpty { listOfNotNull(attr("mac").trim().lowercase().takeIf { it.isNotBlank() }) }
                    val bcast = attr("bcast").ifBlank { "255.255.255.255" }
                    val version = attr("ver")

                    val dev = MacDevice(
                        id = macs.firstOrNull() ?: "$host:$port",
                        name = name,
                        host = host,
                        port = port,
                        macs = macs,
                        broadcast = bcast,
                        version = version,
                        online = true
                    )
                    val next = _discovered.value.toMutableList()
                    val idx = next.indexOfFirst { it.id == dev.id || (it.host == dev.host && it.port == dev.port) }
                    if (idx >= 0) next[idx] = dev else next.add(dev)
                    _discovered.value = next
                }
            })
        }
    }
}
