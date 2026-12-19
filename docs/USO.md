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

Abrí **Gastos**. Si todavía falta algún permiso, tocá el botón grande **Configurar Gastos** (también podés entrar en cualquier momento desde el ícono de engranaje **Ajustes** → **Asistente de instalación**).

Seguí los 6 pasos en orden:

1. **Configuración restringida** *(solo Android 13 o más nuevo, al instalar el APK a mano)*
   - Tocá **Abrir info de la app** → tocá el menú **⋮** (arriba a la derecha) → **Permitir configuración restringida** (el celular te pide huella o PIN).
   - Este paso no tiene marca ✓/✗ porque Android no permite consultarlo; cuando Accesibilidad quede activa, ya está hecho.
2. **Accesibilidad** *(estado en vivo ✓/✗)*
   - Tocá **Abrir Accesibilidad** → **Aplicaciones instaladas** → **Gastos** → activá el interruptor y aceptá el aviso.
   - Al volver a Gastos el paso pasa a **Listo ✓**.
3. **Micrófono** *(estado en vivo ✓/✗)*
   - Tocá **Permitir micrófono** y elegí **Mientras la app está en uso**.
   - Si se rechazó varias veces y Android bloqueó el aviso, el botón cambia a **Abrir ajustes de la app**: entrá en **Permisos → Micrófono** y activalo ahí.
4. **Revocación automática de permisos** *(estado en vivo ✓/✗ cuando el celular lo informa)*
   - Como el botón flotante funciona sin abrir la pantalla principal de Gastos todos los días, Android podría quitar el permiso de micrófono después de unos meses sin abrir la app.
   - Tocá **Abrir ajustes de permisos** y desactivá **Quitar permisos si no se usa la app** (o **Pausar actividad si no se usa**).
5. **Bancas** *(muestra cuántas están marcadas)*
   - Tocá **Elegir bancas** y revisá que estén marcadas las apps de tus bancos o billeteras (las bolivianas conocidas ya vienen pre-marcadas).
   - Solo sobre esas apps Gastos saca captura del comprobante y lee su texto; sobre cualquier otra app guarda únicamente tu audio.
6. **Batería en Samsung** *(consejos para celulares Samsung; los pasos de Tecno/HiOS se suman en F3)*
   - En **Ajustes → Batería → Límites de uso en segundo plano**: sacá Gastos de **Apps en suspensión** (y suspensión profunda) y agregala en **Apps que nunca se suspenden**.
   - En **Info de la app → Batería**: elegí **Sin restricciones**.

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

Desde **Ajustes** también tenés accesos directos al **Asistente de instalación**, **Bancas** y **Diagnóstico avanzado** (para verificar qué devolvió la última captura sobre una banca).

---

## 5. ¿Qué hacer si el botón desaparece?

1. **Verificá si estás dentro de Gastos o en la pantalla de bloqueo:** ahí el botón se oculta a propósito. Salí a la pantalla principal del celular para ver si vuelve.
2. **Abrí Gastos:** si la pantalla de inicio muestra **"El botón todavía no está listo"**, tocá **Configurar Gastos** y activá de nuevo **Accesibilidad** (paso 2).
   - *Nota:* si se usó **Forzar detención** sobre Gastos, Android apaga el servicio de accesibilidad y hay que reactivarlo desde ese paso.
3. **Si desaparece seguido después de unas horas:** revisá el paso **6. Batería en Samsung** (sacar Gastos de *Apps en suspensión*, ponerla en *Apps que nunca se suspenden* y batería *Sin restricciones*).
4. **Si en Accesibilidad figura activado pero el botón no se ve:** apagá el interruptor de Gastos en Accesibilidad, esperá un segundo y volvé a prenderlo (o reiniciá el celular).

---

## Ver en qué se fue la plata

*(Llega en F4 y F5: procesamiento con IA, lista de gastos editables y pantalla de inicio con "Esta semana: Bs X" y gráficos.)*
