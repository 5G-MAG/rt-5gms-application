package com.fivegmag.a5gmsdawareapplication

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.widget.Button
import androidx.media3.common.util.UnstableApi
import com.fivegmag.a5gmscommonlibrary.helpers.MediaPlayerStates
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerEvents
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerMessageTypes as Types
import com.fivegmag.a5gmsmediastreamhandler.MediaSessionHandlerAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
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
 * What the detail screen leaves behind when it stops: no Media Player that outlives the media delivery session. The activity, the Media Stream Handler
 * library and the Messenger protocol of the common library are the real ones; the Media Session Handler is the double (MediaSessionHandlerDouble).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@UnstableApi
class DetailActivityMediaPlayerUnitTest {
    private val entry = """{"externalServiceId":"svc-1","name":"Big Buck Bunny","entryPoints":[{"locator":"https://m4.example/bbb/manifest.mpd","contentType":"application/dash+xml","profiles":[]}]}"""

    private val app = RuntimeEnvironment.getApplication() as Application
    private val handler = MediaSessionHandlerDouble()

    @Before
    fun theMediaSessionHandlerServesTheBind() = handler.serveBindsOf(app)

    private fun intent(): Intent = Intent(app, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_TITLE, "Big Buck Bunny")
        .putExtra(DetailActivity.EXTRA_SERVICE_LIST_ENTRY_JSON, entry)
        .putExtra(DetailActivity.EXTRA_M5_BASE_URL, "http://m5.example/3gpp-maf-sessionhandling/v1/")

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun tapPlay(controller: ActivityController<DetailActivity>) {
        controller.get().findViewById<Button>(R.id.playButton).performClick()
    }

    private fun adapterOf(activity: DetailActivity): MediaSessionHandlerAdapter {
        val field = DetailActivity::class.java.getDeclaredField("mediaSessionHandlerAdapter")
        field.isAccessible = true
        return field.get(activity) as MediaSessionHandlerAdapter
    }

    // TS 26.512 clause 13.2.3.9: destroy() ends the Media Player instance, which transitions to the IDLE state and no longer exists; an instance that the
    // application made for a media delivery session that has ended does not stay behind
    @Test
    fun case_55ec7b9206fd_theMediaPlayerOfAScreenThatStoppedIsDestroyed() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent()).setup()
        tapPlay(controller)
        idle()
        val player = adapterOf(controller.get()).getExoPlayerAdapter()
        assertNotEquals("the Media Player is in use before the screen stops", MediaPlayerStates.IDLE, player.getMediaPlayerState())
        controller.pause().stop()
        idle()
        assertEquals(MediaPlayerStates.IDLE, player.getMediaPlayerState())
    }

    // The Media Session Handler has nominated the identifier of the session, the Media Player has not been told it yet (the trigger of the playback has not arrived):
    // the Media Player of the session is destroyed all the same
    @Test
    fun case_55ec7b9206fd_theMediaPlayerOfAnActivatedSessionIsDestroyedWhenTheScreenStops() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent()).setup()
        tapPlay(controller)
        idle()
        handler.notify(SessionHandlerEvents.Notification.SESSION_HANDLING_ACTIVATED, "mds-7")
        val player = adapterOf(controller.get()).getExoPlayerAdapter()
        controller.pause().stop()
        idle()
        assertEquals(MediaPlayerStates.IDLE, player.getMediaPlayerState())
    }

    @Test
    fun case_55ec7b9206fd_everyMediaPlayerThatAScreenMadeIsDestroyedWhenItsSessionEnds() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent()).setup()
        tapPlay(controller)
        idle()
        val first = adapterOf(controller.get()).getExoPlayerAdapter()
        controller.pause().stop()
        idle()
        controller.restart().start().resume()
        tapPlay(controller)
        idle()
        val second = adapterOf(controller.get()).getExoPlayerAdapter()
        assertNotSame("the second tap makes a Media Player of its own", first, second)
        assertNotEquals("the second Media Player is in use", MediaPlayerStates.IDLE, second.getMediaPlayerState())
        controller.pause().stop()
        idle()
        assertEquals("the first Media Player", MediaPlayerStates.IDLE, first.getMediaPlayerState())
        assertEquals("the second Media Player", MediaPlayerStates.IDLE, second.getMediaPlayerState())
    }
}
