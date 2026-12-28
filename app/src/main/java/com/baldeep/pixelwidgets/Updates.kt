package com.baldeep.pixelwidgets

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A version of this app on GitHub. [sha256] is empty if GitHub did not say it. */
data class Release(val number: Long, val name: String, val url: String, val size: Long, val sha256: String)

sealed interface UpdateState {
    /** Not looked yet, or [failed] to look. */
    data class Unknown(val failed: Boolean = false) : UpdateState
    data object Checking : UpdateState
    data object Newest : UpdateState
    /** [problem]: why the last try to install it ended. */
    data class Ready(val release: Release, val problem: String? = null) : UpdateState
    /** [part] runs from 0 to 1. */
    data class Loading(val release: Release, val part: Float) : UpdateState
    /** [asked]: Android shows its own question, and waits for the answer. */
    data class Installing(val release: Release, val asked: Boolean = false) : UpdateState
}

/**
 * Finds the newest release on GitHub, downloads it, and hands it to Android to install over this app. Android itself
 * refuses a file that is not signed with this app's key.
 */
object Updates {
    private const val NEWEST = "https://api.github.com/repos/baldeeptiwana/pixel-widgets/releases/latest"
    private const val FILES = "https://github.com/baldeeptiwana/pixel-widgets/releases/download/"
    private const val FILE = "pixel-widgets.apk"
    /** GitHub answers 60 times an hour, so coming back to the app does not ask again at once. */
    private const val PAUSE = 10 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val current = MutableStateFlow<UpdateState>(UpdateState.Unknown())
    val state: StateFlow<UpdateState> = current
    private var checkedAt = 0L

    /** Replaced by the tests, which have no network. */
    @VisibleForTesting
    var open: (String) -> InputStream = ::connect

    private fun connect(address: String): InputStream {
        val c = URL(address).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        if (c.responseCode != 200) {
            c.disconnect()
            throw IOException("status ${c.responseCode}")
        }
        return c.inputStream
    }

    fun installed(ctx: Context): Pair<Long, String> =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).let { it.longVersionCode to (it.versionName ?: "") }

    /** The release in GitHub's answer, or null if it holds no app. */
    @VisibleForTesting
    fun read(json: String): Release? {
        val o = JSONObject(json)
        val number = Regex("""v1\.(\d+)""").matchEntire(o.getString("tag_name"))?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val files = o.getJSONArray("assets")
        val f = (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.getString("name") == FILE } ?: return null
        val url = f.getString("browser_download_url")
        if (!url.startsWith(FILES)) return null
        return Release(number, "1.$number", url, f.getLong("size"), f.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:") ?: "")
    }

    /** With [asked] by a tap it always looks, otherwise only if the last look was a while ago. */
    fun check(ctx: Context, asked: Boolean) {
        val app = ctx.applicationContext
        when (current.value) {
            is UpdateState.Checking, is UpdateState.Loading, is UpdateState.Installing -> return
            else -> Unit
        }
        val now = System.currentTimeMillis()
        if (!asked && now - checkedAt in 0 until PAUSE) return
        checkedAt = now
        val before = current.value
        current.value = UpdateState.Checking
        scope.launch { current.value = look(app, before) }
    }

    @VisibleForTesting
    suspend fun look(ctx: Context, before: UpdateState = UpdateState.Unknown()): UpdateState = withContext(Dispatchers.IO) {
        try {
            val found = read(open(NEWEST).use { it.bufferedReader().readText() })
            if (found != null && found.number > installed(ctx).first) UpdateState.Ready(found)
            else UpdateState.Newest.also { file(ctx).delete() }
        } catch (e: IOException) {
            before as? UpdateState.Ready ?: UpdateState.Unknown(failed = true)
        } catch (e: JSONException) {
            before as? UpdateState.Ready ?: UpdateState.Unknown(failed = true)
        }
    }

    private fun file(ctx: Context) = File(ctx.cacheDir, "update.apk")

    fun mayInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /** Android's switch that lets this app install a file. It has to be turned on once. */
    fun permission(ctx: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))

    fun install(ctx: Context, release: Release) {
        val app = ctx.applicationContext
        if (current.value is UpdateState.Loading) return
        current.value = UpdateState.Loading(release, 0f)
        scope.launch {
            try {
                download(app, release) { current.value = UpdateState.Loading(release, it) }
                current.value = UpdateState.Installing(release)
                withContext(Dispatchers.IO) { handOver(app, release) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                current.value = UpdateState.Ready(release, "The download didn't finish. Check the connection and try again.")
            } catch (e: RuntimeException) {
                // The installer refuses, for one, an app whose permission was just taken away
                current.value = UpdateState.Ready(release, "Android didn't start the install: ${e.message}")
            }
        }
    }

    /** Leaves the whole file in the cache, checked, or throws. A file that is there from before is used again. */
    @VisibleForTesting
    suspend fun download(ctx: Context, release: Release, onPart: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val to = file(ctx)
        if (to.length() == release.size && release.sha256.isNotEmpty() && to.inputStream().use { sum(it) } == release.sha256) return@withContext
        var done = 0L
        var shown = 0
        open(release.url).use { from ->
            to.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = from.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    done += n
                    val percent = (done * 100 / release.size.coerceAtLeast(1)).toInt().coerceAtMost(100)
                    if (percent != shown) {
                        shown = percent
                        withContext(Dispatchers.Main) { onPart(percent / 100f) }
                    }
                }
            }
        }
        if (done != release.size || (release.sha256.isNotEmpty() && to.inputStream().use { sum(it) } != release.sha256)) {
            to.delete()
            throw IOException("not the whole file")
        }
    }

    private fun sum(from: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = from.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun handOver(ctx: Context, release: Release) {
        val installer = ctx.packageManager.packageInstaller
        // What an earlier try left behind
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(release.size)
            // An app that updates itself may go without Android's question. Where Android asks all the same, UpdateReceiver shows it.
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite(FILE, 0, release.size).use { out ->
                file(ctx).inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // Mutable, because Android adds the outcome to it
            val answer = PendingIntent.getBroadcast(
                ctx, 0, Intent(ctx, UpdateReceiver::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            session.commit(answer.intentSender)
        }
    }

    /** What Android said about the install. After a success this app is already closed, so that never comes here. */
    fun answered(ctx: Context, status: Int, message: String?, question: Intent?) {
        val release = (current.value as? UpdateState.Installing)?.release ?: return
        current.value = when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                question?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                UpdateState.Installing(release, asked = true)
            }
            PackageInstaller.STATUS_SUCCESS -> UpdateState.Newest
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateState.Ready(release)
            PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateState.Ready(release, "There isn't enough free space on the phone.")
            PackageInstaller.STATUS_FAILURE_CONFLICT -> UpdateState.Ready(release, "This file is signed with another key, so Android can't put it over this app.")
            else -> UpdateState.Ready(release, "Android didn't install it" + (message?.let { ": $it" } ?: "."))
        }
    }

    @VisibleForTesting
    fun set(state: UpdateState) {
        current.value = state
        checkedAt = 0L
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = Updates.answered(
        ctx,
        intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
        intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java),
    )
}

/** One quiet line while there is nothing to do, and a card once there is. */
@Composable
fun UpdateCard(state: UpdateState, version: String, allowed: Boolean, onCheck: () -> Unit, onAllow: () -> Unit, onUpdate: (Release) -> Unit) {
    val release = when (state) {
        is UpdateState.Ready -> state.release
        is UpdateState.Loading -> state.release
        is UpdateState.Installing -> state.release
        else -> {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Version $version" + when (state) {
                        UpdateState.Newest -> ", the newest"
                        is UpdateState.Unknown -> if (state.failed) ". Couldn't look for a newer one." else ""
                        else -> ""
                    },
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onCheck, enabled = state != UpdateState.Checking) {
                    Text(if (state == UpdateState.Checking) "Checking…" else "Check for updates")
                }
            }
            return
        }
    }
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Version ${release.name} is here", style = MaterialTheme.typography.titleMedium)
            when (state) {
                is UpdateState.Ready -> {
                    Text(
                        state.problem ?: if (allowed) "You have $version. The app closes to update, and your widgets and settings stay. Open it again after a few seconds."
                        else "You have $version. The first time, Android wants your permission: turn on \"Allow from this source\", then come back here.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (allowed) Button(onClick = { onUpdate(release) }) { Text(if (state.problem == null) "Update" else "Try again") }
                    else Button(onClick = onAllow) { Text("Allow updates") }
                }
                is UpdateState.Loading -> {
                    Text("Downloading, ${(state.part * 100).toInt()}% of ${(release.size + 500_000) / 1_000_000} MB", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { state.part }, modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.Installing -> {
                    Text(
                        if (state.asked) "Android asks if you want to update this app. Tap Update there." else "Installing. The app closes by itself. Open it again after a few seconds.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (state.asked) Button(onClick = { onUpdate(release) }) { Text("Ask again") }
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                else -> Unit
            }
        }
    }
}
