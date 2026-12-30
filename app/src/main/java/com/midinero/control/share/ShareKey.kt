package com.midinero.control.share

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Lo ha escrito una versión más nueva de la app: hay que actualizar esta para poder leerlo. */
class NewerVersionException : GeneralSecurityException("De una versión más nueva")

/**
 * La clave de un perfil compartido. Se crea en un móvil y pasa a los demás en el código QR; al servidor no le llega nunca.
 * De ella salen, sin que se pueda volver atrás, el nombre del grupo y el secreto con que se entra en él (lo único que ve
 * el servidor) y la clave que cifra los datos (AES-256-GCM).
 */
class ShareKey private constructor(private val secret: ByteArray) {
    /** Nombre del grupo en el servidor. */
    val group: String = base64(derive("group").copyOf(16))

    /** Con lo que se entra en el grupo. */
    val auth: String = base64(derive("auth"))

    private val dataKey = SecretKeySpec(derive("data"), "AES")

    /** Lo que lleva el QR (y lo que se copia y pega si no se puede escanear). */
    val code: String get() = PREFIX + base64(secret)

    /** Comprime y cifra. Cada vez da un resultado distinto. */
    fun seal(plain: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        return byteArrayOf(VERSION) + nonce + cipher(Cipher.ENCRYPT_MODE, nonce).doFinal(gzip(plain))
    }

    /** Lo contrario de [seal]. Lanza [GeneralSecurityException] si no se cifró con esta clave o se ha tocado algo. */
    fun open(sealed: ByteArray): ByteArray {
        if (sealed.isNotEmpty() && sealed[0] > VERSION) throw NewerVersionException()
        if (sealed.size <= 1 + NONCE || sealed[0] != VERSION) throw GeneralSecurityException("Formato desconocido")
        val nonce = sealed.copyOfRange(1, 1 + NONCE)
        return gunzip(cipher(Cipher.DECRYPT_MODE, nonce).doFinal(sealed, 1 + NONCE, sealed.size - 1 - NONCE))
    }

    // Lo cifrado solo vale para este grupo y esta versión del formato
    private fun cipher(mode: Int, nonce: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, dataKey, GCMParameterSpec(128, nonce))
        updateAAD("MiDinero|$VERSION|$group".toByteArray())
    }

    /** HKDF con SHA-256 (RFC 5869): una clave distinta para cada uso a partir de la misma. */
    private fun derive(use: String): ByteArray = hkdf(secret, SALT, use.toByteArray())

    companion object {
        private const val PREFIX = "MD1."
        private const val VERSION: Byte = 1
        private const val NONCE = 12
        private const val MAX_PLAIN = 32 * 1024 * 1024
        private val SALT = "MiDinero perfil compartido".toByteArray()
        private val random = SecureRandom()

        fun create(): ShareKey = ShareKey(ByteArray(32).also(random::nextBytes))

        /** La clave de un código escaneado o pegado (vale con texto alrededor), o null si no es uno de MiDinero. */
        fun parse(text: String): ShareKey? =
            Regex("(?<![\\w.-])MD1\\.([\\w-]{43})(?![\\w-])").find(text)
                ?.let { runCatching { Base64.getUrlDecoder().decode(it.groupValues[1]) }.getOrNull() }
                ?.let(::ShareKey)

        internal fun hkdf(secret: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
            fun hmac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }
            return hmac(hmac(salt, secret), info + 1)
        }

        private fun base64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        private fun gzip(data: ByteArray) = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(data) } }.toByteArray()

        private fun gunzip(data: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(data)).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (out.size() + n > MAX_PLAIN) throw GeneralSecurityException("Demasiado grande")
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
    }
}
