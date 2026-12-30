package com.midinero.control.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.midinero.control.R
import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.data.Profile
import com.midinero.control.data.Profiles
import com.midinero.control.data.RecurringExpense
import com.midinero.control.data.Trip
import com.midinero.control.domain.DetectionStop
import com.midinero.control.domain.MonthClosing
import com.midinero.control.domain.PendingBizum
import com.midinero.control.domain.PersonBalance
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.monthName
import com.midinero.control.domain.tr
import com.midinero.control.share.SharedPerson
import com.midinero.control.ui.MainActivity

object AppNotifications {
    private const val CHANNEL_DETECTED = "detected_payments"
    private const val CHANNEL_BUDGET = "budget_alerts"
    private const val CHANNEL_RECURRING = "recurring_charges"
    private const val CHANNEL_SUMMARY = "weekly_summary"
    private const val CHANNEL_REMINDERS = "due_reminders"
    private const val CHANNEL_SHARED = "shared_profile"
    private const val CHANNEL_BIZUM = "received_bizums"
    const val TAG_PAYMENT = "payment"
    private const val TAG_RECURRING = "recurring"
    private const val TAG_BUDGET = "budget"
    private const val TAG_BIZUM = "bizum"

    /** Ruta a abrir al tocar un aviso o un acceso directo ("home", "expenses?edit=12"...). */
    const val EXTRA_OPEN = "open_screen"

    /** Delante del id de un Bizum recibido, en vez de una ruta: se abre la hoja para decir de qué gasto es. */
    const val OPEN_BIZUM = "bizum:"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DETECTED, tr("Gastos detectados", "Detected expenses"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Aviso cuando MiDinero registra un pago detectado", "Notification when MiDinero logs a detected payment")
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_BIZUM, tr("Bizums recibidos", "Bizums received"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Te pregunta de qué gasto es el dinero que te devuelve un amigo", "Asks which expense the money a friend pays you back is for")
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_BUDGET, tr("Límites de gasto", "Spending limits"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = tr("Aviso al acercarte o superar el límite de una categoría", "Notification when you get close to or go over a category limit")
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_RECURRING, tr("Cargos recurrentes", "Recurring charges"), NotificationManager.IMPORTANCE_LOW).apply {
                description = tr("Aviso cuando se apunta un alquiler, suscripción u otro cargo fijo", "Notification when rent, a subscription or another recurring charge is logged")
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SUMMARY, tr("Resúmenes", "Summaries"), NotificationManager.IMPORTANCE_LOW).apply {
                description = tr("Lo que gastaste la semana pasada, el cierre de cada mes y los retos cumplidos", "What you spent last week, how each month closed and completed challenges")
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDERS, tr("Recordatorios", "Reminders"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Renovación de seguros, ITV, cambio de aceite y si la detección de pagos se para", "Insurance renewals, MOT, oil changes and if payment detection stops")
            }
        )
    }

    /** El canal solo aparece en los ajustes de Android de quien comparte un perfil. */
    private fun createSharedChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL_SHARED, tr("Perfil compartido", "Shared profile"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Aviso cuando otra persona apunta algo en un perfil compartido", "Notification when someone else logs something in a shared profile")
            }
        )
    }

    /** Otra persona ha apuntado algo en un perfil compartido. */
    fun sharedMovements(context: Context, profile: Profile, person: SharedPerson, list: List<Expense>) {
        createSharedChannel(context)
        fun line(e: Expense) = when {
            e.isIncome -> tr("Ingreso de ${formatCents(e.amountCents)}: ${e.merchant}", "Income of ${formatCents(e.amountCents)}: ${e.merchant}")
            e.isRefund -> tr("Devolución de ${formatCents(-e.amountCents)} de ${e.merchant}", "Refund of ${formatCents(-e.amountCents)} from ${e.merchant}")
            else -> tr("${formatCents(e.amountCents)} en ${e.merchant}", "${formatCents(e.amountCents)} at ${e.merchant}")
        }
        val spent = list.filter { !it.isIncome }.sumOf { it.amountCents }
        notify(
            context,
            tag = "shared_p${profile.id}",
            id = person.id.hashCode(),
            channel = CHANNEL_SHARED,
            title = "${person.emoji} ${person.name} · ${profile.emoji} ${profile.name}",
            text = if (list.size == 1) line(list[0])
            else tr("${list.size} movimientos · ${formatCents(spent)} en gastos", "${list.size} transactions · ${formatCents(spent)} in expenses"),
            open = when { profile.id != Profiles.current -> "share/${profile.id}"; list.size == 1 -> "expenses?edit=${list[0].id}"; else -> "expenses" },
        )
    }

    fun paymentId(expense: Expense): Int = (expense.id % Int.MAX_VALUE).toInt()

    /**
     * Aviso de pago detectado. Si no se reconoce la categoría, ofrece [quickCategories] como botones
     * para asignarla sin abrir la app.
     */
    fun paymentDetected(
        context: Context,
        expense: Expense,
        category: Category?,
        quickCategories: List<Category> = emptyList(),
        /** Devolución sin compra original: se pregunta de qué categoría era. */
        askCategory: Boolean = false,
        /** Se apuntó en otro perfil (no el abierto): el aviso abre la lista de perfiles. */
        otherProfile: Profile? = null,
    ) {
        val text = if (expense.isIncome) {
            tr("${formatCents(expense.amountCents)} de ${expense.merchant}", "${formatCents(expense.amountCents)} from ${expense.merchant}") + category?.let { " · ${it.emoji} ${it.name}" }.orEmpty()
        } else if (expense.isRefund) {
            val back = formatCents(-expense.amountCents)
            tr("Te devuelven $back de ${expense.merchant}", "$back refunded by ${expense.merchant}") +
                when {
                    askCategory || category == null -> tr(" · ¿De qué categoría era la compra?", " · Which category was the purchase?")
                    else -> " · ${category.emoji} ${category.name}"
                }
        } else if (category != null) {
            tr("${formatCents(expense.amountCents)} en ${expense.merchant} · ${category.emoji} ${category.name}", "${formatCents(expense.amountCents)} at ${expense.merchant} · ${category.emoji} ${category.name}")
        } else {
            tr("${formatCents(expense.amountCents)} en ${expense.merchant} · ¿De qué categoría es?", "${formatCents(expense.amountCents)} at ${expense.merchant} · Which category is it?")
        }
        val id = paymentId(expense)
        val actions = quickCategories.take(3).map { cat ->
            val intent = Intent(context, CategoryActionReceiver::class.java).apply {
                action = CategoryActionReceiver.ACTION_ASSIGN
                putExtra(CategoryActionReceiver.EXTRA_EXPENSE_ID, expense.id)
                putExtra(CategoryActionReceiver.EXTRA_CATEGORY_ID, cat.id)
            }
            val pending = PendingIntent.getBroadcast(
                context, "assign${expense.id}_${cat.id}".hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            NotificationCompat.Action(0, "${cat.emoji} ${cat.name}", pending)
        }
        val title = when {
            expense.isIncome -> tr("Ingreso registrado", "Income logged")
            expense.isRefund -> tr("Devolución registrada", "Refund logged")
            else -> tr("Gasto registrado", "Expense logged")
        }
        // Con varios perfiles se dice siempre en cuál: se apunta solo y no hay por qué recordar cuál está abierto
        val profile = otherProfile ?: Profiles.currentAmongSeveral(context)
        notify(
            context,
            // Los ids de otro perfil pueden coincidir con los del abierto: va en su propio grupo de avisos
            tag = if (otherProfile == null) TAG_PAYMENT else "${TAG_PAYMENT}_p${otherProfile.id}",
            id = id,
            channel = CHANNEL_DETECTED,
            title = if (profile == null) title else title + tr(" en ${profile.emoji} ${profile.name}", " in ${profile.emoji} ${profile.name}"),
            text = text,
            open = if (otherProfile == null) "expenses?edit=${expense.id}" else "profiles",
            actions = actions,
        )
    }

    /** Te han hecho un Bizum: ¿de qué gasto es? Los más probables van en botones; si te debía dinero, el botón lo salda. */
    fun bizumReceived(context: Context, bizum: PendingBizum, debtor: PersonBalance?, candidates: List<Expense>) {
        fun action(label: String, what: String, expenseId: Long? = null): NotificationCompat.Action {
            val intent = Intent(context, BizumActionReceiver::class.java).setAction(what).putExtra(BizumActionReceiver.EXTRA_BIZUM_ID, bizum.id)
            if (expenseId != null) intent.putExtra(BizumActionReceiver.EXTRA_EXPENSE_ID, expenseId)
            return NotificationCompat.Action(
                0, label,
                PendingIntent.getBroadcast(context, "$what${bizum.id}$expenseId".hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
        }
        val about = if (bizum.concept.isBlank()) "" else "«${bizum.concept}» · "
        val profile = Profiles.currentAmongSeveral(context)
        notify(
            context,
            tag = TAG_BIZUM,
            id = bizum.id.hashCode(),
            channel = CHANNEL_BIZUM,
            title = "${bizum.title()}: ${formatCents(bizum.amountCents)}" + if (profile == null) "" else tr(" en ${profile.emoji} ${profile.name}", " in ${profile.emoji} ${profile.name}"),
            text = about + if (debtor != null) tr("Te debía ${formatCents(debtor.balanceCents)}", "They owed you ${formatCents(debtor.balanceCents)}")
            else tr("¿De qué gasto es? Se restará de él", "Which expense is it for? It will be subtracted from it"),
            open = OPEN_BIZUM + bizum.id,
            actions = if (debtor != null) listOf(
                action(if (debtor.balanceCents == bizum.amountCents) tr("Saldar", "Settle up") else tr("Restar de su deuda", "Take off their debt"), BizumActionReceiver.ACTION_SETTLE),
            )
            else candidates.map { e ->
                // Los tres botones se reparten el ancho: solo el nombre, y el importe delante si los dos se llaman igual
                val twin = candidates.count { it.merchant.equals(e.merchant, ignoreCase = true) } > 1
                action(if (twin) "${formatCents(e.amountCents)} ${e.merchant}" else e.merchant, BizumActionReceiver.ACTION_ASSIGN, e.id)
            } +
                action(tr("Es un ingreso", "It's income"), BizumActionReceiver.ACTION_INCOME),
        )
    }

    fun cancelBizum(context: Context, bizumId: String) = NotificationManagerCompat.from(context).cancel(TAG_BIZUM, bizumId.hashCode())

    fun cancelPayment(context: Context, expenseId: Long) {
        NotificationManagerCompat.from(context).cancel(TAG_PAYMENT, (expenseId % Int.MAX_VALUE).toInt())
    }

    fun recurringCharged(context: Context, recurring: RecurringExpense, category: Category?) {
        val cat = category?.let { " · ${it.emoji} ${it.name}" } ?: ""
        notify(
            context,
            tag = TAG_RECURRING,
            id = (recurring.id % Int.MAX_VALUE).toInt(),
            channel = CHANNEL_RECURRING,
            title = if (recurring.isIncome) tr("Ingreso apuntado", "Income logged") else tr("Cargo fijo apuntado", "Recurring charge logged"),
            text = "${recurring.name}: ${formatCents(recurring.amountCents)}$cat",
            open = "expenses",
        )
    }

    fun recurringReminder(context: Context, recurring: RecurringExpense) {
        notify(
            context,
            tag = "reminder",
            id = (recurring.id % Int.MAX_VALUE).toInt(),
            channel = CHANNEL_RECURRING,
            title = if (recurring.isIncome) tr("Mañana cobras ${recurring.name}", "Tomorrow you get paid ${recurring.name}") else tr("Mañana se cobra ${recurring.name}", "${recurring.name} is charged tomorrow"),
            text = tr("${formatCents(recurring.amountCents)} · Toca para ver tus cargos fijos", "${formatCents(recurring.amountCents)} · Tap to see your recurring charges"),
            open = "recurring",
        )
    }

    /** Una semana antes de que se renueve un cargo anual (seguros, dominios, suscripciones anuales…). */
    fun renewalReminder(context: Context, recurring: RecurringExpense) {
        notify(
            context,
            tag = "renewal",
            id = (recurring.id % Int.MAX_VALUE).toInt(),
            channel = CHANNEL_RECURRING,
            title = tr("${recurring.name} se renueva en una semana", "${recurring.name} renews in a week"),
            text = tr("${formatCents(recurring.amountCents)} al año · Si no lo quieres, aún estás a tiempo de darte de baja", "${formatCents(recurring.amountCents)} a year · If you don't want it, there's still time to cancel"),
            open = "recurring",
        )
    }

    fun globalBudgetAlert(context: Context, spentCents: Long, budgetCents: Long) {
        val over = spentCents - budgetCents
        val title = if (over >= 0) tr("Has superado tu presupuesto del mes", "You've gone over your monthly budget") else tr("Llevas el ${spentCents * 100 / budgetCents} % de tu presupuesto", "You've used ${spentCents * 100 / budgetCents}% of your budget")
        val text = if (over >= 0) {
            tr("Llevas ${formatCents(spentCents)} de ${formatCents(budgetCents)} (te has pasado ${formatCents(over)})", "You've spent ${formatCents(spentCents)} of ${formatCents(budgetCents)} (over by ${formatCents(over)})")
        } else {
            tr("Llevas ${formatCents(spentCents)} de ${formatCents(budgetCents)}. Te quedan ${formatCents(-over)}", "You've spent ${formatCents(spentCents)} of ${formatCents(budgetCents)}. ${formatCents(-over)} left")
        }
        val watch = com.midinero.control.watch.WatchBridge.hasWatchApp(context)
        notify(context, tag = TAG_BUDGET, id = 0, channel = CHANNEL_BUDGET, title = title, text = text, open = "home", localOnly = watch)
        if (watch) com.midinero.control.watch.WatchBridge.sendAlert(context, title, text)
    }

    fun tripBudgetAlert(context: Context, trip: Trip, spentCents: Long, budgetCents: Long) {
        val over = spentCents - budgetCents
        val title = if (over >= 0) tr("${trip.emoji} Has superado el presupuesto de ${trip.name}", "${trip.emoji} You've gone over the budget for ${trip.name}")
        else tr("${trip.emoji} ${trip.name}: ${spentCents * 100 / budgetCents} % del presupuesto", "${trip.emoji} ${trip.name}: ${spentCents * 100 / budgetCents}% of the budget")
        val text = if (over >= 0) {
            tr("Llevas ${formatCents(spentCents)} de ${formatCents(budgetCents)} (te has pasado ${formatCents(over)})", "You've spent ${formatCents(spentCents)} of ${formatCents(budgetCents)} (over by ${formatCents(over)})")
        } else {
            tr("Llevas ${formatCents(spentCents)} de ${formatCents(budgetCents)}. Te quedan ${formatCents(-over)}", "You've spent ${formatCents(spentCents)} of ${formatCents(budgetCents)}. ${formatCents(-over)} left")
        }
        notify(context, tag = "trip", id = (trip.id % Int.MAX_VALUE).toInt(), channel = CHANNEL_BUDGET, title = title, text = text, open = "trip/${trip.id}")
    }

    fun weeklySummary(context: Context, lastWeekCents: Long, previousWeekCents: Long) {
        val change = if (previousWeekCents > 0) ((lastWeekCents - previousWeekCents) * 100 / previousWeekCents).toInt() else null
        val text = buildString {
            append(tr("La semana pasada gastaste ${formatCents(lastWeekCents)}", "Last week you spent ${formatCents(lastWeekCents)}"))
            when {
                change == null -> append(".")
                change > 0 -> append(tr(", un $change % más que la anterior.", ", $change% more than the week before."))
                change < 0 -> append(tr(", un ${-change} % menos que la anterior. ¡Bien!", ", ${-change}% less than the week before. Nice!"))
                else -> append(tr(", lo mismo que la anterior.", ", the same as the week before."))
            }
        }
        notify(context, tag = "weekly", id = 1, channel = CHANNEL_SUMMARY, title = tr("Tu resumen semanal", "Your weekly summary"), text = text, open = "stats")
    }

    /** Puede que ya no se estén apuntando los pagos solos. */
    fun detectionStopped(context: Context, stop: DetectionStop) =
        notify(context, tag = "detection", id = 1, channel = CHANNEL_REMINDERS, title = stop.title(), text = stop.explanation(), open = "settings")

    /** Al empezar el mes, cómo acabó el anterior. */
    fun monthClosing(context: Context, closing: MonthClosing) {
        val text = listOfNotNull(
            closing.spentLine(), closing.leftLine(),
            tr("Toca para pasarlo a una meta.", "Tap to put it towards a goal.").takeIf { (closing.leftCents ?: 0) > 0 },
        ).joinToString(" ")
        notify(context, tag = "closing", id = 1, channel = CHANNEL_SUMMARY, title = tr("Así ha ido ${closing.month.monthName()}", "How ${closing.month.monthName()} went"), text = text, open = "closing/${closing.month}")
    }

    /** «¡Reto cumplido!» */
    fun challengeAchieved(context: Context, key: String, title: String) {
        notify(context, tag = "challenge", id = key.hashCode(), channel = CHANNEL_SUMMARY, title = tr("¡Reto cumplido! 🎉", "Challenge completed! 🎉"), text = title, open = "challenges")
    }

    /** Seguro que renueva, ITV o cambio de aceite. */
    fun dueReminder(context: Context, key: String, title: String, text: String, open: String) {
        notify(context, tag = "due", id = key.hashCode(), channel = CHANNEL_REMINDERS, title = title, text = text, open = open)
    }

    fun budgetAlert(context: Context, category: Category, spentCents: Long, limitCents: Long) {
        val over = spentCents - limitCents
        val title: String
        val text: String
        if (over >= 0) {
            title = tr("${category.emoji} Has superado el límite de ${category.name}", "${category.emoji} You've gone over the ${category.name} limit")
            text = tr("Llevas ${formatCents(spentCents)} de ${formatCents(limitCents)} (te has pasado ${formatCents(over)})", "You've spent ${formatCents(spentCents)} of ${formatCents(limitCents)} (over by ${formatCents(over)})")
        } else {
            val pct = (spentCents * 100 / limitCents)
            title = tr("${category.emoji} ${category.name}: $pct % del límite", "${category.emoji} ${category.name}: $pct% of the limit")
            text = tr("Llevas ${formatCents(spentCents)} de ${formatCents(limitCents)}. Te quedan ${formatCents(-over)}", "You've spent ${formatCents(spentCents)} of ${formatCents(limitCents)}. ${formatCents(-over)} left")
        }
        notify(
            context,
            tag = TAG_BUDGET,
            id = (category.id % Int.MAX_VALUE).toInt(),
            channel = CHANNEL_BUDGET,
            title = title,
            text = text,
            open = "home",
            localOnly = com.midinero.control.watch.WatchBridge.hasWatchApp(context),
        )
        if (com.midinero.control.watch.WatchBridge.hasWatchApp(context)) com.midinero.control.watch.WatchBridge.sendAlert(context, title, text)
    }

    private fun notify(
        context: Context,
        tag: String,
        id: Int,
        channel: String,
        title: String,
        text: String,
        open: String,
        actions: List<NotificationCompat.Action> = emptyList(),
        localOnly: Boolean = false,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN, open)
        }
        val pending = PendingIntent.getActivity(
            context, "$tag$id".hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_money)
            .setColor(ContextCompat.getColor(context, R.color.brand))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setLocalOnly(localOnly)
        actions.forEach { builder.addAction(it) }
        try {
            NotificationManagerCompat.from(context).notify(tag, id, builder.build())
        } catch (_: SecurityException) {
            // Sin permiso de notificaciones: no pasa nada, el gasto ya está guardado.
        }
    }
}
