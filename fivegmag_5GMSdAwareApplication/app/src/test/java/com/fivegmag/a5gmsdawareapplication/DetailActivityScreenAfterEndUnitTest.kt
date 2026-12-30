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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The parts of the detail screen that the tests of the session end leave out: every view that the start of the playback changed is as before the tap on Play,
 * and a reply of the Media Session Handler that names no session does not make the application forget the session that it knows. The activity, the Media
 * Stream Handler library and the Messenger protocol of the common library are the real ones; the Media Session Handler is the double (MediaSessionHandlerDouble).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@UnstableApi
class DetailActivityScreenAfterEndUnitTest {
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

    // TS 26.501 clause 4.2.2: the 5GMSd-Aware Application acts on user input; after the session has ended the screen is as it was before the user tapped Play
    @Test
    fun case_84eac1672d59_afterTheSessionHasEndedEveryViewThatPlayChangedIsAsBeforePlay() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent(false)).setup()
        val activity = controller.get()
        val before = listOf(R.id.detailPosterImage, R.id.posterGradient, R.id.detailPlayerView, R.id.representation_info, R.id.policyPanel).map { activity.findViewById<View>(it).visibility }
        activity.findViewById<Button>(R.id.playButton).performClick()
        idle()
        handler.notify(SessionHandlerEvents.Notification.SESSION_HANDLING_ACTIVATED, session)
        controller.pause().stop()
        idle()
        controller.restart().start().resume()
        idle()
        val after = listOf(R.id.detailPosterImage, R.id.posterGradient, R.id.detailPlayerView, R.id.representation_info, R.id.policyPanel).map { activity.findViewById<View>(it).visibility }
        assertEquals(before, after)
    }

    // TS 26.510 clause 11.2.2.1: the Media Session Handler assigns the identifier of a media delivery session if the creation is successful; a creation that fails has none
    // to return, and the session that the application knows is destroyed all the same when the screen stops
    @Test
    fun case_55ec7b9206fd_aReplyThatNamesNoSessionDoesNotMakeTheApplicationForgetTheSessionItKnows() {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent(true)).setup()
        controller.get().findViewById<Button>(R.id.playButton).performClick()
        idle()
        handler.answer(Types.CREATE_MEDIA_DELIVERY_SESSION_REPLY) {
            putString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER, session)
            putString(Keys.SESSION_HANDLING_STATE, SessionHandlingStates.ACTIVE)
        }
        handler.answer(Types.CREATE_MEDIA_DELIVERY_SESSION_REPLY) {
            putString(Keys.SESSION_HANDLING_STATE, SessionHandlingStates.ERRORED)
        }
        val before = handler.received.size
        controller.pause().stop()
        idle()
        val ended = handler.received.drop(before).filter { it.what == Types.DESTROY_MEDIA_DELIVERY_SESSION }
        assertEquals(listOf(session), ended.map { it.data.getString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER) })
    }
}
