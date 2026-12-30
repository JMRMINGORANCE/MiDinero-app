package com.midinero.control.domain

/** Una cosa de las que se deben: qué es y cuánto (en negativo, lo que puso la otra persona). */
data class RequestItem(val what: String, val cents: Long)

/** El mensaje para pedir lo que te deben, listo para mandarlo por WhatsApp o donde sea. */
object MoneyRequest {
    /** Más allá de estas, el mensaje se hace largo: se dice solo el total. */
    private const val MAX_ITEMS = 12

    /** Lo pendiente con [person] en Cuentas con amigos. */
    fun of(person: String, items: List<RequestItem>, totalCents: Long): String {
        val named = items.filter { it.what.isNotBlank() }
        val hello = tr("Hola, $person", "Hi $person")
        if (items.size == 1 && named.size == 1) {
            return tr("$hello: son ${plainCents(totalCents)} de «${named[0].what}». ", "$hello, it's ${plainCents(totalCents)} for “${named[0].what}”. ") + ask()
        }
        if (named.size < items.size || items.size > MAX_ITEMS) {
            return tr("$hello: tenemos pendientes ${plainCents(totalCents)}. ", "$hello, there's ${plainCents(totalCents)} pending between us. ") + ask()
        }
        return (listOf(tr("$hello, te paso lo que tenemos pendiente:", "$hello, here's what's pending between us:")) +
            named.map { "• ${it.what}: ${plainCents(it.cents)}" } +
            (tr("En total, ${plainCents(totalCents)}. ", "${plainCents(totalCents)} in total. ") + ask())).joinToString("\n")
    }

    /** Lo que debe [person] en las cuentas del perfil compartido [profile]. */
    fun ofProfile(person: String, profile: String, cents: Long): String =
        tr("Hola, $person: según MiDinero, de «$profile» me debes ${plainCents(cents)}. ", "Hi $person, according to MiDinero you owe me ${plainCents(cents)} for “$profile”. ") + ask()

    // El Bizum es de España: con otra moneda o en inglés se pide sin nombrarlo
    private fun ask(): String = if (!Lang.english && Currencies.base == Currencies.EUR) "¿Me haces un Bizum?" else tr("¿Me lo pasas cuando puedas?", "Could you send it over when you can?")
}
