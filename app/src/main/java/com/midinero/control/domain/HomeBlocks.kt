package com.midinero.control.domain

/**
 * Los bloques de Inicio que se pueden mover y quitar, en su orden de serie. Lo de arriba (lo gastado, el presupuesto y lo que espera
 * una respuesta) está siempre.
 */
enum class HomeBlock(private val es: String, private val en: String, private val aboutEs: String = "", private val aboutEn: String = "") {
    CATEGORIES("Gasto por categoría", "Spending by category"),
    QUICK("Apuntar rápido", "Quick entry", "Escribe o dicta «12,50 café»", "Type or say “12.50 coffee”"),
    SHORTCUTS("Accesos directos", "Shortcuts", "Fijos, límites, metas, viajes y amigos", "Recurring, limits, goals, trips and friends"),
    TIPS("Consejos", "Tips", "Lo que se sale de lo normal", "Whatever stands out"),
    RHYTHM("Ritmo del mes", "Month pace"),
    RECENT("Últimos movimientos", "Latest activity"),
    PLAN("Tu plan", "Your plan", "Previsión, cargos fijos, metas y viajes", "Forecast, recurring charges, goals and trips");

    val title: String get() = tr(es, en)
    val about: String get() = tr(aboutEs, aboutEn)
}

/** Qué bloques se ven en Inicio y en qué orden: todos, cada uno con si se ve o no. */
data class HomeLayout(val blocks: List<Pair<HomeBlock, Boolean>>) {
    val visible: List<HomeBlock> get() = blocks.filter { it.second }.map { it.first }

    fun show(block: HomeBlock, on: Boolean) = HomeLayout(blocks.map { (b, v) -> b to if (b == block) on else v })

    /** Sube o baja un bloque un puesto. */
    fun move(block: HomeBlock, delta: Int): HomeLayout {
        val from = blocks.indexOfFirst { it.first == block }
        val to = from + delta
        if (from < 0 || to !in blocks.indices) return this
        return HomeLayout(blocks.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** «RECENT,CATEGORIES,-TIPS…»: en orden, con un guion los que no se ven. */
    fun encode(): String = blocks.joinToString(",") { (b, on) -> if (on) b.name else "-" + b.name }

    companion object {
        val DEFAULT = HomeLayout(HomeBlock.entries.map { it to true })

        /** Los bloques que no estén en lo guardado (de una versión más nueva de la app) salen al final. */
        fun parse(text: String?): HomeLayout {
            if (text.isNullOrBlank()) return DEFAULT
            val saved = text.split(',').mapNotNull { word ->
                HomeBlock.entries.firstOrNull { it.name == word.removePrefix("-") }?.let { it to !word.startsWith("-") }
            }.distinctBy { it.first }
            return HomeLayout(saved + DEFAULT.blocks.filter { (b, _) -> saved.none { it.first == b } })
        }
    }
}
