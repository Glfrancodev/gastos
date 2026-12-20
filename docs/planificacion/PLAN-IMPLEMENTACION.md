# Plan de implementación — Gastos

> **Proyecto:** app Android que registra gastos con un botón flotante (un toque → captura + audio) y después los procesa con IA para mostrar en qué se va la plata.
> **Licencia:** ninguna: todos los derechos reservados (decisión del autor, 2026-12-04).
> **Distribución:** APK firmado en GitHub Releases, instalado a mano. Sin Play Store.
> **Documentos relacionados:** [INVESTIGACION-INICIAL.md](INVESTIGACION-INICIAL.md) · [ADRs](../adr/README.md) · [Mapa del código](../MAPA-DEL-CODIGO.md) · [Pruebas manuales](../PRUEBAS-MANUALES.md)
> **Fecha:** 2026-12-04 · **Estado:** aprobado (2026-12-04), en curso · **Revisión cruzada:** Gemini 4 Neon (2026-12-04)

## Índice

0. [Principios](#0-principios)
1. [Mapa de fases y versiones](#1-mapa-de-fases-y-versiones)
2. [Stack tecnológico](#2-stack-tecnológico)
3. [Arquitectura](#3-arquitectura)
4. [Estándares de código](#4-estándares-de-código)
5. [Flujo de trabajo con Git y GitHub](#5-flujo-de-trabajo-con-git-y-github)
6. [CI/CD](#6-cicd)
7. [Estrategia de pruebas](#7-estrategia-de-pruebas)
8. [Documentación](#8-documentación)
9. [Roles: qué hace el agente y qué hacés vos](#9-roles-qué-hace-el-agente-y-qué-hacés-vos)
10. [Fases del MVP (F0–F5)](#10-fases-del-mvp-f0f5)
11. [Funcionalidades extra (E1–E6)](#11-funcionalidades-extra-e1e6)
12. [Backlog de ideas](#12-backlog-de-ideas-sin-compromiso)
13. [Riesgos y mitigaciones](#13-riesgos-y-mitigaciones)
14. [Fuentes](#14-fuentes)
15. [Historial de cambios](#historial-de-cambios)

---

## 0. Principios

1. **El gesto es sagrado.** Tocar el botón y hablar tiene que andar siempre, aunque falle la captura, la red o la IA. Primero se guarda; después se procesa. Solo "Cancelar" descarta.
2. **Primero el riesgo, después el producto.** La F1 valida en un celular real que el botón y la captura funcionan con las bancas. Si no funcionan, se ajusta el plan antes de construir encima.
3. **Las capturas se juntan desde temprano.** La usuaria principal empieza a usar la app en la F3, antes de que exista el procesamiento. Sus capturas quedan guardadas y la F4 las procesa todas.
4. **Lo determinístico no va a la IA.** El medio de pago (QR o efectivo), la banca, la fecha por defecto y la moneda (Bs) los decide la app. La IA solo interpreta texto y voz.
5. **Profesional sin sobre-ingeniería (YAGNI).** Un solo módulo Gradle, sin framework de inyección de dependencias, sin servidor y sin librerías de gráficos.
6. **Nada llega a `main` sin un PR con CI en verde.** La única excepción es el commit inicial del setup.
7. **Cada decisión importante queda en un ADR corto** y en la tabla de decisiones de AGENTS.md.
8. **Cada parte verifica lo que puede.** El agente verifica con tests y CI. Vos verificás en el celular lo que no corre en CI: accesibilidad, bancas, micrófono y HiOS.
9. **Cada versión es un corte que se puede mostrar:** algo que se instala y se ve funcionar.
10. **Desde que la usuaria principal instala la app, sus datos no se pierden:**
    - Migraciones de base de datos con tests.
    - La firma es siempre la misma.
    - Cada versión se prueba primero instalada encima de la anterior en tu A32.

---

## 1. Mapa de fases y versiones

| Fase | Nombre | Qué se puede ver al terminarla | Versión | Estado |
|---|---|---|---|---|
| F0 | Fundaciones | El APK firmado se baja de GitHub Releases, se instala en tu A32 y abre la pantalla "Gastos". El CI corre en cada PR | `v0.1.0` | ✅ completada (2026-12-05) |
| F1 | Spike de captura | En tu A32, el botón flotante aparece sobre Unión y Altoke; al tocarlo, una pantalla de diagnóstico muestra si hubo captura y texto. Hay un ADR con el resultado y la estrategia por banca | `v0.2.0` | ✅ completada sin probar (2026-12-19); la prueba y el ADR 0005 pasan a la beta de `v1.0.0` |
| F2 | Flujo principal | Tocás el botón sobre un comprobante, hablás, tocás "Listo" y la captura (imagen + texto + audio) queda guardada. Sobre WhatsApp se guarda solo el audio | `v0.3.0` | ✅ completada sin probar (2026-12-19); la prueba pasa a la beta de `v1.0.0` |
| F3 | En manos de la usuaria principal | La usuaria principal usa la app una semana en su Tecno. Se validan Económico, Yape y HiOS, y sus capturas se acumulan | `v0.4.0` | ✅ completada sin probar (2026-12-19): tareas técnicas hechas (#21, #23, #24); la semana en el Tecno, los `fix/f3-…` y el ADR 0005 pasan a la beta de `v1.0.0` |
| F4 | Procesamiento con IA | Las capturas acumuladas se convierten en gastos con monto, fecha, destinatario y categoría, y se pueden corregir | `v0.5.0` | 🔄 en curso (tareas 1 a 8 y 10 hechas en #26–#34; falta tarea 9 ADR 0006 tras correr el arnés) |
| F5 | Análisis y cierre del MVP | Pantalla de inicio con "esta semana gastaste Bs X", gráficos, retención de archivos, y docs de uso y privacidad completas | `v1.0.0` | ⬜ pendiente |

> **Pruebas postergadas hasta el MVP (decisión del autor, 2026-12-19).** Se sigue F1–F5 sin pruebas en el celular; cada fase igual publica su tag (`v0.2.0`…`v0.5.0`) sin probar. Las pruebas completas de todas las fases, el ADR 0005 con los resultados por banca y la semana de uso de la usuaria principal se hacen con `v1.0.0-beta.N`, antes de `v1.0.0`. Se frena en F4 para que cargues la API key y las muestras. Riesgo aceptado: si una banca rechaza el servicio de accesibilidad (R2) o no se lee su texto (R4), se rehace parte de F2 al final.

| Extra | Nombre | Versión | Estado |
|---|---|---|---|
| E1 | Resumen semanal con IA | `v1.1.0` | ⬜ pendiente |
| E2 | Recordatorio nocturno de efectivo | `v1.2.0` | ⬜ pendiente |
| E3 | Exportar a CSV | `v1.3.0` | ⬜ pendiente |
| E4 | Proxy para la API key (**obligatorio antes de publicar para terceros**) | `v1.4.0` | ⬜ pendiente |
| E5 | Reglas por banca (sin IA para comprobantes conocidos) | `v1.5.0` | ⬜ pendiente |
| E6 | Transcripción local | `v1.6.0` | ⬜ pendiente |

El orden de los extras se decide al terminar el MVP.

---

## 2. Stack tecnológico

### Base (MVP)

| Área | Tecnología | Notas |
|---|---|---|
| Lenguaje y build | Kotlin, Gradle (wrapper), Android Gradle Plugin, catálogo de versiones | **Combinación ya probada en este VPS (proyecto Karaoke):** AGP 9.5.2, Kotlin 2.4.21, Gradle 9.9.2, JDK 17, Compose BOM 2026.11.01. Se parte de ahí y se sube solo a estables compatibles con JDK 17 |
| SDK | `minSdk 30` (Android 11, requisito de `takeScreenshot`); `compileSdk 37` (minor 2) y `targetSdk 37` | Igual que Karaoke. Tu A32 es Android 13; el Tecno, 13 o 14 (a confirmar en F3) |
| UI | Jetpack Compose + Material 3 + Navigation Compose | Ver "Navegación" en la sección 3 |
| Concurrencia | Coroutines + Flow | |
| Captura | `AccessibilityService`: superposición `TYPE_ACCESSIBILITY_OVERLAY`, `takeScreenshot`, `getWindows()` y lectura de texto | Ver ADR 0002. Plan B: compartir comprobante (sección 3) |
| Audio | `MediaRecorder(context)` → AAC/M4A, mono, 44,1 kHz, 64 kbps (~120 KB cada 15 s) | Parámetros compatibles con los encoders de MediaTek |
| Base de datos | Room + KSP, con esquema exportado | Migraciones con tests desde F3 |
| Preferencias | DataStore (Preferences) | La API key se cifra con Android Keystore (AES-GCM) antes de guardarla |
| Trabajo en segundo plano | WorkManager | Cola de procesamiento con red y reintentos |
| OCR | ML Kit Text Recognition v2 (latín), **modelo empaquetado** | Funciona sin conexión desde la instalación (+19,25 MiB en el APK de release con `arm64-v8a` + `armeabi-v7a`; sin bibliotecas `x86`/`x86_64`) |
| HTTP / JSON | OkHttp + kotlinx.serialization | |
| IA | OpenAI: `POST /v1/audio/transcriptions` (`gpt-4o-mini-transcribe`) y `POST /v1/responses` con salida JSON estricta | Modelo de texto: el más barato que pase el arnés. Candidatos: `gpt-5-nano`, `gpt-6-luna`, `gpt-5-mini`. Modelos y esfuerzo de razonamiento configurables |
| Gráficos | **Compose `Canvas`**, sin librería | Barras simples y texto grande; sin dependencias ni licencias que revisar |

### Calidad y pruebas

- **Formato:** Spotless + ktlint.
- **Análisis estático:**
  - detekt con un set mínimo: `UnsafeCallOnNullableType` (`!!`) y `GlobalCoroutineUsage`.
  - Android Lint con `abortOnError` en errores.
- **Cobertura:** Kover. Reporte en el CI y verificación ≥ 80 % en `processing/` y `analysis/` cuando existan.
- **Tests JVM:**
  - JUnit 4 y kotlinx-coroutines-test.
  - Robolectric 4.18.x con `sdk=35` en `robolectric.properties`, como en Karaoke.
  - MockWebServer de OkHttp.
  - En `feat/f2-modelo-datos` se puede evaluar `BundledSQLiteDriver` para los tests de DAOs; por defecto, Robolectric.
- **Sin tests instrumentados en CI** durante el MVP; ver la sección 7.

### Repo, CI/CD

- **Repo:** GitHub `Glfrancodev/gastos`, público.
- **Rulesets:** `main` y tags `v*`.
- **Seguridad:** secret scanning con push protection.
- **GitHub Actions:**
  - `ci.yml` en cada PR y push a `main`.
  - `release.yml` en tags `v*` y a mano (`workflow_dispatch`) para probar la firma.
- **Dependabot:** Gradle y GitHub Actions, semanal y agrupado.
- **Release:** R8 activado (minify + shrink resources).

### Para extras (se agregan cuando toquen)

- E1 y E2: notificaciones (`POST_NOTIFICATIONS`).
- E4: un proxy chico (tecnología a decidir en su ADR).
- E6: transcripción local (a investigar).

---

## 3. Arquitectura

### Estilo

Una sola app, **un módulo Gradle (`app`)**, organizada por funcionalidad. Las dependencias se arman a mano en un `AppContainer`, sin Hilt (YAGNI). Toda la lógica que se puede testear sin Android (reglas, agregaciones, parsing) va en clases Kotlin puras.

- `rootProject.name = "gastos"`.
- Nombre visible: "Gastos" en release y "Gastos (debug)" en debug.
- `applicationId` definitivo: `io.github.glfrancodev.gastos` (mismo formato que micparty), con sufijo `.debug` para debug. Confirmado en F0 (2026-12-05); no se cambia sin reinstalar y perder los datos.

### Paquetes

| Paquete | Qué contiene |
|---|---|
| `capture/` | `CaptureAccessibilityService`, controlador del botón flotante, captura de pantalla, lectura de texto, detector de "¿la app en pantalla es una banca?" |
| `recording/` | `RecordingActivity` (pantallita translúcida con micrófono grande) y `AudioRecorder` |
| `data/` | Room (base, entidades, DAOs), almacenamiento de archivos (capturas y audios en la carpeta privada de la app), repositorios |
| `settings/` | DataStore: bancas configuradas, API key cifrada, modelos, onboarding |
| `processing/` | `ProcessingWorker`, OCR, `OpenAiClient`, reglas de armado del gasto (F4) |
| `analysis/` | Agregaciones puras: semana, mes, categoría y medio de pago (F5) |
| `ui/` | Pantallas de la usuaria principal (Inicio, Gastos) y de Ajustes (asistente, bancas, IA, capturas, exportar, diagnóstico) |
| `AppContainer` / `GastosApp` | Arranque y armado de dependencias |

### Navegación: lo de la usuaria principal y lo tuyo

- **Lo que ve la usuaria principal:**
  - **Inicio:** en F2–F4 muestra "Todo listo ✓, el botón está activo" (o qué falta); desde F5, "Esta semana: Bs X".
  - **Gastos:** desde F4.
  - Sin menús escondidos y con una acción principal por pantalla.
- **Lo tuyo:** todo lo técnico vive en **Ajustes**, a través de un ícono de engranaje chico en la barra superior de Inicio:
  - asistente de instalación
  - bancas
  - IA
  - capturas
  - exportar
  - diagnóstico avanzado

### Botón flotante

- Círculo de **56 dp** visibles, con un área táctil de 64 dp.
- **60 % de opacidad** en reposo y 100 % al tocarlo.
- Arrastrable. Se pega al borde lateral más cercano y recuerda su posición.
- **Toque o arrastre:** si el dedo se mueve menos que el *touch slop* del sistema, es un toque; si no, es un arrastre.
- **Se oculta** mientras Gastos está en primer plano y durante la grabación. No aparece sobre la pantalla de bloqueo.
- Sobre teclado o video a pantalla completa sigue visible; se arrastra si molesta. Pausarlo queda en el backlog.

### Modelo de dominio

- **`Capture`:** lo que se guarda en el momento.
  - Datos de la captura: `id`, `createdAt` (instante + zona `America/La_Paz`), `sourcePackage`, `bankAppId?`, `screenshotFile?`, `screenText?`, `audioFile?`, `audioDurationMs`.
  - Datos que agrega el procesamiento: `ocrText?`, `transcriptText?`.
  - Estado y control: `status` (`PENDING`, `PROCESSING`, `DONE`, `FAILED`), `attempts`, `lastError?`, `processingStartedAt?`.
  - Si la app en pantalla no es una banca configurada, `screenshotFile`, `screenText` y `ocrText` quedan vacíos.
  - **Borrar una `Capture` borra en cascada** sus `Expense` y sus archivos.
- **`Expense`:** el gasto ya interpretado. Una captura puede generar 0, 1 o varios.
  - Campos: `id`, `captureId`, `amountCents` (Long, en Bs), `occurredAt`, `payee?`, `categoryId`, `paymentMethod` (`QR` o `CASH`), `bankAppId?`, `description`, `confidence`, `editedByUser`.
  - Desde la lista de gastos se pueden editar monto, categoría, destinatario, fecha y descripción, y se puede borrar. La carga manual queda en el backlog.
- **`Category`:** `id`, `name`, `enabled`, `sortOrder`.
  - Se siembra con D12 **en la propia migración**.
  - Nunca se borra, solo se deshabilita. Los gastos históricos conservan su categoría.
- **`BankApp`** (en DataStore): `packageName`, `displayName`, `enabled`.
  - Se lista con `<queries>` de apps con ícono (`ACTION_MAIN` + `CATEGORY_LAUNCHER`), sin `QUERY_ALL_PACKAGES`.
  - En DataStore se guardan solo los sets de diferencias `added`/`removed` respecto a la lista de bancas bolivianas conocidas (`KnownBankApps`), cuyos paquetes salieron de Google Play (por confirmar en las pruebas del MVP). Las conocidas vienen pre-marcadas y se puede marcar o desmarcar cualquier app (D15).

### Datos y estado

- **Todo vive en el celular.** No hay servidor ni cuentas.
- Los archivos van en `filesDir/captures/` y `filesDir/audio/`, privados de la app.
- **Respaldo automático de Android:**
  - Archivos y preferencias quedan excluidos tanto en `android:fullBackupContent` (API 30) como en `android:dataExtractionRules` (API 31+).
  - La decisión para la base se toma en F2.
- **Hacia OpenAI solo salen** el audio (para transcribirlo) y el texto del comprobante (texto directo u OCR). **Nunca** la imagen.

### Flujo de captura (F2)

1. **Toque en el botón.**
   - El servicio detecta la app en pantalla con `getWindows()` (`FLAG_RETRIEVE_INTERACTIVE_WINDOWS`), filtrando ventanas `TYPE_APPLICATION`.
   - No alcanza con `rootInActiveWindow`, porque puede devolver el teclado, SystemUI o el propio botón.
2. **Si es una banca configurada:** `takeScreenshot` (con antirrebote de ≥ 1 s por el límite del sistema) y lectura de texto. Si alguno falla, sigue igual.
3. **Grabación.** Se abre `RecordingActivity`:
   - Configuración: `excludeFromRecents`, `taskAffinity` propia y `noHistory`, para no tocar la sesión de la banca ni Recientes.
   - Graba enseguida. "Listo" o el tope de 30 s la cierran, con vibración y "Anotado ✓".
4. Se guarda `Capture` con estado `PENDING`.

**Casos borde de la grabación:**
- **"Listo" sin hablar:** se guarda igual. En una banca, la captura tiene los datos; en efectivo, la extracción puede devolver 0 gastos y la captura queda "sin gasto" en Ajustes → Capturas.
- **Back, Home, bloqueo de pantalla o llamada entrante:** se corta la grabación y **se guarda** lo grabado. Solo el botón chico "Cancelar" descarta.
- **Sin permiso de micrófono:**
  - En una banca, se guarda solo la captura y se muestra "Falta permiso de micrófono".
  - En efectivo no hay nada que guardar: se muestra el mismo aviso.
  - El asistente marca ✗ y pide excluir la app de la revocación automática de permisos.
- **La grabación no se abre o el servicio se cierra mientras graba:** si el resultado no llega en 60 s (o el servicio se apaga), en una banca se guarda la captura sin audio. Si el audio llega más tarde, se le agrega a esa captura (o, en efectivo, se guarda una captura solo con audio): no se pierde.

### Plan B por banca (si F1 lo exige)

- **Comprobantes:** la app se registra como destino de "Compartir" (`ACTION_SEND`, `image/*`).
  - Desde el botón "Compartir comprobante" de la banca, ella elige Gastos y se abre `RecordingActivity` con la imagen adjunta.
  - Esquiva `FLAG_SECURE`, el ocultamiento de superposiciones y la detección del servicio de accesibilidad.
  - La imagen pasa por OCR.
- **Efectivo:** un botón flotante común (`SYSTEM_ALERT_WINDOW`) que solo graba audio. Las bancas ocultan estas superposiciones, pero para efectivo no hace falta estar en una banca.
- **Plan C:** solo audio para esa banca.
- El plan que se use en cada banca queda en el ADR 0005.

### Procesamiento (F4)

**Disparadores.** Una sola cola de WorkManager (`enqueueUniqueWork`, red requerida, backoff exponencial) se encola:
- al guardar una captura
- al guardar la API key, los modelos o el esfuerzo
- al completar las categorías
- al abrir la app o volver a ella
- con un trabajo periódico diario de respaldo

**Sin API key** el trabajo termina sin tocar `attempts`, y las capturas siguen en `PENDING`. Lo mismo **sin categorías elegidas** (la IA clasifica solo entre las de la usuaria, D6).

**Espera de capturas nuevas.** Una captura se procesa recién 2 minutos después del toque: el audio puede llegar tarde y solo se le agrega mientras sigue en `PENDING`.

**Errores** (`CaptureProcessor`; tope de 5 intentos, después `FAILED` y se reintenta a mano desde Capturas):
- Falta la key, key rechazada o sin cuota: la captura vuelve a `PENDING` **devolviendo** el intento y se corta la corrida hasta el próximo disparador.
- Límite de velocidad, red, timeout o error del servidor: igual, devolviendo el intento (un corte largo no manda capturas sanas a `FAILED`), con backoff.
- Pedido rechazado (HTTP 4xx, casi siempre un modelo mal escrito o un esfuerzo que el modelo no acepta): cuenta el intento y frena la cola sin reintento automático hasta el próximo disparador (cambiar los modelos o el esfuerzo es uno). Si el problema era de la captura, al quinto intento pasa a `FAILED` y la cola sigue.
- Pasajeros de la captura (JSON inválido, salida sin `items`, OCR sin memoria): cuenta el intento y se sigue con la siguiente.
- Definitivos de la captura (negativa del modelo, respuesta incompleta, imagen o audio ilegibles sin otra fuente): `FAILED`.
- Si WorkManager corta el trabajo, la captura en curso vuelve a `PENDING` devolviendo el intento; lo que ya se pagó (la transcripción, el resultado de la extracción) se guarda igual.
- Una captura con gastos corregidos por la usuaria se cierra sin llamar a OpenAI.
- "Reintentar" a mano (`requeue`) pone los intentos en cero y borra el último error. Si un "Reprocesar" confirmado (con gastos corregidos) no se puede hacer en el momento, la usuaria lo vuelve a pedir: el worker cierra la captura sin pisar sus correcciones.

**Recuperación.** Al empezar, toda captura en `PROCESSING` vuelve a `PENDING`: la corrida tiene un candado y la app un solo proceso, así que una captura en `PROCESSING` solo puede haber quedado de un proceso muerto (HiOS lo mató a mitad de una llamada o se reinició el celular). `CaptureRepository.recoverStuckProcessing` conserva la ventana de 10 minutos para otros usos.

**Etapas reanudables:**
- **Convención `null` vs `""` (vale para `ocrText` y `transcriptText`):** `null` significa que la etapa todavía no corrió; `""` (cadena vacía) significa que ya corrió y no encontró texto (por ejemplo una captura en negro o un audio en silencio), así los reintentos de etapas posteriores no repiten trabajo.
1. OCR, solo si hay imagen, no hay `screenText` (nulo o en blanco) y `ocrText` es `null`.
2. Transcripción, solo si hay audio y `transcriptText` es `null`.
3. Extracción en JSON con esquema estricto:
   - `items[]`, cada uno con `receiptAmount?` y `spokenAmount?` (los montos **como texto**, tal como figuran en el comprobante y como se dijeron en el audio), `payee?`, `category` (enum de habilitadas más "Otros"), `description`, `confidence` y `occurredDate?`.
   - Dos montos en vez de un `amount`: así la regla "el comprobante gana" y la conversión a centavos quedan en código y no en manos del modelo (`processing/extraction/`).
   - La app completa medio de pago, banca y moneda.

**Reglas locales:**
- **Monto:** el que se lee en el comprobante le gana al dicho en el audio, si de verdad figura en el texto del comprobante (con 2 decimales, con `.-` o junto a `Bs`/`BOB`: una fecha, una hora, un número de operación o un monto en dólares no cuentan). Si no figura, se usa el del audio (solo si hay transcripción); si tampoco hay, se usa el del comprobante sin verificar con la confianza bajada a 0,5 como máximo.
- **Formato de montos:** se toleran formatos bolivianos (`1.250,00` y `1,250.00`), y el monto se pasa a centavos en código, con tests.
- **Categoría:** si no encaja en ninguna habilitada, va a "Otros".
- **Fecha:** `occurredAt` es `createdAt`, salvo que el comprobante o el audio indiquen otra fecha (`occurredDate`) dentro de los últimos 31 días y no futura.

**Idempotencia y reproceso.** El procesamiento nunca duplica gastos.
- **Marca en la captura:** `Capture.expensesModifiedByUser` pasa a `true` cuando la usuaria edita o borra un gasto de esa captura.
- **Automático** (worker, reintentos, reprocesos masivos): guarda el resultado y pasa la captura a `DONE` en una sola transacción (`ExpenseRepository.completeWithExpenses`, solo si sigue en `PROCESSING`). Si la captura está marcada, **no inserta gastos** y solo la pasa a `DONE`: no duplica lo corregido ni resucita lo borrado.
- **"Reprocesar" manual** (desde Capturas): si la captura está marcada, pide confirmación (`hasUserChanges`). Confirmado, borra los gastos con `editedByUser = false`, conserva los editados e inserta los nuevos (puede quedar un duplicado de un gasto ya corregido, que se borra con dos toques; nunca se pierde una edición).

### Concurrencia

- El servicio de accesibilidad y la UI corren en el hilo principal. Los archivos y la base usan `Dispatchers.IO`.
- Una sola cola de procesamiento. Los cambios de estado de `Capture` son transacciones de Room.

### Servicios de plataforma y permisos

| Permiso / servicio | Para qué | Cuándo |
|---|---|---|
| `BIND_ACCESSIBILITY_SERVICE` (con `canRetrieveWindowContent`, `canTakeScreenshot`, `flagRetrieveInteractiveWindows`) | Botón, captura y texto | F1 |
| "Permitir configuración restringida" (Android 13+, APK instalado a mano) | Poder activar la accesibilidad. **No hay API para consultar su estado:** el asistente lo muestra como instrucción y lo da por hecho cuando la accesibilidad queda activa | F1, la habilitás vos |
| `RECORD_AUDIO` + exclusión de la revocación automática de permisos | Audio | F2 |
| `VIBRATE` | Confirmación | F2 |
| `<queries>` con `ACTION_MAIN` + `CATEGORY_LAUNCHER` | Listar apps instaladas para marcar bancas | F2 |
| `INTERNET` (desde la tarea 2 de F4), `ACCESS_NETWORK_STATE` | OpenAI | F4 |
| `FileProvider` | Compartir el zip exportado | F3 |
| `POST_NOTIFICATIONS` | Recordatorios y resumen | E1/E2 |
| `SYSTEM_ALERT_WINDOW` y filtro `ACTION_SEND image/*` | **Solo si F1 activa el plan B** | F2 |

El servicio de accesibilidad se declara con `isAccessibilityTool=false`, porque no es una herramienta de accesibilidad y no lo vamos a disfrazar de una.

### APIs externas (F4)

- **`POST /v1/audio/transcriptions`:** multipart, modelo de transcripción, `language=es`.
- **`POST /v1/responses`:**
  - `text.format` de tipo `json_schema` con `strict: true`.
  - `reasoning.effort` en el valor más bajo que acepte el modelo elegido (configurable).
  - Al implementar, los nombres de los parámetros se confirman contra la documentación oficial vigente.
- **API key:** va en el encabezado `Authorization` y nunca se escribe en logs.

---

## 4. Estándares de código

### Kotlin / Android

- Estilo oficial de Kotlin, verificado por ktlint (Spotless). El CI falla si hay diferencias.
- Sin `!!` ni `GlobalScope` en código de producción (lo verifica detekt).
- Corrutinas con alcance claro (`viewModelScope`, `lifecycleScope`, scope propio del servicio).
- **Plata siempre en `Long` de centavos.** Nunca `Double`.
- Fechas con `java.time`, en zona `America/La_Paz`. La semana va de lunes a domingo (ISO).
- Textos visibles en `strings.xml`, en español con voseo. El código, los nombres y los comentarios van en inglés.
- Compose: pantallas sin estado más un `ViewModel`. Previews para las pantallas de la usuaria principal.
- En lo que usa la usuaria principal:
  - Objetivos táctiles de al menos 64 dp.
  - Texto grande.
  - Una sola acción principal por pantalla.
  - Nada de menús escondidos.
- Room:
  - Esquema exportado a `app/schemas/` y versionado.
  - **Desde `v0.4.0` está prohibido `fallbackToDestructiveMigration`.** Cada cambio de esquema lleva su migración y un test.
- R8: cada librería nueva se verifica con `assembleRelease` en el CI. Si hace falta, se agregan reglas en `proguard-rules.pro` con un comentario de por qué.

### Seguridad y privacidad

- **Secretos fuera del repo:** la API key, la keystore de release y sus contraseñas.
  - Excepción: la keystore de **debug** (`app/debug.keystore`) va en el repo a propósito, para que los APK de debug del CI se instalen uno encima del otro.
- **La API key** se cifra con Android Keystore (AES-GCM), nunca se exporta y nunca entra en el respaldo.
- **Ningún dato real en el repo.** Las capturas, los audios, los comprobantes y las etiquetas de evaluación viven en `samples/` (ignorado por git) o en el celular.
- **Logs sin datos personales:** solo ids, estados y códigos de error. Nunca montos, nombres, texto de pantalla ni transcripciones.
- El servicio de accesibilidad:
  - Lee la pantalla **solo cuando se toca el botón**.
  - No hace llamadas de red.
  - Descarta todo lo que no sea una banca configurada. El diagnóstico avanzado respeta la misma regla.
- Cada PR que cambie qué datos se guardan o adónde van actualiza `docs/privacidad/`.

---

## 5. Flujo de trabajo con Git y GitHub

### Ramas y commits

- Una rama por tarea, con prefijo `feat/`, `fix/`, `docs/`, `chore/`, `ci/`, `test/` o `refactor/` más fase y tema. Ejemplo: `feat/f2-grabacion`.
- **Conventional Commits:** el tipo va en inglés y la descripción en español. Ejemplo: `feat(capture): guardar el audio aunque falle la captura`.
- Autor: Glfrancodev. **Sin atribución a IAs** en commits ni PRs.

### PRs

- Usan la plantilla, que pide: qué cambia, por qué, cómo se probó y checklist de la Definition of Done.
- **Un PR activo a la vez.** Squash merge. Después de cada merge se rebasa la siguiente rama.
- **Revisión cruzada del diff** con un proveedor distinto al que implementó.

### Protección (rulesets)

- **`main`:**
  - PR obligatorio.
  - Check `build` en verde.
  - Historial lineal.
  - Rama al día (estricto).
  - Sin force push ni borrado.
- **Tags `v*`:** no se pueden borrar ni mover.
- **Secret scanning con push protection** activado.

### Versiones y releases

- **Pruebas en dos etapas** (desde #10):
  - **Antes del merge:** prueba rápida, solo de lo que el CI no cubre, con el APK de debug del PR (`gastos-debug-apk`, app aparte "Gastos (debug)"). Es opcional.
  - **Beta:** con los PRs de la fase en `main`, tag `vX.Y.Z-beta.N`. Se publica como *pre-release* con la firma y el `applicationId` de la estable, así que se instala encima y prueba R8, la firma real y la actualización con datos. Ahí se hacen las pruebas completas. Si algo falla: PR de corrección y `beta.N+1`.
  - **Estable:** cuando una beta pasa, tag `vX.Y.Z` en `main`, publicada como última versión. La usuaria principal solo recibe estables; nunca betas cuando ya tenga datos reales (Android no deja volver atrás sin desinstalar).
- **SemVer:** cada fase cierra con un tag `vX.Y.Z` en `main`, precedido de al menos una beta.
  - El workflow rechaza los tags que no cumplan `vX.Y.Z` o `vX.Y.Z-beta.N` (N de 1 a 98), y las betas de una versión ya publicada.
- **Antes del primer tag,** la firma se prueba con `workflow_dispatch`, que compila y firma sin publicar.
- **Si una release falla por algo externo,** se re-ejecuta el job sobre el mismo tag. Si hay que cambiar código, sale otra beta (o un parche `vX.Y.Z+1` si ya era estable).
- `versionName` sale del tag.
- `versionCode = (MAJOR*10000 + MINOR*100 + PATCH)*100 + etapa`, con etapa `N` en `beta.N` y `99` en la estable: siempre creciente, y la estable por encima de sus betas. `v0.1.0` salió con la fórmula anterior (código 100), que queda por debajo de todo lo nuevo.

### Definition of Done (por PR)

- [ ] Tests nuevos o actualizados y CI en verde (`build`).
- [ ] `docs/MAPA-DEL-CODIGO.md` actualizado si se agregan, mueven o cambian de rol archivos.
- [ ] Tareas marcadas `[x]` con el número de PR y la tabla de fases actualizada en este plan, **en el mismo PR**.
- [ ] Si hay algo que solo se prueba en el celular, los pasos están en `docs/PRUEBAS-MANUALES.md` y en el PR.
- [ ] `docs/privacidad/` actualizado si cambian los datos guardados o enviados.
- [ ] ADR nuevo si se tomó una decisión de arquitectura.

---

## 6. CI/CD

### `ci.yml` (job `build`, en PR y push a `main`)

1. Checkout.
2. JDK 17 (Temurin) y `gradle/actions/setup-gradle` (caché).
3. `./gradlew -p buildSrc test` y `./gradlew spotlessCheck detekt lint testDebugUnitTest koverXmlReportDebug assembleDebug assembleRelease`.
   - `assembleRelease` corre con R8 y se firma con la keystore de debug cuando no hay secrets (en los PRs nunca los hay). Así los problemas de R8 aparecen antes del tag.
4. Sube `app-debug.apk` como artefacto, con 7 días de retención. Sirve para probar un PR en tu A32 antes de mergear.
5. Usa `concurrency` para cancelar corridas viejas de la misma rama.

### `release.yml` (en tags `v*` y `workflow_dispatch`)

1. Valida el formato del tag (`vX.Y.Z` o `vX.Y.Z-beta.N`, sin ceros a la izquierda y sin `v0.0.0`, que es la versión de `workflow_dispatch`), que el commit esté en `main` y que una beta no sea de una versión ya publicada.
2. Corre los mismos checks que el CI (menos cobertura y APK de debug), sin acceso a los secrets: tests de `buildSrc`, Spotless, detekt, Lint y tests unitarios.
3. `assembleRelease` firmado con la keystore que viene de los secrets.
4. `versionName` y `versionCode` derivados del tag (`AppVersion` en `buildSrc`, con tests). En `workflow_dispatch` usa `0.0.0`.
5. Verifica el APK: la firma tiene que ser la de la keystore de release (no la de debug, que es la de reserva si faltan los secrets) y el `versionName` tiene que coincidir.
6. Según cómo se disparó:
   - **Con tag:** un segundo job (`publish`, el único con permiso de escritura) crea la release con `gastos-<tag>.apk` y las notas generadas por `.github/release.yml`. Una beta sale como *pre-release* (no figura como última versión); una estable, como última versión y con notas desde la estable anterior. Si se re-ejecuta sobre el mismo tag, reemplaza el APK. `mapping.txt` queda como artefacto del workflow (90 días).
   - **Con `workflow_dispatch`:** sube el APK firmado como artefacto (7 días), sin publicar.

### Secrets (se cargan sin que el agente vea los valores)

| Secret | Contenido |
|---|---|
| `GASTOS_KEYSTORE_BASE64` | La keystore de release en base64 |
| `GASTOS_KEYSTORE_PASSWORD` | Contraseña de la keystore |
| `GASTOS_KEY_ALIAS` | Alias de la clave |
| `GASTOS_KEY_PASSWORD` | Contraseña de la clave |

**Guardá la keystore con al menos una copia fuera del VPS.** Si se pierde, ninguna versión nueva se puede instalar encima de la vieja, y la usuaria principal perdería sus datos al reinstalar.

### Lo que no corre en CI y por qué

- **Servicio de accesibilidad, botón flotante, `takeScreenshot`, micrófono, apps de banco y HiOS:** necesitan un celular real con esas apps y cuentas.
- **ML Kit:** solo corre en Android. El OCR se prueba en el celular y el export lleva el `ocrText` ya calculado.
- **Llamadas reales a OpenAI:** no hay API key en el CI. Se prueban con MockWebServer y con el arnés de evaluación local (F4).
- **Emulador:** no hay en el VPS, y en el CI sería lento y no tendría las bancas.

Todo esto va a `docs/PRUEBAS-MANUALES.md`.

---

## 7. Estrategia de pruebas

### Pirámide

1. **Unitarios JVM (la mayoría).**
   - Reglas de armado del gasto: monto del comprobante contra monto del audio, varios ítems, "Otros", fecha.
   - Formatos de montos bolivianos.
   - Parsing del JSON de la IA.
   - Máquina de estados de `Capture` y recuperación de `PROCESSING` colgadas.
   - Agregaciones con bordes de semana y mes.
   - `versionCode` desde el tag.
   - Detector de bancas.
2. **Integración JVM.**
   - Room con Robolectric (DAOs, cascada, migraciones con siembra de categorías).
   - `OpenAiClient` contra MockWebServer (éxito, 429, 5xx, timeout, JSON inválido).
   - `ProcessingWorker` con `TestListenableWorkerBuilder` y fakes (sin key, reanudación por etapas).
3. **Manual en el celular** (`docs/PRUEBAS-MANUALES.md`):
   - Todo lo de accesibilidad, captura, micrófono, bancas y HiOS.
   - La experiencia de uso con la usuaria principal.
   - **La actualización encima de la versión anterior con datos reales**: la beta en tu A32 y, cuando pasa, la estable en el Tecno.
   - En dos etapas: antes del merge, prueba rápida opcional con el APK de debug del PR; las pruebas completas, en la beta de la fase (sección 5).
4. **Evaluación de IA (F4).** Un arnés local, fuera del CI, que corre los `samples/` contra los modelos candidatos y reporta el acierto de monto y categoría.
   - Formato: `samples/<captureId>/capture.json` (del export `captures.json` con `formatVersion = 1`, que incluye `screenText`, `ocrText` —`null` si no corrió, `""` si corrió sin texto—, `transcriptText` y el campo opcional `ocrError` con el código de error si falló el OCR local durante el export), los archivos y un `expected.json` que etiquetás vos (`items: [{amountCents, category, payee?}]`).

### Criterios

- **Fakes antes que mocks:** `FakeOpenAiClient`, `FakeClock`, `FakeFileStore`.
- **Cobertura (Kover):** ≥ 80 % de líneas en `processing/` y `analysis/`. En UI y en el servicio no hay meta; esos se prueban a mano.
- **Metas de acierto de la IA (F4)** sobre el set de evaluación:
  - Monto en comprobantes QR con texto: ≥ 95 %.
  - Monto en audios de efectivo: ≥ 90 %.
  - Categoría razonable: ≥ 80 %.

---

## 8. Documentación

| Documento | Qué es | Quién lo actualiza y cuándo |
|---|---|---|
| `README.md` | Qué es, cómo compilar, cómo instalar | El agente, cuando cambia algo de eso. Las capturas de pantalla las aportás vos, sin datos reales |
| `CONTRIBUTING.md` | Ramas, commits, PRs, Definition of Done (para humanos) | Cuando cambia el flujo |
| `docs/planificacion/INVESTIGACION-INICIAL.md` | Investigación aprobada | Solo si se reabre una decisión |
| `docs/planificacion/PLAN-IMPLEMENTACION.md` | Este plan | **Cada PR** marca sus tareas y el estado de su fase |
| `docs/MAPA-DEL-CODIGO.md` | "Dónde toco para…", flujos y notas por archivo | **Cada PR** que agrega, mueve o cambia de rol archivos |
| `docs/adr/` | Decisiones de arquitectura | Cuando se toma una decisión nueva |
| `docs/PRUEBAS-MANUALES.md` | Pasos para probar en el celular y resultados por banca | El agente escribe los pasos; vos anotás los resultados |
| `docs/USO.md` | Cómo se usa, para que se lo expliques a la usuaria principal | Esqueleto en F0, borrador en F2, con lo aprendido en F3, final en F5 |
| `docs/privacidad/` | Inventario de datos, adónde van, retención | Esqueleto en F0; después, cada PR que cambie datos guardados o enviados |
| `AGENTS.md` (local, fuera de git) | Reglas para las IAs | Cuando cambia una regla; se respalda en `agent-skills` |

---

## 9. Roles: qué hace el agente y qué hacés vos

| Tema | Agente | Vos |
|---|---|---|
| Código y tests | Escribe código, tests y docs de cada tarea, y delega la revisión cruzada del diff al otro proveedor | Revisás el PR |
| Git | Crea la rama, commitea y abre el PR **con tu permiso cada vez** | Autorizás commit, push, merge y tags |
| CI/CD | Escribe y mantiene los workflows | Cargás los secrets y creás la keystore (o autorizás al agente, que lo hace sin ver los valores) |
| Releases | Prepara las notas y propone el tag | Creás el tag (o autorizás al agente) |
| Pruebas | Unitarias, integración, arnés de evaluación | Pruebas en el A32 y el Tecno, actualizaciones encima de la versión anterior, prueba de uso con la usuaria principal, etiquetas de evaluación |
| Decisiones | Propone con pros y contras y escribe el ADR | Decidís |
| Celulares | — | Instalar APKs, activar permisos, configurar HiOS |
| Seguridad | No sube secretos ni datos reales, no loguea datos personales | Guardás la API key y la keystore; ponés el límite de gasto en OpenAI |

### Flujo por tarea

1. Abrís un **hilo nuevo** con el modelo de la tarea (el agente puede abrírtelo con el prompt listo si se lo pedís).
2. Le pedís "la siguiente tarea sin marcar de la fase actual".
3. El agente lee AGENTS.md, el mapa del código y esta sección del plan, y verifica que es el modelo de la tarea.
4. Implementa en su rama, marca la tarea en el plan en el mismo PR, corre `./gradlew -p buildSrc test` y `./gradlew spotlessCheck detekt lint testDebugUnitTest` localmente y abre el PR (con tu permiso).
5. El agente delega la revisión cruzada del diff a un subagente del otro proveedor: si implementó Claude, revisa Neon; si implementó Neon, revisa Sonnet u Opus.
6. Si hace falta, probás el APK del artefacto del CI en tu A32.
7. Mergeás o autorizás el merge.
8. El agente ofrece abrir el hilo de la siguiente tarea con su modelo y el prompt listo.

### Modelos

- **La etiqueta de modelo de cada tarea es obligatoria.** Si el hilo no es ese modelo, el agente lo avisa y no sigue sin tu OK.
- **La implementación se reparte entre Claude y Gemini:** en el MVP, 13 tareas cada uno. Así cada proveedor revisa el trabajo del otro y el uso se reparte entre las dos suscripciones.
- **Documentos** (PDF, Word, planillas, escaneos): los procesa solo Gemini.
- **Investigaciones** (por ejemplo, E6): un subagente de Claude y uno de Gemini por tema, comparados por el modelo que lidera.

### Reglas de progreso

- El agente que completa una tarea la marca `[x]` **en el mismo PR**, agrega el número de PR y actualiza la tabla de fases. Si algo se hizo distinto, lo aclara en cursiva: *(hecho distinto porque…)*.
- Los ítems de "Checklist: Vos" se marcan cuando vos los confirmás.

### Lo que necesitás tener

- Cuenta de GitHub con `gh` logueado (ya está).
- Tu A32 con Unión, Altoke, Mercantil y Ganadero.
- El Tecno de la usuaria principal.
- Cuenta de OpenAI con una API key de un proyecto con límite de gasto (F4).
- Un lugar seguro para la keystore.

### Límites del agente

- No puede tocar los celulares ni ver la pantalla de las bancas.
- No ve los secrets.
- No mergea, no tagea y no cambia la configuración del repo sin tu permiso.

---

## 10. Fases del MVP (F0–F5)

### F0 · Fundaciones → `v0.1.0`

**Objetivo:** un repo profesional con una app Android mínima que compila en el CI y se instala desde GitHub Releases.

**Incluye:**
- Proyecto Android (Kotlin + Compose) que abre la pantalla "Gastos".
- Calidad (Spotless/ktlint, detekt, Lint, Kover).
- CI y release firmado.
- Archivos de GitHub.
- Docs base (README, mapa del código, ADRs 0001–0004, esqueletos de pruebas manuales, uso y privacidad).
- AGENTS.md local.

**No incluye:** ninguna funcionalidad.

**ADRs de F0:**
- **0001:** Android nativo con Kotlin + Compose (D14).
- **0002:** Captura con servicio de accesibilidad (superposición de accesibilidad + `takeScreenshot` + texto) y plan B por compartir (D1, D14).
- **0003:** OCR local y a OpenAI solo texto (D3, D4).
- **0004:** Todo local y sin servidor; API key en el celular hasta E4 (D2, D5).

**Tareas técnicas:**
1. **Setup inicial.** Lo hace la Fase 3 del flujo de trabajo, en el hilo de planificación.
   - Proyecto Android mínimo con las versiones de Karaoke, `applicationId` definitivo y sufijo `.debug`.
   - Spotless/ktlint, detekt, Lint, Kover y un test de ejemplo.
   - R8 en release y `app/debug.keystore` compartida.
   - `ci.yml`.
   - Archivos de GitHub: CONTRIBUTING, plantillas de PR e issues, dependabot, `release.yml` de notas, `.editorconfig`, `.gitattributes`, `.gitignore` con `samples/`.
   - Docs base y AGENTS.md local.
   - Se itera en local hasta que todo compila; recién ahí se arma **un único commit inicial** directo a `main` (única excepción: el repo está vacío y sin protección).
   - `🧠 Opus 5.5 xhigh` (ya en este hilo).
   - ✅ Hecho en el commit inicial `a0346da` (2026-12-04).
2. **Crear el repo y protegerlo.** También en la Fase 3, con tu permiso en cada paso.
   - Crear `Glfrancodev/gastos` y hacer push.
   - Verificar el CI en verde.
   - Aplicar los rulesets de `main` y de `v*`.
   - Activar secret scanning con push protection.
   - `🧠 Opus 5.5 xhigh` (por qué: se hace en el mismo hilo del setup; abrir otro no ahorra nada).
   - ✅ Hecho (2026-12-04): repo público, CI en verde, rulesets "Proteger main" y "Proteger tags de versión", secret scanning con push protection.
3. **Rama `ci/f0-release-firmado`.**
   - `release.yml` en tags `v*` y `workflow_dispatch`: validación del tag, firma desde los secrets, `versionName` y `versionCode` desde el tag (con test de la función) y publicación.
   - Guía en `docs/PRUEBAS-MANUALES.md` para crear la keystore con `keytool` y cargar los secrets.
   - `⚙️ Sonnet 5.5`.
   - ✅ Hecho en #3 (2026-12-05). Probado con `workflow_dispatch` (corrida 47555748693) y usado para publicar `v0.1.0` (corrida 47561903786).

**Checklist: Agente**
- [x] El proyecto compila localmente (`spotlessCheck detekt lint testDebugUnitTest koverXmlReportDebug assembleDebug assembleRelease` en verde). *(commit inicial)*
- [x] `ci.yml` en verde en `main`, incluido `assembleRelease` con R8. *(setup, 2026-12-04)*
- [x] Rulesets aplicados (con permiso) y verificados con `gh api`. *(setup, 2026-12-04)*
- [x] `release.yml` probado con `workflow_dispatch` antes de crear `v0.1.0`. *(#6, 2026-12-05: firma verificada contra la keystore de release, `versionName` `0.0.0`, `publish` omitido)*
- [x] Mapa del código, ADRs 0001–0004, esqueletos de USO y privacidad, y este plan actualizados. *(setup, #3, #6 y #7)*

**Checklist: Vos**
- [x] Confirmar el `applicationId` (`io.github.glfrancodev.gastos`, mismo formato que micparty). **No se puede cambiar después** sin reinstalar y perder los datos. *(2026-12-05)*
- [x] Elegir la licencia: **ninguna, todos los derechos reservados** (2026-12-04).
- [x] Crear la keystore de release, guardar copias y cargar los 4 secrets. *(2026-12-05: la generó el agente en el VPS con tu autorización y cargó los secrets sin ver los valores; el respaldo está en tu laptop y en tu Drive, con el hash verificado, y se borró del VPS)*
- [x] Autorizar la creación del repo, el push y los rulesets (2026-12-04).
- [x] Crear el tag `v0.1.0` (o autorizarlo), bajar el APK en el A32 e instalarlo. *(2026-12-05: tag creado por el agente con tu autorización; el APK de Releases se instaló en el A32 y abre la pantalla "Gastos")*
- [x] **Sin código, ya mismo:** *(#7, 2026-12-05: las 6 bancas dejan captura normal y tienen "Compartir comprobante"; ninguna bloquea)*
  - [x] Probar captura normal (encendido + bajar volumen) en el comprobante de Unión y Altoke en tu A32, y pedirle a la usuaria principal lo mismo en Económico y Yape. *(también se probaron Mercantil y Ganadero)*
  - [x] Fijarse si cada banca tiene un botón "Compartir comprobante" (lo necesita el plan B).
  - [x] Anotar los resultados en `docs/PRUEBAS-MANUALES.md` (o pasármelos).

**Hecho cuando:** el APK de `v0.1.0` se baja de Releases, se instala en el A32 y abre la pantalla "Gastos", un PR de prueba muestra el check `build` como obligatorio, y los resultados de la prueba de captura en las bancas (sin código) están anotados en `docs/PRUEBAS-MANUALES.md`.

---

### F1 · Spike de captura → `v0.2.0`

**Objetivo:** saber, banca por banca, si el botón aparece, si la captura funciona, si se puede leer el texto y si la banca sigue andando con nuestro servicio activo.

**Incluye:**
- Servicio de accesibilidad mínimo.
- Botón flotante (superposición de accesibilidad, con la especificación de la sección 3).
- Al tocar: detección de la app en pantalla con `getWindows()`, `takeScreenshot` con antirrebote y volcado del texto.
- Pantalla de diagnóstico mínima con los últimos intentos.
- ADR con los resultados.

**No incluye:** audio, base de datos ni guardado permanente. El diagnóstico vive en memoria. En este spike, en tu A32, se captura cualquier app para medir.

**Tareas técnicas:**
1. **Rama `feat/f1-spike-accesibilidad`.**
   - Servicio declarado con su XML de configuración y botón flotante.
   - Al tocar: paquete en pantalla, resultado de `takeScreenshot` (OK, error de ventana segura, error de intervalo u otro) y texto leído (cantidad de caracteres y muestra en pantalla).
   - Diagnóstico mínimo: lista con miniatura y texto, sin diseño.
   - Pasos de prueba en `docs/PRUEBAS-MANUALES.md`.
   - El código del servicio y del botón se escribe para reutilizarse en F2.
   - `🧠 Opus 5.5 high` (por qué: APIs de plataforma con muchas restricciones y pocas vueltas de prueba en el celular).
   - 🔄 Código mergeado en #8 (2026-12-05), con las correcciones de la revisión cruzada de Neon; falta la prueba en el A32, que se hace con `v0.2.0-beta.1`.
   - Notas para F2: el botón se oculta ~150 ms antes de capturar para que no salga en la imagen, y las capturas se espacian ≥ 1 s (límite de Android 11); cualquier error al capturar vuelve como "otro error" sin trabar el botón; en Android 13 una ventana segura sale negra (sin error), por eso el diagnóstico muestra el "% negro"; la posición del botón se recuerda solo en memoria (pasa a DataStore en F2).
2. **Rama `ci/release-betas`** (agregada el 2026-12-05).
   - Betas `vX.Y.Z-beta.N` como pre-release, `versionCode` con etapa (con tests) y el flujo de pruebas en dos etapas en el plan, CONTRIBUTING y `docs/PRUEBAS-MANUALES.md`.
   - `🧠 Opus 5.5 high` (por qué: lo pidió el autor en el mismo hilo del spike, para probarlo con una beta).
   - ✅ Hecho en #10 (2026-12-19).
3. **Rama `docs/f1-adr-captura`.**
   - ADR 0005 con los resultados por banca y la estrategia de cada una:
     - **A:** botón de accesibilidad + captura + texto.
     - **B:** compartir comprobante + botón común solo para efectivo.
     - **C:** solo audio.
   - Si alguna banca necesita el plan B, se agrega en F2 la tarea `feat/f2-compartir-comprobante` (`🔎 Neon`).
   - `🧠 Opus 5.5 high`.
   - ⏸️ Postergada hasta la beta de `v1.0.0` (2026-12-19): necesita tus resultados en el celular. Mientras tanto, F2 asume la estrategia A en todas las bancas.

**Checklist: Agente**
- [ ] Botón y servicio funcionando en la beta `v0.2.0-beta.N`.
- [x] Pasos de prueba escritos. *(#8)*
- [ ] ADR 0005 escrito con tus resultados.
- [ ] Plan ajustado si hace falta.

**Checklist: Vos**
- [ ] Instalar `v0.2.0-beta.1` desde Releases en el A32 (encima de `v0.1.0`), **permitir configuración restringida** si lo pide y activar el servicio.
- [ ] Juntar los nombres de paquete de las 6 bancas. Sale de la URL de Play Store (`id=…`) o de "Información de la app"; desde #8, también lo muestra el diagnóstico de captura.
- [ ] Probar Unión y Altoke (y si querés, Mercantil y Ganadero), anotando para cada una:
  - [ ] ¿La banca abre y opera normal con el servicio activo? (R2)
  - [ ] ¿El botón se ve sobre el comprobante? (R3)
  - [ ] ¿Hay captura o sale el error de ventana segura? (R1) *(punto de partida de F0: las 6 bancas dejan captura normal y tienen "Compartir comprobante"; acá se confirma con `takeScreenshot`)*
  - [ ] ¿Se lee el texto con el monto y el destinatario? (R4)
- [ ] Instalar **Económico y Yape** en el A32, aunque no tengas cuenta, y verificar que abren hasta el login sin quejarse del servicio (R2 parcial).
- [ ] Si una banca se queja del servicio, **desactivarlo enseguida** y anotarlo.

**Hecho cuando:** ADR 0005 mergeado con resultados de al menos Unión y Altoke (probados en la beta), F2 confirmada o ajustada, y `v0.2.0` publicada. *(Desde el 2026-12-19: F1 se cierra con `v0.2.0` publicada sin probar; el ADR 0005 y la prueba pasan a la beta de `v1.0.0`.)*

---

### F2 · Flujo principal → `v0.3.0`

**Objetivo:** el gesto completo funciona y nada se pierde: toque → captura (si es banca) → audio → guardado.

**Incluye:**
- Base de datos de capturas.
- Bancas configurables.
- Pantalla de grabación con sus casos borde.
- El flujo armado de punta a punta.
- Navegación Inicio / Ajustes.
- Lista de capturas.
- Asistente de instalación para vos.
- Borrador de `docs/USO.md`.

**No incluye:** procesamiento con IA, categorías ni análisis.

**Tareas técnicas:**
1. **Rama `feat/f2-modelo-datos`.**
   - Room con `Capture` completa (incluidos `ocrText`, `transcriptText` y `processingStartedAt`, para no migrar después), máquina de estados y esquema exportado.
   - `FileStore` para imágenes y audios; borrado en cascada de archivos.
   - Exclusiones de respaldo (`fullBackupContent` + `dataExtractionRules`).
   - Repositorio y tests.
   - `⚙️ Sonnet 5.5`.
   - ✅ Hecho en #13 (2026-12-19).
2. **Rama `feat/f2-bancas-configurables`.**
   - `<queries>` de apps con ícono y lista de bancas conocidas (paquetes de F1) pre-marcadas.
   - Pantalla en Ajustes para marcar cualquier app como banca (D15).
   - Detector con tests.
   - `🔎 Neon`.
   - ✅ Hecho en #15 (2026-12-19).
3. **Rama `feat/f2-grabacion`.**
   - `RecordingActivity` (`excludeFromRecents`, `taskAffinity` propia, `noHistory`) que graba al abrirse.
   - "Listo", tope de 30 s, "Cancelar" chico, vibración y "Anotado ✓" (D11).
   - Casos borde de la sección 3: Back, Home, bloqueo y llamada guardan; sin permiso de micrófono.
   - `AudioRecorder` con `MediaRecorder(context)` a 44,1 kHz y 64 kbps.
   - `⚙️ Sonnet 5.5`.
   - ✅ Hecho en #17 (2026-12-19).
4. **Rama `feat/f2-flujo-captura`.**
   - Une el botón con la detección de banca, la captura y el texto, la grabación y el guardado en `Capture`.
   - Si no es banca, no guarda ni imagen ni texto. Si falla la captura, sigue con el audio.
   - El botón se oculta en Gastos y durante la grabación, y recuerda su posición.
   - El diagnóstico de F1 pasa a Ajustes → Diagnóstico avanzado, solo con bancas configuradas.
   - `🧠 Opus 5.5 high` (por qué: coordina servicio, actividad, archivos y errores; un bug acá pierde gastos).
   - ✅ Hecho en #18 (2026-12-19).
5. **Rama `feat/f2-inicio-y-capturas`.**
   - Inicio con el estado del botón ("Todo listo ✓" o qué falta) y el engranaje a Ajustes.
   - Ajustes → Capturas: hora, banca o "efectivo", miniatura, reproducción del audio y borrado.
   - `🔎 Neon`.
   - ✅ Hecho en #19 (2026-12-19).
6. **Rama `feat/f2-asistente-instalacion`.**
   - Asistente paso a paso en Ajustes:
     - Configuración restringida, como instrucción (sin ✓, porque no se puede consultar).
     - Accesibilidad y micrófono, con estado en vivo (✓/✗). Pedido de `RECORD_AUDIO` con `RequestPermission`, abriendo los ajustes de la app solo si quedó denegado permanentemente.
     - Exclusión de la revocación automática de permisos.
     - Bancas.
     - Consejos de batería para Samsung.
   - Accesos directos a cada pantalla de ajustes.
   - Borrador de `docs/USO.md`.
   - `🔎 Neon` (por qué: lo extiende `feat/f3-ajustes-hios`, también de Neon).
   - ✅ Hecho en #20 (2026-12-19).

**Checklist: Agente**
- [x] Tests de `Capture`, cascada, el repositorio y el detector en verde. *(#13, #15)*
- [x] Mapa del código actualizado con el flujo de captura. *(#18, #19, #20)*
- [x] Pasos de prueba del flujo completo y de los casos borde en `docs/PRUEBAS-MANUALES.md`. *(#17, #18, #19, #20)*
- [x] `docs/privacidad/` con el inventario: qué se guarda y dónde. *(#13, #15, #17, #18, #20)*
- [x] Borrador de `docs/USO.md`. *(#20)*

**Checklist: Vos**
- [ ] Decidir si la **base de datos** entra en el respaldo automático de Google (propuesta: **no** por ahora, por privacidad; se revisa con E3). *Aplicada la propuesta (no) por defecto el 2026-12-19 (#13) hasta tu OK; se revisa con E3.*
- [ ] Probar en el A32:
  - [ ] Comprobante de Unión y de Altoke → captura con imagen, texto y audio.
  - [ ] WhatsApp → solo audio.
  - [ ] Sin internet → se guarda igual.
  - [ ] "Cancelar" no guarda nada.
  - [ ] Home y bloqueo durante la grabación guardan.
- [ ] Usar el botón vos mismo unos días con tus gastos y anotar lo que moleste (tamaño, opacidad, posición).
- [ ] Autorizar el tag `v0.3.0`.

**Hecho cuando:** 10 capturas seguidas en el A32 (mezcla de bancas y efectivo) quedan todas en Capturas con su audio, y ninguna se pierde al cerrar la app o reiniciar el celular.

---

### F3 · En manos de la usuaria principal → `v0.4.0`

**Objetivo:** la usuaria principal usa la app de verdad en su Tecno. Se valida lo que solo ahí se puede validar y sus capturas empiezan a acumularse.

**Incluye:**
- Migraciones seguras.
- Ajustes de HiOS en el asistente.
- Indicador de "servicio activo".
- Exportar capturas.
- Arreglos de la prueba de campo.

**No incluye:** IA ni análisis (sus capturas se procesan en F4).

**Tareas técnicas:**
1. **Rama `feat/f3-migraciones`.**
   - Prohibir migraciones destructivas.
   - Test de migración base y plantilla para las próximas.
   - `🔎 Neon`.
   - ✅ Hecho en #21 (2026-12-19).
2. **Rama `feat/f3-ajustes-hios`.**
   - Pasos de Tecno/HiOS en el asistente, según dontkillmyapp: Power Saving Management, inicio automático en Phone Master, bloqueo en Recientes, Power Boost.
   - Aviso visible en Inicio si el servicio de accesibilidad se apagó.
   - `🔎 Neon`.
   - ✅ Hecho en #23 (2026-12-19).
3. **Rama `feat/f3-exportar-capturas`.**
   - Exportar **las filas como JSON + los archivos** (no el `.db`, para evitar problemas con WAL) en un zip armado en streaming en `cacheDir`.
   - Se comparte con `FileProvider` y se borra el temporal al volver y al arrancar.
   - En la pantalla, un aviso de que el zip tiene datos personales y va sin cifrar.
   - `⚙️ Sonnet 5.5`.
   - ✅ Hecho en #24 (2026-12-19).
   - *Cambio tras la revisión cruzada: el temporal ya no se borra al volver de compartir ni al arrancar sin más. Drive y otras apps suben la URI segundos después de volver, y si el sistema mata el proceso Android lo levanta para servir el `FileProvider`. Ahora se borra al reemplazarlo con otra exportación, al salir de la pantalla sin compartir y, al arrancar o abrir la pantalla, solo si tiene más de 1 hora.*
4. **Ramas `fix/f3-…`.**
   - Un PR por problema encontrado en la prueba de campo.
   - Alternando `⚙️ Sonnet 5.5` y `🔎 Neon` (escalar a `🧠 Opus 5.5 xhigh` o `🔥 Neon high` si dos intentos no lo arreglan).
   - ⏸️ Postergadas hasta la beta de `v1.0.0` (2026-12-19): la prueba de campo se hace ahí y los `fix/f3-…` salen de ella.

**Checklist: Agente**
- [x] Tests de migración en verde. *(#21)*
- [x] Asistente con los pasos de HiOS. *(#23)*
- [ ] `docs/USO.md` actualizado con lo aprendido.
- [ ] ADR 0005 actualizado con los resultados de Económico y Yape.

**Checklist: Vos**
- [ ] **Primero en tu A32:** instalar `v0.4.0` encima de `v0.3.0` con capturas guardadas y verificar que siguen ahí.
- [ ] Ver la versión de Android del Tecno (Ajustes → Acerca del teléfono).
- [ ] Instalar `v0.4.0` en el Tecno desde Releases: habilitar "instalar apps desconocidas" para el navegador, configuración restringida, accesibilidad, micrófono y pasos de HiOS.
- [ ] **Con ella al lado:** abrir Económico y Yape con el servicio activo. Si alguna se queja, desactivar y anotar (plan B o C para esa banca).
- [ ] Validar en el Tecno el botón, la captura y el texto sobre los comprobantes de sus 4 bancas.
- [ ] Explicarle en un minuto: "pagás, tocás el botoncito y decís qué compraste".
- [ ] Una semana de uso. Anotar en `docs/PRUEBAS-MANUALES.md`:
  - [ ] ¿El botón sigue ahí cada día? (HiOS)
  - [ ] ¿Cuántas capturas por día?
  - [ ] ¿Qué le costó o no entendió?
- [ ] Exportar sus capturas al final de la semana para el set de evaluación. **Quedan fuera del repo.**
- [ ] Autorizar el tag `v0.4.0` (y los parches que hagan falta).

**Hecho cuando:** 7 días seguidos con el servicio vivo en el Tecno, capturas de al menos 3 de sus 4 bancas o efectivo, y su feedback anotado. *(Desde el 2026-12-19: F3 se cierra con `v0.4.0` publicada sin probar; la semana de uso y su criterio pasan a la beta de `v1.0.0`.)*

---

### F4 · Procesamiento con IA → `v0.5.0`

**Objetivo:** cada captura se convierte sola en uno o varios gastos correctos, y lo que esté mal se corrige en dos toques.

**Incluye:**
- Cliente OpenAI y ajustes de IA.
- Categorías.
- OCR.
- Gastos.
- Reglas de extracción.
- Cola de procesamiento.
- Arnés de evaluación.
- Lista y edición de gastos.

**No incluye:** gráficos ni resúmenes.

**Tareas técnicas** (en este orden):
1. **Rama `feat/f4-cliente-openai`.**
   - `OpenAiClient` para transcripción (`/v1/audio/transcriptions`) y extracción (`/v1/responses` con `json_schema` estricto y esfuerzo de razonamiento configurable).
   - Manejo de 429, 5xx, timeouts y JSON inválido.
   - Tests con MockWebServer y `FakeOpenAiClient`.
   - `⚙️ Sonnet 5.5`.
   - ✅ Hecho en #26 (2026-12-19). OkHttp + kotlinx.serialization (solo el runtime JSON, sin plugin); errores tipados en `OpenAiException` con `retryable`; el cliente no reintenta. Devuelve también el `usage` (tokens) para estimar el costo del ADR 0006. **Aviso para las tareas 2 y 8:** según la página de deprecaciones de OpenAI, `gpt-4o-mini-transcribe`, `gpt-4o-transcribe` y `whisper-1` se retiran el 2027-02-26 y los reemplaza `gpt-transcribe`, que usa `languages` en lugar de `language` (con ese modelo, `TranscriptionRequest.language = null`); elegir el modelo de transcripción por defecto y el del arnés con esto en cuenta. Todavía no usa la red de la app: el permiso `INTERNET` se agrega con el worker (tarea 7).
2. **Rama `feat/f4-ajustes-ia`.**
   - Ajustes → IA: API key cifrada con Android Keystore (AES-GCM), modelos, esfuerzo de razonamiento y "Probar conexión" (usa el cliente).
   - `⚙️ Sonnet 5.5`.
   - ✅ Hecho en #27 (2026-12-19). Key en `AndroidKeyStore` (AES-256-GCM, `KeyCipher` inyectable) guardada en el DataStore de ajustes; si no se puede descifrar, se trata como "sin key". Valores por defecto: extracción `gpt-6-luna` (`gpt-5-nano` figura como dado de baja en la documentación de OpenAI), transcripción `gpt-transcribe` (con `languages[]`: `TranscriptionRequest.withLanguageHint`), esfuerzo `low`. "Probar conexión" hace un `extract` mínimo con texto fijo. Permiso `INTERNET` agregado acá. **Para la tarea 7:** el worker lee `container.aiSettingsStore.settings.first()` y usa `container.openAiClient`; con la key ausente (`MissingApiKey`) termina sin tocar `attempts`.
3. **Rama `feat/f4-categorias`.**
   - `Category` con su migración, que **siembra D12**.
   - Pantalla de categorías para la usuaria principal la primera vez (con su propio indicador de onboarding, porque para ella `v0.5.0` no es una instalación nueva) y edición posterior en Ajustes.
   - Las categorías no se borran, se deshabilitan.
   - `🔎 Neon`.
   - ✅ Hecho en #28 (2026-12-19). `GastosDatabase` sube a versión 2 (`2.json` exportado sin tocar `1.json`) con `MIGRATION_1_2` (SQL literal congelado de D12) y callback `onCreate` (`DefaultCategories`); `"otros"` (`Category.OTHER_ID`) queda fija y no se puede deshabilitar (guarda en el DAO y el repositorio). `SetupPreferencesStore.categoriesOnboardingCompleted` dirige desde Inicio a la pantalla simple de categorías (filas y "Listo" ≥ 64 dp) la primera vez, y *Ajustes → Categorías* permite habilitar/deshabilitar (YAGNI: sin renombrar ni agregar). **Para las tareas 6 y 7:** las habilitadas salen de `container.categoryRepository.getEnabled()`, el respaldo es `Category.OTHER_ID` (`"otros"`), y en la tarea 7 el worker se encola también desde `CategoryOnboardingViewModel.onConfirm()`.
4. **Rama `feat/f4-ocr`.**
   - OCR con ML Kit empaquetado cuando hay imagen y no hay texto directo.
   - El export de F3 pasa a incluir el `ocrText` calculado en el celular.
   - `🔎 Neon`.
   - ✅ Hecho en #29 (2026-12-20). `com.google.mlkit:text-recognition:16.0.1` (modelo latino empaquetado; +19,25 MiB en release con `arm64-v8a` + `armeabi-v7a`) detrás de `OcrEngine` / `MlKitOcrEngine` (decodificación acotada a 5 MP y 3200 px con `OcrBitmapDecoder`, `Mutex` para serializar reconocimientos incluso tras cancelación, `release()` por lote para liberar el pipeline nativo y reciclado garantizado del `Bitmap`). `OcrPolicy` corre solo si hay imagen, `screenText` está ausente o en blanco y `ocrText` es `null`; `CaptureOcrProcessor` ejecuta la etapa 1 con `CaptureRepository.saveOcrTextWhileProcessing` (distingue `CAPTURE_DELETED` de `NOT_PROCESSING` con el estado real releído y propaga errores de base cerrada) y devuelve `CaptureOcrOutcome.Failed` con `OcrError` (`code`, `retryable`). `CaptureExporter` recibe `OcrEngine` + `CaptureRepository.saveOcrTextIfAbsent` (persiste el OCR calculado para que futuros exports y el worker no lo repitan, libera el motor al terminar el lote, reporta progreso en `ExportScreen` y anota `ocrError` opcional + `ExportResult.ocrFailureCount`, manteniendo `formatVersion = 1`). **Para la tarea 7:** el worker llama a `container.captureOcrProcessor.process(capture)` en la etapa 1, decide `releaseForRetry`/`fail` según `error.retryable` y `error.code`, y llama a `container.ocrEngine.release()` en `finally` al terminar el lote.
5. **Rama `feat/f4-modelo-gasto`.**
   - `Expense` con su migración, FK a `Capture` con cascada y DAOs.
   - Reglas de reproceso (conserva los editados).
   - Tests de migración.
   - `⚙️ Sonnet 5.5`.
   - ✅ Hecho en #30 (2026-12-20). `GastosDatabase` sube a versión 3 (`3.json` exportado sin tocar `1.json` ni `2.json`) con `MIGRATION_2_3` (SQL literal congelado, igual al de Room: crea `expenses` y agrega `captures.expensesModifiedByUser INTEGER NOT NULL DEFAULT 0`). `Expense`: monto `amountCents` (`Long`), `occurredAt` en epoch ms (zona `Capture.ZONE`), `confidence` `Double` en 0–1, FK a `captures` con `CASCADE` y FK a `categories` sin acción (las categorías no se borran, solo se deshabilitan; el JOIN de la lista trae el nombre aunque esté deshabilitada). **Para las tareas 6, 7 y 10:** el worker guarda con `container.expenseRepository.completeWithExpenses(captureId, drafts)` (`ExpenseDraft`): una sola transacción que verifica `PROCESSING`, reemplaza los gastos y pasa la captura a `DONE`; devuelve `Saved` / `SkippedUserModified` (captura marcada: no inserta, solo `DONE`) / `NotProcessing` / `Deleted`, y revierte todo si una categoría no existe. `edit(id, ExpenseEdit)` y `delete(id)` marcan la captura; `hasUserChanges(captureId)` sirve a la tarea 10 para pedir confirmación, y el reproceso manual confirmado usa `overwriteUserChanges = true` (borra no editados, conserva editados, inserta nuevos). También `observeAll()` (con `categoryName`) y `observeByCapture(id)`. Montos > 0, `confidence` en 0–1 y fechas ≥ 0.
6. **Rama `feat/f4-reglas-extraccion`.**
   - Prompt y esquema (`items[]`).
   - Reglas locales: el monto del comprobante gana, formatos de montos bolivianos, medio y banca determinísticos, "Otros", fecha dentro de 31 días.
   - Tests.
   - `🧠 Opus 5.5 high` (por qué: la precisión de montos y categorías es el valor del producto).
   - ✅ Hecho en #31 (2026-12-20). En `processing/extraction/`, sin APIs de Android (lo reusa el arnés). `ExtractionPrompt.request(capture, categories, model, effort)` arma el `ExtractionRequest`: instrucciones en español con las categorías habilitadas (más "Otros"), datos entre `<<<` y `>>>` con la orden de ignorar pedidos que vengan adentro, fecha de la captura en La Paz, origen (QR o efectivo), texto del comprobante (`screenText` o, si está en blanco, `ocrText`; hasta 6.000 caracteres) y transcripción (hasta 2.000), esquema estricto `gastos_items` y tope de 2.000 tokens de salida. `ExtractionPrompt.hasContent(capture)` dice si hay algo que mandar. `ExtractionRules.assemble(output, capture, categories)` devuelve `ExtractionOutcome(drafts, droppedItems)`: monto con `BolivianAmount` (formatos `1.250,00`, `1,250.00`, `1.250`, `25,5`, `Bs`, `BOB`, `25.-`, espacio duro o apóstrofo de miles; nunca adivina un monto ambiguo: rechaza `25 50`, `0.500`, `25-` y `$`; tope Bs 1.000.000), verificación del monto del comprobante solo contra números con 2 decimales, con `.-` o junto a la moneda (nunca junto a `$`, `$us` o `USD`), monto dicho solo si hay transcripción, delimitadores `<<<`/`>>>` neutralizados dentro de los datos, categoría desconocida o deshabilitada → "Otros", medio y banca desde la captura, confianza acotada a 0–1, fecha dentro de los 31 días anteriores, hasta 10 ítems por captura y textos recortados. Si falta `items`, lanza `MalformedExtractionException`. **Para la tarea 7:** si `hasContent` es falso no se llama a OpenAI; con 0 borradores, `completeWithExpenses(captureId, emptyList())` deja la captura "sin gasto"; `MalformedExtractionException` cuenta como error reintentable de extracción.
7. **Rama `feat/f4-processing-worker`.**
   - `ProcessingWorker` con cola única, disparadores, red requerida y backoff.
   - Etapas reanudables, recuperación de `PROCESSING` colgadas y comportamiento sin API key.
   - Procesa también las capturas acumuladas desde F3.
   - Tests con fakes.
   - `🧠 Opus 5.5 high` (por qué: corre sobre los datos reales de la usuaria principal; mismo riesgo que `feat/f2-flujo-captura`).
   - ✅ Hecho en #32 (2026-12-20). WorkManager 2.12.0. `ProcessingScheduler`: cola única `capture-processing` (red requerida, backoff exponencial desde 1 minuto) con a lo sumo una corrida en curso y una esperando: encadena detrás de la que corre y reemplaza la que esperaría más de lo pedido (por ejemplo, un backoff largo cuando la usuaria guarda la key). Respaldo diario `capture-processing-daily` (desde el día siguiente) que solo vuelve a encolarla. Disparadores: captura guardada (`CaptureRepository.onCaptureSaved`, con 2 minutos de espera), key, modelos o esfuerzo guardados, categorías elegidas, abrir o volver a la app (`MainActivity.onStart`) y el diario. `CaptureProcessor` (corrida y política de errores, ver sección 3) y `CaptureStages` (OCR → transcripción guardada apenas vuelve → extracción y `completeWithExpenses`); si una fuente es ilegible se sigue con la otra. `CaptureRepository` suma `tryStartProcessing`, y `fail`, `releaseForRetry` (con `refundAttempt`) y `saveTranscript` pasan a no lanzar si la captura ya no está en `PROCESSING`. **Para la tarea 10:** "Reintentar" usa `captureRepository.requeue(id)` (intentos en cero) y después `container.processingScheduler.requestProcessing()`. El worker nunca pisa gastos corregidos (`overwriteUserChanges = false`, y una captura marcada se cierra sin llamar a OpenAI), así que el "Reprocesar" confirmado de una captura marcada necesita un camino propio que llegue a `completeWithExpenses(..., overwriteUserChanges = true)`: por ejemplo, una marca en la captura que el worker respete una sola vez, o una corrida de `CaptureStages` con opción de sobrescritura **dentro del candado de `CaptureProcessor`**. Fuera del candado no: cada corrida empieza devolviendo a `PENDING` toda captura en `PROCESSING`, y se perdería la extracción en vuelo.
8. **Rama `feat/f4-arnes-evaluacion`.**
   - Arnés JVM fuera del CI (tarea Gradle propia) que lee `samples/` con el formato de la sección 7, llama a OpenAI con la key de una variable de entorno y reporta el acierto por modelo, solo con números.
   - `🔎 Neon`.
   - ✅ Hecho en #33 (2026-12-20). Tarea Gradle `:app:evaluateExtraction` (`JavaExec` sobre el classpath de tests JVM, dentro del módulo único `:app`, nunca ejecutada por `testDebugUnitTest` ni el CI) en `app/src/test/.../evaluation/`. Reusa `ExtractionPrompt`, `ExtractionRules`, `TranscriptionRequest.withLanguageHint`, `HttpOpenAiClient` y `DefaultCategories.ALL`; lee `samples/<captureId>/capture.json` (`formatVersion = 1`, preservando `null` vs `""` en `ocrText`/`transcriptText`) y `expected.json`, transcribe cada audio una sola vez por corrida (u opcionalmente reutiliza `transcriptText` del export con `-Peval.reuseTranscript=true`), empareja ítems 1 a 1 de forma óptima (primero montos exactos, luego categorías exactas) y escribe el reporte numérico (sin datos personales) por consola y en `app/build/reports/evaluation/latest.md`. **Para la tarea 9 (`docs/f4-adr-modelo`):** exportar `OPENAI_API_KEY` en el entorno, colocar las muestras etiquetadas en `samples/` y correr `./gradlew evaluateExtraction` (con `-Peval.limit=5` para una prueba barata o `-Peval.models=gpt-5-nano,gpt-6-luna,gpt-5-mini` para elegir modelos; detalle completo en `docs/PRUEBAS-MANUALES.md` § "F4 · Arnés de evaluación de IA"); los números y costos para el ADR 0006 quedan en `app/build/reports/evaluation/latest.md`.
9. **Rama `docs/f4-adr-modelo`.**
   - ADR 0006 con el modelo elegido, el reporte del arnés y el costo estimado.
   - Se hace después de que corras el arnés.
   - `⚙️ Sonnet 5.5`.
10. **Rama `feat/f4-lista-gastos`.**
    - Pantalla Gastos con edición de monto, categoría, destinatario, fecha y descripción (`editedByUser`) y borrado.
    - "Ver captura", "escuchar audio" y "qué entendió la IA" (transcripción).
    - En Ajustes → Capturas: reprocesar y reintentar las fallidas.
    - `🔎 Neon`.
    - ✅ Hecho en #34 (2026-12-20). Pantalla **Mis gastos** (`ui/expenses/`, accesible desde Inicio) con lista más nueva arriba, monto en Bs (`Long` centavos, parseo con coma o punto reutilizando `BolivianAmount.parseCents`), categoría (solo habilitadas más "Otros", conservando la histórica si fue desactivada), destinatario, fecha (escrita y `DatePicker` en `America/La_Paz` sin corrimiento UTC), descripción, borrado con confirmación y vistas "Ver captura" (`FileStoreThumbnailLoader`), "Escuchar audio" (`CaptureAudioPlayer`) y "Qué entendió la IA" (`transcriptText`). *Ajustes → Capturas* muestra el estado y `lastError` en palabras simples, **Reintentar** (`FAILED`) y **Reprocesar** (`DONE`, directo si `hasUserChanges` es falso y con confirmación si la usuaria corrigió o borró gastos). `CaptureProcessor.reprocessNow` corre bajo el mismo `Mutex` que `processPending` en `AppContainer.applicationScope` pasando `overwriteUserChanges = true` a `CaptureStages` y devolviendo `ReprocessResult` a la UI.

**Checklist: Agente**
- [x] Cobertura ≥ 80 % en `processing/` (Kover verificado en CI). *(#35)*
- [x] Arnés de evaluación documentado. *(#33)*
- [x] `docs/privacidad/` con lo que se manda a OpenAI y la retención de OpenAI. *(#35)*
- [ ] ADR 0006 escrito con tus resultados.

**Checklist: Vos**
- [ ] Crear un proyecto en OpenAI con **límite de gasto mensual** y una API key solo para Gastos.
- [ ] Copiar las capturas exportadas (de la usuaria principal y algunas tuyas, después de `feat/f4-ocr`) a `samples/` en el VPS, fuera de git.
- [ ] Etiquetar `expected.json` en al menos 30 muestras.
- [ ] Correr el arnés.
- [ ] Elegir el modelo con el reporte (o aceptar la recomendación).
- [ ] **Primero en tu A32:** instalar `v0.5.0` encima de `v0.4.0` con datos y verificar las migraciones.
- [ ] Cargar la API key en tu A32 y en el Tecno.
- [ ] Revisar 20 gastos procesados de la usuaria principal contra la realidad.
- [ ] Autorizar el tag `v0.5.0`.

**Hecho cuando:** las capturas acumuladas de la usuaria principal quedan procesadas, y el set de evaluación cumple las metas de la sección 7 (monto QR ≥ 95 %, efectivo ≥ 90 %, categoría ≥ 80 %).

---

### F5 · Análisis y cierre del MVP → `v1.0.0`

**Objetivo:** la usuaria principal ve en qué se le va la plata sin aprender nada, y el MVP queda documentado.

**Incluye:**
- Agregaciones.
- Pantalla de inicio.
- Pantalla de análisis.
- Retención de archivos.
- Docs finales.
- Release `v1.0.0`.

**No incluye:** resúmenes con IA, recordatorios ni exportar (son extras).

**Tareas técnicas:**
1. **Rama `feat/f5-agregaciones`.**
   - Agregaciones puras con semana ISO (lunes a domingo) en zona La Paz.
   - Comparación "a esta altura de la semana pasada" (mismos días transcurridos).
   - Mes actual contra el anterior, por categoría (incluidas las deshabilitadas con historial), por medio de pago y por banca.
   - Tests con bordes.
   - `⚙️ Sonnet 5.5`.
2. **Rama `feat/f5-pantalla-inicio`.**
   - Inicio para la usuaria principal: número grande ("Esta semana: Bs 850"), las 3 categorías principales y la comparación en palabras.
   - Previews.
   - `🔎 Neon`.
3. **Rama `feat/f5-pantalla-analisis`.**
   - Análisis con Compose `Canvas`:
     - barras por categoría
     - barra proporcional QR / efectivo
     - barras por mes
   - Previews.
   - `🔎 Neon`.
4. **Rama `feat/f5-retencion`.**
   - Trabajo diario que borra imagen y audio de las capturas `DONE` más viejas que el plazo elegido. Los gastos y los textos quedan.
   - Plazo configurable en Ajustes.
   - Tests.
   - `🔎 Neon`.
5. **Rama `docs/f5-cierre`.**
   - `docs/USO.md` final.
   - `docs/privacidad/` final, verificado contra el código.
   - `docs/PRUEBAS-MANUALES.md` completo.
   - README con las capturas que aportes.
   - `⚙️ Sonnet 5.5`.

**Checklist: Agente**
- [ ] Cobertura ≥ 80 % en `analysis/` (Kover verificado en CI).
- [ ] Previews de las pantallas.
- [ ] Docs finales.
- [ ] Notas de release de `v1.0.0`.

**Checklist: Vos**
- [ ] Decidir la retención de capturas y audios (propuesta: 90 días).
- [ ] Aportar capturas de pantalla para el README, con datos de prueba o tapados.
- [ ] **Primero en tu A32:** instalar `v1.0.0` encima de `v0.5.0` con datos.
- [ ] Mostrarle la pantalla de inicio a la usuaria principal y anotar si la entiende sin explicación.
- [ ] Autorizar el tag `v1.0.0`.

**Hecho cuando:** la usuaria principal abre la app y puede decir cuánto gastó esta semana y en qué, sin ayuda, y `v1.0.0` está publicada.

---

## 11. Funcionalidades extra (E1–E6)

### E1 · Resumen semanal con IA → `v1.1.0`

- **Objetivo:** una notificación los domingos, con dos o tres frases ("Esta semana gastaste Bs 850, más que la anterior; lo que más subió fue carne").
- **Tareas:**
  - `feat/e1-resumen-semanal`: WorkManager periódico, prompt con los agregados (no con los gastos crudos) y `POST_NOTIFICATIONS`. `⚙️ Sonnet 5.5`.
- **Hecho cuando:** llega cada domingo en el Tecno.

### E2 · Recordatorio nocturno de efectivo → `v1.2.0`

- **Objetivo:** a la noche, "¿Gastaste algo en efectivo hoy?". Al tocarlo se abre la grabación.
- **Tareas:**
  - `feat/e2-recordatorio`: notificación programada, horario configurable y acceso directo a `RecordingActivity`. `🔎 Neon`.

### E3 · Exportar a CSV → `v1.3.0`

- **Objetivo:** exportar los gastos a una planilla para revisarlos o respaldarlos.
- **Tareas:**
  - `feat/e3-exportar-csv`: RFC 4180, BOM UTF-8 para Excel, montos desde centavos y fechas en zona La Paz. `🔎 Neon`.

### E4 · Proxy para la API key → `v1.4.0` (obligatorio antes de publicar para terceros)

- **Objetivo:** que la API key deje de vivir en el celular (D5).
- **Tareas:**
  - `docs/e4-adr-proxy`: ADR con la tecnología y el hosting. `🧠 Opus 5.5 high`.
  - `feat/e4-proxy`: el proxy. `⚙️ Sonnet 5.5`.
  - `feat/e4-app-usa-proxy`: la app usa el proxy. `⚙️ Sonnet 5.5`.

### E5 · Reglas por banca → `v1.5.0`

- **Objetivo:** leer monto y destinatario de los comprobantes conocidos sin IA, más barato y más rápido.
- **Tareas:**
  - `feat/e5-reglas-<banca>`: un PR por banca. `🔎 Neon`.

### E6 · Transcripción local → `v1.6.0`

- **Objetivo:** transcribir sin red ni costo, si existe un motor que ande bien en el Tecno.
- **Tareas:**
  - `docs/e6-investigacion`: investigación con un subagente de Claude y uno de Gemini por tema. `🧠 Opus 5.5 high` lidera.
  - Spike. `🔥 Neon high`.

---

## 12. Backlog de ideas (sin compromiso)

- Pausar u ocultar el botón por un rato.
- Cargar un gasto a mano, sin botón.
- Ingresos además de gastos.
- Presupuestos o topes por categoría.
- Varias monedas (hoy solo Bs, D10).
- Sincronización o respaldo en la nube.
- Versión para iPhone (no posible con este enfoque).
- Publicación en Play Store (requiere revisar las políticas de accesibilidad).
- Widget de pantalla de inicio con el total de la semana.
- Detección automática de "pagaste y no anotaste" (necesitaría señales que hoy no tenemos).

---

## 13. Riesgos y mitigaciones

| # | Riesgo | Impacto | Mitigación | Cuándo se valida |
|---|---|---|---|---|
| R1 | Una banca bloquea capturas (`FLAG_SECURE`) | Alto | Texto directo de pantalla; si tampoco, plan B (compartir comprobante) o C para esa banca | F0 ✅ (2026-12-05: ninguna de las 6 bloquea la captura normal y todas tienen "Compartir comprobante"), F1 (`takeScreenshot` en Unión y Altoke), F3 (Económico y Yape en el Tecno) |
| R2 | Una banca se niega a funcionar con el servicio activo | **Muy alto** | Probar primero en el A32; con la usuaria principal al lado en el Tecno; desactivar al primer aviso; plan B (compartir comprobante, sin accesibilidad) | F1, F3 |
| R3 | La banca oculta el botón | Alto | Superposición de accesibilidad (ventana confiable); si no, plan B | F1, F3 |
| R4 | No se puede leer el texto | Medio | OCR con ML Kit | F1, F4 |
| R5 | HiOS cierra el servicio | Medio | Pasos de dontkillmyapp en el asistente, aviso de servicio caído, una semana de prueba | F3 |
| R6 | La transcripción falla con ruido o acento | Medio | Arnés con audios reales; modelo de transcripción configurable | F4 |
| R7 | La extracción se equivoca | Medio | Reglas locales, monto del comprobante prioritario, tests de formatos bolivianos, edición rápida, metas medidas | F4 |
| R8 | La usuaria principal no adopta el botón | Alto | Prueba de uso temprana (F3) antes de invertir en IA y gráficos; observar sin explicar de más | F3 |
| R9 | La API key se filtra desde el APK o el celular | Bajo hoy, alto si se publica | Key cargada en ajustes y cifrada con Keystore, límite de gasto, E4 antes de publicar | F4, E4 |
| R10 | Diferencias entre el A32 (Samsung) y el Tecno (HiOS) | Medio | Validación final en el Tecno (F3) | F3 |
| R11 | Se pierde la keystore de release | Alto | Copias fuera del VPS; aviso en este plan y en PRUEBAS-MANUALES | F0 |
| R12 | Una migración o una actualización borra los datos de la usuaria principal | Alto | Migraciones obligatorias con tests desde F3; prueba de actualización en tu A32 antes de cada versión; exportar capturas como respaldo | F3+ |
| R13 | Se sube un dato real o un secreto al repo público | Alto | `samples/` en `.gitignore`, push protection, regla de logs sin datos personales | Siempre |
| R14 | OpenAI retira o cambia el modelo o el endpoint | Bajo | Modelos configurables; cliente aislado en `processing/` | F4+ |
| R15 | Versiones de AGP, Kotlin o SDK incompatibles con JDK 17 | Bajo | Se parte de la combinación probada en Karaoke | F0 |
| R16 | R8 rompe algo en release | Medio | `assembleRelease` en cada PR; prueba manual del APK de release antes de cada tag | F0+ |

---

## 14. Fuentes

Las fuentes de las decisiones técnicas están en [INVESTIGACION-INICIAL.md § 10](INVESTIGACION-INICIAL.md#10-fuentes). Adicionales para este plan:

- dontkillmyapp — [Tecno](https://dontkillmyapp.com/tecno) (pasos de HiOS para el asistente, F3).
- Android Developers — [Media projection](https://developer.android.com/media/grow/media-projection) (por qué el plan B no usa MediaProjection).
- OpenAI — [API pricing](https://developers.openai.com/api/docs/pricing) y [Your data](https://developers.openai.com/api/docs/guides/your-data) (F4).
- Proyecto Karaoke del mismo VPS: combinación de versiones de build probada (AGP 9.5.2, Kotlin 2.4.21, Gradle 9.9.2, JDK 17, `compileSdk 37`, Robolectric 4.18.1 con `sdk=35`).

---

## Historial de cambios

- 2026-12-04 — Primera versión.
- 2026-12-04 — Revisión cruzada con Gemini 4 Neon:
  - **Aceptado:**
    - Plan B por "compartir comprobante" en lugar de MediaProjection.
    - Gráficos con Compose `Canvas` en lugar de Vico.
    - API key cifrada con Keystore.
    - `ocrText` y `transcriptText` persistidos y etapas reanudables.
    - Audio a 44,1 kHz y 64 kbps.
    - ML Kit empaquetado.
    - detekt y Kover.
    - R8 con `assembleRelease` en el CI.
    - `workflow_dispatch` y validación de tags.
    - Especificación del botón, casos borde de la grabación y navegación Inicio / Ajustes.
    - `getWindows()`, antirrebote y atributos de `RecordingActivity`.
    - Reglas de `Capture` y `Expense` (cascada, reproceso, fecha).
    - Siembra de categorías en la migración.
    - Recuperación y disparadores del worker.
    - Export como JSON + archivos.
    - Formato del set de evaluación.
    - Retención implementada.
    - Pruebas de actualización encima de la versión anterior.
    - Tareas divididas: extracción, pipeline y pantallas de F5.
    - Modelos ajustados: export y cierre a Sonnet, worker a Opus, CSV a Neon.
  - **Ya cubierto o descartado:**
    - SDK 37 con JDK 17: ya probado en Karaoke.
    - Partir el commit inicial: se itera en local antes del único commit.
    - Bajar el modelo de la creación del repo: se hace en el mismo hilo.
- 2026-12-05 — Reglas nuevas de modelos:
  - La etiqueta de modelo de cada tarea pasa a ser obligatoria.
  - La implementación se reparte entre Claude y Gemini (13 y 13 tareas en el MVP). Pasan a Neon: compartir comprobante, asistente de instalación, migraciones, arnés de evaluación y retención. Los `fix/f3-…` alternan.
  - La revisión cruzada del diff la delega el agente a un subagente del otro proveedor.
  - Documentos solo con Gemini; investigaciones con un subagente de cada proveedor por tema.
  - F0: marcado lo que se hizo en el setup (commit inicial, repo, CI en verde, rulesets).
  - Ajustes de la revisión cruzada de Neon (PR #2):
    - Marcar la tarea en el plan va en el paso 4, dentro del mismo PR.
    - En Roles, la revisión cruzada la delega el agente.
    - Los `fix/f3-…` escalan a Opus xhigh.
- 2026-12-05 — Pruebas en dos etapas (#10), después de una investigación de buenas prácticas (Claude y Gemini en paralelo):
  - Antes del merge, prueba rápida opcional con el APK de debug del PR; las pruebas completas, en una beta `vX.Y.Z-beta.N` publicada como pre-release; si pasa, `vX.Y.Z` como última versión.
  - `versionCode` con etapa (`N` en las betas, 99 en la estable).
  - F1: nueva tarea 2 (`ci/release-betas`; el ADR pasa a ser la tarea 3); la prueba del spike se hace con `v0.2.0-beta.1`.
- 2026-12-19 — Pruebas en el celular postergadas hasta el MVP (decisión del autor):
  - F1–F5 siguen sin pruebas manuales; los tags intermedios se publican igual.
  - El ADR 0005, las pruebas por banca y la semana de uso de la usuaria principal pasan a la beta de `v1.0.0`.
  - Permiso general de commit, push, PR y merge hasta el MVP (AGENTS.md); los tags siguen pidiendo permiso.
- 2026-12-19 — F3 cerrada sin probar:
  - Tareas técnicas hechas: migraciones (#21), pasos de HiOS y aviso de servicio apagado (#23), exportar capturas (#24).
  - La semana de uso en el Tecno, los `fix/f3-…`, el ADR 0005 con Económico y Yape y la actualización de `docs/USO.md` con lo aprendido pasan a la beta de `v1.0.0`.
  - En F4 todavía no hay capturas de la usuaria principal: el set de evaluación arranca con las muestras que cargues vos al frenar en el arnés (`feat/f4-arnes-evaluacion`).
- 2026-12-20 — Ajustes de F4 · tarea 4 (#29):
  - Tamaño real de ML Kit Text Recognition v2 empaquetado medido en `assembleRelease`: **+19,25 MiB** con `arm64-v8a` + `armeabi-v7a` (22,53 MiB total frente a 3,28 MiB base; sin filtro de ABIs era 44,72 MiB por incluir `x86` y `x86_64`). Se reemplaza la estimación inicial "~3–5 MB" en la sección 2.
  - Fijada la convención `null` vs `""` en la sección 3 para `ocrText` y `transcriptText` (`null` = etapa no ejecutada; `""` = ejecutada sin texto legible).
- 2026-12-20 — Ajuste de F4 · tarea 6 (#31):
  - El esquema de extracción pide dos montos como texto (`receiptAmount` y `spokenAmount`) en vez de `amount`, para que la prioridad del comprobante y la conversión a centavos sean código con tests (sección 3).
- 2026-12-20 — Ajustes de F4 · tarea 7 (#32):
  - El procesamiento también se frena sin categorías elegidas, espera 2 minutos a las capturas nuevas (audio tardío) y tiene una política de errores explícita con tope de 5 intentos (sección 3).
- 2026-12-20 — F4 · tarea 10 (#34):
  - Pantalla **Mis gastos** accesible desde Inicio (lista, edición con `editedByUser`, borrado con confirmación, captura/audio/transcripción) y acciones **Reintentar** / **Reprocesar** en *Ajustes → Capturas* con `CaptureProcessor.reprocessNow` (mismo `Mutex` que `processPending`, `overwriteUserChanges = true`, ejecutado en `AppContainer.applicationScope`).
- 2026-12-20 — F4 · tarea 8 (#33):
  - Arnés JVM `:app:evaluateExtraction` fuera del CI (sin módulos nuevos), documentado en `docs/PRUEBAS-MANUALES.md` y `docs/privacidad/README.md`, con reporte numérico en `app/build/reports/evaluation/latest.md` y emparejamiento óptimo 1 a 1 por muestra.
- 2026-12-20 — Checklist del agente de F4 (#35):
  - El CI verifica la meta de cobertura con `koverVerifyProcessing` (≥ 80 % de líneas en `processing/`; hoy 94,8 %). `analysis/` se suma en F5.
  - `docs/privacidad/` explica qué hace OpenAI con lo que recibe: no entrena; texto en monitoreo de abuso hasta 30 días aunque vaya con `store: false`; audio de transcripción sin retención según su página.
