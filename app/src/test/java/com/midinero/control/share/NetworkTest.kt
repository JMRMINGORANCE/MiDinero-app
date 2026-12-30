package com.midinero.control.share

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La app dice que, sin compartir un perfil, no se conecta a nada. Aquí se vigila que siga siendo verdad. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NetworkTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Las librerías de Google (la lectura de tickets) mandan sus estadísticas con estos componentes: no pueden estar. */
    @Test
    fun lasLibreriasNoTienenPorDondeEnviarEstadisticas() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS)
        val names = info.services.orEmpty().map { it.name } + info.receivers.orEmpty().map { it.name }
        assertEquals(emptyList<String>(), names.filter { "datatransport" in it || "analytics" in it || "measurement" in it })
    }

    /** En el código de la app, solo [ShareApi] abre conexiones. */
    @Test
    fun soloLosPerfilesCompartidosUsanLaRed() {
        val network = Regex("java\\.net\\.(URL|Http|Socket)|openConnection|okhttp|WebView|DownloadManager")
        val files = File("src/main/java").walk().filter { it.extension == "kt" && network.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(listOf("ShareApi.kt"), files)
    }
}
