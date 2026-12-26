package com.maconnet

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

val MacBg = Color(0xFF070A0F)
val MacSurface = Color(0xFF111722)
val MacSurfaceAlt = Color(0xFF1A2333)
val MacBorder = Color(0xFF263348)
val MacAccent = Color(0xFF38BDF8)
val MacAccentDark = Color(0xFF0284C7)
val MacText = Color(0xFFF1F5F9)
val MacSubtle = Color(0xFF94A3B8)
val MacGreen = Color(0xFF22C55E)
val MacAmber = Color(0xFFF59E0B)
val MacRed = Color(0xFFEF4444)

data class MacDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 8765,
    val token: String = "",
    val macs: List<String> = emptyList(),
    val broadcast: String = "255.255.255.255",
    val version: String = "",
    val online: Boolean = false
) {
    val primaryMac: String get() = macs.firstOrNull().orEmpty()
    val isPaired: Boolean get() = token.isNotEmpty()
    val baseUrl: String get() = "http://$host:$port"
}

data class DisplayInfo(
    val index: Int,
    val id: Long,
    val width: Double,
    val height: Double,
    val isMain: Boolean
)

data class MacStatus(
    val hostname: String = "",
    val version: String = "",
    val osVersion: String = "",
    val ip: String = "",
    val broadcast: String = "255.255.255.255",
    val macs: List<String> = emptyList(),
    val wompAC: Boolean = false,
    val wompBattery: Boolean = false,
    val batteryLevel: Int = 100,
    val isCharging: Boolean = false,
    val onACPower: Boolean = true,
    val volume: Int = 50,
    val isMuted: Boolean = false,
    val brightness: Int = -1,
    val darkMode: Boolean = false,
    val cpuLoadPercent: Int = 0,
    val memoryUsedGB: Double = 0.0,
    val memoryTotalGB: Double = 0.0,
    val frontmostApp: String = "",
    val uptimeSeconds: Int = 0,
    val accessibilityGranted: Boolean = true,
    val screenRecordingGranted: Boolean = true,
    val displays: List<DisplayInfo> = emptyList()
)

data class RunningApp(
    val pid: Int,
    val name: String,
    val bundleId: String,
    val isActive: Boolean
)

data class InstalledApp(
    val name: String,
    val path: String,
    val bundleId: String
)

data class ShellOutput(
    val ok: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String
)

data class ScreenFrame(
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
    val displayIndex: Int,
    val timestampMs: Long
)

data class PairResult(
    val ok: Boolean,
    val token: String = "",
    val hostname: String = "",
    val ip: String = "",
    val broadcast: String = "255.255.255.255",
    val macs: List<String> = emptyList(),
    val error: String = ""
)

class MacClient {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val shortHttpClient = OkHttpClient.Builder()
        .connectTimeout(1500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var activeDevice: MacDevice? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _connectionNote = MutableStateFlow("Disconnected")
    val connectionNote: StateFlow<String> = _connectionNote.asStateFlow()

    private val _screenFrame = MutableStateFlow<ScreenFrame?>(null)
    val screenFrame: StateFlow<ScreenFrame?> = _screenFrame.asStateFlow()

    private val _status = MutableStateFlow<MacStatus?>(null)
    val status: StateFlow<MacStatus?> = _status.asStateFlow()

    fun connect(device: MacDevice) {
        disconnect()
        activeDevice = device
        _connectionNote.value = "Connecting to ${device.name}..."
        val req = Request.Builder()
            .url("ws://${device.host}:${device.port}/ws?token=${device.token}")
            .build()
        webSocket = httpClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connected.value = true
                _connectionNote.value = "Connected"
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                // Handled silently (hello/pong/wake_ack)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                decodeScreenFrame(bytes.toByteArray())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                _connected.value = false
                _connectionNote.value = if (reason.isNotBlank()) reason else "Disconnected"
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _connected.value = false
                _connectionNote.value = "Disconnected"
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _connected.value = false
                _connectionNote.value = if (response?.code == 401) {
                    "Session revoked — pair again"
                } else {
                    "Mac offline or sleeping"
                }
            }
        })
    }

    fun disconnect() {
        webSocket?.close(1000, "Client closed")
        webSocket = null
        _connected.value = false
        _screenFrame.value = null
    }

    private fun decodeScreenFrame(data: ByteArray) {
        if (data.size <= 12) return
        // Header magic: "MCFR"
        if (data[0] != 0x4D.toByte() || data[1] != 0x43.toByte() ||
            data[2] != 0x46.toByte() || data[3] != 0x52.toByte()
        ) return
        val w = ((data[4].toInt() and 0xFF) shl 8) or (data[5].toInt() and 0xFF)
        val h = ((data[6].toInt() and 0xFF) shl 8) or (data[7].toInt() and 0xFF)
        val displayIdx = data[8].toInt() and 0xFF
        val bmp = BitmapFactory.decodeByteArray(data, 12, data.size - 12) ?: return
        _screenFrame.value = ScreenFrame(
            bitmap = bmp,
            width = if (w > 0) w else bmp.width,
            height = if (h > 0) h else bmp.height,
            displayIndex = displayIdx,
            timestampMs = System.currentTimeMillis()
        )
    }

    // MARK: - WebSocket Real-Time Commands

    private fun sendWs(obj: JSONObject) {
        webSocket?.send(obj.toString())
    }

    fun sendMouseMove(dx: Float, dy: Float) {
        sendWs(JSONObject().put("type", "mouse_move").put("dx", dx.toDouble()).put("dy", dy.toDouble()))
    }

    fun sendMouseAbsolute(nx: Float, ny: Float, display: Int = 0) {
        sendWs(JSONObject().put("type", "mouse_abs").put("nx", nx.toDouble()).put("ny", ny.toDouble()).put("display", display))
    }

    fun sendMouseButton(
        button: String = "left",
        action: String = "click",
        nx: Float? = null,
        ny: Float? = null,
        display: Int = 0
    ) {
        val obj = JSONObject()
            .put("type", "mouse_btn")
            .put("button", button)
            .put("action", action)
            .put("display", display)
        if (nx != null && ny != null) {
            obj.put("nx", nx.toDouble()).put("ny", ny.toDouble())
        }
        sendWs(obj)
    }

    fun sendScroll(dx: Float, dy: Float) {
        sendWs(JSONObject().put("type", "scroll").put("dx", dx.toDouble()).put("dy", dy.toDouble()))
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        sendWs(JSONObject().put("type", "text").put("text", text))
    }

    fun sendKey(key: String, modifiers: List<String> = emptyList(), action: String = "tap") {
        val arr = JSONArray()
        modifiers.forEach { arr.put(it) }
        sendWs(JSONObject().put("type", "key").put("key", key).put("modifiers", arr).put("action", action))
    }

    fun sendMedia(key: String) {
        sendWs(JSONObject().put("type", "media").put("key", key))
    }

    fun startStream(display: Int = 0, fps: Int = 18, quality: Double = 0.52, maxWidth: Int = 1280) {
        sendWs(
            JSONObject()
                .put("type", "stream_start")
                .put("display", display)
                .put("fps", fps)
                .put("quality", quality)
                .put("maxWidth", maxWidth)
        )
    }

    fun stopStream() {
        sendWs(JSONObject().put("type", "stream_stop"))
    }

    // MARK: - REST API

    suspend fun fetchInfo(host: String, port: Int): MacDevice? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("http://$host:$port/api/info").get().build()
            shortHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                val json = JSONObject(res.body?.string().orEmpty())
                val macs = json.optJSONArray("macs").toStringList()
                val singleMac = json.optString("mac", "")
                val allMacs = (macs + listOfNotNull(singleMac.takeIf { it.isNotBlank() })).distinct()
                val hostname = json.optString("hostname", host)
                MacDevice(
                    id = allMacs.firstOrNull()?.lowercase() ?: "$host:$port",
                    name = hostname,
                    host = json.optString("ip", host).ifBlank { host },
                    port = json.optInt("port", port),
                    macs = allMacs,
                    broadcast = json.optString("broadcast", "255.255.255.255"),
                    version = json.optString("version", ""),
                    online = true
                )
            }
        }.getOrNull()
    }

    suspend fun pair(host: String, port: Int, pin: String): PairResult = withContext(Dispatchers.IO) {
        runCatching {
            val bodyJson = JSONObject()
                .put("pin", pin.trim())
                .put("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            val req = Request.Builder()
                .url("http://$host:$port/api/pair")
                .post(bodyJson.toString().toRequestBody(jsonType))
                .build()
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
                if (res.isSuccessful && json.optBoolean("ok", false)) {
                    val macs = json.optJSONArray("macs").toStringList()
                    val singleMac = json.optString("mac", "")
                    PairResult(
                        ok = true,
                        token = json.optString("token", ""),
                        hostname = json.optString("hostname", host),
                        ip = json.optString("ip", host).ifBlank { host },
                        broadcast = json.optString("broadcast", "255.255.255.255"),
                        macs = (macs + listOfNotNull(singleMac.takeIf { it.isNotBlank() })).distinct()
                    )
                } else {
                    PairResult(
                        ok = false,
                        error = json.optString("error", "Pairing failed (HTTP ${res.code})")
                    )
                }
            }
        }.getOrElse { PairResult(ok = false, error = it.message ?: "Could not reach Mac") }
    }

    suspend fun sendWakeEndpoint(device: MacDevice): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder()
                .url("${device.baseUrl}/api/wake")
                .post("{}".toRequestBody(jsonType))
            if (device.token.isNotEmpty()) {
                builder.header("Authorization", "Bearer ${device.token}")
            }
            shortHttpClient.newCall(builder.build()).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun unlockMac(device: MacDevice, password: String): Boolean {
        val resp = postAction(
            device,
            JSONObject()
                .put("type", "unlock")
                .put("password", password)
        ) ?: return false
        return resp.optBoolean("ok", false)
    }

    suspend fun refreshStatus(device: MacDevice): MacStatus? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${device.baseUrl}/api/status")
                .header("Authorization", "Bearer ${device.token}")
                .get()
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                val json = JSONObject(res.body?.string().orEmpty())
                val displaysArr = json.optJSONArray("displays") ?: JSONArray()
                val displays = buildList {
                    for (i in 0 until displaysArr.length()) {
                        val d = displaysArr.optJSONObject(i) ?: continue
                        add(
                            DisplayInfo(
                                index = d.optInt("index", i),
                                id = d.optLong("id", 0L),
                                width = d.optDouble("width", 0.0),
                                height = d.optDouble("height", 0.0),
                                isMain = d.optBoolean("isMain", i == 0)
                            )
                        )
                    }
                }
                val parsed = MacStatus(
                    hostname = json.optString("hostname", device.name),
                    version = json.optString("version", ""),
                    osVersion = json.optString("osVersion", ""),
                    ip = json.optString("ip", device.host),
                    broadcast = json.optString("broadcast", device.broadcast),
                    macs = json.optJSONArray("macs").toStringList(),
                    wompAC = json.optBoolean("wompAC", false),
                    wompBattery = json.optBoolean("wompBattery", false),
                    batteryLevel = json.optInt("batteryLevel", 100),
                    isCharging = json.optBoolean("isCharging", false),
                    onACPower = json.optBoolean("onACPower", true),
                    volume = json.optInt("volume", 50),
                    isMuted = json.optBoolean("isMuted", false),
                    brightness = json.optInt("brightness", -1),
                    darkMode = json.optBoolean("darkMode", false),
                    cpuLoadPercent = json.optInt("cpuLoadPercent", 0),
                    memoryUsedGB = json.optDouble("memoryUsedGB", 0.0),
                    memoryTotalGB = json.optDouble("memoryTotalGB", 0.0),
                    frontmostApp = json.optString("frontmostApp", ""),
                    uptimeSeconds = json.optInt("uptimeSeconds", 0),
                    accessibilityGranted = json.optBoolean("accessibilityGranted", true),
                    screenRecordingGranted = json.optBoolean("screenRecordingGranted", true),
                    displays = displays
                )
                _status.value = parsed
                parsed
            }
        }.getOrNull()
    }

    suspend fun fetchApps(device: MacDevice): Pair<List<RunningApp>, List<InstalledApp>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${device.baseUrl}/api/apps")
                    .header("Authorization", "Bearer ${device.token}")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
                    val json = JSONObject(res.body?.string().orEmpty())
                    val rArr = json.optJSONArray("running") ?: JSONArray()
                    val running = buildList {
                        for (i in 0 until rArr.length()) {
                            val o = rArr.optJSONObject(i) ?: continue
                            add(
                                RunningApp(
                                    pid = o.optInt("pid"),
                                    name = o.optString("name"),
                                    bundleId = o.optString("bundleId"),
                                    isActive = o.optBoolean("isActive")
                                )
                            )
                        }
                    }
                    val iArr = json.optJSONArray("installed") ?: JSONArray()
                    val installed = buildList {
                        for (i in 0 until iArr.length()) {
                            val o = iArr.optJSONObject(i) ?: continue
                            add(
                                InstalledApp(
                                    name = o.optString("name"),
                                    path = o.optString("path"),
                                    bundleId = o.optString("bundleId")
                                )
                            )
                        }
                    }
                    running to installed
                }
            }.getOrDefault(emptyList<RunningApp>() to emptyList())
        }

    suspend fun postAction(device: MacDevice, payload: JSONObject): JSONObject? =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${device.baseUrl}/api/action")
                    .header("Authorization", "Bearer ${device.token}")
                    .post(payload.toString().toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    if (raw.isBlank()) JSONObject().put("ok", res.isSuccessful) else JSONObject(raw)
                }
            }.getOrNull()
        }

    suspend fun execShell(device: MacDevice, command: String): ShellOutput {
        val resp = postAction(device, JSONObject().put("type", "exec").put("command", command))
            ?: return ShellOutput(false, -1, "", "Could not reach Mac")
        return ShellOutput(
            ok = resp.optBoolean("ok", false),
            exitCode = resp.optInt("exitCode", -1),
            stdout = resp.optString("stdout", ""),
            stderr = resp.optString("stderr", "")
        )
    }
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return buildList {
        for (i in 0 until length()) {
            val s = optString(i, "")
            if (s.isNotBlank()) add(s)
        }
    }
}
