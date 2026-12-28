package com.fivegmag.a5gmsdawareapplication

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.os.Message
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerBundleKeys as Keys
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerEvents
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerMessageTypes as Types
import com.fivegmag.a5gmscommonlibrary.models.ServiceListEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * The detail screen of the application drives the Media Session Handler through the client API at reference point M6. The activity, the Media Stream
 * Handler library and the Messenger protocol of the common library are the real ones; the Media Session Handler is a double that records what the
 * application sends and sends back the answers and the notification events (MediaSessionHandlerDouble).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@UnstableApi
class DetailActivityM6UnitTest {
    private val entry = """{"externalServiceId":"svc-1","name":"Big Buck Bunny","entryPoints":[{"locator":"https://m4.example/bbb/manifest.mpd","contentType":"application/dash+xml","profiles":["urn:mpeg:dash:profile:isoff-live:2011"]}]}"""
    private val session = "mds-7"

    private val app = RuntimeEnvironment.getApplication() as Application
    private val handler = MediaSessionHandlerDouble()

    @Before
    fun theMediaSessionHandlerServesTheBind() = handler.serveBindsOf(app)

    private fun intent(withEntry: Boolean = true, vararg extras: Pair<String, Any>): Intent {
        val intent = Intent(app, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_TITLE, "Big Buck Bunny")
        if (withEntry) {
            intent.putExtra(DetailActivity.EXTRA_SERVICE_LIST_ENTRY_JSON, entry).putExtra(DetailActivity.EXTRA_M5_BASE_URL, "http://m5.example/3gpp-maf-sessionhandling/v1/")
        }
        for ((key, value) in extras) when (value) {
            is String -> intent.putExtra(key, value)
            is Boolean -> intent.putExtra(key, value)
            is Long -> intent.putExtra(key, value)
            else -> throw IllegalArgumentException(key)
        }
        return intent
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** The user opens the screen and taps Play: the application connects to the Media Session Handler */
    private fun play(intent: Intent): ActivityController<DetailActivity> {
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent).setup()
        controller.get().findViewById<Button>(R.id.playButton).performClick()
        idle()
        return controller
    }

    private fun playAndActivate(vararg extras: Pair<String, Any>): ActivityController<DetailActivity> {
        val controller = play(intent(true, *extras))
        handler.notify(SessionHandlerEvents.Notification.SESSION_HANDLING_ACTIVATED, session)
        return controller
    }

    private fun click(activity: DetailActivity, id: Int) {
        activity.findViewById<Button>(id).performClick()
        idle()
    }

    private fun Message.entry(): ServiceListEntry {
        data.classLoader = ServiceListEntry::class.java.classLoader
        @Suppress("DEPRECATION")
        return data.getParcelable("serviceListEntry")!!
    }

    // TS 26.510 clause 5.4.3: the Media-aware Application invokes a method of the Media Session Handler at M6 with an estimate of the data volume
    @Test
    fun case_47ed4f7145fb_anEstimateOfTheDataVolumeGoesWithTheActivationOfThePolicyAtM6() {
        val activity = playAndActivate(
            DetailActivity.EXTRA_SERVICE_OPERATION_POINT to "BackgroundTransfer",
            DetailActivity.EXTRA_ESTIMATED_TRANSFER_VOLUME to 2_500_000L
        ).get()
        click(activity, R.id.policyActivateButton)
        val request = handler.lastOfType(Types.ACTIVATE_POLICY).data
        assertEquals(session, request.getString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER))
        assertEquals("BackgroundTransfer", request.getString(Keys.SERVICE_OPERATION_POINT_REFERENCE))
        assertEquals(2_500_000L, request.getLong(Keys.ESTIMATED_TRANSFER_VOLUME))
    }

    @Test
    fun case_47ed4f7145fb_withoutAnEstimateNoDataVolumeIsInventedForThePolicy() {
        val activity = playAndActivate(DetailActivity.EXTRA_SERVICE_OPERATION_POINT to "BackgroundTransfer").get()
        click(activity, R.id.policyActivateButton)
        val request = handler.lastOfType(Types.ACTIVATE_POLICY).data
        assertEquals("BackgroundTransfer", request.getString(Keys.SERVICE_OPERATION_POINT_REFERENCE))
        assertFalse(request.containsKey(Keys.ESTIMATED_TRANSFER_VOLUME))
    }

    // TS 26.510 clause 5.4.3: the application subscribes to notifications of the Media Session Handler at M6. The Messenger API has no per-event subscription: the client that
    // registers with the Media Session Handler is the one that gets the notifications
    @Test
    fun case_85d0dc8c3114_theApplicationRegistersWithTheMediaSessionHandlerAndShowsTheBackgroundDataTransferOpportunity() {
        val activity = play(intent()).get()
        val registration = handler.received.first()
        assertEquals(Types.REGISTER_CLIENT, registration.what)
        assertNotNull(registration.replyTo)
        handler.notify(SessionHandlerEvents.DynamicPolicy.BACKGROUND_DATA_TRANSFER_OPPORTUNITY, session) {
            putString(Keys.SERVICE_OPERATION_POINT_REFERENCE, "BackgroundTransfer")
            putString(Keys.WINDOW_START, "2026-12-29T01:00:00Z")
            putString(Keys.WINDOW_END, "2026-12-29T05:00:00Z")
        }
        val log = activity.findViewById<TextView>(R.id.policyLog).text.toString()
        assertTrue(log, log.contains(SessionHandlerEvents.DynamicPolicy.BACKGROUND_DATA_TRANSFER_OPPORTUNITY))
        assertTrue(log, log.contains("windowStart=2026-12-29T01:00:00Z"))
        assertTrue(log, log.contains("windowEnd=2026-12-29T05:00:00Z"))
    }

    // TS 26.510 clause 6.3: the Media Session Handler handles the request for a 3GPP Service URL; the application only hands the URL over
    @Test
    fun case_e75354f81dcb_aServiceUrlIsHandedToTheMediaSessionHandlerWhichStartsTheSession() {
        val url = "https://launch.3gppservices.org/ms/svc-1?contentId=bbb"
        play(intent(false, DetailActivity.EXTRA_SERVICE_URL to url))
        assertEquals(url, handler.lastOfType(Types.LAUNCH_SERVICE_URL).data.getString(Keys.SERVICE_URL))
        for (type in listOf(Types.CREATE_MEDIA_DELIVERY_SESSION, Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE, Types.SET_M5_ENDPOINT)) {
            assertTrue("the application starts nothing itself: message $type", handler.messagesOfType(type).isEmpty())
        }
    }

    @Test
    fun case_e75354f81dcb_aServiceUrlCanBeRequestedByTheUrlHandlerOfTheMediaSessionHandler() {
        val url = "https://launch.3gppservices.org/ms/svc-1?contentId=bbb"
        val activity = play(intent(false, DetailActivity.EXTRA_SERVICE_URL to url, DetailActivity.EXTRA_SERVICE_URL_BY_INTENT to true)).get()
        val request = shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(Intent.ACTION_VIEW, request.action)
        assertEquals(url, request.dataString)
        assertEquals("the Media Session Handler of the application itself", app.packageName, request.`package`)
        assertTrue(handler.messagesOfType(Types.LAUNCH_SERVICE_URL).isEmpty())
    }

    // TS 26.501 clause 5.2.5.2: the application passes the access token via an M6 API call when it invokes the Media Session Handler to activate media session handling
    @Test
    fun case_d8cddd429443_2c4894e1e661_theAccessTokenIsPassedWithTheCreationOfTheMediaDeliverySession() {
        play(intent(true, DetailActivity.EXTRA_USE_CREATE_MEDIA_DELIVERY_SESSION to true, DetailActivity.EXTRA_ACCESS_TOKEN to "tok-4711"))
        val request = handler.lastOfType(Types.CREATE_MEDIA_DELIVERY_SESSION).data
        assertEquals("tok-4711", request.getString(Keys.ACCESS_TOKEN))
    }

    @Test
    fun case_d8cddd429443_2c4894e1e661_noAccessTokenIsInventedWhenTheApplicationHasNone() {
        play(intent(true, DetailActivity.EXTRA_USE_CREATE_MEDIA_DELIVERY_SESSION to true))
        val request = handler.lastOfType(Types.CREATE_MEDIA_DELIVERY_SESSION).data
        assertFalse(request.containsKey(Keys.ACCESS_TOKEN))
    }

    // TS 26.510 clause 5.4.2.1: the explicit initiation of media session handling by the application gives the external service identifier and, optionally, the Media Entry Point URL
    @Test
    fun case_961847b08219_theApplicationStartsTheMediaDeliverySessionExplicitlyWithTheEntryPointOfTheService() {
        play(intent(true, DetailActivity.EXTRA_USE_CREATE_MEDIA_DELIVERY_SESSION to true))
        val request = handler.lastOfType(Types.CREATE_MEDIA_DELIVERY_SESSION).data
        assertEquals("svc-1", request.getString(Keys.SERVICE_ID))
        assertEquals("Big Buck Bunny", request.getString(Keys.CONTENT_ID))
        assertEquals("https://m4.example/bbb/manifest.mpd", request.getString(Keys.ENTRY_POINT))
        assertTrue(handler.messagesOfType(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE).isEmpty())
    }

    // TS 26.510 clause 5.4.2.1: subsequent interactions at M6 cite the media delivery session identifier that the Media Session Handler allocated
    @Test
    fun case_4b24f7c75526_everyLaterInteractionAtM6CitesTheMediaDeliverySessionIdentifier() {
        val controller = playAndActivate(
            DetailActivity.EXTRA_SERVICE_OPERATION_POINT to "Standard",
            DetailActivity.EXTRA_COMPONENT_REFERENCE to "video"
        )
        val activity = controller.get()
        val before = handler.received.size
        click(activity, R.id.policyPointsButton)
        click(activity, R.id.policyBdtButton)
        click(activity, R.id.policyActivateButton)
        click(activity, R.id.policyDeactivateButton)
        click(activity, R.id.policyStatusButton)
        click(activity, R.id.policyRecommendationButton)
        click(activity, R.id.policyBoostButton)
        handler.notify(SessionHandlerEvents.ConsumptionReporting.NEW_CONSUMPTION_REPORT, session)
        handler.notify(SessionHandlerEvents.MetricsReporting.NEW_METRICS_REPORT, session)
        controller.pause().stop()
        idle()
        val calls = handler.received.drop(before)
        assertEquals(
            listOf(
                Types.GET_SERVICE_OPERATION_POINTS, Types.GET_BDT_INFO, Types.ACTIVATE_POLICY, Types.DEACTIVATE_POLICY, Types.GET_DYNAMIC_POLICY_STATUS,
                Types.REQUEST_BIT_RATE_RECOMMENDATION, Types.REQUEST_DELIVERY_BOOST, Types.GET_CONSUMPTION_REPORTING_STATUS, Types.GET_METRICS_REPORTING_STATUS,
                Types.DESTROY_MEDIA_DELIVERY_SESSION
            ),
            calls.map { it.what }
        )
        calls.forEach { assertEquals("message ${it.what}", session, it.data.getString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER)) }
        // the status query that the application makes when the session is activated cites it as well
        assertEquals(session, handler.lastOfType(Types.GET_SESSION_STATUS).data.getString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER))
    }

    @Test
    fun case_4b24f7c75526_theApplicationCitesNoIdentifierBeforeTheMediaSessionHandlerHasNominatedOne() {
        val activity = play(intent(true, DetailActivity.EXTRA_SERVICE_OPERATION_POINT to "Standard")).get()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.policyPanel).visibility)
        assertEquals(
            listOf(Types.REGISTER_CLIENT, Types.SET_M5_ENDPOINT, Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE),
            handler.received.map { it.what }
        )
    }

    // TS 26.501 clause 8.1 step 27: the 5GMS-Aware Application informs the Media Session Handler that the 5GMS session has ended (TS 26.510 clause 5.4.2.1: citing the identifier)
    @Test
    fun case_55ec7b9206fd_whenThePlaybackStopsTheMediaSessionHandlerIsToldThatTheSessionHasEnded() {
        val controller = play(intent())
        handler.notify(SessionHandlerEvents.Notification.SESSION_HANDLING_ACTIVATED, session)
        val before = handler.received.size
        controller.pause().stop()
        idle()
        val ended = handler.received.drop(before)
        assertEquals(listOf(Types.DESTROY_MEDIA_DELIVERY_SESSION), ended.map { it.what })
        assertEquals(session, ended.single().data.getString(Keys.MEDIA_DELIVERY_SESSION_IDENTIFIER))
        assertEquals("the connection to the Media Session Handler is closed afterwards", 1, shadowOf(app).unboundServiceConnections.size)
    }

    // TS 26.512 clause 13.2.3.2 and TS 26.501 clause 5.13.2 step 3a: the application informs the Media Player of the impending playback through M7d
    @Test
    fun case_3439cfce8002_theMediaPlayerIsInitialisedBeforeTheMediaSessionHandlerIsAskedToStartPlayback() {
        var playerAtTheStart: Any? = "not asked"
        lateinit var view: PlayerView
        handler.onReceive = { message ->
            if (message.what == Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE) playerAtTheStart = view.player
        }
        val controller = Robolectric.buildActivity(DetailActivity::class.java, intent()).setup()
        view = controller.get().findViewById(R.id.detailPlayerView)
        assertNull("no Media Player before the user starts the playback", view.player)
        controller.get().findViewById<Button>(R.id.playButton).performClick()
        idle()
        assertNotNull("the Media Player existed when the Media Session Handler was asked to start", playerAtTheStart)
        assertTrue(playerAtTheStart !== "not asked")
    }

    // TS 26.512 clause 4.10: the application initiates the media session by providing the entry point of M8d to the 5GMSd Client; how M6, M7 and M11 are realised in the client is an
    // implementation choice (TS 26.501 clause 4.2.2): here the Media Stream Handler library takes the service list entry and hands it to the Media Session Handler
    @Test
    fun case_57c60fdf655d_theEntryPointOfTheServiceListEntryIsGivenToTheClientToInitiateTheSession() {
        play(intent())
        assertEquals("http://m5.example/3gpp-maf-sessionhandling/v1/", handler.lastOfType(Types.SET_M5_ENDPOINT).data.getString("m5BaseUrl"))
        val given = handler.lastOfType(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE).entry()
        assertEquals("svc-1", given.externalServiceId)
        val entryPoint = given.entryPoints!!.single()
        assertEquals("https://m4.example/bbb/manifest.mpd", entryPoint.locator)
        assertEquals("application/dash+xml", entryPoint.contentType)
        assertEquals(listOf("urn:mpeg:dash:profile:isoff-live:2011"), entryPoint.profiles)
    }

    // TS 26.501 clause 5.1: the application receives the application data of the Application Provider before it streams: without it Play starts nothing
    @Test
    fun case_2febabaecb89_withoutTheDataOfTheProviderThePlayButtonStartsNothing() {
        val activity = Robolectric.buildActivity(DetailActivity::class.java, intent(false)).setup().get()
        activity.findViewById<Button>(R.id.playButton).performClick()
        idle()
        assertTrue(handler.received.isEmpty())
        assertTrue(activity.findViewById<Button>(R.id.playButton).isEnabled)
    }
}
