package com.fivegmag.a5gmsdawareapplication

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Looper
import android.view.View
import androidx.media3.common.util.UnstableApi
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
import org.robolectric.annotation.Config

/**
 * What the landing page does with a source of the application configuration that it cannot use. The activity, the HTTP client and the Media Stream Handler
 * library are the real ones; the Application Provider is a web server of the test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@UnstableApi
class MainActivitySourceUnitTest {
    private val app = RuntimeEnvironment.getApplication() as Application
    private val provider = MockWebServer()
    private val requestedPaths = java.util.Collections.synchronizedList(ArrayList<String>())
    private val bodies = HashMap<String, String>()

    @Before
    fun theApplicationProviderServesTheConfiguration() {
        provider.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestedPaths.add(request.path ?: "")
                val body = bodies[request.path] ?: return MockResponse().setResponseCode(404)
                return MockResponse().setHeader("Content-Type", "application/json").setBody(body)
            }
        }
        provider.start()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_PHONE_NUMBERS)
    }

    @After
    fun theApplicationProviderStops() = provider.shutdown()

    private fun configure(selectedSourceName: String, body: String) {
        bodies["/app_config.json"] = body
        app.getSharedPreferences(SettingsActivity.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(SettingsActivity.PREF_CONFIG_URL, provider.url("/app_config.json").toString())
            .putString(SettingsActivity.PREF_SELECTED_SOURCE_NAME, selectedSourceName)
            .commit()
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

    // The configuration that the application ships names a source of which the address is a placeholder ("http://<YOUR_IP_HERE>:8000/m8.json"), which is not
    // an address at all. The user who chose that source gets the landing page without content, not a crash of the application
    @Test
    fun case_1c07fae2a937_aSourceOfWhichTheAddressIsNotAnAddressGivesAnEmptyLandingPageNotACrash() {
        configure(
            "Docker",
            """{"sources":[{"name":"Docker","m8Url":"http://<YOUR_IP_HERE>:8000/m8.json","metadataUrl":"http://<YOUR_IP_HERE>:3344/metadata.json"}]}"""
        )
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        waitFor("the empty landing page") { activity.findViewById<View>(R.id.emptyStateText).visibility == View.VISIBLE }
        assertEquals("nothing is requested at the address that is none", listOf("/app_config.json"), requestedPaths.toList())
    }
}
