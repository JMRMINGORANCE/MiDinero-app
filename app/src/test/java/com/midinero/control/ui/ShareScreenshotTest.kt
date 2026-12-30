package com.midinero.control.ui

import com.midinero.control.data.Profiles
import com.midinero.control.domain.Lang
import com.midinero.control.share.FakeShareServer
import com.midinero.control.share.Partner
import com.midinero.control.share.ShareApi
import com.midinero.control.share.ShareSync
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Compartir un perfil, de principio a fin, contra un servidor de mentira y con Ana al otro lado. */
abstract class ShareTour(private val name: String, private val english: Boolean = false, private val scale: Float = 1f) : Screenshots() {
    private val server = FakeShareServer()

    @After
    fun tearDown() { server.close(); ShareApi.base = "" }

    @Test
    fun recorrido() {
        ShareApi.base = server.url
        start()
        if (english || scale != 1f) {
            if (english) { app.prefs.language = "en"; Lang.english = true }
            RuntimeEnvironment.setFontScale(scale)
            compose.activityRule.scenario.recreate()
            start()
        }
        enter()
        val ana = Partner(app)
        screen("profiles", "${name}_110_en_pareja")
        screen("profiles", "${name}_111_elegir") { tap("Compartir un perfil", prefix = true); tap("Share a profile", prefix = true) }
        back()
        screen("profiles", "${name}_112_unirse") { tap("Unirme al de otra persona", prefix = true); tap("Join someone else's", prefix = true) }
        back()
        screen("share/0", "${name}_113_empezar")
        screen("share/0", "${name}_121_quien_eres") { tap("Compartir este perfil"); tap("Share this profile") }
        back()
        val code = runBlocking { ShareSync.create(app, Profiles.MAIN, "Luis", "👨") }
        screen("share/0", "${name}_114_codigo") { back(); Thread.sleep(300) }
        screen("share/0", "${name}_114_codigo")
        runBlocking {
            ana.join(code)
            ana.add("Mercadona", 6_480, "Supermercado")
            ana.add("Cine Yelmo", 2_360, "Ocio")
            ana.sync()
            ShareSync.sync(app, Profiles.MAIN)
        }
        screen("home", "${name}_116_inicio")
        screen("expenses", "${name}_117_actividad")
        screen("expenses", "${name}_118_detalle") { tap("Cine Yelmo", prefix = true) }
        back()
        screen("more", "${name}_119_mas")
        screen("share/0", "${name}_115_personas")
        runBlocking { ShareSync.create(app, 1, "Luis", "👨") }
        screen("share/1", "${name}_120_sin_abrir") { repeat(4) { Thread.sleep(300); compose.waitForIdle() } }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h1500dp-xhdpi")
class ShareScreenshotTest : ShareTour("claro")

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h1500dp-night-xhdpi")
class DarkShareScreenshotTest : ShareTour("oscuro")

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1500dp-xhdpi")
class EnglishShareScreenshotTest : ShareTour("ingles", english = true)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2600dp-xhdpi")
class LargeShareScreenshotTest : ShareTour("enorme", scale = 2f)

/** El plegable abierto. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w851dp-h1000dp-xhdpi")
class FoldShareScreenshotTest : ShareTour("plegable")
