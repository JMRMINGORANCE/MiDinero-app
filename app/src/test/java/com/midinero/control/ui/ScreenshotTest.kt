package com.midinero.control.ui

import com.midinero.control.data.DefaultCategories
import com.midinero.control.data.Expense
import com.midinero.control.domain.PendingBizum
import com.midinero.control.service.AppNotifications
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Recorrido en el móvil: la bienvenida, las cuatro pestañas tal como se ven y el editor. */
abstract class PhoneTour(private val theme: String) : Screenshots() {

    @Test
    fun recorrido() {
        start()
        shot("${theme}_01_bienvenida")
        tap("Empezar la configuración")
        shot("${theme}_02_paso1")
        tap("Atrás")
        enter()
        shot("${theme}_10_inicio")
        screen("expenses", "${theme}_20_movimientos")
        screen("stats", "${theme}_30_analisis")
        screen("stats", "${theme}_31_calendario") { tap("Calendario") }
        screen("stats", "${theme}_32_ano") { tap("Año") }
        screen("more", "${theme}_40_mas")
        screen("home", "${theme}_80_editor") { tap("Añadir gasto") }
    }
}

@RunWith(RobolectricTestRunner::class)
class ScreenshotTest : PhoneTour("claro")

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp-night-xhdpi")
class DarkScreenshotTest : PhoneTour("oscuro")

/** Todas las pantallas enteras (en una ventana muy alta), para revisarlas de una vez. */
abstract class LongTour(private val theme: String, private val part: Int) : Screenshots() {

    @Test
    fun recorrido() {
        start()
        enter()
        screens.filterIndexed { i, _ -> i % 2 == part }.forEach { (route, name) ->
            screen(route, "${theme}_entera_$name") {
                if ("calendario" in name) { tap("Calendario"); tap("Día 1:", prefix = true) }
                if ("ano" in name) tap("Año")
            }
        }
    }

    private companion object {
        val screens = listOf(
            "home" to "10_inicio", "expenses" to "20_actividad", "stats" to "30_analisis", "stats" to "31_calendario", "more" to "40_mas", "stats" to "32_ano",
            "recurring" to "50_fijos", "limits" to "51_limites", "goals" to "52_metas", "trips" to "53_viajes", "trip/1" to "54_viaje",
            "debts" to "55_deudas", "challenges" to "56_retos", "rules" to "57_reglas", "merchants" to "58_comercios", "categories" to "59_categorias",
            "category/1" to "60_categoria", "merchant/mercadona" to "61_comercio", "panel/FUEL" to "62_combustible", "panel/ELECTRICITY" to "63_luz",
            "vehicles" to "64_coches", "vehicle/1" to "65_coche", "homes" to "66_viviendas", "home/2" to "67_vivienda", "policies" to "68_seguros",
            "methods" to "69_metodos", "profiles" to "70_perfiles", "compare" to "71_comparar", "search" to "72_buscar", "import" to "73_importar",
            "help" to "74_ayuda", "settings" to "75_ajustes", "closing/${java.time.YearMonth.now().minusMonths(1)}" to "76_cierre",
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h2300dp-xhdpi")
class LongScreenshotATest : LongTour("claro", 0)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h2300dp-xhdpi")
class LongScreenshotBTest : LongTour("claro", 1)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h2300dp-night-xhdpi")
class LongDarkScreenshotATest : LongTour("oscuro", 0)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h2300dp-night-xhdpi")
class LongDarkScreenshotBTest : LongTour("oscuro", 1)

/** Los editores y las hojas que se abren encima de las pantallas. Cada uno es una ruta y lo que se va tocando. */
abstract class SheetTour(private val theme: String) : Screenshots() {

    private fun tour(sheets: List<List<String>>) {
        start()
        enter()
        sheets.forEach { (name, route, first, second) ->
            screen(route, "${theme}_hoja_$name") {
                tap(first, prefix = true)
                if (second.isNotEmpty()) tap(second, prefix = true)
            }
        }
    }

    @Test
    fun editores() = tour(
        listOf(
            listOf("81_etiquetas", "more", "Etiquetas", ""),
            listOf("83_movimiento", "expenses", "Zalando", ""),
            listOf("84_categoria", "categories", "Nueva categoría", ""),
            listOf("86_limite", "limits", "Supermercado", ""),
            listOf("87_fijo", "recurring", "Netflix", ""),
            listOf("88_meta", "goals", "Nueva meta", ""),
            listOf("89_viaje", "trips", "Nuevo", ""),
            listOf("90_deuda", "debts", "Apuntar deuda", ""),
            listOf("91_regla", "rules", "Nueva regla", ""),
            listOf("92_reto", "challenges", "Nuevo reto", ""),
            listOf("93_coche", "vehicles", "Nuevo coche", ""),
            listOf("94_seguro", "policies", "Nuevo seguro", ""),
            listOf("95_metodo", "methods", "Nuevo método", ""),
            listOf("96_perfil", "profiles", "Nuevo perfil", ""),
            listOf("98_mes", "settings", "Mi mes empieza", ""),
            listOf("99_ayuda", "help", "No se detectan", ""),
            listOf("100_bancos", "settings", "Bancos", ""),
            listOf("101_sin_categoria", "expenses?filter=uncategorized", "SumUp", ""),
            listOf("102_repostaje", "panel/FUEL", "Repsol", ""),
            listOf("103_nomina", "expenses", "Nómina", ""),
            listOf("104_inicio_a_tu_gusto", "settings", "Inicio a tu gusto", ""),
            listOf("105_ensenar", "settings", "Enseñar", ""),
        ),
    )

    @Test
    fun anidadas() = tour(
        listOf(
            listOf("82_conocidos", "more", "Comercios que ya conoce", ""),
            listOf("85_iconos", "categories", "Nueva categoría", "Ver todos los iconos"),
            listOf("97_cambiar_perfil", "home", "Personal", ""),
        ),
    )
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h1300dp-xhdpi")
class SheetScreenshotTest : SheetTour("claro")

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h1300dp-night-xhdpi")
class DarkSheetScreenshotTest : SheetTour("oscuro")

/** Lo que te devuelven los amigos: los Bizums en Inicio, de qué gasto es cada uno y el gasto con lo devuelto. */
abstract class BizumTour(private val theme: String) : Screenshots() {

    @Test
    fun bizums() {
        start()
        enter()
        val repo = app.repository
        val now = System.currentTimeMillis()
        val dinner = runBlocking {
            val e = Expense(amountCents = 10_000, merchant = "Pizzería Roma", categoryId = repo.categoryIdByName(DefaultCategories.RESTAURANTES), timestamp = now - 20 * 3_600_000)
            e.copy(id = repo.addExpense(e)).also { dinner ->
                repo.addReceivedBizum(PendingBizum("ana", 2_500, "Ana", "Cena del viernes", now - 600_000))
                repo.addReceivedBizum(PendingBizum("luis", 2_500, "Luis Gómez", "", now - 1_200_000))
                repo.payBack(dinner, 2_500, "Marta")
            }
        }
        screen("home", "${theme}_bizum_110_inicio")
        screen(AppNotifications.OPEN_BIZUM + "ana", "${theme}_bizum_111_de_que_gasto")
        screen("expenses", "${theme}_bizum_112_actividad")
        screen("expenses?edit=${dinner.id}", "${theme}_bizum_113_gasto")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h1300dp-xhdpi")
class BizumScreenshotTest : BizumTour("claro")

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h1300dp-night-xhdpi")
class DarkBizumScreenshotTest : BizumTour("oscuro")

/** Pantallas anchas: plegable abierto, tablet y móvil en horizontal. */
@RunWith(RobolectricTestRunner::class)
class WideScreenshotTest : Screenshots() {

    private fun tour(device: String) {
        start()
        shot("${device}_01_bienvenida")
        enter()
        shot("${device}_10_inicio")
        screen("expenses", "${device}_20_movimientos")
        screen("stats", "${device}_30_analisis")
        screen("more", "${device}_40_mas")
        screen("limits", "${device}_51_limites")
        screen("settings", "${device}_75_ajustes")
    }

    @Test
    @Config(qualifiers = "w768dp-h890dp-xhdpi")
    fun plegable() = tour("plegable")

    @Test
    @Config(qualifiers = "w1100dp-h720dp-land-mdpi")
    fun tablet() = tour("tablet")

    @Test
    @Config(qualifiers = "w851dp-h393dp-land-xhdpi")
    fun horizontal() = tour("horizontal")
}

/** Con la letra del sistema al 130 % y al 200 %, y en inglés, para ver que nada se corta ni se solapa. */
@RunWith(RobolectricTestRunner::class)
class TextScreenshotTest : Screenshots() {

    private fun tour(name: String) {
        shot("${name}_01_bienvenida")
        enter()
        shot("${name}_10_inicio")
        screen("expenses", "${name}_20_movimientos")
        screen("stats", "${name}_30_analisis")
        screen("more", "${name}_40_mas")
        screen("limits", "${name}_51_limites")
    }

    private fun scaled(scale: Float, name: String) {
        start()
        org.robolectric.RuntimeEnvironment.setFontScale(scale)
        compose.activityRule.scenario.recreate()
        start()
        tour(name)
    }

    @Test
    fun letraGrande() = scaled(1.3f, "grande")

    @Test
    fun letraEnorme() = scaled(2f, "enorme")

    @Test
    fun ingles() {
        start()
        app.prefs.language = "en"
        com.midinero.control.domain.Lang.english = true
        compose.activityRule.scenario.recreate()
        start()
        tour("ingles")
    }
}
