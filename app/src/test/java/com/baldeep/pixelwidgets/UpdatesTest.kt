package com.baldeep.pixelwidgets

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h917dp-night-420dpi")
class UpdatesTest {
    @get:Rule(order = 0)
    val host = object : ExternalResource() {
        override fun before() {
            shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java))
        }
    }

    @get:Rule(order = 1)
    val ui = createComposeRule()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val app = ByteArray(200_000) { (it % 251).toByte() }
    private val sum = MessageDigest.getInstance("SHA-256").digest(app).joinToString("") { "%02x".format(it) }
    private val url = "https://github.com/baldeeptiwana/pixel-widgets/releases/download/v1.99/pixel-widgets.apk"
    private val release = Release(99, "1.99", url, app.size.toLong(), sum)

    private fun answer(tag: String = "v1.99", name: String = "pixel-widgets.apk", from: String = url) =
        """{"tag_name":"$tag","assets":[{"name":"pictures.zip","browser_download_url":"x","size":5},
            {"name":"$name","browser_download_url":"$from","size":${app.size},"digest":"sha256:$sum"}]}"""

    @After
    fun reset() {
        Updates.open = { throw IOException("no network") }
        Updates.set(UpdateState.Unknown())
    }

    @Test
    fun readsGitHubsAnswer() {
        assertEquals(release, Updates.read(answer()))
        assertNull(Updates.read(answer(name = "other.apk")))
        assertNull(Updates.read(answer(tag = "nightly")))
        assertNull(Updates.read(answer(from = "https://example.com/pixel-widgets.apk")))
    }

    @Test
    fun onlyAHigherNumberIsAnUpdate() = runBlocking {
        val mine = Updates.installed(ctx).first
        Updates.open = { answer(tag = "v1.${mine + 1}").byteInputStream() }
        assertTrue(Updates.look(ctx) is UpdateState.Ready)
        Updates.open = { answer(tag = "v1.$mine").byteInputStream() }
        assertEquals(UpdateState.Newest, Updates.look(ctx))
        Updates.open = { "<html>".byteInputStream() }
        assertEquals(UpdateState.Unknown(failed = true), Updates.look(ctx))
        // Going offline does not hide an update that was found
        Updates.open = { throw IOException() }
        assertEquals(UpdateState.Ready(release), Updates.look(ctx, UpdateState.Ready(release)))
    }

    @Test
    fun aBrokenDownloadIsRefused() {
        val file = File(ctx.cacheDir, "update.apk")
        for (bad in listOf(app.copyOf(1000), app.copyOf().also { it[5] = 0 })) {
            Updates.open = { bad.inputStream() }
            assertTrue(runCatching { load() }.exceptionOrNull() is IOException)
            assertEquals(false, file.exists())
        }
        Updates.open = { app.inputStream() }
        load()
        assertArrayEquals(app, file.readBytes())
        // The next try needs no network
        Updates.open = { throw IOException() }
        load()
    }

    /** Waits off the main thread, which the progress needs. */
    private fun load() {
        var end: Result<Unit>? = null
        val t = Thread { end = runCatching { runBlocking { Updates.download(ctx, release) {} } } }.apply { start() }
        while (t.isAlive) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(5) }
        end!!.getOrThrow()
    }

    @Test
    fun aTapDownloadsAndHandsTheAppToAndroid() {
        Updates.open = { app.inputStream() }
        Updates.install(ctx, release)
        val until = System.currentTimeMillis() + 10_000
        val installer = ctx.packageManager.packageInstaller
        while (installer.mySessions.isEmpty() && System.currentTimeMillis() < until) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals(ctx.packageName, installer.mySessions.single().appPackageName)
        assertEquals(UpdateState.Installing(release), Updates.state.value)
    }

    @Test
    fun androidsAnswers() {
        fun say(status: Int, extra: Intent.() -> Unit = {}): UpdateState {
            Updates.set(UpdateState.Installing(release))
            UpdateReceiver().onReceive(ctx, Intent().putExtra(PackageInstaller.EXTRA_STATUS, status).apply(extra))
            return Updates.state.value
        }
        assertEquals(UpdateState.Installing(release, asked = true), say(PackageInstaller.STATUS_PENDING_USER_ACTION) { putExtra(Intent.EXTRA_INTENT, Intent("confirm")) })
        assertEquals("confirm", shadowOf(ctx).nextStartedActivity.action)
        assertEquals(UpdateState.Ready(release), say(PackageInstaller.STATUS_FAILURE_ABORTED))
        assertTrue((say(PackageInstaller.STATUS_FAILURE_CONFLICT) as UpdateState.Ready).problem!!.contains("key"))
    }

    @Test
    fun theButtonAsksForPermissionOnceAndThenUpdates() {
        var allowed by mutableStateOf(false)
        val taps = mutableListOf<String>()
        ui.setContent { AppTheme { UpdateCard(UpdateState.Ready(release), "1.98", allowed, {}, { taps += "allow" }, { taps += it.name }) } }
        ui.onNodeWithText("Allow updates").performClick()
        allowed = true
        ui.onNodeWithText("Update").performClick()
        assertEquals(listOf("allow", "1.99"), taps)
    }
}
