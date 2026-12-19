# Mapa del código

> Leer esto **antes** de recorrer archivos. Se actualiza en el mismo PR que agrega, mueve o cambia de rol un archivo.

## Dónde toco para…

| Quiero… | Archivo(s) |
|---|---|
| Cambiar una versión de librería o del SDK | `gradle/libs.versions.toml` |
| Cambiar la configuración de la app (id, firma, R8, versión) | `app/build.gradle.kts` |
| Cambiar cómo se calcula `versionCode` | `buildSrc/src/main/kotlin/io/github/glfrancodev/gastos/buildlogic/AppVersion.kt` (y su test) |
| Agregar una regla de R8 | `app/proguard-rules.pro` (con comentario de por qué) |
| Cambiar formato o análisis estático | `build.gradle.kts` (Spotless, detekt), `config/detekt/detekt.yml`, `.editorconfig` |
| Cambiar lo que corre el CI | `.github/workflows/ci.yml` (el job `build` lo exige el ruleset de `main`) |
| Cambiar cómo se firma y publica una versión | `.github/workflows/release.yml` |
| Cambiar un texto visible | `app/src/main/res/values/strings.xml` |
| Cambiar la pantalla de inicio | `app/src/main/kotlin/io/github/glfrancodev/gastos/ui/home/HomeScreen.kt` |
| Cambiar qué hace el toque del botón flotante | `capture/CaptureAccessibilityService.kt` (`onButtonTap`) |
| Cambiar cómo se ve o se mueve el botón flotante | `capture/FloatingButtonController.kt`, `capture/FloatingButtonGeometry.kt`, `res/drawable/floating_button.xml`, `res/values/dimens.xml` |
| Cambiar qué eventos recibe o qué puede hacer el servicio | `res/xml/capture_accessibility_service.xml` |
| Cambiar cómo se elige la app en pantalla | `capture/ForegroundAppDetector.kt` (y su test) |
| Cambiar cómo se decide si la app en pantalla es una banca | `capture/BankAppDetector.kt` (y su test) |
| Cambiar la lista de bancas conocidas o cómo se guardan | `settings/BankApp.kt`, `settings/BankAppsRepository.kt`, `settings/InstalledAppsProvider.kt` |
| Cambiar la pantalla de Ajustes o el selector de bancas | `ui/settings/SettingsScreen.kt`, `ui/settings/BankAppsScreen.kt`, `ui/settings/BankAppsViewModel.kt` |
| Cambiar cómo se lee el texto de la pantalla | `capture/ScreenTextReader.kt` (y su test) |
| Cambiar la captura de pantalla, el antirrebote o el espaciado entre capturas | `capture/ScreenshotCapturer.kt`, `capture/TapDebouncer.kt`, `capture/ScreenshotPacer.kt` |
| Cambiar el diagnóstico de captura | `capture/CaptureDiagnostics.kt` (registro en memoria), `ui/diagnostics/DiagnosticsScreen.kt` |
| Cambiar colores o tema | `ui/theme/Theme.kt` (Compose) y `res/values*/colors.xml`, `res/values/themes.xml` (ventana) |
| Cambiar el ícono | `res/drawable/ic_launcher_foreground.xml`, `res/mipmap-anydpi/` |
| Cambiar qué entra en el respaldo de Android | `app/src/main/AndroidManifest.xml`, `res/xml/backup_rules.xml` (API 30), `res/xml/data_extraction_rules.xml` (API 31+) |
| Cambiar cómo se graba el audio (formato, calidad) | `recording/AudioRecorder.kt` (`MediaRecorderAudioRecorder`) |
| Cambiar qué corta una grabación y si guarda o descarta, o el tope de 30 s | `recording/RecordingPolicy` (en `RecordingOutcome.kt`), `recording/RecordingController.kt` |
| Cambiar la pantallita de grabación (textos, tamaños) | `recording/RecordingScreen.kt`, `res/values/strings.xml` (`recording_*`), `res/values/themes.xml` (`Theme.Gastos.Recording`) |
| Cambiar cómo abrir la grabación o recibir su resultado | `recording/RecordingActivity.kt` (`createIntent`), `recording/RecordingResultHub.kt`, `recording/RecordingOutcome.kt` |
| Cambiar campos o estados de una captura | `data/Capture.kt`, `data/CaptureStatus.kt` (y una migración + test, ver `app/schemas/`) |
| Cambiar dónde o cómo se guardan imágenes y audios | `data/FileStore.kt` |
| Cambiar cómo se crean, procesan o borran las capturas | `data/CaptureRepository.kt`, `data/CaptureDao.kt` |

## Flujo principal

- **App:** `MainActivity` → `GastosTheme` → navegación mínima entre `HomeScreen`, `DiagnosticsRoute` (diagnóstico de captura) y `SettingsScreen` → `BankAppsRoute` (selector de bancas).
- **Captura (spike de F1):** el sistema conecta `CaptureAccessibilityService`, que agrega el botón (`FloatingButtonController`). Los cambios de ventana solo deciden si el botón se oculta (Gastos en primer plano, pantalla bloqueada). Al tocarlo: `TapDebouncer` → `findForegroundApp()` (`getWindows()`) → `ScreenTextReader` → se oculta el botón y se espera (`ScreenshotPacer`) → `ScreenshotCapturer` (`takeScreenshot`) → `CaptureDiagnostics.record` (en memoria) → la pantalla de diagnóstico lo muestra.
- **Grabación (F2 tarea 3, todavía sin conectar al botón):** quien la abra (tarea 4) registra un oyente en `RecordingResultHub.shared` y lanza `RecordingActivity.createIntent(context, captureId)`. La Activity arma un `RecordingController` (máquina de estados con reloj, temporizador y grabador inyectables) sobre `MediaRecorderAudioRecorder` y `FileStore.prepareOutput(AUDIO, "<id>.m4a")`; al terminar publica un único `RecordingOutcome` (`Saved`, `Cancelled` o `Failed`).
- En F2 el toque pasa a filtrar por banca configurada, abrir la grabación y guardar; ver el [plan, sección 3](planificacion/PLAN-IMPLEMENTACION.md#3-arquitectura).

## Archivo por archivo

### Raíz

- `AGENTS.md`: reglas para los agentes de IA (Claude, Gemini, Codex); `CLAUDE.md` y `GEMINI.md` solo lo importan.
- `settings.gradle.kts`: repositorios y módulos (solo `:app`).
- `build.gradle.kts`: plugins compartidos, Spotless + ktlint (con reglas de Compose) y detekt.
- `buildSrc/`: código que usan los scripts de Gradle, con sus propios tests (`./gradlew -p buildSrc test`; el CI y el release los corren).
  - `settings.gradle.kts`: le declara el catálogo de versiones, porque buildSrc no hereda el de la raíz.
  - `src/main/kotlin/io/github/glfrancodev/gastos/buildlogic/AppVersion.kt`: `versionCode` a partir de la versión (`(MAJOR·10000 + MINOR·100 + PATCH)·100 + etapa`: `N` en `-beta.N`, 99 en la estable, 0 en `-dev`).
  - `src/test/kotlin/io/github/glfrancodev/gastos/buildlogic/AppVersionTest.kt`: tests de `AppVersion`.
- `gradle.properties`: memoria de Gradle, caché, configuration cache.
- `gradle/libs.versions.toml`: catálogo de versiones (misma combinación de toolchain que micparty).
- `config/detekt/detekt.yml`: diferencias con la configuración por defecto de detekt, cada una con su motivo.

### `app/`

- `build.gradle.kts`: `applicationId`, versión desde `GASTOS_VERSION` (usa `AppVersion`), firma (debug compartida; release desde variables `GASTOS_*`), R8 en release, Compose, Kover.
- `debug.keystore`: keystore de debug **compartida a propósito** (no es secreta) para que los APK de debug del CI se instalen uno encima del otro.
- `proguard-rules.pro`: reglas propias de R8 (vacío por ahora).
- `schemas/`: esquema de Room exportado (`io.github.glfrancodev.gastos.data.GastosDatabase/N.json`), versionado: cada cambio de esquema agrega su archivo.
- `src/main/AndroidManifest.xml`: actividad principal, `RecordingActivity`, servicio de accesibilidad, permisos `RECORD_AUDIO` y `VIBRATE`, `<queries>` de apps con ícono (`MAIN`/`LAUNCHER`, sin `QUERY_ALL_PACKAGES`); respaldo de Android apagado, con exclusiones (`backup_rules.xml`).
- `src/main/kotlin/io/github/glfrancodev/gastos/`
  - `MainActivity.kt`: actividad principal (la grabación vive en `RecordingActivity`); aloja la UI de Compose y la navegación mínima (Inicio ↔ diagnóstico / Ajustes → Bancas).
  - `capture/`: servicio de accesibilidad y botón flotante (ADR 0002). Se reutiliza en F2.
    - `BankAppDetector.kt`: regla pura que decide si el paquete en primer plano es una banca configurada (devuelve `bankAppId` o `null`).
    - `CaptureAccessibilityService.kt`: arma el botón, oculta/muestra según la pantalla y orquesta el toque.
    - `FloatingButtonController.kt`: la superposición (`TYPE_ACCESSIBILITY_OVERLAY`): toque o arrastre, borde, opacidad, motivos para ocultarse.
    - `FloatingButtonGeometry.kt`: cuentas puras del botón (touch slop, pegarse al borde).
    - `ForegroundAppDetector.kt`: regla pura para elegir la app en primer plano y su adaptador sobre `getWindows()`.
    - `ScreenTextReader.kt`: texto de la ventana (texto + descripción, sin contraseñas, con topes).
    - `ScreenshotCapturer.kt`: `takeScreenshot`, copia del buffer en un hilo propio y clasificación de errores (`ScreenshotError`).
    - `TapDebouncer.kt`: antirrebote de ≥ 1 s desde el toque.
    - `ScreenshotPacer.kt`: espacia las llamadas a `takeScreenshot` según el intervalo mínimo del sistema (1 s en Android 11).
    - `CaptureDiagnostics.kt`: registro **en memoria** de los últimos 10 intentos (spike de F1), con miniatura y "% negro".
  - `data/`: base de datos y archivos de las capturas (F2).
    - `Capture.kt`: entidad de Room con todos los campos (incluidos `ocrText`, `transcriptText` y `processingStartedAt`) y los cambios de estado puros (`startProcessing`, `complete`, `fail`, `requeue` para el reproceso manual y `releaseToPending` para worker y recuperación).
    - `CaptureStatus.kt`: estados `PENDING`/`PROCESSING`/`DONE`/`FAILED`, transiciones permitidas y `InvalidCaptureTransitionException`.
    - `CaptureDao.kt`, `GastosDatabase.kt`: DAO y base (versión 1, esquema exportado).
    - `CaptureRepository.kt`: crear, pasar de estado (transacciones), guardar OCR/transcripción, recuperar `PROCESSING` colgadas y borrar en cascada (fila + archivos); `Clock` e id inyectables.
    - `FileStore.kt`: `FileStore` (`resolve` solo calcula la ruta; `prepareOutput` crea la carpeta), `DiskFileStore` (`filesDir/captures/` y `filesDir/audio/`, sobre `Dispatchers.IO`, escritura atómica), `FileKind` y `FileNames` (validación de nombres).
  - `settings/`: preferencias locales en DataStore Preferences (F2).
    - `BankApp.kt`: modelo `BankApp`, lista de bancas bolivianas conocidas (`KnownBankApps`, por confirmar en pruebas del MVP) y `buildBankAppList` (combinar, filtrar y ordenar).
    - `BankAppsRepository.kt`: persistencia en DataStore (`gastos_settings`, con recuperación por archivo corrupto) guardando diferencias respecto a `KnownBankApps` (`added`/`removed`), `currentEnabledPackages()` para el servicio y `resetToDefaults`.
    - `InstalledAppsProvider.kt`: consulta apps con ícono en el launcher (`PackageManagerInstalledAppsProvider`) y normalización/deduplicación pura (`normalizeInstalledApps`).
  - `recording/`: grabación del audio (F2).
    - `RecordingOutcome.kt`: resultado (`Saved`/`Cancelled`/`Failed`), `EndReason`, `FailureReason`, `RecordingEvent`, `RecordingPolicy` (qué evento guarda y cuál descarta) y `RecordingFiles` (nombre del audio).
    - `RecordingController.kt`: máquina de estados pura (`RecordingState`, `RecordingRequest`, `RecordingEnvironment`): arranque, tope de 30 s, eventos y un único resultado, con el grabador en un hilo de IO propio y el corte sin cancelación.
    - `AudioRecorder.kt`: interfaz y `MediaRecorderAudioRecorder` (AAC `.m4a`, 44,1 kHz, 64 kbps, mono; `MediaRecorder(context)` desde Android 12).
    - `AudioFocusMonitor.kt`: avisa en el hilo principal si otra app toma el audio (llamada), de mejor esfuerzo.
    - `RecordingResultHub.kt`: canal en memoria por el que la Activity entrega el resultado al flujo de captura (`setListener`, `clearListener`; el servicio quita su oyente en `onDestroy`).
    - `RecordingActivity.kt`: la actividad translúcida (`excludeFromRecents`, `noHistory`, `taskAffinity` propia); no pide el permiso de micrófono, se cierra al irse de pantalla, ignora la recreación y responde `RECORDER_BUSY` a una segunda captura.
    - `RecordingScreen.kt`, `RecordingScreenState.kt`: UI sin estado (micrófono, tiempo, "Listo", "Cancelar", "Anotado ✓", avisos).
  - `ui/home/HomeScreen.kt`: pantalla de inicio (con el engranaje a Ajustes y el acceso al diagnóstico).
  - `ui/diagnostics/DiagnosticsScreen.kt`: diagnóstico de captura: estado del servicio y lista de intentos.
  - `ui/settings/SettingsScreen.kt`: pantalla mínima de Ajustes (acceso a Bancas; se amplía en F2).
  - `ui/settings/BankAppsViewModel.kt`: combina apps instaladas, `BankAppsRepository` y filtro de búsqueda en `BankAppsUiState`, con recarga y estado de error.
  - `ui/settings/BankAppsScreen.kt`: `BankAppsRoute` (refresca al volver y limpia búsqueda al salir) y pantalla sin estado `BankAppsScreen` con confirmación para restablecer.
  - `ui/theme/Theme.kt`: `GastosTheme` (Material 3, claro/oscuro).
- `src/main/res/`: textos, colores, tema de la ventana, ícono adaptativo, reglas de respaldo (`xml/backup_rules.xml`, `xml/data_extraction_rules.xml`).
  - `xml/capture_accessibility_service.xml`: configuración del servicio (eventos, `getWindows()`, captura, `isAccessibilityTool=false`).
  - `drawable/floating_button.xml`, `drawable/ic_floating_button_glyph.xml`, `drawable/ic_settings.xml`, `drawable/ic_mic.xml`, `values/dimens.xml`: el botón flotante y los íconos de Ajustes y micrófono.
- `src/debug/res/values/strings.xml`: nombre "Gastos (debug)" para la versión de prueba.
- `src/test/`: tests JVM con Robolectric (`robolectric.properties` fija la API 35).
  - `MainActivityTest.kt`: prueba de humo de Inicio, diagnóstico y navegación a Ajustes → Bancas.
  - `capture/`: tests JVM de la lógica pura (app en pantalla, detector de bancas, texto, antirrebote, espaciado de capturas, geometría del botón, registro y errores) y de la miniatura (`ScreenshotSummaryTest`, con Robolectric).
  - `data/`: `CaptureStatusTest` (transiciones válidas e inválidas), `CaptureRepositoryTest` (Room en memoria con Robolectric: ciclo de estados, recuperación, cascada de archivos), `DiskFileStoreTest`, `FakeFileStore`.
  - `settings/`: `BankAppTest` (bancas conocidas, filtrado/orden, normalización), `BankAppsRepositoryTest` (DataStore real con persistencia, restablecimiento y detector), `PackageManagerInstalledAppsProviderTest` (Robolectric).
  - `recording/`: `RecordingControllerTest` (con `FakeAudioRecorder` y `FakeFileStore`, tiempo virtual), `RecordingPolicyTest`, `RecordingResultHubTest`, `RecordingScreenTest` y `RecordingActivityTest` (Robolectric).
  - `ui/diagnostics/DiagnosticsScreenTest.kt`: la pantalla de diagnóstico con intentos de ejemplo.
  - `ui/settings/`: `BankAppsViewModelTest` (carga, toggle, búsqueda y restablecimiento) y `BankAppsScreenTest` (Compose UI con Robolectric).

### `.github/`

- `workflows/ci.yml`: job `build` en cada PR y push a `main`.
- `workflows/release.yml`: en tags `v*` valida el tag, compila el APK firmado y lo publica en Releases: `vX.Y.Z-beta.N` como pre-release y `vX.Y.Z` como última versión (`mapping.txt` queda como artefacto). A mano (`workflow_dispatch`) firma con versión `0.0.0` y no publica.
- `dependabot.yml`, `release.yml` (categorías de las notas de versión; no confundir con el workflow), plantillas de PR e issues.

### `docs/`

- `planificacion/`: investigación inicial y plan de implementación.
- `adr/`: decisiones de arquitectura.
- `PRUEBAS-MANUALES.md`, `USO.md`, `privacidad/`.
