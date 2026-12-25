package com.midinero.control.ui

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorPath
import com.midinero.control.ui.theme.AppIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Los iconos se ven igual en todas las versiones de Android. */
class AppIconsTest {

    private val icons = AppIcons::class.java.methods
        .filter { it.returnType == ImageVector::class.java && it.parameterCount == 0 }
        .map { it.invoke(AppIcons) as ImageVector }

    /** Tras cerrar un trazo, un movimiento relativo se cuenta desde otro punto en Android 11, y el icono sale deformado. */
    @Test
    fun ningunTrazoEmpiezaEnRelativoTrasCerrarOtro() {
        assertTrue(icons.size > 80)
        val wrong = icons.filter { icon ->
            icon.root.filterIsInstance<VectorPath>().any { path ->
                path.pathData.zipWithNext().any { (a, b) -> a is PathNode.Close && b is PathNode.RelativeMoveTo }
            }
        }
        assertEquals(emptyList<String>(), wrong.map { it.name })
    }
}
