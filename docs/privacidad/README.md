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
| Últimos intentos del spike de captura (paquete de la app en pantalla, miniatura de la captura, texto leído) | Solo en la memoria de la app: hasta 10 intentos, se borran al cerrarse el proceso o con "Borrar intentos". Nunca se escriben en disco ni en logs | No | Hasta que se cierra la app | F1 (spike) |
| Captura (`captures` en la base `gastos.db`): fecha y hora, app de origen y banca, texto leído de la pantalla (`screenText`), texto del OCR y transcripción (los llena el procesamiento de F4), estado, intentos y código del último error (solo un código, sin datos personales) | Base de datos de Room en la carpeta privada de la app | Solo el texto del comprobante y el audio, hacia OpenAI, desde F4 | Hasta que se borra la captura | F2 |
| Imagen del comprobante (`filesDir/captures/<id>.png`) | Carpeta privada de la app; solo si la app en pantalla es una banca configurada | No (nunca; el OCR es local) | Hasta que se borra la captura | F2 |
| Audio (`filesDir/audio/<id>.m4a`): lo que la usuaria dice al tocar el botón, AAC mono de 44,1 kHz y 64 kbps, hasta 30 s. Se graba al abrir la pantalla de grabación y se corta con "Listo", el tope o al salir de la pantalla; "Cancelar" lo borra al instante | Carpeta privada de la app | **No sale del celular todavía** (el envío a OpenAI para transcribirlo llega en F4: el audio, nunca la imagen) | Hasta que se borra la captura | F2 |
| Bancas configuradas (`filesDir/datastore/gastos_settings.preferences_pb`): paquetes marcados o desmarcados respecto a las bancas conocidas (solo identificadores de paquete) | DataStore Preferences en la carpeta privada de la app (si el archivo se corrompe, se reinicia y vuelven a quedar marcadas las bancas conocidas por defecto) | No | Hasta que se cambia en Ajustes o se desinstala la app | F2 |

**Listado de apps instaladas:** la app declara `<queries>` solo para apps con ícono en el launcher (`ACTION_MAIN` + `CATEGORY_LAUNCHER`, sin `QUERY_ALL_PACKAGES`), únicamente para mostrar el selector en *Ajustes → Bancas*. La lista de apps instaladas nunca se guarda completa ni sale del celular.

**Micrófono:** la app solo graba mientras la pantalla de grabación está abierta y visible; si se abre otra app, se bloquea la pantalla o entra una llamada, se corta. Pide el permiso `RECORD_AUDIO` (lo concede el asistente de instalación, no se pide en el momento) y `VIBRATE` (confirmación). Mientras graba, el resultado se pasa entre componentes en memoria (`RecordingResultHub`) y no se escribe nada en logs.

**Borrado:** borrar una captura borra en cascada su fila y sus archivos (imagen y audio).

**Respaldo:** ninguno de estos datos entra en el respaldo automático de Google ni en la transferencia entre celulares. Si el celular se pierde o se reinstala la app, se pierden.

**Spike de F1:** para medir, el botón captura cualquier app, no solo bancas. Es una excepción del spike, que solo se instala en el A32 del autor; desde F2 la captura y el texto se limitan a las bancas configuradas ([ADR 0002](../adr/0002-captura-con-servicio-de-accesibilidad.md)). El servicio saltea los campos de contraseña al leer el texto.

Se completa en F4 (gastos, categorías, API key, envíos a OpenAI) y F5 (retención).

## Terceros

| Servicio | Qué recibe | Política | Desde |
|---|---|---|---|
| — | — | — | F4: OpenAI ([uso de datos de la API](https://developers.openai.com/api/docs/guides/your-data)) |

## Marco legal

A mediados de 2026, Bolivia no tenía una ley general de protección de datos personales promulgada (hay anteproyectos en trámite; ver la [investigación](../planificacion/INVESTIGACION-INICIAL.md#6-riesgos-e-incógnitas)). Igual se aplican los principios de arriba.
