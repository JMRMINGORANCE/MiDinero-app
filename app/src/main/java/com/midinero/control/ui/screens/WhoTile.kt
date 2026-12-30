package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.midinero.control.data.Sharers
import com.midinero.control.domain.tr

/**
 * En un perfil compartido que lleva las cuentas, quién paga algo ([payer]) y para quién es ([forWhom], null = para todos): una
 * frase que casi siempre ya está bien y que, al tocarla, se cambia. [charge]: es un cargo fijo, y vale para sus próximos pagos.
 */
@Composable
internal fun WhoTile(sharers: Sharers, payer: String, forWhom: String?, charge: Boolean = false, onChange: (String, String?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    // Quien ya no está solo sale si es suyo
    val people = sharers.people.filter { !it.left || it.id == payer || it.id == forWhom }
    fun name(id: String) = people.firstOrNull { it.id == id }?.name.orEmpty()
    val everyone = if (people.size == 2) tr("para los dos", "for both of you") else tr("para todos", "for everyone")
    val whoPays = when {
        payer == sharers.me -> if (charge) tr("Lo pagas tú", "You pay it") else tr("Lo has pagado tú", "You paid")
        charge -> tr("Lo paga ${name(payer)}", "${name(payer)} pays it")
        else -> tr("Lo ha pagado ${name(payer)}", "${name(payer)} paid")
    }
    val whose = when (forWhom) {
        null -> everyone
        sharers.me -> tr("solo para ti", "only for you")
        else -> tr("solo para ${name(forWhom)}", "only for ${name(forWhom)}")
    }
    val person = people.firstOrNull { it.id == payer }
    FactTile(tr("Cuentas entre vosotros", "Your shared accounts"), "$whoPays, $whose", if (open) tr("Hecho", "Done") else tr("Cambiar", "Change"), onClick = { open = !open }) {
        if (person != null) EmojiBadge(person.emoji, size = 38, color = person.color())
    }
    if (open) Tile(Modifier.fillMaxWidth(), color = MaterialTheme.controlSurface) {
        fun label(id: String) = people.first { it.id == id }.let { "${it.emoji} " + if (id == sharers.me) tr("Tú", "You") else it.name }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)) {
            Question(if (charge) tr("¿Quién lo paga?", "Who pays it?") else tr("¿Quién lo ha pagado?", "Who paid?"))
            ChoiceChips(people.map { it.id }, { it == payer }, ::label) { onChange(it, forWhom) }
            Question(tr("¿Para quién es?", "Who is it for?"), Modifier.padding(top = 12.dp))
            ChoiceChips(listOf<String?>(null) + people.map { it.id }, { it == forWhom }, { if (it == null) everyone.replaceFirstChar(Char::uppercase) else label(it) }) { onChange(payer, it) }
        }
    }
}

@Composable
private fun Question(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(bottom = 6.dp))
