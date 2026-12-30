# Política de privacidad de MiDinero

_Última actualización: 30 de diciembre de 2026_

MiDinero es una app para controlar tus gastos. Está diseñada para que **tus datos se queden en tu móvil**. Solo salen de él si tú
quieres: un resumen hacia tu propio reloj, si instalas su app, y lo que haya en un perfil que decidas compartir con otra
persona, que viaja cifrado.

## Qué datos trata

- **Movimientos que apuntas tú**: importe, comercio o concepto, fecha, categoría y nota.
- **Pagos detectados en notificaciones**: si le das permiso de «Acceso a notificaciones», MiDinero lee
  **solo** las notificaciones de las apps de pago que elijas en *Ajustes → Apps de pago* (por defecto,
  Google Wallet / Google Pay). De cada pago guarda el importe, el nombre del comercio, la hora y el texto
  de la notificación (para que puedas revisarlo). Si es un Bizum que te hacen, guarda también quién lo envía
  y el concepto. Los avisos con un código para autorizar una compra no se guardan. Las notificaciones de
  cualquier otra app se ignoran sin leerse: solo se anota a qué hora llegó el último aviso, sin mirar de qué
  app es ni qué dice, para poder avisarte si la detección se para. Para enseñarte primero las tuyas, mira
  cuáles de esas apps de pago están instaladas en tu móvil, y si quieres añadir otra te enseña las que tienes
  para que la elijas; de esas listas solo se guarda la app que añadas, y ninguna sale del móvil.
- **Avisos que le enseñas a leer** (opcional): el aviso que uses de ejemplo, con lo que marques en él, para
  reconocer los siguientes.
- **Fotos de tickets** (opcional): si adjuntas una foto a un gasto, se guarda una copia reducida en la
  carpeta privada de la app. MiDinero solo ve la foto que eliges o la que haces en ese momento; no tiene
  acceso al resto de tu galería ni permiso de cámara (la foto la hace la app de cámara del móvil).
- **Ficheros del banco que importas** (opcional): se leen para apuntar los movimientos y no se guardan.
- **Personas con las que compartes gastos o que te devuelven dinero**: solo el nombre que escribes tú o el que
  pone el aviso de tu banco, para llevar las cuentas.
- **Ajustes de la app**: límites, presupuesto, preferencias de avisos, tema, cambios de moneda, etc.

## Dónde se guardan

Todo se guarda en una base de datos local en tu móvil. MiDinero:

- no tiene cuentas de usuario;
- **solo usa Internet para los perfiles que compartas** (ver el apartado siguiente): si no compartes ninguno, no envía
  datos a ningún servidor;
- no incluye anuncios, analítica ni seguimiento de terceros.

Si tienes activada la copia de seguridad de Android (Google), el sistema puede incluir los datos de
MiDinero en esa copia cifrada de tu cuenta, igual que con el resto de apps. Puedes desactivarlo en los
ajustes de Android.

## Perfiles compartidos (opcional)

Puedes compartir un perfil, por ejemplo con tu pareja, para que lo que apunta cada uno aparezca en el móvil del otro.

- **Qué se envía**: lo que hay en ese perfil (movimientos, categorías, límites, presupuesto y cargos fijos) y el nombre y
  el emoji que elijas para que los demás sepan quién apunta cada cosa. Si lleváis las cuentas entre vosotros, también quién
  ha pagado cada gasto y para quién es, cómo lo repartís y los pagos con los que os ponéis en paz. No se envían tus otros perfiles, las fotos de los
  tickets, los métodos de pago, los viajes ni el texto de las notificaciones.
- **Quién puede leerlo**: solo los móviles que comparten el perfil. Los datos se cifran en tu móvil (AES-256) con una clave
  que va en el código QR con el que se entra en el perfil y que no se envía al servidor, así que nadie más puede leerlos,
  tampoco el desarrollador de MiDinero. Quien tenga ese código verá todo lo del perfil: enséñalo o envíalo solo a quien quieras.
- **Por dónde pasa**: por un servidor de MiDinero alojado en Cloudflare, que guarda los envíos cifrados en centros de datos
  de la Unión Europea hasta que los recogen los demás móviles. Cuando ya los tienen todos se borran en una o dos semanas
  y, en cualquier caso, antes de 100 días.
- **Qué ve el servidor**: identificadores al azar del perfil y de cada móvil, y cuándo llega cada envío y cuánto ocupa. No
  sabe quién eres ni qué contiene. Cloudflare trata la dirección IP de la conexión para poder atenderla; MiDinero no la guarda.
- **Avisos**: para que el otro móvil sepa que hay algo nuevo se usa Firebase Cloud Messaging, de Google, que da a la app un
  identificador para recibir avisos. El aviso no lleva ningún dato del perfil. Solo se activa si compartes un perfil.
- **Cómo dejarlo**: abre el perfil compartido y pulsa «Dejar de compartir». Tu móvil se borra del servidor y, cuando sale el
  último, también todo lo del perfil. Lo que los demás ya habían recibido se queda en sus móviles. Si nadie usa el perfil
  durante unos 6 meses, el servidor lo borra solo.

## Reloj Wear OS (opcional)

Si instalas MiDinero en tu reloj, el móvil le envía un resumen: lo gastado este mes y hoy, el presupuesto,
los últimos movimientos, el gasto por categoría y la lista de categorías para apuntar. El reloj manda al móvil
los gastos que apuntes en él y, solo si le das acceso a notificaciones, los avisos de pago de Google Wallet o
Samsung Wallet del reloj. Los gastos se guardan únicamente en el móvil.

La comunicación usa la capa de datos de Wear OS (Google Play Services): normalmente va directa por Bluetooth;
si el reloj no está cerca del móvil, Wear OS puede hacerla pasar cifrada por los servicios de Google. No pasa por
ningún servidor de MiDinero.

Si activas «Ocultar importes» en el móvil, el reloj muestra puntos en lugar de cifras desde la siguiente
sincronización. Para borrar lo que guarda el reloj, desinstala su app o borra sus datos.

## Copias de seguridad y exportaciones

Desde *Ajustes → Tus datos* puedes guardar una copia (JSON), programar una copia automática en la carpeta
que elijas o exportar tus movimientos (CSV). Esos ficheros se guardan donde tú elijas (por ejemplo, en tu
Google Drive) y a partir de ahí quedan bajo tu control. Las fotos de tickets no van dentro de esos
ficheros; sí pasan a un móvil nuevo con la transferencia de datos de Android.

Si pones una contraseña en *Ajustes → Tus datos → Copias con contraseña*, las copias (manuales y automáticas)
se guardan cifradas con AES-256 y solo pueden abrirse con esa contraseña. La contraseña se guarda únicamente
en tu móvil; si la olvidas, nadie puede recuperar esas copias. La exportación CSV no se cifra.

## Permisos

| Permiso | Para qué |
|---|---|
| Acceso a notificaciones (opcional) | Detectar automáticamente los pagos de las apps que elijas |
| Mostrar notificaciones | Avisarte de gastos detectados, cargos fijos, límites, los resúmenes de la semana y del mes, y si la detección se para |
| Biometría (opcional) | Bloquear la app con tu huella, tu cara o el PIN del móvil |
| Internet | Solo para los perfiles que compartas |

Para leer el código QR de un perfil compartido se abre el lector de Google Play: MiDinero no tiene permiso de cámara ni ve
la imagen, solo recibe el código.

## Borrar tus datos

Puedes borrarlo todo en *Ajustes → Tus datos → Borrar todos los datos*, o desinstalando la app. Si compartes algún
perfil, pulsa antes «Dejar de compartir» para que tu móvil se borre también del servidor.

## Contacto

Para cualquier duda sobre privacidad, escribe a: josemingorance13@gmail.com
