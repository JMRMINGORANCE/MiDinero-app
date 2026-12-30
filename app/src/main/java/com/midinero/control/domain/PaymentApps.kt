package com.midinero.control.domain

/** Los tres grupos en que se reparten las apps de pago en Ajustes. */
enum class PaymentAppGroup(private val es: String, private val en: String) {
    WALLETS("Pago móvil", "Wallets"),
    NEOBANKS("Neobancos", "Neobanks"),
    BANKS("Bancos", "Banks");

    val label: String get() = tr(es, en)
}

/** App cuyas notificaciones de pago puede leer MiDinero. Su logo está en assets/apps (lo baja tools/logos/fetch_app_icons.py). */
data class PaymentApp(
    val packageName: String,
    val name: String,
    val group: PaymentAppGroup,
    val enabledByDefault: Boolean = false,
    /** Qué avisa, si por el nombre no está claro. */
    val hint: String? = null,
)

object PaymentApps {
    /** La app de Bizum (Bizum Pay): en sus avisos no hace falta que ponga «Bizum». */
    const val BIZUM = "es.bizum.wallet"

    /** Las más usadas en España, y dentro de cada grupo las más populares primero. */
    val all: List<PaymentApp> get() = wallets + neobanks + banks + added

    /** Las que se han añadido a la lista porque no estaban (ver data/Detection.kt). */
    @Volatile
    var added: List<PaymentApp> = emptyList()

    private val wallets get() = listOf(
        PaymentApp("com.google.android.apps.walletnfcrel", "Google Wallet", PaymentAppGroup.WALLETS, enabledByDefault = true),
        // Play Services publica algunas notificaciones de pago contactless
        PaymentApp("com.google.android.gms", tr("Servicios de Google", "Google services"), PaymentAppGroup.WALLETS, enabledByDefault = true, hint = tr("Avisa de algunos pagos sin contacto", "Notifies some contactless payments")),
        PaymentApp("com.samsung.android.spay", "Samsung Wallet", PaymentAppGroup.WALLETS),
        PaymentApp(BIZUM, "Bizum Pay", PaymentAppGroup.WALLETS),
        PaymentApp("com.paypal.android.p2pmobile", "PayPal", PaymentAppGroup.WALLETS),
        PaymentApp("com.imaginecurve.curve.prd", "Curve", PaymentAppGroup.WALLETS),
        PaymentApp("com.myklarnamobile", "Klarna", PaymentAppGroup.WALLETS),
        PaymentApp("com.mdf.repsol", "Waylet", PaymentAppGroup.WALLETS),
        PaymentApp("com.rsi.ruralviawallet2", "Ruralvía Pay", PaymentAppGroup.WALLETS),
        PaymentApp("es.redsys.walletmb.app.laboralkutxa.pro", "LK-Pay", PaymentAppGroup.WALLETS),
    )

    private val neobanks = listOf(
        PaymentApp("com.revolut.revolut", "Revolut", PaymentAppGroup.NEOBANKS),
        PaymentApp("com.imaginbank.app", "imagin", PaymentAppGroup.NEOBANKS),
        PaymentApp("de.number26.android", "N26", PaymentAppGroup.NEOBANKS),
        PaymentApp("de.traderepublic.app", "Trade Republic", PaymentAppGroup.NEOBANKS),
        PaymentApp("es.openbank.mobile", "Openbank", PaymentAppGroup.NEOBANKS),
        PaymentApp("com.myinvestor.es", "MyInvestor", PaymentAppGroup.NEOBANKS),
        PaymentApp("es.b100.app", "B100", PaymentAppGroup.NEOBANKS),
        PaymentApp("com.transferwise.android", "Wise", PaymentAppGroup.NEOBANKS),
        PaymentApp("com.bunq.android", "bunq", PaymentAppGroup.NEOBANKS),
        PaymentApp("vivid.money", "Vivid", PaymentAppGroup.NEOBANKS),
        PaymentApp("com.fpe.comptenickel", "Nickel", PaymentAppGroup.NEOBANKS),
        PaymentApp("es.pibank.app", "Pibank", PaymentAppGroup.NEOBANKS),
        PaymentApp("es.card.plazo", "Plazo", PaymentAppGroup.NEOBANKS),
        PaymentApp("eu.qonto.qonto", "Qonto", PaymentAppGroup.NEOBANKS),
        PaymentApp("com.correos.prepago", "Correos Prepago", PaymentAppGroup.NEOBANKS),
        // Tarjetas cripto
        PaymentApp("com.bleap", "Bleap", PaymentAppGroup.NEOBANKS),
        PaymentApp("com.bybit.app", "Bybit", PaymentAppGroup.NEOBANKS),
        PaymentApp("com.bybit.eu", "Bybit EU", PaymentAppGroup.NEOBANKS),
    )

    private val banks = listOf(
        PaymentApp("es.lacaixa.mobile.android.newwapicon", "CaixaBank", PaymentAppGroup.BANKS),
        PaymentApp("es.bancosantander.apps", "Santander", PaymentAppGroup.BANKS),
        PaymentApp("com.bbva.bbvacontigo", "BBVA", PaymentAppGroup.BANKS),
        PaymentApp("net.inverline.bancosabadell.officelocator.android", "Banco Sabadell", PaymentAppGroup.BANKS),
        PaymentApp("www.ingdirect.nativeframe", "ING", PaymentAppGroup.BANKS),
        PaymentApp("com.bankinter.launcher", "Bankinter", PaymentAppGroup.BANKS),
        PaymentApp("es.unicajabanco.app", "Unicaja", PaymentAppGroup.BANKS),
        PaymentApp("com.kutxabank.android", "Kutxabank", PaymentAppGroup.BANKS),
        PaymentApp("com.abanca.bancamovil.particulares", "ABANCA", PaymentAppGroup.BANKS),
        PaymentApp("es.ibercaja.ibercajaapp", "Ibercaja", PaymentAppGroup.BANKS),
        PaymentApp("com.grupocajamar.wefferent", "Cajamar", PaymentAppGroup.BANKS),
        PaymentApp("com.rsi.nba", "Caja Rural (Ruralvía)", PaymentAppGroup.BANKS),
        PaymentApp("com.tecnocom.cajalaboral", "Laboral Kutxa", PaymentAppGroup.BANKS),
        PaymentApp("es.eurocajarural.EurocajaRural", "Eurocaja Rural", PaymentAppGroup.BANKS),
        PaymentApp("com.cajaingenieros.android.bancamovil", "Caja de Ingenieros", PaymentAppGroup.BANKS),
        PaymentApp("com.db.pbc.mibanco", "Deutsche Bank", PaymentAppGroup.BANKS),
        PaymentApp("com.mediolanum", "Banco Mediolanum", PaymentAppGroup.BANKS),
        PaymentApp("com.bancamarch.bancamovil", "Banca March", PaymentAppGroup.BANKS),
        PaymentApp("com.indra.itecban.triodosbank.mobile.banking", "Triodos Bank", PaymentAppGroup.BANKS),
        // Tarjetas
        PaymentApp("com.bankinter.bankintercard", "bankintercard", PaymentAppGroup.BANKS),
        PaymentApp("app.wizink.es", "WiZink", PaymentAppGroup.BANKS),
        PaymentApp("com.americanexpress.android.acctsvcs.es", "American Express", PaymentAppGroup.BANKS),
        PaymentApp("com.carrefour.carrefourPass", "Carrefour PASS", PaymentAppGroup.BANKS),
        PaymentApp("com.feci.apps", "Tarjeta El Corte Inglés", PaymentAppGroup.BANKS),
        PaymentApp("com.cetelem.HomeBanking", "Cetelem", PaymentAppGroup.BANKS),
    )

    fun of(group: PaymentAppGroup): List<PaymentApp> = (all - added.toSet()).filter { it.group == group }

    val defaultEnabled: Set<String> = wallets.filter { it.enabledByDefault }.map { it.packageName }.toSet()

    /** ¿Es el nombre de una de estas apps («CaixaBankNow», «BBVA España») y no el de un comercio? */
    fun isAppName(text: String): Boolean {
        val t = Categorizer.normalize(text)
        return t.isNotEmpty() && (t in aliases || all.any { app -> Categorizer.normalize(app.name).let { t == it || t.startsWith("$it ") } })
    }

    /** Otros nombres con los que firman sus avisos. */
    private val aliases = setOf(
        "caixabanknow", "bancsabadell", "sabadell", "bsabadell", "grupo cajamar", "caja rural", "ruralvia", "caja ingenieros", "banco santander", "mediolanum", "triodos",
        "bankinter movil", "openbank", "amex", "pass", "el corte ingles tarjeta", "bizum",
    )

    /** Al revés: de qué app es un nombre («Google Wallet ⌚» es el del reloj). */
    fun packageOf(name: String): String? = all.firstOrNull { it.name == name.removeSuffix("⌚").trim() }?.packageName

    fun isListed(packageName: String): Boolean = all.any { it.packageName == packageName }

    fun nameOf(packageName: String): String = all.firstOrNull { it.packageName == packageName }?.name ?: packageName

    /** ¿Parece un aviso de dinero? (para guardar los que el parser no entiende y poder revisarlos) */
    fun looksLikeMoney(text: String): Boolean = Regex("""\d\s?(€|EUR|\$|USD|MXN)|(€|EUR|\$|USD|MXN)\s?\d""", RegexOption.IGNORE_CASE).containsMatchIn(text)
}
