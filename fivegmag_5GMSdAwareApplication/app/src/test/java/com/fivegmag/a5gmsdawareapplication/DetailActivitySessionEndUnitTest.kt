package com.fivegmag.a5gmsdawareapplication

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.Button
import androidx.media3.common.util.UnstableApi
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerBundleKeys as Keys
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerEvents
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerMessageTypes as Types
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlingStates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
 * What the detail screen does when the media delivery session ends: the session is destroyed at M6 whatever state it is in, and the screen is ready for the
 * user to start the session again. The activity, the Media Stream Handler library and the Messenger protocol are the real ones; the Media Session Handler
 * is the double (MediaSessionHandlerDouble).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@UnstableApi
class DetailActivitySessionEndUnitTest {
    private val entry = """{"externalServiceId":"svc-1","name":"Big Buck Bunny","entryPoints":[{"locator":"https://m4.example/bbb/manifest.mpd","contentType":"application/dash+xml","profiles":[]}]}"""
    private val session = "mds-7"

    private val app = RuntimeEnvironment.getApplication() as Application
    private val handler = MediaSessionHandlerDouble()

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

    private fun play(intent: Intent): ActivityController<DetailActivity> {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent).setup()
        controller.get().findViewById<Button>(R.id.playButton).performClick()
        idle()
        return controller
    }

    // TS 26.510 clause 11.2.2.2: destroyMediaDeliverySession() ends the media delivery session and releases the resources that the Media Session Handler allocated;
    // clause 11.2.2.1: the identifier of the session is the return value of createMediaDeliverySession(), and the session that could not be activated is in the state ERRORED
    @Test
    fun case_55ec7b9206fd_aSessionThatTheMediaSessionHandlerCreatedButNeverActivatedIsDestroyedWhenTheScreenStops() {
        val controller = play(intent(true))
        handler.answer(Types.CREATE_MEDIA_DELIVERY_SESSION_REPLY) {
            putString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER, session)
            putString(Keys.SESSION_HANDLING_STATE, SessionHandlingStates.ERRORED)
        }
        val before = handler.received.size
        controller.pause().stop()
        idle()
        val ended = handler.received.drop(before).filter { it.what == Types.DESTROY_MEDIA_DELIVERY_SESSION }
        assertEquals("the session that the reply named is destroyed once", listOf(session), ended.map { it.data.getString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER) })
    }

    // The same for the session that was activated: the identifier that the reply gave and the one of the notification are the same session, destroyed once
    @Test
    fun case_55ec7b9206fd_aSessionThatWasCreatedAndActivatedIsDestroyedOnce() {
        val controller = play(intent(true))
        handler.answer(Types.CREATE_MEDIA_DELIVERY_SESSION_REPLY) {
            putString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER, session)
            putString(Keys.SESSION_HANDLING_STATE, SessionHandlingStates.ACTIVE)
        }
        handler.notify(SessionHandlerEvents.Notification.SESSION_HANDLING_ACTIVATED, session)
        val before = handler.received.size
        controller.pause().stop()
        idle()
        val ended = handler.received.drop(before).filter { it.what == Types.DESTROY_MEDIA_DELIVERY_SESSION }
        assertEquals(listOf(session), ended.map { it.data.getString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER) })
    }

    // TS 26.501 clause 4.2.2: the 5GMSd-Aware Application acts on user input; the Play button starts the session. After the session has ended with the screen
    // stopped, a user who comes back to the screen finds the Play button that starts the session again, not a player that has nothing to play
    @Test
    fun case_84eac1672d59_afterTheSessionHasEndedTheUserCanStartItAgainWithThePlayButton() {
        val controller = play(intent(false))
        handler.notify(SessionHandlerEvents.Notification.SESSION_HANDLING_ACTIVATED, session)
        val playLabel = controller.get().getString(R.string.play_button)
        controller.pause().stop()
        idle()
        controller.restart().start().resume()
        idle()
        val activity = controller.get()
        val button = activity.findViewById<Button>(R.id.playButton)
        assertTrue("the Play button works again", button.isEnabled)
        assertEquals(playLabel, button.text.toString())
        assertEquals("the poster is back", View.VISIBLE, activity.findViewById<View>(R.id.detailPosterImage).visibility)
        assertEquals("the player is gone", View.GONE, activity.findViewById<View>(R.id.detailPlayerView).visibility)
        assertEquals("no panel of a session that has ended", View.GONE, activity.findViewById<View>(R.id.policyPanel).visibility)
        val starts = handler.messagesOfType(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE).size
        button.performClick()
        idle()
        assertEquals("a second tap starts a second session", starts + 1, handler.messagesOfType(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE).size)
    }
}
