# Privacidad

> Qué datos guarda la app, dónde y adónde van. Se actualiza en cada PR que cambie los datos guardados o enviados. **Esqueleto:** se completa a medida que avanzan las fases.

## Principios

- **Todo vive en el celular.** Sin cuentas ni servidor ([ADR 0004](../adr/0004-todo-local-sin-servidor.md)).
- **Respaldo automático de Android apagado**: nada va a la nube de Google ni pasa a otro celular en una transferencia. La base de datos y los archivos tampoco entran en el respaldo (decidido por defecto el 2026-12-19; se revisa con E3). Las exclusiones están en `backup_rules.xml` (Android 6–11) y `data_extraction_rules.xml` (Android 12+), además de `allowBackup=false`.
- **El servicio de accesibilidad lee la pantalla solo cuando se toca el botón**, y solo guarda algo si la app en pantalla es una banca configurada ([ADR 0002](../adr/0002-captura-con-servicio-de-accesibilidad.md)).
- **A OpenAI solo van el audio y el texto del comprobante; nunca la imagen** ([ADR 0003](../adr/0003-ocr-local-y-solo-texto-a-openai.md)).
- **Logs sin datos personales.**
- **Nada real en el repo:** los datos de prueba viven en `samples/`, fuera de git.

## Inventario de datos

| Dato | Dónde se guarda | ¿Sale del celular? | Retención | Desde |
|---|---|---|---|---|
| Diagnóstico avanzado: últimos intentos sobre **bancas configuradas** (paquete, miniatura de la captura, texto leído) | Solo en la memoria de la app: hasta 10 intentos, se borran al cerrarse el proceso o con "Borrar intentos". Nunca se escriben en disco ni en logs | No | Hasta que se cierra la app | F1 (desde F2, solo bancas) |
| Captura (`captures` en la base `gastos.db`): fecha y hora del toque, paquete de la app que estaba en pantalla (también en efectivo, por ejemplo WhatsApp: solo el identificador, nunca su contenido) y banca, texto leído de la pantalla (`screenText`), texto del OCR local (`ocrText`, calculado en el celular con ML Kit empaquetado cuando hay imagen y no hay `screenText`) y transcripción (los llena el procesamiento de F4), estado, intentos y código del último error (solo un código, sin datos personales) | Base de datos de Room en la carpeta privada de la app | Solo el texto del comprobante (`screenText` u `ocrText`) y el audio, hacia OpenAI, cuando corre el procesamiento de F4. Mientras no corre el procesamiento, `ocrText` queda solo en el celular | Hasta que se borra la captura | F2 (OCR local desde F4) |
| Categorías (`categories` en la base `gastos.db`): `id`, `name`, `enabled`, `sortOrder` (sembradas localmente con las 7 categorías sugeridas de D12; nunca se borran, solo se deshabilitan) | Base de datos de Room en la carpeta privada de la app | Solo los nombres de las categorías habilitadas, como opciones de clasificación hacia OpenAI, desde el procesamiento de F4 | Mientras exista la instalación (los gastos históricos conservan su categoría) | F4 |
| Gastos (`expenses` en la base `gastos.db`): monto en centavos de boliviano, fecha y hora, destinatario (si el comprobante o el audio lo dicen), categoría, medio de pago (`QR` o efectivo), banca, descripción, confianza de la IA y si la usuaria lo corrigió (`editedByUser`; la captura guarda además una marca `expensesModifiedByUser` cuando ella editó o borró un gasto). Los llena el procesamiento de F4 y los edita la usuaria | Base de datos de Room en la carpeta privada de la app, ligados a su captura | No: los gastos nunca se envían a ningún lado (a OpenAI van solo el texto del comprobante y el audio; el resultado vuelve y se guarda acá) | Hasta que se borra la captura (se borran en cascada) o el gasto desde la lista. El reproceso reemplaza los no editados y conserva los editados | F4 |
| Imagen del comprobante (`filesDir/captures/<id>.png`) | Carpeta privada de la app; solo si la app en pantalla es una banca configurada | No (nunca; el OCR es local) | Hasta que se borra la captura | F2 |
| Audio (`filesDir/audio/<id>.m4a`): lo que la usuaria dice al tocar el botón, AAC mono de 44,1 kHz y 64 kbps, hasta 30 s. Se graba al abrir la pantalla de grabación y se corta con "Listo", el tope o al salir de la pantalla; "Cancelar" lo borra al instante | Carpeta privada de la app | **No sale del celular todavía** (el envío a OpenAI para transcribirlo llega en F4: el audio, nunca la imagen) | Hasta que se borra la captura | F2 |
| Zip de exportación (`cacheDir/exports/gastos-capturas-<fecha>.zip`): `captures.json` + imágenes + audios (ver "Exportar capturas" abajo) | Caché privada de la app, como máximo 1 hora | **Sí, solo si vos lo compartís** (sin cifrar), a la app y la persona que elijas | Se reemplaza en la próxima exportación y se borra solo pasada 1 hora (al arrancar la app o al abrir *Exportar capturas*) | F3 |
| Bancas configuradas, posición del botón flotante y marcas de configuración (`filesDir/datastore/gastos_settings.preferences_pb`): paquetes marcados o desmarcados respecto a las bancas conocidas (solo identificadores de paquete), coordenadas del botón en pantalla y tres booleanos (`setup_microphone_denied`, `accessibility_was_ever_enabled` y `categories_onboarding_completed`) para el asistente, el aviso de botón apagado y la elección inicial de categorías | DataStore Preferences en la carpeta privada de la app (si el archivo se corrompe, se reinicia y vuelven a quedar marcadas las bancas conocidas por defecto) | No | Hasta que se cambia en Ajustes, se borran los datos o se desinstala la app | F2 (accesibilidad F3; categorías F4) |
| API key de OpenAI (`openai_api_key_encrypted` en el mismo DataStore) y modelos de IA (`ai_extraction_model`, `ai_transcription_model`, `ai_reasoning_effort`) | La key, **cifrada con AES-256-GCM**: la clave vive en `AndroidKeyStore` (alias `gastos_openai_api_key`, sin autenticación de usuario) y en el DataStore queda `v1:` + Base64 de IV + texto cifrado. Los modelos, en texto plano. Carpeta privada de la app, excluida del respaldo | **La key solo sale hacia `api.openai.com`, en el encabezado `Authorization`.** Los nombres de modelo van en los pedidos | Hasta que la borrás en *Ajustes → Inteligencia artificial*, se borran los datos o se desinstala la app | F4 |

**API key (D5, Ajustes → Inteligencia artificial; es para el autor):** la pantalla nunca muestra la key completa, solo "Key cargada: …abcd" (los últimos 4 caracteres). El campo de pegado es de tipo contraseña y se vacía al guardar; la key tipeada no entra en el estado restaurable de la pantalla. La key no se escribe en logs ni en mensajes de error. Si la clave del Keystore se pierde (reinstalación, datos restaurados), la key guardada no se puede descifrar: la app la trata como "sin key" y pide cargarla de nuevo, sin fallar. Como el respaldo está apagado, la key no viaja a la nube de Google ni a otro celular. Esta forma de guardarla es provisoria: se quita antes de publicar para terceros (E4).

**"Probar conexión":** hace una única llamada a `POST /v1/responses` con un **texto fijo** (`"ping"` y una instrucción de prueba), el modelo de extracción y el esfuerzo guardados, `store: false` y un tope de 256 tokens de salida. No envía capturas, comprobantes, audios ni gastos.

**Listado de apps instaladas:** la app declara `<queries>` solo para apps con ícono en el launcher (`ACTION_MAIN` + `CATEGORY_LAUNCHER`, sin `QUERY_ALL_PACKAGES`), únicamente para mostrar el selector en *Ajustes → Bancas* y resolver el nombre de la banca en *Ajustes → Capturas*. La lista de apps instaladas nunca se guarda completa ni sale del celular.

**Micrófono:** la app solo graba mientras la pantalla de grabación está abierta y visible; si se abre otra app, se bloquea la pantalla o entra una llamada, se corta. Pide el permiso `RECORD_AUDIO` (lo concede el asistente de instalación, no se pide en el momento) y `VIBRATE` (confirmación). Mientras graba, el resultado se pasa entre componentes en memoria (`RecordingResultHub`) y no se escribe nada en logs.

**OCR local (F4, ADR 0003):** usa ML Kit Text Recognition v2 (modelo latino **empaquetado** dentro del APK, sin descargas de Google Play Services ni conexión a red). Solo corre cuando una captura tiene imagen y no tiene texto directo leído de la pantalla (`screenText`). La imagen se decodifica localmente con tamaño acotado, se recicla en memoria al terminar y nunca sale del celular; el texto reconocido (`ocrText`) queda en la base local hasta que el worker de F4 lo procesa junto con la transcripción (o hasta que vos elegís exportar las capturas).

**Exportar capturas (F3, *Ajustes → Exportar capturas*; es para el autor):** arma un zip en `cacheDir/exports/` con `captures.json` (todas las columnas de la base: fecha, paquete, banca, texto leído, OCR, transcripción, estado, intentos y código de error, más un campo opcional `ocrError` solo con el código si falla el OCR local al exportar; si una captura tiene imagen sin `screenText` ni `ocrText`, calcula el `ocrText` localmente en el celular, lo guarda en la base local para no repetir el OCR y lo incluye en el JSON), las imágenes de los comprobantes y los audios. **Es la forma de sacar tus capturas del celular, y el zip va sin cifrar.** Lo compartís vos con el selector de Android (Drive, WhatsApp, etc.) y a quien elijas vos: la app no lo manda a ningún lado sola. No incluye la base `.db`, las preferencias, la lista de bancas ni la API key. El zip temporal **no** se borra al volver de compartir (Drive y otras apps suben el archivo unos segundos después): queda en la caché hasta que una exportación nueva lo reemplaza o hasta que, al arrancar la app o al abrir la pantalla, tiene más de 1 hora; salir de la pantalla antes de compartir lo borra. La copia que se lleve la app que elegiste (Drive, WhatsApp, la compu) queda a tu cargo: borrala cuando ya no la necesites. Se comparte con `FileProvider` (solo `cacheDir/exports/`, permiso de lectura temporal para ese zip).

**Borrado:** desde *Ajustes → Capturas* (con confirmación), borrar una captura borra en cascada su fila, sus gastos y sus archivos (imagen y audio).

**Respaldo:** ninguno de estos datos entra en el respaldo automático de Google ni en la transferencia entre celulares. Si el celular se pierde o se reinstala la app, se pierden.

**Qué pasa al tocar el botón (desde F2):**
- **Sobre una banca configurada:** se lee el texto de la ventana (salteando los campos de contraseña), se saca la captura y se graba el audio. Se guarda todo junto como una captura.
- **Sobre cualquier otra app (efectivo):** no se lee el texto ni se saca captura; solo se guarda el audio y el identificador de la app que estaba en pantalla.
- **"Cancelar"** no guarda nada y borra la imagen que se hubiera sacado. Sin permiso de micrófono, en una banca se guarda solo la imagen y el texto; en efectivo, nada.

En el spike de F1 (`v0.2.0`), para medir, el botón capturaba cualquier app y solo lo guardaba en memoria; desde F2 la captura y el texto se limitan a las bancas configuradas ([ADR 0002](../adr/0002-captura-con-servicio-de-accesibilidad.md)).

Se completa en F4 (envíos de capturas a OpenAI) y F5 (retención).

## Terceros

| Servicio | Qué recibe | Política | Desde |
|---|---|---|---|
| OpenAI (`api.openai.com`) | **Audio** del gasto (`POST /v1/audio/transcriptions`) y **texto** del comprobante más la transcripción (`POST /v1/responses`, con `store: false`). **Nunca la imagen.** La API key va solo en el encabezado `Authorization`; ni la key ni el contenido de los pedidos se escriben en logs. *Hoy solo sale la llamada de "Probar conexión" (texto fijo); el procesamiento de capturas llega con el worker de F4.* | [Uso de datos de la API de OpenAI](https://developers.openai.com/api/docs/guides/your-data) | F4 |

## Marco legal

A mediados de 2026, Bolivia no tenía una ley general de protección de datos personales promulgada (hay anteproyectos en trámite; ver la [investigación](../planificacion/INVESTIGACION-INICIAL.md#6-riesgos-e-incógnitas)). Igual se aplican los principios de arriba.
