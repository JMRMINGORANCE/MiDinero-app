package com.midinero.control.data

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Copias de todos los perfiles en un solo fichero: el perfil abierto va como siempre (así las versiones antiguas
 * de la app la siguen leyendo) y los demás en «otherProfiles». Al restaurar se recuperan todos.
 */
object AllProfilesBackup {
    private val lock = Mutex()

    /** Abre un momento la base de datos y los ajustes de un perfil que no está abierto. */
    suspend fun <T> withProfile(context: Context, id: Int, block: suspend (ExpenseRepository) -> T): T = lock.withLock {
        val db = AppDatabase.build(context, Profiles.databaseName(id))
        try {
            block(ExpenseRepository(db, context, AppPrefs(context, Profiles.prefsName(id))))
        } finally {
            db.close()
        }
    }

    /** Copia del perfil abierto ([repository]) y, si hay más perfiles, también la de los demás. */
    suspend fun export(context: Context, repository: ExpenseRepository): BackupData {
        val own = repository.exportBackup()
        if (!Profiles.features.value.profiles) return own
        val profiles = Profiles.list(context)
        val current = profiles.firstOrNull { it.id == Profiles.current } ?: return own
        val others = profiles.filter { it.id != current.id }.map { p -> ProfileBackup(p, withProfile(context, p.id) { it.exportBackup() }) }
        return own.copy(profile = current, otherProfiles = others, merchantRoutes = Profiles.routes(context))
    }

    /**
     * Restaura la copia. Si es de varios perfiles, cada uno vuelve a su perfil: el principal al principal y los
     * demás al perfil que se llame igual (o a uno nuevo). Si es de un solo perfil, va al abierto, como siempre.
     */
    suspend fun restore(context: Context, repository: ExpenseRepository, data: BackupData) {
        if (data.otherProfiles.isEmpty()) {
            repository.restoreBackup(data)
            return
        }
        if (!Profiles.features.value.profiles) Profiles.setFeatures(context, Profiles.features.value.copy(profiles = true))
        val targets = plan(Profiles.list(context), data.allProfiles.map { it.profile })
        val ids = mutableMapOf<Int, Int>()
        // El abierto, el último: al restaurar se ajustan cosas comunes de la app (el día de inicio del mes…)
        val ordered = data.allProfiles.sortedBy { if (targets[it.profile.id] == Profiles.current) 1 else 0 }
        for (entry in ordered) {
            val target = targets[entry.profile.id]?.let { id -> Profiles.list(context).firstOrNull { it.id == id } }
                ?: Profiles.create(context, entry.profile.name, entry.profile.emoji)
            Profiles.rename(context, target.copy(name = entry.profile.name, emoji = entry.profile.emoji))
            ids[entry.profile.id] = target.id
            if (target.id == Profiles.current) repository.restoreBackup(entry.data)
            else withProfile(context, target.id) { it.restoreBackup(entry.data) }
        }
        Profiles.setRoutes(context, data.merchantRoutes.mapNotNull { r -> ids[r.profileId]?.let { r.copy(profileId = it) } })
    }

    /**
     * A qué perfil de este móvil va cada perfil de la copia (id de la copia → id aquí; sin entrada = crear uno nuevo).
     * El principal va al principal; los demás, al que tenga el mismo nombre.
     */
    internal fun plan(existing: List<Profile>, backup: List<Profile>): Map<Int, Int> {
        val used = mutableSetOf<Int>()
        val result = mutableMapOf<Int, Int>()
        backup.sortedBy { if (it.id == Profiles.MAIN) 0 else 1 }.forEach { b ->
            val match = if (b.id == Profiles.MAIN) existing.firstOrNull { it.id == Profiles.MAIN }
            else existing.firstOrNull { it.id != Profiles.MAIN && it.id !in used && it.name.trim().equals(b.name.trim(), ignoreCase = true) }
            if (match != null) {
                used += match.id
                result[b.id] = match.id
            }
        }
        return result
    }
}

/** Lo gastado e ingresado en un mes en un perfil, para ver el total de todos. */
data class ProfileTotal(val profile: Profile, val spentCents: Long, val incomeCents: Long)

object ProfileTotals {
    /** Totales de [month] en cada perfil (el abierto con [repository]; los demás se abren un momento). */
    suspend fun forMonth(context: Context, repository: ExpenseRepository, month: java.time.YearMonth): List<ProfileTotal> =
        Profiles.list(context).map { p ->
            val (spent, income) = if (p.id == Profiles.current) repository.monthTotals(month)
            else AllProfilesBackup.withProfile(context, p.id) { it.monthTotals(month) }
            ProfileTotal(p, spent, income)
        }
}
