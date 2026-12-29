package com.midinero.control.data

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.midinero.control.service.AppNotifications
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ProfilesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        Profiles.current = Profiles.MAIN
        Profiles.setFeatures(context, Features())
    }

    @Test
    fun elAvisoDeUnPagoDiceElPerfilSiHayVarios() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = context.getSystemService(NotificationManager::class.java)
        fun title(id: Long): String? {
            AppNotifications.paymentDetected(context, Expense(id = id, amountCents = 1250, merchant = "Mercadona", timestamp = 0), category = null)
            return shadowOf(manager).getNotification(AppNotifications.TAG_PAYMENT, id.toInt()).extras.getString(Notification.EXTRA_TITLE)
        }
        assertEquals("Gasto registrado", title(1))
        // Con uno solo no hay nada que distinguir
        Profiles.setFeatures(context, Features(profiles = true))
        assertEquals("Gasto registrado", title(2))
        val business = Profiles.create(context, "Negocio", "💼")
        assertEquals("Gasto registrado en 👤 Personal", title(3))
        Profiles.current = business.id
        assertEquals("Gasto registrado en 💼 Negocio", title(4))
    }

    @Test
    fun elPrincipalUsaLosFicherosDeSiempre() {
        assertEquals(AppDatabase.FILE_NAME, Profiles.databaseName(Profiles.MAIN))
        assertEquals("midinero_prefs", Profiles.prefsName(Profiles.MAIN))
        assertEquals("receipts", Profiles.receiptsDir(Profiles.MAIN))
        // Las copias de un perfil no empiezan como las del principal (al limpiar las viejas no se tocan entre ellas)
        val main = Profiles.backupPrefix(Profiles.MAIN, "auto")
        val other = Profiles.backupPrefix(2, "auto")
        assertFalse(other.startsWith(main))
        assertFalse(main.startsWith(other))
    }

    @Test
    fun crearYBorrarUnPerfil() {
        val main = AppPrefs(context)
        main.themeMode = "dark"
        main.monthlyBudgetCents = 50000
        main.onboardingDone = true
        val business = Profiles.create(context, "Negocio", "💼")
        assertEquals(listOf("Personal", "Negocio"), Profiles.list(context).map { it.name })
        val prefs = AppPrefs(context, Profiles.prefsName(business.id))
        // Se lleva el aspecto, pero no los datos ni el presupuesto, y no pasa por la bienvenida
        assertEquals("dark", prefs.themeMode)
        assertEquals(0L, prefs.monthlyBudgetCents)
        assertTrue(prefs.onboardingDone)

        val db = AppDatabase.build(context, Profiles.databaseName(business.id))
        db.openHelper.writableDatabase
        db.close()
        assertTrue(context.getDatabasePath(Profiles.databaseName(business.id)).exists())

        // No se puede borrar el principal ni el abierto
        assertFalse(Profiles.delete(context, Profiles.MAIN))
        Profiles.current = business.id
        assertFalse(Profiles.delete(context, business.id))
        Profiles.current = Profiles.MAIN
        assertTrue(Profiles.delete(context, business.id))
        assertFalse(context.getDatabasePath(Profiles.databaseName(business.id)).exists())
        assertEquals(1, Profiles.list(context).size)
        assertEquals(50000L, AppPrefs(context).monthlyBudgetCents)
    }

    @Test
    fun losComerciosAsignadosVanASuPerfil() {
        val routes = listOf(MerchantRoute("Mercadona", 2), MerchantRoute("Makro", 3), MerchantRoute("Makro Valencia", 2), MerchantRoute("Lidl", 9))
        val existing = setOf(Profiles.MAIN, 2, 3)
        // Vale con una parte del nombre, sin mayúsculas, acentos ni números de tienda
        assertEquals(2, Profiles.matchRoute(routes, existing, "MERCADONA 4432 VALENCIA"))
        assertEquals(3, Profiles.matchRoute(routes, existing, "MAKRO MADRID"))
        // Gana el más concreto
        assertEquals(2, Profiles.matchRoute(routes, existing, "MAKRO VALENCIA 12"))
        // Solo palabras enteras: «Makro» no es «Makroshop»
        assertEquals(null, Profiles.matchRoute(routes, existing, "MAKROSHOP"))
        // Un perfil que ya no existe no cuenta
        assertEquals(null, Profiles.matchRoute(routes, existing, "LIDL 22"))
        // También por el nombre limpio del comercio
        assertEquals(2, Profiles.matchRoute(routes, existing, "MERC 4432", "Mercadona"))
        assertEquals(null, Profiles.matchRoute(routes, existing, "Carrefour"))
    }

    @Test
    fun asignarComerciosYBorrarElPerfilLosQuita() {
        val business = Profiles.create(context, "Negocio", "💼")
        Profiles.addRoute(context, "Makro", business.id)
        Profiles.addRoute(context, "makro ", Profiles.MAIN)
        // El mismo comercio se queda una sola vez, con el último perfil elegido
        assertEquals(listOf(MerchantRoute("makro", Profiles.MAIN)), Profiles.routes(context))
        Profiles.addRoute(context, "Bauhaus", business.id)
        assertEquals(business.id, Profiles.routeFor(context, "BAUHAUS ALFAFAR"))
        assertTrue(Profiles.delete(context, business.id))
        assertEquals(listOf("makro"), Profiles.routes(context).map { it.merchant })
        Profiles.removeRoute(context, "makro")
        assertTrue(Profiles.routes(context).isEmpty())
    }
}
