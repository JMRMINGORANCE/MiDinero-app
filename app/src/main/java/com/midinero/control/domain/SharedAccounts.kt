package com.midinero.control.domain

import kotlin.math.abs

/** Un gasto del perfil compartido: quién lo ha pagado y, si no es para todos, para quién es. */
data class SharedExpense(val cents: Long, val timestamp: Long, val payer: String, val forWhom: String? = null)

/** Cómo se reparte lo gastado desde el día [from] (epochDay): la parte de cada persona, por su id. Con todas iguales, a partes iguales. */
data class SplitTerms(val from: Long, val parts: Map<String, Int>) {
    val equal: Boolean get() = parts.values.distinct().size <= 1

    /** Lo que pone una persona, en tanto por ciento. */
    fun percent(id: String): Int = Math.round((parts[id] ?: 0) * 100f / parts.values.sum().coerceAtLeast(1))
}

/** Si se llevan las cuentas de quién debe a quién y cómo se reparte. Vale para todos los que comparten el perfil. */
data class SplitRules(val on: Boolean, val terms: List<SplitTerms>)

/** Lo que alguien ha pagado a otro para ponerse al día. */
data class Settlement(val id: String, val from: String, val to: String, val cents: Long, val at: Long)

/** Las cuentas de una persona: lo que ha puesto, lo que le tocaba y lo que ya se han pagado entre ellos (positivo si lo ha pagado ella). */
data class PersonAccount(val id: String, val paid: Long, val share: Long, val settled: Long) {
    /** > 0: le deben; < 0: debe. */
    val balance: Long get() = paid - share + settled
}

/** [from] le debe [cents] a [to]. */
data class Owed(val from: String, val to: String, val cents: Long)

/** Las cuentas de un perfil compartido, ya hechas. */
data class SharedBooks(val rules: SplitRules, val settlements: List<Settlement>, val accounts: List<PersonAccount>, val owed: List<Owed>) {
    /** Lo que [id] tiene a favor (> 0) o en contra (< 0). */
    fun balance(id: String): Long = accounts.firstOrNull { it.id == id }?.balance ?: 0
}

/**
 * Quién debe a quién en un perfil compartido. Sale de lo apuntado, así que en todos los móviles da lo mismo: un gasto que llega
 * tarde, o que se corrige después de saldar, cuenta igual.
 */
object SharedAccounts {

    fun books(rules: SplitRules, expenses: List<SharedExpense>, settlements: List<Settlement>): SharedBooks {
        val accounts = if (rules.on) compute(expenses, rules.terms, settlements) else emptyList()
        return SharedBooks(rules, settlements.sortedByDescending { it.at }, accounts, owed(accounts))
    }

    /** Cada gasto se reparte como estuviera acordado en su fecha; lo anterior al primer acuerdo no cuenta. */
    fun compute(expenses: List<SharedExpense>, terms: List<SplitTerms>, settlements: List<Settlement>): List<PersonAccount> {
        val periods = terms.filter { it.parts.values.sum() > 0 }.sortedBy { it.from }
        if (periods.isEmpty()) return emptyList()
        val paid = HashMap<String, Long>()
        val share = HashMap<String, Long>()
        val settled = HashMap<String, Long>()
        val common = LongArray(periods.size)
        for (e in expenses) {
            val day = dateOf(e.timestamp).toEpochDay()
            val i = periods.indexOfLast { it.from <= day }
            if (i < 0) continue
            paid.merge(e.payer, e.cents, Long::plus)
            if (e.forWhom == null) common[i] += e.cents else share.merge(e.forWhom, e.cents, Long::plus)
        }
        periods.forEachIndexed { i, t -> split(common[i], t.parts).forEach { (id, cents) -> share.merge(id, cents, Long::plus) } }
        for (s in settlements) if (dateOf(s.at).toEpochDay() >= periods.first().from) {
            settled.merge(s.from, s.cents, Long::plus)
            settled.merge(s.to, -s.cents, Long::plus)
        }
        return (periods.flatMap { it.parts.keys } + paid.keys + share.keys + settled.keys).toSortedSet()
            .map { PersonAccount(it, paid[it] ?: 0, share[it] ?: 0, settled[it] ?: 0) }
    }

    /** Reparte [cents] sin perder ni un céntimo: los que sobran van de uno en uno y siempre a los mismos, para que salga igual en todos los móviles. */
    fun split(cents: Long, parts: Map<String, Int>): Map<String, Long> {
        val total = parts.values.sum()
        require(total > 0)
        val shares = parts.keys.sorted().filter { parts.getValue(it) > 0 }.associateWithTo(LinkedHashMap()) { abs(cents) * parts.getValue(it) / total }
        var rest = abs(cents) - shares.values.sum()
        for (id in shares.keys.toList()) if (rest > 0) { shares[id] = shares.getValue(id) + 1; rest-- }
        return if (cents < 0) shares.mapValues { -it.value } else shares
    }

    /** Los pagos con los que todos quedan en paz: los menos posibles, y los mismos en todos los móviles. */
    fun owed(accounts: List<PersonAccount>): List<Owed> {
        fun side(sign: Int) = accounts.filter { it.balance * sign > 0 }.sortedWith(compareByDescending<PersonAccount> { abs(it.balance) }.thenBy { it.id })
            .mapTo(ArrayDeque()) { it.id to abs(it.balance) }
        val debtors = side(-1)
        val creditors = side(1)
        val list = mutableListOf<Owed>()
        while (debtors.isNotEmpty() && creditors.isNotEmpty()) {
            val (from, owes) = debtors.removeFirst()
            val (to, gets) = creditors.removeFirst()
            val cents = minOf(owes, gets)
            list += Owed(from, to, cents)
            if (owes > cents) debtors.addFirst(from to owes - cents)
            if (gets > cents) creditors.addFirst(to to gets - cents)
        }
        return list
    }
}
