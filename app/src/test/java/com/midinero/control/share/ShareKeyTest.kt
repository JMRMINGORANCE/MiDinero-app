package com.midinero.control.share

import java.security.GeneralSecurityException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareKeyTest {
    private val key = ShareKey.create()
    private val text = "Mercadona 23,40 €".repeat(50).toByteArray()

    @Test
    fun loCifradoSoloLoAbreQuienTieneElCodigo() {
        val sealed = key.seal(text)
        assertArrayEquals(text, ShareKey.parse(key.code)!!.open(sealed))
        assertThrows(GeneralSecurityException::class.java) { ShareKey.create().open(sealed) }
        // No deja ver nada, ocupa menos y no se repite aunque el contenido sea el mismo
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("Mercadona"))
        assertTrue(sealed.size < text.size)
        assertNotEquals(sealed.toList(), key.seal(text).toList())
    }

    @Test
    fun siSeTocaAlgoNoSeAbre() {
        val sealed = key.seal(text)
        for (i in listOf(0, 5, 20, sealed.size - 1)) {
            val changed = sealed.copyOf().also { it[i] = (it[i] + 1).toByte() }
            assertThrows(GeneralSecurityException::class.java) { key.open(changed) }
        }
        assertThrows(GeneralSecurityException::class.java) { key.open(ByteArray(0)) }
        assertThrows(GeneralSecurityException::class.java) { key.open(sealed.copyOf(12)) }
    }

    @Test
    fun loQueVeElServidorTieneLaFormaQueEsperaYNoEsLaClave() {
        assertTrue(Regex("[\\w-]{22}").matches(key.group))
        assertTrue(Regex("[\\w-]{43}").matches(key.auth))
        val secret = key.code.removePrefix("MD1.")
        assertFalse(secret.startsWith(key.group))
        assertNotEquals(secret, key.auth)
        // El mismo código da siempre el mismo grupo
        assertEquals(key.group, ShareKey.parse(key.code)!!.group)
        assertEquals(key.auth, ShareKey.parse(key.code)!!.auth)
    }

    @Test
    fun elCodigoSeReconoceAunquePegadoConTextoAlrededor() {
        assertEquals(key.group, ShareKey.parse("Únete a mi perfil en MiDinero:\n${key.code}\n¡Hasta luego!")!!.group)
        for (bad in listOf("", "hola", "https://midinero.app", "MD1.corto", key.code + "x", "X" + key.code, "MD2." + key.code.drop(4))) assertNull(bad, ShareKey.parse(bad))
    }

    /** Caso 1 de la RFC 5869 (los 32 primeros bytes). */
    @Test
    fun lasClavesSeDerivanComoDiceElEstandar() {
        fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertArrayEquals(
            hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf"),
            ShareKey.hkdf(hex("0b".repeat(22)), hex("000102030405060708090a0b0c"), hex("f0f1f2f3f4f5f6f7f8f9")),
        )
    }
}
