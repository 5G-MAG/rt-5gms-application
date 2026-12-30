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
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.fivegmag.a5gmscommonlibrary.helpers.SessionHandlerMessageTypes as Types
import com.fivegmag.a5gmscommonlibrary.models.ServiceListEntry
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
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
 * What the landing page does with the service announcement of the 5GMSd Application Provider at reference point M8: the text of the strings that it carries
 * reaches the Media Session Handler as the provider wrote it, and the source that the user chose stays the source of the page when the page is refreshed.
 * The activities, the HTTP client and the Media Stream Handler library are the real ones; the Application Provider is a web server of the test and the Media
 * Session Handler is the double (MediaSessionHandlerDouble).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@UnstableApi
class MainActivityAnnouncementUnitTest {
    private val m5BaseUrl = "http://m5.example/3gpp-maf-sessionhandling/v1/"

    // the name and the external service identifier of a service are strings of the provider: they can carry a double quotation mark and a backslash
    private val quotedName = "Das \"Wort\" zum Sonntag \\ 1"
    private val quotedId = "svc-\"q\"\\1"

    private fun announcement(name: String, externalServiceId: String) = """{"m5BaseUrl":"$m5BaseUrl","serviceList":[
        {"externalServiceId":"${escaped(externalServiceId)}","name":"${escaped(name)}","entryPoints":[
            {"locator":"http://m4.example/x/manifest.mpd","contentType":"application/dash+xml","profiles":[]}]}]}"""

    private fun escaped(text: String) = text.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun metadata(name: String, title: String) =
        """{"${escaped(name)}":{"title":"$title","description":"d","posterUrl":"","mediaType":"movie"}}"""

    private val app = RuntimeEnvironment.getApplication() as Application
    private val provider = MockWebServer()
    private val handler = MediaSessionHandlerDouble()
    private val requestedPaths = java.util.Collections.synchronizedList(ArrayList<String>())

    private val bodies = HashMap<String, String>()

    @Before
    fun theApplicationProviderServesTheAnnouncements() {
        provider.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestedPaths.add(request.path ?: "")
                val body = bodies[request.path] ?: return MockResponse().setResponseCode(404)
                return MockResponse().setHeader("Content-Type", "application/json").setBody(body)
            }
        }
        provider.start()
        handler.serveBindsOf(app)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_PHONE_NUMBERS)
    }

    @After
    fun theApplicationProviderStops() = provider.shutdown()

    private fun configure(selectedSourceName: String?, sources: List<Triple<String, String, String>>) {
        val list = sources.joinToString(",") { (name, m8, meta) ->
            """{"name":"$name","m8Url":"${provider.url(m8)}","metadataUrl":"${provider.url(meta)}"}"""
        }
        bodies["/app_config.json"] = """{"sources":[$list]}"""
        val prefs = app.getSharedPreferences(SettingsActivity.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(SettingsActivity.PREF_CONFIG_URL, provider.url("/app_config.json").toString())
        if (selectedSourceName != null) prefs.putString(SettingsActivity.PREF_SELECTED_SOURCE_NAME, selectedSourceName)
        prefs.commit()
    }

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

    // TS 26.501 clause 5.1 (item 4): the Service Access Information, or a reference to it, is provided with the service announcement information at M8d; the
    // external service identifier of the entry is the one that the Media Session Handler cites at M5, so it reaches the Media Session Handler as the provider wrote it
    @Test
    fun case_55f677ed2e94_theNameAndTheExternalServiceIdentifierOfAnAnnouncedServiceReachTheMediaSessionHandlerAsTheProviderWroteThem() {
        bodies["/m8.json"] = announcement(quotedName, quotedId)
        bodies["/metadata.json"] = metadata(quotedName, "Das Wort")
        configure(null, listOf(Triple("Quoted", "/m8.json", "/metadata.json")))
        val activity = start().get()
        waitFor("the service list on the screen") { itemCount(activity) > 0 }
        assertEquals("the metadata is found by the name that the provider wrote", listOf("Das Wort"), cardTitles(activity, "Movies"))
        val detail = Robolectric.buildActivity(DetailActivity::class.java, tapTheHeroBanner(activity)).setup().get()
        detail.findViewById<Button>(R.id.playButton).performClick()
        idle()
        val given = handler.lastOfType(Types.START_PLAYBACK_BY_SERVICE_LIST_ENTRY_MESSAGE).entry()
        assertEquals(quotedId, given.externalServiceId)
        assertEquals(quotedName, given.name)
    }

    // The user chose the second source of the configuration: the page that the user refreshes is the page of that source
    @Test
    fun case_dc76ed5b8f83_aRefreshOfThePageKeepsTheSourceThatTheUserChose() {
        bodies["/m8-a.json"] = announcement("Alpha", "svc-a")
        bodies["/meta-a.json"] = metadata("Alpha", "Alpha Film")
        bodies["/m8-b.json"] = announcement("Beta", "svc-b")
        bodies["/meta-b.json"] = metadata("Beta", "Beta Film")
        configure("Provider B", listOf(Triple("Provider A", "/m8-a.json", "/meta-a.json"), Triple("Provider B", "/m8-b.json", "/meta-b.json")))
        val activity = start().get()
        waitFor("the service list of the chosen source on the screen") { itemCount(activity) > 0 }
        assertEquals(listOf("Beta Film"), cardTitles(activity, "Movies"))

        val swipe = activity.findViewById<SwipeRefreshLayout>(R.id.swipeRefresh)
        val listener = SwipeRefreshLayout::class.java.getDeclaredField("mListener").also { it.isAccessible = true }.get(swipe) as SwipeRefreshLayout.OnRefreshListener
        requestedPaths.clear()
        swipe.isRefreshing = true
        listener.onRefresh()
        waitFor("the refresh has completed") { !swipe.isRefreshing }
        assertEquals(listOf("/app_config.json", "/m8-b.json", "/meta-b.json"), requestedPaths.toList())
        assertEquals(listOf("Beta Film"), cardTitles(activity, "Movies"))
    }

    private fun announcementWithMembers(m5Member: String) = """{$m5Member"serviceList":[
        {"externalServiceId":"svc-1","name":"Alpha","entryPoints":[
            {"locator":"http://m4.example/x/manifest.mpd","contentType":"application/dash+xml","profiles":[]}]}]}"""

    /** The base URL of the Media Session Handler that the landing page gives to the detail screen of the first card, for an announcement with the member */
    private fun m5BaseUrlOfTheFirstCard(m5Member: String): String? {
        bodies["/m8.json"] = announcementWithMembers(m5Member)
        bodies["/metadata.json"] = metadata("Alpha", "Alpha Film")
        configure(null, listOf(Triple("Source", "/m8.json", "/metadata.json")))
        val activity = start().get()
        waitFor("the service list on the screen") { itemCount(activity) > 0 }
        return tapTheHeroBanner(activity).getStringExtra(DetailActivity.EXTRA_M5_BASE_URL)
    }

    // A string that the announcement gives as the JSON literal null is no text: the application has the empty string, not the four letters of the literal
    @Test
    fun case_55f677ed2e94_aStringThatTheAnnouncementGivesAsNullIsEmptyNotTheTextNull() {
        assertEquals("", m5BaseUrlOfTheFirstCard("\"m5BaseUrl\":null,"))
    }

    // The same for a string that the announcement leaves out
    @Test
    fun case_55f677ed2e94_aStringThatTheAnnouncementLeavesOutIsEmptyNotTheTextNull() {
        assertEquals("", m5BaseUrlOfTheFirstCard(""))
    }
}
