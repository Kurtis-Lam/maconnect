package com.maconnect

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val version: String,
    val apkUrl: String,
    val notes: String = ""
)

sealed class UpdateCheckResult {
    data class Found(val release: ReleaseInfo) : UpdateCheckResult()
    data class Failed(val message: String) : UpdateCheckResult()
}

object AppUpdater {

    private const val OWNER_REPO = "Kurtis-Lam/maconnect"
    private const val API_LATEST = "https://api.github.com/repos/$OWNER_REPO/releases/latest"
    private const val USER_AGENT = "MAConnect-Android-Updater"
    private val SEMVER_REGEX = Regex("^\\d+\\.\\d+\\.\\d+$")

    private val checkClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun currentVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty().trim()

    /**
     * Checks GitHub Releases API (/releases/latest), matching the AutoClaude updater pattern:
     * - Validates strict SemVer tag_name (e.g. v2.1.0).
     * - Requires an actual uploaded .apk asset before exposing the update.
     * - Returns exact release notes and browser_download_url.
     */
    suspend fun fetchLatestRelease(): UpdateCheckResult = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(API_LATEST)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Accept", "application/vnd.github+json")
                .header("Cache-Control", "no-cache")
                .header("Pragma", "no-cache")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            checkClient.newCall(req).execute().use { res ->
                when {
                    res.code == 404 ->
                        return@withContext UpdateCheckResult.Failed("No release found on GitHub.")
                    !res.isSuccessful ->
                        return@withContext UpdateCheckResult.Failed("GitHub answered HTTP ${res.code}. Try again later.")
                }
                val raw = res.body?.string().orEmpty()
                val json = JSONObject(raw)
                val version = json.optString("tag_name", "").trim().removePrefix("v").removePrefix("V")
                if (!SEMVER_REGEX.matches(version)) {
                    return@withContext UpdateCheckResult.Failed("The latest release has no valid version number.")
                }
                val notes = json.optString("body", "").trim()
                val assets = json.optJSONArray("assets") ?: JSONArray()
                var apkUrl = ""
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                        apkUrl = url
                        break
                    }
                }
                if (apkUrl.isBlank()) {
                    return@withContext UpdateCheckResult.Failed("Version $version is still being published. Try again shortly.")
                }
                UpdateCheckResult.Found(
                    ReleaseInfo(
                        version = version,
                        apkUrl = apkUrl,
                        notes = notes
                    )
                )
            }
        }.getOrElse {
            UpdateCheckResult.Failed(it.message ?: "Could not reach GitHub.")
        }
    }

    fun isNewer(latest: String, current: String): Boolean {
        val new = parse(latest) ?: return false
        val old = parse(current) ?: return false
        for (i in 0 until maxOf(new.size, old.size)) {
            val difference = new.getOrElse(i) { 0 } - old.getOrElse(i) { 0 }
            if (difference != 0) return difference > 0
        }
        return false
    }

    suspend fun download(
        context: Context,
        release: ReleaseInfo,
        onProgress: (Float?) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (!release.apkUrl.startsWith("https://github.com/")) {
            throw IOException("Invalid update address")
        }
        val directory = updateDirectory(context).apply { mkdirs() }
        val target = File(directory, "maconnect-v${release.version}.apk")
        if (target.exists() && target.length() > 100_000L) {
            onProgress(1f)
            return@withContext target
        }
        directory.listFiles()?.forEach { it.delete() }
        val partial = File(directory, "maconnect-v${release.version}.part")
        val request = Request.Builder()
            .url(release.apkUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", USER_AGENT)
            .build()
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answered HTTP ${response.code}")
            val body = response.body ?: throw IOException("Download was empty")
            val total = body.contentLength()
            var done = 0L
            if (total <= 0L) onProgress(null)
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0L) {
                            onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            if (done < 100_000L || (total > 0L && done != total)) {
                partial.delete()
                throw IOException("Download was incomplete ($done bytes)")
            }
        }
        if (!partial.renameTo(target)) throw IOException("Could not save the update")
        onProgress(1f)
        target
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    suspend fun clearDownloads(context: Context) = withContext(Dispatchers.IO) {
        updateDirectory(context).deleteRecursively()
    }

    private fun updateDirectory(context: Context) = File(context.cacheDir, "updates")

    private fun parse(version: String): List<Int>? {
        val cleaned = version.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        if (cleaned.isBlank()) return null
        val parts = cleaned.split(".").map { it.toIntOrNull() }
        return if (parts.any { it == null }) null else parts.filterNotNull()
    }
}

@Composable
fun UpdateGate(owner: LifecycleOwner, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("maconnect_update", Context.MODE_PRIVATE) }
    val current = remember { AppUpdater.currentVersion(context) }

    fun saveCached(info: ReleaseInfo?) {
        val edit = prefs.edit()
        if (info != null && AppUpdater.isNewer(info.version, current)) {
            edit.putString("latest", info.version)
                .putString("latest_url", info.apkUrl)
                .putString("latest_notes", info.notes)
        } else {
            edit.remove("latest").remove("latest_url").remove("latest_notes")
        }
        edit.apply()
    }

    var release by remember {
        val cachedVer = prefs.getString("latest", null)
        val cachedUrl = prefs.getString("latest_url", null)
        val cachedNotes = prefs.getString("latest_notes", "").orEmpty()
        val initial = if (!cachedVer.isNullOrBlank() && !cachedUrl.isNullOrBlank() && AppUpdater.isNewer(cachedVer, current)) {
            ReleaseInfo(version = cachedVer, apkUrl = cachedUrl, notes = cachedNotes)
        } else {
            saveCached(null)
            null
        }
        mutableStateOf(initial)
    }
    var initialCheckDone by remember { mutableStateOf(false) }

    val required = release?.takeIf { AppUpdater.isNewer(it.version, current) }

    LaunchedEffect(owner) {
        if (required == null) AppUpdater.clearDownloads(context)
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            when (val result = AppUpdater.fetchLatestRelease()) {
                is UpdateCheckResult.Found -> {
                    release = if (AppUpdater.isNewer(result.release.version, current)) result.release else null
                    saveCached(release)
                }
                is UpdateCheckResult.Failed -> Unit
            }
            initialCheckDone = true
        }
    }

    when {
        required != null -> UpdateScreen(
            current = current,
            release = required,
            onUpdateRelease = { next ->
                val active = next?.takeIf { AppUpdater.isNewer(it.version, current) }
                release = active
                saveCached(active)
            }
        )
        !initialCheckDone -> CheckingUpdateScreen(current)
        else -> content()
    }
}

@Composable
private fun CheckingUpdateScreen(current: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(color = MacAccent, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(16.dp))
        Text("MAConnect", color = MacText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "Checking GitHub for updates (v$current)...",
            color = MacSubtle,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun UpdateScreen(
    current: String,
    release: ReleaseInfo,
    onUpdateRelease: (ReleaseInfo?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun downloadAndInstall() {
        if (downloading || checking) return
        error = null
        downloading = true
        progress = 0f
        scope.launch {
            runCatching {
                // Re-check GitHub right before downloading so we never install a release behind.
                val target = when (val fresh = AppUpdater.fetchLatestRelease()) {
                    is UpdateCheckResult.Found -> {
                        onUpdateRelease(fresh.release)
                        if (!AppUpdater.isNewer(fresh.release.version, current)) return@runCatching
                        fresh.release
                    }
                    is UpdateCheckResult.Failed -> release
                }
                val apk = AppUpdater.download(context, target) { progress = it }
                AppUpdater.install(context, apk)
            }.onFailure { error = it.message ?: "Update failed" }
            downloading = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (context.packageManager.canRequestPackageInstalls()) downloadAndInstall()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MacBg)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Update Required", color = MacText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            "You have version $current.\nInstall version ${release.version} to keep using MAConnect.",
            color = MacSubtle,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp, bottom = 16.dp)
        )
        if (release.notes.isNotBlank()) {
            Text(
                release.notes,
                color = MacSubtle,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .verticalScroll(rememberScrollState())
                    .background(MacSurface, RoundedCornerShape(12.dp))
                    .padding(14.dp)
            )
            Spacer(Modifier.height(20.dp))
        } else {
            Spacer(Modifier.height(12.dp))
        }

        if (downloading) {
            val pct = progress
            if (pct != null) {
                LinearProgressIndicator(
                    progress = { pct },
                    color = MacAccent,
                    trackColor = MacSurfaceAlt,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Downloading ${(pct * 100).toInt()}%",
                    color = MacSubtle,
                    modifier = Modifier.padding(top = 12.dp)
                )
            } else {
                LinearProgressIndicator(
                    color = MacAccent,
                    trackColor = MacSurfaceAlt,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Downloading update...",
                    color = MacSubtle,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        } else {
            Button(
                enabled = !checking,
                onClick = {
                    if (context.packageManager.canRequestPackageInstalls()) {
                        downloadAndInstall()
                    } else {
                        permissionLauncher.launch(
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MacAccent, contentColor = Color.Black),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Update to v${release.version}", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                enabled = !checking,
                onClick = {
                    scope.launch {
                        error = null
                        checking = true
                        when (val result = AppUpdater.fetchLatestRelease()) {
                            is UpdateCheckResult.Found -> onUpdateRelease(result.release)
                            is UpdateCheckResult.Failed -> error = result.message
                        }
                        checking = false
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp)
            ) {
                Text(if (checking) "Checking..." else "Check GitHub Again", color = MacText)
            }
        }
        error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}
