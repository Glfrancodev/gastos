# Cómo se usa Gastos

> **Borrador (F2):** guía en construcción hasta la beta de `v1.0.0`. Se completa con lo aprendido en F3 (Tecno/HiOS y prueba de uso) y queda definitiva en F5.

Guía práctica para quien instala y configura la app en el celular, y para explicársela en un minuto a quien la va a usar todos los días.

## La idea en una frase

**"Pagás, tocás el botoncito y decís qué compraste."**

---

## 1. Instalar el APK desde Releases (una sola vez)

1. Desde el navegador del celular, abrí la [última versión estable en GitHub Releases](../../../releases/latest) y bajá el archivo `gastos-vX.Y.Z.apk`.
   - Para la usuaria principal usá siempre una versión estable (nunca una `-beta.N`).
2. Tocá el archivo descargado para instalarlo.
   - Si Android avisa que el navegador no puede instalar apps, tocá **Ajustes** en el aviso y activá **Permitir desde esta fuente** ("Instalar apps desconocidas").
   - Si ya tenías una versión anterior de Gastos, la nueva se instala encima sin perder tus datos ni tus capturas.

---

## 2. Configurar el celular con el asistente (una sola vez)

La primera vez que abrís **Gastos** (también al actualizar desde una versión anterior), te pide **Elegí tus categorías** con 7 categorías sugeridas ya marcadas (*Mercado/comida*, *Casa*, *Transporte*, *Salud*, *Servicios (luz, agua, internet)*, *Ropa* y *Otros*). Desmarcá las que no uses y tocá **Listo**. *Otros* queda siempre activa para los gastos que no encajen en las demás. Después podés cambiarlas en cualquier momento en **Ajustes → Categorías** (se desactivan sin borrarse, así que los gastos anteriores conservan su categoría).

Después, en **Gastos**, tocá el ícono de engranaje (arriba a la derecha, **Ajustes**) y entrá en **Asistente de instalación**.

Seguí los pasos en orden:

1. **Accesibilidad** *(estado en vivo ✓/✗)*
   - Tocá **Abrir Accesibilidad** → **Aplicaciones instaladas** → **Gastos** e intentá activar el interruptor.
   - Al quedar activo y volver a Gastos, el paso pasa a **Listo ✓**.
2. **Configuración restringida** *(solo Android 13 o más nuevo, si te aparece el aviso al intentar activar Accesibilidad)*
   - Si al intentar activar Gastos en Accesibilidad Android avisa que la configuración está restringida, volvé al asistente, tocá **Abrir info de la app** → tocá el menú **⋮** (arriba a la derecha) → **Permitir configuración restringida**, y volvé al paso 1 para activar Accesibilidad.
   - Este paso no tiene marca ✓/✗ porque Android no permite consultarlo; cuando Accesibilidad quede activa, ya podés saltearlo.
3. **Micrófono** *(estado en vivo ✓/✗)*
   - Tocá **Permitir micrófono** y elegí **Mientras la app está en uso** (no **Solo esta vez**).
   - Si se rechazó varias veces y Android bloqueó el aviso, el botón cambia a **Abrir ajustes de la app**: entrá en **Permisos → Micrófono** y elegí **Mientras la app está en uso** (no **Solo esta vez**).
4. **Revocación automática de permisos** *(estado en vivo ✓/✗ cuando el celular lo informa)*
   - Como el botón flotante funciona sin abrir la pantalla principal de Gastos todos los días, Android podría quitar el permiso de micrófono después de unos meses sin abrir la app.
   - Si aparece pendiente, tocá **Abrir ajustes de permisos** y desactivá **Quitar permisos y liberar espacio** (Android 11–12) o **Pausar la actividad de la app si no se usa** (Android 13+). Si el celular no tiene esa función, el paso figura directo como **Listo ✓**.
5. **Bancas** *(muestra cuántas están marcadas)*
   - Tocá **Elegir bancas** y revisá que estén marcadas las apps de tus bancos o billeteras (las bolivianas conocidas ya vienen pre-marcadas).
   - Solo sobre esas apps Gastos saca captura del comprobante y lee su texto; sobre cualquier otra app guarda únicamente tu audio.
6. **Batería en Samsung** *(aparece solo en celulares Samsung)*
   - En **Ajustes → Batería y cuidado del dispositivo → Batería → Límites de uso en segundo plano**: sacá Gastos de **Apps en suspensión** (y suspensión profunda) y agregala en **Apps que nunca se suspenden**.
   - En **Info de la app → Batería**: elegí **Sin restricciones** (también podés tocar **Abrir optimización de batería** desde el paso).
7. **Ajustes en Tecno / HiOS (y equipos Infinix / itel / Transsion)** *(aparecen automáticamente; los pasos se basan en Tecno y los nombres pueden variar, estar traducidos o cambiar en Infinix e itel)*
   - **Ahorro de energía (Tecno / HiOS):** en **Ajustes → Laboratorio de batería (Battery Lab) → Ajustes de ahorro de energía (Battery Saving Settings)**, apagá el interruptor global **Power Saving Management For Apps**. También podés tocar **Abrir optimización de batería** desde el paso para revisar que Gastos quede sin restricciones.
   - **Inicio automático en Phone Master:** abrí **Phone Master → Caja de herramientas (Toolbox) → Gestión de inicio automático (Auto-start management)** y dejá **Gastos** activado para que pueda funcionar en segundo plano.
   - **Bloquear Gastos en Recientes:** abrí la lista de apps recientes (con la barra de navegación o gestos) y tocá el **candado (🔒)** en Gastos para evitar que se cierre al limpiar la memoria.
   - **Power Marathon y ajustes avanzados:** buscá en **Phone Master** la sección **Power Marathon** y apagá **Power Boost**. En **Ajustes avanzados (Advanced Settings)**, dejá apagados **Screen off push block**, **Screen off sleep**, **Screen off scheduled push** y el ahorrador de batería (**Battery Saver**).

Cuando termines, volvé a **Inicio**: tiene que decir **Todo listo ✓**.

---

## 3. Usar el botón flotante (todos los días)

Cuando salís de Gastos, aparece un botoncito redondo verde y translúcido pegado a un borde de la pantalla.

- **Moverlo:** arrastralo con el dedo a cualquier altura o al otro borde; recuerda dónde lo dejaste. Arrastrarlo no dispara una captura.
- **Pago con QR o transferencia (en una banca marcada):**
  1. Cuando veas el comprobante en pantalla, tocá el botón flotante **una vez**.
  2. El botón se oculta un instante para sacar la captura y leer el texto del comprobante, y enseguida se abre la pantallita del micrófono.
  3. Decí en qué gastaste (por ejemplo, *"almuerzo en el mercado"* o *"carne y verduras"*) y tocá **Listo**.
  4. El celular vibra, muestra **Anotado ✓** y volvés a tu banca.
- **Pago en efectivo (en cualquier otra app o en la pantalla de inicio):**
  1. Tocá el botón flotante **una vez** (sin necesidad de abrir ninguna banca).
  2. Como no estás sobre una banca, no saca captura ni lee la pantalla: solo abre el micrófono.
  3. Decí el monto y qué compraste (por ejemplo, *"veinte bolivianos de pan"*) y tocá **Listo**.
- **Si tocás Listo sin hablar, o se corta:**
  - La grabación tiene un tope de **30 segundos** y se guarda sola al llegar al límite.
  - Si apretás **Atrás**, **Home**, bloqueás el celular o entra una llamada mientras hablás, **lo grabado hasta ese momento se guarda igual**.
  - **Solo el botón chico "Cancelar"** descarta el gasto (no guarda ni audio ni imagen).
- **No necesita internet en el momento:** todo queda guardado en el celular.
- **Privacidad:** el botón se oculta solo cuando abrís Gastos o cuando el celular está bloqueado.

---

## 4. Revisar o borrar capturas (Ajustes → Capturas)

Para ver lo que se fue guardando:

1. Abrí **Gastos** y tocá el ícono de engranaje (arriba a la derecha) → **Capturas**.
2. En cada captura vas a ver:
   - la **fecha y hora** (hora de Bolivia),
   - el **nombre de la banca** (con la miniatura del comprobante) o **Efectivo**,
   - el **estado** (en F2 figura *Sin procesar*; el procesamiento con IA llega en F4),
   - **Escuchar** para reproducir el audio grabado y **Detener** para frenarlo,
   - **Borrar** (pide confirmación) para eliminar la captura junto con su imagen y su audio del celular.

Desde **Ajustes** también tenés accesos directos al **Asistente de instalación**, **Bancas**, **Categorías** (para activar o desactivar categorías sin borrarlas), **Inteligencia artificial** (solo para quien instala la app: ahí se carga la API key de OpenAI, ver abajo), **Exportar capturas** (ver abajo) y **Diagnóstico avanzado** (para verificar qué devolvió la última captura sobre una banca).

### Cargar la API key de OpenAI (para vos, no para la usuaria principal)

1. **Ajustes → Inteligencia artificial**.
2. Pegá la API key en el campo (se ve con puntitos) y tocá **Guardar key**. Queda cifrada en el celular y la pantalla solo muestra los últimos 4 caracteres ("Key cargada: …abcd"). **Borrar key** la saca.
3. Tocá **Probar conexión**: hace una llamada mínima con un texto fijo y te dice si la key, el modelo y la conexión andan, o qué falló (key rechazada, sin crédito, sin internet…).
4. Si querés, cambiá los modelos o el esfuerzo de razonamiento; dejar un modelo vacío vuelve al por defecto.

Si reinstalás la app o borrás sus datos, hay que cargar la key de nuevo.

### Exportar las capturas (para vos, no para la usuaria principal)

Sirve para pasar todo a la compu (respaldo o set de evaluación):

1. **Ajustes → Exportar capturas**: ves cuántas capturas hay y un aviso de que el zip lleva **datos personales sin cifrar** (comprobantes, texto leído y audios).
2. Tocá **Exportar y compartir**, esperá a que arme el zip y elegí a dónde mandarlo (Drive, WhatsApp, etc.). Compartilo solo con vos o con alguien de confianza y borralo de ahí cuando ya no lo necesites.
3. En la compu, el zip trae `captures.json` (una fila por captura), la carpeta `screenshots/` y la carpeta `audio/`.

El zip temporal queda en el celular hasta una hora (para que Drive o WhatsApp alcancen a subirlo) y después se borra solo, al abrir la app o la pantalla; si salís de la pantalla sin compartir, se borra al toque.

---

## 5. Si el botón se apagó (o desapareció)

1. **Verificá si estás dentro de Gastos o en la pantalla de bloqueo:** ahí el botón se oculta a propósito. Salí a la pantalla principal del celular para ver si vuelve.
2. **Abrí Gastos:**
   - Si el botón ya había estado funcionando y el celular lo cerró (a veces pasa en Tecno/HiOS por el ahorro de energía), Inicio te va a mostrar el aviso **"El botón se apagó"** con un botón grande **Prender botón de nuevo**. Tocalo, buscá **Gastos** en Accesibilidad y activalo (si ya figura activo, apagalo y prendelo de nuevo).
   - Si todavía nunca se había configurado (o después de reinstalar o borrar datos), Inicio muestra **"El botón todavía no está listo"** con **Activar botón** (o podés seguir **Ajustes → Asistente de instalación**).
   - *Nota:* si se usó **Forzar detención** sobre Gastos, Android apaga el servicio de accesibilidad y hay que reactivarlo desde ese botón.
3. **Si se apaga seguido en Tecno / HiOS (o Infinix / itel):** volvé a **Ajustes → Asistente de instalación** y repasá los 4 pasos de Tecno/HiOS: apagar el interruptor global *Power Saving Management For Apps* en Battery Lab, dejar Gastos activado en *Auto-start management* de Phone Master, dejar el candado (🔒) puesto en Recientes, y apagar *Power Boost*, *Screen off push block / sleep / scheduled push* y *Battery Saver* en Power Marathon / *Advanced Settings*.
4. **Si desaparece seguido después de unas horas en Samsung:** revisá **Ajustes → Batería y cuidado del dispositivo → Batería → Límites de uso en segundo plano** (sacar Gastos de *Apps en suspensión* y agregarla en *Apps que nunca se suspenden*) y **Info de la app → Batería → Sin restricciones**.
5. **Si en Accesibilidad figura activado pero el botón no se ve:** apagá el interruptor de Gastos en Accesibilidad, esperá un segundo y volvé a prenderlo (o reiniciá el celular).

---

## Ver en qué se fue la plata

*(Llega en F4 y F5: procesamiento con IA, lista de gastos editables y pantalla de inicio con "Esta semana: Bs X" y gráficos.)*
