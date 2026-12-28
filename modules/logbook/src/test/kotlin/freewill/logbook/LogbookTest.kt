package freewill.logbook

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LogbookTest {
    private val app = RuntimeEnvironment.getApplication() as Application
    private var verbose = false
    private val log = Logbook(app) { verbose }

    @Test fun `notes small steps only when asked to`() {
        log.detail("one")
        verbose = true
        log.detail("two")
        assertFalse("one" in log.latest(1000))
        assertTrue("two" in log.latest(1000))
    }

    @Test fun `no phone number is ever written down`() {
        listOf("+46701234567", "+46 70-123 45 67", "070-123 45 67", "0701234567", "46701234567").forEach { number ->
            log.clear()
            log.note("From $number.", IllegalStateException("$number broke"))
            assertTrue(number, "From [number]." in log.latest(9000) && "IllegalStateException: [number] broke" in log.latest(9000))
        }
    }

    @Test fun `times, sizes and codes stay`() {
        val text = "01-05 06:38:28.123  1234  5678 m1042 is 183000 of 307200 bytes, code 8, 2026-12-28T06:38"
        log.note(text)
        assertTrue(text in log.latest(1000))
    }

    @Test fun `notes a crash, and leaves the rest to Android`() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        var passedOn = false
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> passedOn = true }
            log.watchCrashes()
            Thread { error("no owner") }.apply { start(); join() }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
        assertTrue(passedOn && "crashed" in log.read() && "no owner" in log.read())
    }

    @Test fun `shares a file that the chosen app may read`() {
        log.note("Hello")
        log.share()
        val send = shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val link = send.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals("content", link.scheme)
        assertTrue("Hello" in app.contentResolver.openInputStream(link)!!.reader().readText())
    }

    @Test fun `stays small, and can be cleared`() {
        repeat(5) { log.note("x".repeat(900_000)) }
        assertTrue(app.filesDir.listFiles()!!.sumOf { it.length() } < 4_000_000)
        log.clear()
        assertEquals("", log.latest(1000))
    }

    @Test fun `once cleared, older ends of the app are gone too`() {
        val ends = shadowOf(app.getSystemService(ActivityManager::class.java))
        ends.addApplicationExitInfo(end("before", System.currentTimeMillis() - 1000))
        assertTrue("before" in log.read())
        log.clear()
        ends.addApplicationExitInfo(end("after", System.currentTimeMillis() + 1000))
        assertTrue("before" !in log.read() && "after" in log.read())
    }

    @Test fun `asks Android for its log as Android wants it`() {
        assertEquals("1766959834.007", logcat(1_766_959_834_007).last())
        assertEquals("0.000", logcat(0).last())
    }

    private fun end(name: String, at: Long) = ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder().setProcessName(name).setTimestamp(at).setReason(ApplicationExitInfo.REASON_CRASH).build()
}
