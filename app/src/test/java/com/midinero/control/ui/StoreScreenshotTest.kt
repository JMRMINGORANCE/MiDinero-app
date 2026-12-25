package com.midinero.control.ui

import com.midinero.control.data.DefaultCategories
import com.midinero.control.domain.CategoryNames
import com.midinero.control.domain.Lang
import com.midinero.control.domain.tr
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Las pantallas de la ficha de Google Play, en español y en inglés: lo que ve quien prueba la app con los datos de
 * ejemplo y un presupuesto. Después, tools/brand/brand.py les pone el fondo y el titular.
 */
@RunWith(RobolectricTestRunner::class)
class StoreScreenshotTest : Screenshots() {

    private fun open(lang: String) {
        start()
        if (lang == "en") {
            app.prefs.language = lang
            Lang.english = true
            compose.activityRule.scenario.recreate()
            start()
        }
        runBlocking {
            val repo = app.repository
            repo.ensureDefaults()
            // TestApp arranca en español: las categorías ya creadas pasan a llamarse como en un móvil en ese idioma
            repo.categories.first().forEach { repo.saveCategory(it.copy(name = CategoryNames.localized(it.name))) }
            app.prefs.monthlyBudgetCents = 120_000
            listOf(DefaultCategories.SUPERMERCADO to 25_000L, DefaultCategories.RESTAURANTES to 8_000L, DefaultCategories.OCIO to 5_000L).forEach { (name, limit) ->
                repo.categories.first().firstOrNull { it.name == CategoryNames.localized(name) }?.let { repo.setLimit(it, limit) }
            }
        }
        enter(full = false)
    }

    private fun tour(lang: String) {
        open(lang)
        val gotIt = tr("Entendido", "Got it")
        shot("tienda_${lang}_1")
        screen("stats", "tienda_${lang}_2") { tap(gotIt) }
        screen("limits", "tienda_${lang}_3") { tap(gotIt) }
        screen("stats", "tienda_${lang}_4") { tap(tr("Calendario", "Calendar")) }
        screen("more", "tienda_${lang}_5")
    }

    @Test
    @Config(qualifiers = "w393dp-h851dp-xxhdpi")
    fun espanol() = tour("es")

    @Test
    @Config(qualifiers = "w393dp-h851dp-xxhdpi")
    fun ingles() = tour("en")

    @Test
    @Config(qualifiers = "w393dp-h851dp-night-xxhdpi")
    fun oscuro() {
        open("es")
        shot("tienda_es_6")
    }

    @Test
    @Config(qualifiers = "w393dp-h851dp-night-xxhdpi")
    fun oscuroEnIngles() {
        open("en")
        shot("tienda_en_6")
    }
}
