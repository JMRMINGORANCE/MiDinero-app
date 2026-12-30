package com.midinero.control.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.midinero.control.domain.Lang
import com.midinero.control.domain.tr

/** Un tema de la ayuda con sus preguntas y respuestas. */
private class Topic(val title: String, vararg val questions: Pair<String, String>)

private val topics get() = if (Lang.english) topicsEn else topicsEs

private val topicsEs = listOf(
    Topic(
        "Pagos detectados",
        "No se detectan mis pagos con el móvil" to
            "1) En Ajustes, comprueba que la detección está «Activada». 2) En «Apps de pago», toca Pago móvil, Neobancos o Bancos y activa la app con la que pagas " +
                "(Google Wallet ya viene activada; las demás, no). 3) Mira «Avisos no reconocidos»: si tu " +
                "banco usa otro formato, aparecerá ahí y puedes enseñarle a leerlo. 4) Algunos móviles (Xiaomi, Huawei, Oppo...) " +
                "cierran las apps en segundo plano: quita a MiDinero de la optimización de batería y, si existe, activa el «Inicio automático».",
        "Mi banco no está en la lista, o no entiende sus avisos" to
            "En Ajustes → Apps de pago, toca «¿No está la tuya? Añádela» y elígela. Cuando pagues, si MiDinero no sabe leer el aviso saldrá en «Avisos no reconocidos»: pulsa «Enseñar», " +
                "toca el importe y el nombre del comercio, y los siguientes se apuntarán solos. Si alguno se apuntó con el comercio equivocado, abre ese gasto y pulsa «¿Ha leído mal el comercio? Enséñale».",
        "Se ha apuntado un pago dos veces" to
            "MiDinero descarta los avisos repetidos de un mismo pago, pero si pasa, desliza el movimiento a la izquierda para borrarlo. " +
                "Si te ocurre a menudo con una app, desactívala en «Apps de pago» y deja solo Google Wallet.",
        "La categoría no es la correcta" to
            "Toca el gasto, pulsa «Cambiar» junto a la categoría y deja marcado «Usar siempre esta categoría»: MiDinero lo recordará. Para casos más " +
                "complejos crea una regla en Más → Tus reglas (por ejemplo, «contiene amzn → Compras»).",
    ),
    Topic(
        "Apuntar gastos",
        "¿Puedo guardar la foto del ticket?" to
            "Sí. Al apuntar o editar un gasto, toca «Hacer foto» o «Galería». La foto se guarda reducida y solo en tu móvil; " +
                "en Actividad verás la marca «Ticket» y puedes filtrar «Con ticket». Tócala para verla en grande (con zoom) o compartirla, " +
                "útil para garantías y devoluciones. Las fotos no van dentro de la copia en fichero.",
        "Estoy de viaje y pago en otra moneda" to
            "Al apuntar un gasto, toca el símbolo de la moneda, a la derecha del importe, y elige otra. Escribe lo que pagaste y el cambio " +
                "(se propone uno aproximado y se recuerda el último que uses). Se guarda en euros para tus límites y estadísticas, " +
                "y en la lista verás también el importe original. Si Google Wallet avisa de un pago en dólares o libras, " +
                "MiDinero lo convierte con ese mismo cambio.",
        "Pago la cena de todos y luego me hacen un Bizum" to
            "Di de qué gasto es cada Bizum y se resta de él: si pagas 100 € y te devuelven 75 €, en Restaurantes cuentan los 25 € que te ha costado a ti. " +
                "Con la app de tu banco activada en Ajustes → Apps de pago, MiDinero lo ve y te lo pregunta con un aviso y en Inicio. " +
                "También puedes abrir el gasto y pulsar «Me han devuelto». Y si ya lo tenías apuntado como ingreso, ábrelo y pulsa «Restar de un gasto».",
        "Una tienda me devuelve el dinero" to
            "Si el aviso del pago se detecta, la devolución se apunta sola. Si no, abre la compra, pulsa «Me han devuelto» y elige «La tienda»: resta de lo gastado, no cuenta como ingreso.",
        "¿Cómo apunto un gasto compartido?" to
            "Abre el gasto y pulsa «Dividir»: indica con quién (por ejemplo «Ana y Luis»). En tus gastos quedará solo tu parte " +
                "y en Cuentas con amigos verás lo que te debe cada uno. «Pedir» le manda un mensaje ya escrito, por WhatsApp o por donde quieras, y si te lo paga por Bizum, MiDinero te ofrece saldarlo.",
    ),
    Topic(
        "Organizar tu dinero",
        "¿Puedo crear mis propias categorías?" to
            "Sí. Al apuntar o editar un movimiento (también al tocar uno sin categoría), un cargo fijo o una regla, toca «Nueva» junto a las categorías: eliges nombre, icono y color y queda " +
                "elegida. En Más → Categorías puedes editarlas, ordenarlas, ocultarlas o borrarlas (pasando sus movimientos a otra).",
        "¿Qué diferencia hay entre límite y presupuesto?" to
            "El presupuesto es lo máximo para todo el mes. Los límites son por categoría (restaurantes, ocio...). Puedes usar uno, " +
                "otro o los dos; te avisamos al acercarte y al pasarte.",
        "Cobro a final de mes, ¿cómo cuadro los meses?" to
            "En Ajustes → Privacidad y aspecto → «Mi mes empieza el día», elige el día que cobras. Los meses irán de nómina a nómina.",
        "¿Qué es «lo normal»?" to
            "Lo que sueles gastar: la media de los meses anteriores en los que has usado la app, hasta seis. Es la misma en Análisis, en cada categoría, en los consejos y en los límites que se proponen. " +
                "Solo se marca lo que se aparta de verdad: 20 € y un 30 % o más.",
        "¿Qué hago con lo que me sobra a fin de mes?" to
            "Los primeros días del mes, MiDinero te enseña cómo acabó el anterior y lo que te ha sobrado, y con un toque lo pasas a una de tus metas de ahorro. " +
                "Lo tienes también en Análisis, en cualquier mes ya cerrado. Para que lo sepa, apunta lo que ingresas o pon un presupuesto.",
        "¿Puedo cambiar lo que se ve en Inicio?" to
            "Sí. Al final de Inicio, o en Ajustes → Privacidad y aspecto → Inicio a tu gusto, marca lo que quieres ver y ordénalo con las flechas.",
        "¿Para qué sirven los viajes y eventos?" to
            "Para saber cuánto te cuesta algo que no encaja en un mes: unas vacaciones, una boda, la reforma de casa. " +
                "Crea uno en Más → Viajes y eventos con sus fechas y, si quieres, un presupuesto. Lo que apuntes esos días " +
                "(también lo detectado de Google Wallet) se asigna solo, y te avisamos al llegar al 80 % y al 100 %. " +
                "Los gastos siguen contando en su mes y su categoría como siempre.",
    ),
    Topic(
        "En pareja o en familia",
        "¿Cómo llevo las cuentas con mi pareja?" to
            "Cada uno con MiDinero en su móvil. En uno, abre Más → Compartir en pareja → Compartir un perfil: lo normal es crear uno nuevo para los dos, por ejemplo «Casa». " +
                "En el otro, Más → Compartir en pareja → Unirme al de otra persona, y escanea el código. Desde entonces lo que apunta uno le aparece al otro, con su nombre.",
        "¿Podemos saber quién debe a quién?" to
            "Sí, si queréis. En Más → Compartir en pareja, activad «Llevar las cuentas» y elegid si va a medias o por porcentajes. Verás en Inicio quién debe a quién, y en cada gasto puedes cambiar quién lo ha pagado " +
                "y para quién es. Cuando os paséis el dinero, pulsad «Saldar»: no cuenta como gasto. Lo que se active aquí vale para todos los que comparten el perfil, y se puede quitar cuando queráis.",
        "¿Y si nos hacemos un Bizum entre nosotros?" to
            "En un perfil compartido, el dinero cambia de cuenta, pero lo que habéis gastado entre los dos es lo mismo: MiDinero no lo apunta. Si lleváis las cuentas y esa persona te debía algo, te ofrece saldarlo. Por los Bizums de los demás sí te pregunta.",
        "¿Mi pareja verá también mis gastos personales?" to
            "No. Solo se comparte el perfil que elijas; los demás siguen siendo solo tuyos. Tampoco se comparten las fotos de los tickets, los métodos de pago ni el texto de los avisos del banco.",
        "He pagado algo de casa y se ha apuntado en mi perfil personal" to
            "Los pagos detectados se apuntan en el perfil que tienes abierto. Ábrelo y toca «Mover» junto al perfil para pasarlo al compartido. " +
                "Si es un comercio en el que siempre pagas lo de casa, asígnalo en Perfiles → Comercios de cada perfil y la próxima vez irá solo.",
        "¿Qué pasa si dejamos de compartir?" to
            "Cada uno se queda con todo lo apuntado hasta ese momento, y desde entonces sigue por su cuenta. Se hace en Más → Compartir en pareja → Dejar de compartir.",
    ),
    Topic(
        "Tus datos",
        "¿Mis datos salen del móvil?" to
            "Solo si compartes un perfil, y entonces va cifrado: se puede leer en los móviles que lo comparten y en ningún otro sitio, tampoco en nuestro servidor. " +
                "Si no compartes ninguno, MiDinero no se conecta a Internet. Si usas la app del reloj, el móvil le pasa un resumen directamente por la conexión del reloj (Bluetooth). " +
                "Las copias las guardas tú donde quieras.",
        "¿Puedo proteger mis copias de seguridad?" to
            "Sí. En Ajustes → Tus datos → Copias con contraseña, pon una contraseña: las copias (también las automáticas) se " +
                "guardan cifradas y al restaurar se pide la contraseña. Si la olvidas, esas copias no se pueden abrir.",
        "¿Cómo paso mis datos a otro móvil?" to
            "Guarda una copia en Ajustes → Tus datos (mejor aún, activa la copia automática en una carpeta de Google Drive) y, en el " +
                "móvil nuevo, usa «Restaurar». La copia de Android también suele llevarse los datos al cambiar de móvil.",
        "¿Puedo importar lo que ya tengo en el banco?" to
            "Sí: descarga los movimientos en CSV desde la web o app del banco y usa Más → «Importar del banco». " +
                "No se duplicará lo que ya tengas.",
        "¿Puedo usar la app en inglés?" to
            "Sí. En Ajustes → Privacidad y aspecto → Idioma elige English. En «Automático» la app sigue el idioma del móvil.",
    ),
)

private val topicsEn = listOf(
    Topic(
        "Detected payments",
        "My phone payments aren't being detected" to
            "1) In Settings, check that detection is “On”. 2) In “Payment apps”, tap Wallets, Neobanks or Banks and turn on the app you pay with " +
                "(Google Wallet is already on; the rest aren't). 3) Look at “Unrecognised notifications”: if your " +
                "bank uses a different format, it will show up there and you can teach MiDinero to read it. 4) Some phones (Xiaomi, Huawei, Oppo...) " +
                "close apps in the background: remove MiDinero from battery optimisation and, if available, turn on “Autostart”.",
        "My bank isn't on the list, or its notifications aren't understood" to
            "In Settings → Payment apps, tap “Can't find yours? Add it” and pick it. When you pay, if MiDinero can't read the notification it will show up in “Unrecognised notifications”: tap “Teach”, " +
                "tap the amount and the merchant's name, and the next ones will be logged automatically. If one was logged with the wrong merchant, open that expense and tap “Wrong merchant? Teach it”.",
        "A payment was logged twice" to
            "MiDinero ignores repeated notifications for the same payment, but if it happens, swipe the transaction left to delete it. " +
                "If it happens often with one app, turn it off in “Payment apps” and keep only Google Wallet.",
        "The category is wrong" to
            "Tap the expense, tap “Change” next to the category and leave “Always use this category” ticked: MiDinero will remember it. For more " +
                "complex cases, create a rule in More → Your rules (for example, “contains amzn → Shopping”).",
    ),
    Topic(
        "Logging expenses",
        "Can I save a photo of the receipt?" to
            "Yes. When adding or editing an expense, tap “Take photo” or “Gallery”. The photo is stored reduced and only on your phone; " +
                "in Activity you'll see a “Receipt” tag and can filter “With receipt”. Tap it to view it full size (with zoom) or share it, " +
                "handy for warranties and returns. Photos aren't included in the backup file.",
        "I'm travelling and paying in another currency" to
            "When adding an expense, tap the currency symbol to the right of the amount and choose another one. Enter what you paid and the rate " +
                "(an approximate one is suggested and the last one you use is remembered). It's saved in euros for your limits and insights, " +
                "and the list also shows the original amount. If Google Wallet reports a payment in dollars or pounds, " +
                "MiDinero converts it with that same rate.",
        "I pay for everyone's dinner and then get Bizums" to
            "Say which expense each Bizum is for and it's subtracted from it: if you pay €100 and get €75 back, Restaurants counts the €25 it cost you. " +
                "With your bank's app turned on in Settings → Payment apps, MiDinero sees it and asks you with a notification and on Home. " +
                "You can also open the expense and tap “I was paid back”. And if you'd already logged it as income, open it and tap “Take off an expense”.",
        "A shop gives me my money back" to
            "If its notification is detected, the refund is logged by itself. If not, open the purchase, tap “I was paid back” and pick “The shop”: it's subtracted from your spending, it doesn't count as income.",
        "How do I log a shared expense?" to
            "Open the expense and tap “Split”: say who with (for example “Ana and Luis”). Only your part stays in your expenses " +
                "and Split with friends shows what each person owes you. “Ask for it” sends them a ready-made message, by WhatsApp or however you like, and if they pay you by Bizum, MiDinero offers to settle it.",
    ),
    Topic(
        "Organising your money",
        "Can I create my own categories?" to
            "Yes. When adding or editing a transaction (including tapping an uncategorised one), a recurring charge or a rule, tap “New” next to the categories: pick a name, icon and colour and it's " +
                "selected straight away. In More → Categories you can edit, reorder, hide or delete them (moving their " +
                "transactions to another category).",
        "What's the difference between a limit and a budget?" to
            "The budget is the most for the whole month. Limits are per category (restaurants, leisure...). You can use one, " +
                "the other or both; we warn you when you get close and when you go over.",
        "I'm paid at the end of the month. How do I line up my months?" to
            "In Settings → Privacy and appearance → “My month starts on day”, choose the day you're paid. Your months will run from payday to payday.",
        "What does “usual” mean?" to
            "What you normally spend: the average of the previous months you've used the app, up to six. It's the same in Insights, in each category, in the tips and in the suggested limits. " +
                "Only what really stands out is highlighted: €20 and 30% or more.",
        "What do I do with what's left at the end of the month?" to
            "In the first days of the month, MiDinero shows how the previous one ended and what you have left, and one tap puts it towards one of your savings goals. " +
                "You'll also find it in Insights, in any past month. For it to know, log your income or set a budget.",
        "Can I change what Home shows?" to
            "Yes. At the end of Home, or in Settings → Privacy and appearance → Home, your way, tick what you want to see and order it with the arrows.",
        "What are trips and events for?" to
            "To know how much something that doesn't fit in a month costs you: a holiday, a wedding, a home renovation. " +
                "Create one in More → Trips and events with its dates and, if you like, a budget. What you log on those days " +
                "(including what's detected from Google Wallet) is assigned automatically, and we warn you at 80% and 100%. " +
                "Expenses still count in their month and category as usual.",
    ),
    Topic(
        "With your partner or family",
        "How do I keep accounts with my partner?" to
            "Each of you with MiDinero on your own phone. On one, open More → Share with your partner → Share a profile: usually you'll create a new one for both of you, such as “Home”. " +
                "On the other, More → Share with your partner → Join someone else's, and scan the code. From then on, what one of you logs shows up for the other, with their name.",
        "Can we see who owes whom?" to
            "Yes, if you want. In More → Share with your partner, turn on “Keep track of who owes what” and choose half each or percentages. Home will show who owes whom, and in each expense you can change who paid " +
                "and who it's for. When you pay each other back, tap “Settle up”: it doesn't count as an expense. Turning this on applies to everyone sharing the profile, and you can turn it off whenever you like.",
        "What if we send each other a Bizum?" to
            "In a shared profile the money changes accounts, but what you've spent between you is the same, so MiDinero doesn't log it. If you keep track of who owes what and they owed you something, it offers to settle it. It does ask about everyone else's Bizums.",
        "Will my partner see my personal expenses too?" to
            "No. Only the profile you choose is shared; the others stay yours alone. Receipt photos, payment methods and the text of your bank's notifications aren't shared either.",
        "I paid for something for the house and it was logged in my personal profile" to
            "Detected payments are logged in the profile you have open. Open it and tap “Move” next to the profile to send it to the shared one. " +
                "If it's a merchant where you always pay for the house, assign it in Profiles → Merchants per profile and next time it will go there by itself.",
        "What happens if we stop sharing?" to
            "Each of you keeps everything logged up to that point, and from then on carries on separately. Do it in More → Share with your partner → Stop sharing.",
    ),
    Topic(
        "Your data",
        "Does my data leave my phone?" to
            "Only if you share a profile, and then it's encrypted: it can be read on the phones sharing it and nowhere else, not even on our server. " +
                "If you don't share one, MiDinero never connects to the Internet. If you use the watch app, your phone sends it a summary directly over the watch connection (Bluetooth). " +
                "You keep backups wherever you like.",
        "Can I protect my backups?" to
            "Yes. In Settings → Your data → Password-protected backups, set a password: backups (automatic ones too) are " +
                "saved encrypted and the password is asked for when restoring. If you forget it, those backups can't be opened.",
        "How do I move my data to another phone?" to
            "Save a backup in Settings → Your data (better still, turn on automatic backup to a Google Drive folder) and, on the " +
                "new phone, use “Restore”. Android's own backup usually brings the data across when you change phones too.",
        "Can I import what I already have at my bank?" to
            "Yes: download your transactions as CSV from your bank's website or app and use More → “Import from your bank”. " +
                "Nothing you already have will be duplicated.",
        "Can I use the app in Spanish?" to
            "Yes. In Settings → Privacy and appearance → Language choose Español. On “Automatic” the app follows your phone's language.",
    ),
)

/** Dudas frecuentes por temas; cada pregunta se despliega al tocarla. */
@Composable
fun HelpScreen(onBack: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    ScreenGrid {
        fullLine("header") { ScreenHeader(tr("Ayuda", "Help"), subtitle = tr("Respuestas a las dudas más comunes", "Answers to the most common questions"), onBack = onBack) }
        topics.forEach { topic ->
            item(key = topic.title) {
                Section(topic.title) {
                    TileGroup {
                        topic.questions.forEach { (question, answer) ->
                            ExpandTile(question, open = open == question, onToggle = { open = if (open == question) null else question }) {
                                Text(answer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
