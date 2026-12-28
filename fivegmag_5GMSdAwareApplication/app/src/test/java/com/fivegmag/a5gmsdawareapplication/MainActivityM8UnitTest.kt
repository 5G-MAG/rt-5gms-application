package com.fivegmag.a5gmsdawareapplication

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.Message
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.RecyclerView
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerBundleKeys as Keys
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerMessageTypes as Types
import com.fivegmag.a5gmscommonlibrary.models.ServiceListEntry
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The landing page of the application is driven by the service announcement that the 5GMSd Application Provider serves at reference point M8
 * (the application configuration, the service list and the metadata over HTTP). The activities, the HTTP client and the Media Stream Handler
 * library are the real ones; the Application Provider is a web server of the test and the Media Session Handler is a double.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@UnstableApi
class MainActivityM8UnitTest {
    private val m5BaseUrl = "http://m5.example/3gpp-maf-sessionhandling/v1/"
    private val announcement = """{"m5BaseUrl":"$m5BaseUrl","serviceList":[
        {"externalServiceId":"svc-bbb","name":"VoD: Big Buck Bunny","entryPoints":[
            {"locator":"http://m4.example/bbb/manifest.mpd","contentType":"application/dash+xml","profiles":["urn:mpeg:dash:profile:isoff-live:2011"]},
            {"locator":"http://m4.example/bbb/pull","protocol":"urn:3gpp:5gms:content-protocol:http-pull","profiles":[]}]},
        {"externalServiceId":"svc-live","name":"Live: LiveSim","entryPoints":[
            {"locator":"http://m4.example/live/dash.mpd","contentType":"application/dash+xml","profiles":[]}]}]}"""
    private val metadata = """{"VoD: Big Buck Bunny":{"title":"Big Buck Bunny","description":"A large and lovable bunny.","posterUrl":"","mediaType":"movie"},
        "Live: LiveSim":{"title":"LiveSim","description":"Emulated live content.","posterUrl":"","mediaType":"tv_show"}}"""

    private val app = RuntimeEnvironment.getApplication() as Application
    private val provider = MockWebServer()
    private val handler = MediaSessionHandlerDouble()
    private val requestedPaths = java.util.Collections.synchronizedList(ArrayList<String>())

    /** While set, the answer to the request of the service list waits for the test */
    @Volatile
    private var serviceListHeld: CountDownLatch? = null

    @Before
    fun theApplicationProviderServesTheAnnouncement() {
        provider.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestedPaths.add(request.method + " " + request.path)
                return when (request.path) {
                    "/app_config.json" -> json(
                        """{"sources":[{"name":"Test provider","m8Url":"${provider.url("/m8.json")}","metadataUrl":"${provider.url("/metadata.json")}"}]}"""
                    )
                    "/m8.json" -> {
                        serviceListHeld?.await(20, TimeUnit.SECONDS)
                        json(announcement)
                    }
                    "/metadata.json" -> json(metadata)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        provider.start()
        handler.serveBindsOf(app)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_PHONE_NUMBERS)
        app.getSharedPreferences(SettingsActivity.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(SettingsActivity.PREF_CONFIG_URL, provider.url("/app_config.json").toString()).commit()
    }

    @After
    fun theApplicationProviderStops() {
        serviceListHeld?.countDown()
        provider.shutdown()
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timeout: $what; requests so far: $requestedPaths" }
            idle()
            Thread.sleep(20)
        }
    }

    private fun start(): ActivityController<MainActivity> = Robolectric.buildActivity(MainActivity::class.java).setup()

    private fun grid(activity: MainActivity): RecyclerView = activity.findViewById(R.id.contentGrid)

    private fun itemCount(activity: MainActivity) = grid(activity).adapter?.itemCount ?: 0

    private fun layOut(view: RecyclerView) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1080, 4000)
    }

    /** The row labels of the landing page, in order */
    private fun rowLabels(activity: MainActivity): List<String> {
        val grid = grid(activity)
        layOut(grid)
        return (0 until (grid.adapter?.itemCount ?: 0)).mapNotNull { grid.findViewHolderForAdapterPosition(it)?.itemView?.findViewById<TextView>(R.id.categoryLabel)?.text?.toString() }
    }

    /** The titles of the cards of the row with the label */
    private fun cardTitles(activity: MainActivity, label: String): List<String> {
        val grid = grid(activity)
        layOut(grid)
        for (position in 0 until (grid.adapter?.itemCount ?: 0)) {
            val row = grid.findViewHolderForAdapterPosition(position)?.itemView ?: continue
            if (row.findViewById<TextView>(R.id.categoryLabel)?.text?.toString() != label) continue
            val cards = row.findViewById<RecyclerView>(R.id.categoryRecyclerView)
            layOut(cards)
            return (0 until (cards.adapter?.itemCount ?: 0)).mapNotNull { cards.findViewHolderForAdapterPosition(it)?.itemView?.findViewById<TextView>(R.id.contentTitle)?.text?.toString() }
        }
        return emptyList()
    }

    /** The hero banner, the first row of the landing page: the featured item, a tap on it selects it */
    private fun tapTheHeroBanner(activity: MainActivity): Intent {
        val grid = grid(activity)
        layOut(grid)
        grid.findViewHolderForAdapterPosition(0)!!.itemView.performClick()
        return shadowOf(activity).nextStartedActivity
    }

    private fun Message.entry(): ServiceListEntry {
        data.classLoader = ServiceListEntry::class.java.classLoader
        @Suppress("DEPRECATION")
        return data.getParcelable("serviceListEntry")!!
    }

    // TS 26.501 clauses 5.1 (item 4), 5.2.4 (step 2) and 5.13.2 (step 2): the 5GMSd-Aware Application triggers the Service Announcement and Content Discovery procedure at M8d
    @Test
    fun case_1c07fae2a937_dc76ed5b8f83_theApplicationTriggersTheServiceAnnouncementAtM8WhenItStartsAndListsWhatTheProviderAnnounces() {
        assertTrue("nothing has been requested before the application starts", requestedPaths.isEmpty())
        val activity = start().get()
        waitFor("the service list on the screen") { itemCount(activity) > 0 }
        assertEquals(listOf("GET /app_config.json", "GET /m8.json", "GET /metadata.json"), requestedPaths.toList())
        assertEquals(listOf("Movies", "TV Shows"), rowLabels(activity))
        assertEquals(listOf("Big Buck Bunny"), cardTitles(activity, "Movies"))
        assertEquals(listOf("LiveSim"), cardTitles(activity, "TV Shows"))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.emptyStateText).visibility)
    }

    // TS 26.501 clauses 4.2.3 and 5.1 (item 4): the Service Access Information, or a reference to it, is provided with the service announcement information at M8d;
    // TS 26.512 clause 4.10: the entry points of M8d are provided to the 5GMSd Client to initiate the media session, and several alternative entry points of a service may be provided
    @Test
    fun case_1c07fae2a937_55f677ed2e94_57c60fdf655d_theEntryPointsAndTheReferenceOfTheAnnouncementReachTheMediaSessionHandlerUnchanged() {
        val activity = start().get()
        waitFor("the service list on the screen") { itemCount(activity) > 0 }
        val detail = Robolectric.buildActivity(DetailActivity::class.java, tapTheHeroBanner(activity)).setup().get()
        detail.findViewById<Button>(R.id.playButton).performClick()
        idle()
        assertEquals("the base URL of the Media AF comes from the announcement", m5BaseUrl, handler.lastOfType(Types.SET_M5_ENDPOINT).data.getString("m5BaseUrl"))
        val given = handler.lastOfType(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE).entry()
        assertEquals("svc-bbb", given.externalServiceId)
        assertEquals("VoD: Big Buck Bunny", given.name)
        val entryPoints = given.entryPoints!!
        assertEquals(listOf("http://m4.example/bbb/manifest.mpd", "http://m4.example/bbb/pull"), entryPoints.map { it.locator })
        assertEquals("application/dash+xml", entryPoints[0].contentType)
        assertEquals(listOf("urn:mpeg:dash:profile:isoff-live:2011"), entryPoints[0].profiles)
        assertEquals("urn:3gpp:5gms:content-protocol:http-pull", entryPoints[1].protocol)
    }

    // TS 26.501 clause 4.2.2: the 5GMSd-Aware Application may act based on user input; the session starts when the user taps Play
    @Test
    fun case_84eac1672d59_aTapOnAnItemOpensTheDetailScreenAndTheSessionStartsOnlyWhenTheUserTapsPlay() {
        val activity = start().get()
        waitFor("the service list on the screen") { itemCount(activity) > 0 }
        assertTrue("no session before the user acts", handler.received.isEmpty())
        val opened = tapTheHeroBanner(activity)
        assertEquals(DetailActivity::class.java.name, opened.component?.className)
        assertEquals("Big Buck Bunny", opened.getStringExtra(DetailActivity.EXTRA_TITLE))
        assertEquals(m5BaseUrl, opened.getStringExtra(DetailActivity.EXTRA_M5_BASE_URL))
        assertTrue(opened.getStringExtra(DetailActivity.EXTRA_SERVICE_LIST_ENTRY_JSON)!!.contains("svc-bbb"))
        val detail = Robolectric.buildActivity(DetailActivity::class.java, opened).setup().get()
        idle()
        assertTrue("the detail screen alone starts no session", handler.received.isEmpty())
        detail.findViewById<Button>(R.id.playButton).performClick()
        idle()
        assertEquals(Types.REGISTER_CLIENT, handler.received.first().what)
        assertEquals(1, handler.messagesOfType(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE).size)
    }

    // TS 26.501 clause 4.2.2: the 5GMSd-Aware Application may include functions that neither the 5GMSd Client nor the 5G UE provides, for example service and content discovery
    @Test
    fun case_dd19bfe003f3_theApplicationOffersTheContentOfTheProviderWithItsMetadataAndOpensTheDetailsOfAnItem() {
        val activity = start().get()
        waitFor("the service list on the screen") { itemCount(activity) > 0 }
        val opened = tapTheHeroBanner(activity)
        val detail = Robolectric.buildActivity(DetailActivity::class.java, opened).setup().get()
        assertEquals("Big Buck Bunny", detail.findViewById<TextView>(R.id.detailTitle).text.toString())
        assertEquals("A large and lovable bunny.", detail.findViewById<TextView>(R.id.detailDescription).text.toString())
        assertEquals("the titles of the cards are those of the metadata, not the names of the services", listOf("LiveSim"), cardTitles(activity, "TV Shows"))
    }

    // TS 26.501 clause 5.1: the 5GMSd-Aware Application receives application data from the 5GMSd Application Provider before receiving the downlink streaming media
    @Test
    fun case_2febabaecb89_theListOfServicesComesFromTheProviderAndNothingCanBePlayedBeforeItHasArrived() {
        serviceListHeld = CountDownLatch(1)
        val activity = start().get()
        waitFor("the request of the service list") { requestedPaths.contains("GET /m8.json") }
        idle()
        assertEquals("no content while the answer of the provider is outstanding", 0, itemCount(activity))
        assertTrue(handler.received.isEmpty())
        serviceListHeld!!.countDown()
        waitFor("the service list on the screen") { itemCount(activity) > 0 }
        assertEquals(listOf("Big Buck Bunny"), cardTitles(activity, "Movies"))
    }
}
