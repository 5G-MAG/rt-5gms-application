package com.fivegmag.a5gmsdawareapplication

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.widget.Button
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerMessageTypes as Types
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * What the detail screen does with a connection to the Media Session Handler that arrives after the screen has stopped: no media delivery session is started
 * for a screen that is gone. The activity, the Media Stream Handler library and the Messenger protocol of the common library are the real ones; the Media
 * Session Handler is the double (MediaSessionHandlerDouble).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@UnstableApi
class DetailActivityLifecycleUnitTest {
    private val entry = """{"externalServiceId":"svc-1","name":"Big Buck Bunny","entryPoints":[{"locator":"https://m4.example/bbb/manifest.mpd","contentType":"application/dash+xml","profiles":[]}]}"""

    private val app = RuntimeEnvironment.getApplication() as Application
    private val handler = MediaSessionHandlerDouble()

    /** The messages with which the application starts a media delivery session at the Media Session Handler */
    private val sessionStarts = setOf(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE, Types.CREATE_MEDIA_DELIVERY_SESSION, Types.LAUNCH_SERVICE_URL)

    @Before
    fun theMediaSessionHandlerServesTheBind() = handler.serveBindsOf(app)

    private fun intent(explicitCreate: Boolean): Intent {
        val intent = Intent(app, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_TITLE, "Big Buck Bunny")
            .putExtra(DetailActivity.EXTRA_SERVICE_LIST_ENTRY_JSON, entry)
            .putExtra(DetailActivity.EXTRA_M5_BASE_URL, "http://m5.example/3gpp-maf-sessionhandling/v1/")
        if (explicitCreate) intent.putExtra(DetailActivity.EXTRA_USE_CREATE_MEDIA_DELIVERY_SESSION, true)
        return intent
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun tapPlay(controller: ActivityController<DetailActivity>) {
        controller.get().findViewById<Button>(R.id.playButton).performClick()
    }

    private fun sessionStartsSent() = handler.received.map { it.what }.filter { it in sessionStarts }

    // TS 26.510 clause 11.2.2.1: every call of createMediaDeliverySession() creates a new media delivery session; clause 11.2.2.2: destroyMediaDeliverySession()
    // ends it. The user who leaves the screen before the connection to the Media Session Handler is established has no session to end, so none is started
    @Test
    fun case_55ec7b9206fd_aScreenThatStoppedBeforeTheConnectionWasEstablishedStartsNoSession() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent(false)).setup()
        tapPlay(controller)
        controller.pause().stop()
        idle()
        assertEquals("no session is started for a screen that has stopped", emptyList<Int>(), sessionStartsSent())
    }

    @Test
    fun case_55ec7b9206fd_aScreenThatStoppedBeforeTheConnectionWasEstablishedCreatesNoExplicitSession() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent(true)).setup()
        tapPlay(controller)
        controller.pause().stop()
        idle()
        assertEquals("no session is created for a screen that has stopped", emptyList<Int>(), sessionStartsSent())
    }

    // The connection that arrives after the screen has stopped is not kept: the library marks the instance connected when it arrives, nothing would close it
    @Test
    fun case_55ec7b9206fd_aConnectionThatArrivesAfterTheScreenStoppedIsClosed() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent(false)).setup()
        tapPlay(controller)
        controller.pause().stop()
        idle()
        assertEquals("the connection to the Media Session Handler is closed", 1, shadowOf(app).unboundServiceConnections.size)
    }

    // The control of the tests above: the user who stays gets the session, once
    @Test
    fun case_55ec7b9206fd_aScreenThatStaysStartsItsSessionOnce() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent(false)).setup()
        tapPlay(controller)
        idle()
        assertEquals(listOf(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE), sessionStartsSent())
    }

    // The user who leaves before the connection of the first tap was established, comes back and taps Play again: the Media Session Handler is connected twice, once for
    // each tap. The connection of the first tap is closed without use: it starts no session and makes no Media Player; the connection of the second tap starts the one
    // session with the one Media Player. The tasks of the main looper run one by one, so that every Media Player that the view is given is seen
    @Test
    fun case_55ec7b9206fd_theLateConnectionOfAnEarlierTapMakesNoMediaPlayerAndStartsNoSecondSession() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent(false)).setup()
        val view = controller.get().findViewById<PlayerView>(R.id.detailPlayerView)
        tapPlay(controller)
        controller.pause().stop()
        controller.restart().start().resume()
        tapPlay(controller)
        val looper = shadowOf(Looper.getMainLooper())
        val playersSeen = java.util.IdentityHashMap<Any, Boolean>()
        var tasks = 0
        while (!looper.isIdle && tasks++ < 1000) {
            looper.runOneTask()
            view.player?.let { playersSeen[it] = true }
        }
        assertEquals("one Media Player is made for the two taps", 1, playersSeen.size)
        assertEquals(listOf(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE), sessionStartsSent())
    }
}
