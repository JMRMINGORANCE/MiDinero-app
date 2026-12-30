package com.midinero.control.domain

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentAppsTest {
    private val packages = PaymentApps.all.map { it.packageName }

    @Test
    fun tresGruposSinRepetidos() {
        assertEquals(packages.size, packages.toSet().size)
        assertEquals(PaymentApps.all.size, PaymentAppGroup.entries.sumOf { PaymentApps.of(it).size })
        PaymentAppGroup.entries.forEach { assertTrue(it.label, PaymentApps.of(it).size >= 8) }
        assertEquals("solo Google viene activada", setOf("com.google.android.apps.walletnfcrel", "com.google.android.gms"), PaymentApps.defaultEnabled)
    }

    @Test
    fun cadaAppTieneSuLogoYNoSobraNinguno() {
        val logos = File("src/main/assets/apps").listFiles().orEmpty().map { it.nameWithoutExtension }.toSet()
        // Los servicios de Google no tienen icono propio
        assertEquals(packages.toSet() - "com.google.android.gms", logos)
    }

    /** Sin declararlas en el manifiesto, Android no dice cuáles están en el móvil. */
    @Test
    fun elManifiestoLasDeclaraTodas() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val declared = Regex("""<package android:name="([\w.]+)"""").findAll(manifest.substringBefore("</queries>")).map { it.groupValues[1] }.toSet()
        assertEquals(packages.toSet(), declared - setOf("eu.sisik.hackendebug", "eu.sisik.hackendebug.full"))
    }
}
