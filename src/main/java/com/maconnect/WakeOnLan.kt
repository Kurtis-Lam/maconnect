package com.maconnect

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface

enum class WakePhase {
    IDLE,
    SENDING_WOL,
    WAKING_DISPLAY,
    AWAKE,
    TIMEOUT
}

data class WakeProgress(
    val phase: WakePhase = WakePhase.IDLE,
    val message: String = ""
)

object WakeOnLan {

    /**
     * Full Mac Wake Sequence:
     * 1. Blasts standard 102-byte Wake-on-LAN Magic Packets for every known MAC address
     *    to subnet broadcast, local Wi-Fi broadcast, 255.255.255.255, and direct unicast IP
     *    across UDP ports 9 and 7.
     * 2. Simultaneously polls POST /api/wake on the Mac so the instant macOS enters Dark Wake,
     *    MAConnect fires IOPMAssertionDeclareUserActivity + caffeinate -u to turn the display ON!
     */
    suspend fun wakeMac(
        device: MacDevice,
        client: MacClient,
        onProgress: (WakeProgress) -> Unit
    ): Boolean {
        onProgress(WakeProgress(WakePhase.SENDING_WOL, "Sending Wake-on-LAN Magic Packets..."))

        // If the Mac is already awake (or display-sleeping), /api/wake wakes display instantly!
        if (client.sendWakeEndpoint(device)) {
            onProgress(WakeProgress(WakePhase.AWAKE, "${device.name} is awake!"))
            return true
        }

        val macList = device.macs.filter { parseMacBytes(it) != null }
        if (macList.isEmpty()) {
            onProgress(WakeProgress(WakePhase.TIMEOUT, "No MAC address saved for ${device.name}. Connect once while awake first."))
            return false
        }

        val targets = buildTargetAddresses(device)

        // Burst WoL waves while polling /api/wake up to ~38 seconds
        // (closed-lid MacBooks on Wi-Fi often need 15-35s to leave sleep and bring Wi-Fi up)
        val maxAttempts = 24
        for (attempt in 1..maxAttempts) {
            if (attempt <= 8 || attempt % 2 == 0) {
                sendMagicPackets(macList, targets)
            }
            val msg = when {
                attempt <= 3 -> "Sending Wake-on-LAN burst ($attempt/$maxAttempts)..."
                else -> "Waiting for ${device.name} to wake ($attempt/$maxAttempts)..."
            }
            onProgress(WakeProgress(if (attempt <= 3) WakePhase.SENDING_WOL else WakePhase.WAKING_DISPLAY, msg))

            if (client.sendWakeEndpoint(device)) {
                // Send one extra display-wake nudge 400ms later to guarantee full wake
                delay(400)
                client.sendWakeEndpoint(device)
                onProgress(WakeProgress(WakePhase.AWAKE, "${device.name} woke up!"))
                return true
            }
            delay(1400)
        }

        onProgress(
            WakeProgress(
                WakePhase.TIMEOUT,
                "No response after ~38s. With lid closed, plug in AC power or run 'sudo pmset -a womp 1' on your Mac."
            )
        )
        return false
    }

    private suspend fun sendMagicPackets(macs: List<String>, targets: List<InetAddress>) =
        withContext(Dispatchers.IO) {
            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    for (mac in macs) {
                        val packetBytes = buildMagicPacket(mac) ?: continue
                        for (addr in targets) {
                            for (port in intArrayOf(9, 7)) {
                                runCatching {
                                    socket.send(DatagramPacket(packetBytes, packetBytes.size, addr, port))
                                }
                            }
                        }
                    }
                }
            }
        }

    private suspend fun buildTargetAddresses(device: MacDevice): List<InetAddress> =
        withContext(Dispatchers.IO) {
            val result = linkedSetOf<String>()
            if (device.broadcast.isNotBlank()) result.add(device.broadcast)
            if (device.host.isNotBlank()) {
                result.add(device.host)
                // Also derive /24 subnet broadcast as fallback
                val parts = device.host.split(".")
                if (parts.size == 4) {
                    result.add("${parts[0]}.${parts[1]}.${parts[2]}.255")
                }
            }
            // Add broadcast addresses of all local Android Wi-Fi interfaces
            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces()
                while (ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    for (addr in iface.interfaceAddresses) {
                        addr.broadcast?.hostAddress?.let { result.add(it) }
                    }
                }
            }
            result.add("255.255.255.255")
            result.mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
        }

    private fun buildMagicPacket(mac: String): ByteArray? {
        val macBytes = parseMacBytes(mac) ?: return null
        val payload = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) payload[i] = 0xFF.toByte()
        for (i in 0 until 16) {
            System.arraycopy(macBytes, 0, payload, 6 + i * 6, 6)
        }
        return payload
    }

    private fun parseMacBytes(mac: String): ByteArray? {
        val clean = mac.trim().replace("-", ":").split(":")
        if (clean.size != 6) return null
        val bytes = ByteArray(6)
        for (i in 0 until 6) {
            val v = clean[i].toIntOrNull(16) ?: return null
            bytes[i] = v.toByte()
        }
        return bytes
    }
}
