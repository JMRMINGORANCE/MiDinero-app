package com.midinero.control.share

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import com.midinero.control.MiDineroApp
import com.midinero.control.TestApp
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Firebase solo se usa para los avisos de los perfiles compartidos, y solo si se comparte alguno. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class SharePushTest {
    private val app = ApplicationProvider.getApplicationContext<MiDineroApp>()

    @After
    fun tearDown() = FirebaseApp.getApps(app).toList().forEach { it.delete() }

    /** Lo dice la política de privacidad: quien no comparte nada no se conecta a nada, tampoco a Google. */
    @Test
    fun sinCompartirFirebaseNoSeEnciende() {
        assertEquals(emptyList<FirebaseApp>(), FirebaseApp.getApps(app))
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PROVIDERS)
        assertEquals("nada lo enciende al abrir la app", emptyList<String>(), info.providers.orEmpty().map { it.name }.filter { "firebase" in it.lowercase() })
        val meta = app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA).metaData
        for (name in listOf("firebase_messaging_auto_init_enabled", "firebase_analytics_collection_enabled")) {
            assertTrue(name, meta.containsKey(name))
            assertFalse(name, meta.getBoolean(name))
        }
    }

    @Test
    fun alCompartirSeEnciendeConElProyectoDeLaApp() {
        val file = JSONObject(File("google-services.json").readText())
        val client = file.getJSONArray("client").getJSONObject(0)
        val options = SharePush.start(app)!!.options
        assertEquals(file.getJSONObject("project_info").getString("project_id"), options.projectId)
        assertEquals(file.getJSONObject("project_info").getString("project_number"), options.gcmSenderId)
        assertEquals(client.getJSONObject("client_info").getString("mobilesdk_app_id"), options.applicationId)
        assertEquals(client.getJSONArray("api_key").getJSONObject(0).getString("current_key"), options.apiKey)
        assertEquals("se puede llamar otra vez", 1, SharePush.start(app).let { FirebaseApp.getApps(app).size })
    }
}
