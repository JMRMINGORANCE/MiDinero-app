package com.midinero.control

import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.midinero.control.share.SharePush
import kotlinx.coroutines.cancel

/** Aplicación para los tests de interfaz: igual que la real, pero con WorkManager de pruebas. */
class TestApp : MiDineroApp() {
    // Robolectric reinicia los ajustes en cada test pero no los ficheros, y un test anterior puede seguir
    // escribiendo en segundo plano (datos de ejemplo): cada test usa su propia base de datos.
    override val databaseName: String = "test-${java.util.UUID.randomUUID()}.db"

    override fun onCreate() {
        // AndroidX guarda en un estático la primera aplicación con la que crea un ViewModel: si no se suelta, las pantallas
        // del segundo test de un mismo proceso enseñan los datos del primero
        ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").apply { isAccessible = true }.set(null, null)
        // Los tests comprueban los textos en español, aunque el sistema de pruebas esté en inglés
        com.midinero.control.data.AppPrefs(this).language = "es"
        WorkManagerTestInitHelper.initializeTestWorkManager(
            this,
            Configuration.Builder().setMinimumLoggingLevel(Log.DEBUG).setExecutor(SynchronousExecutor()).build(),
        )
        // Los tests no le piden nada a Firebase: el que lo necesita pone aquí su respuesta
        SharePush.source = { null }
        super.onCreate()
    }

    /** Al acabar cada test se para lo que siga en segundo plano: si no, se cuela en el siguiente (y en su servidor de mentira). */
    override fun onTerminate() {
        appScope.cancel()
        super.onTerminate()
    }
}
