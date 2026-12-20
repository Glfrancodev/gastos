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
| Cambiar la pantalla de inicio o su lógica de estado | `ui/home/HomeScreen.kt`, `ui/home/HomeViewModel.kt`, `ui/home/HomeReadiness.kt`, `capture/CaptureReadiness.kt`, `settings/SetupPreferencesStore.kt` |
| Cambiar la navegación entre Inicio, categorías iniciales y Ajustes | `ui/navigation/GastosNavigation.kt`, `MainActivity.kt` |
| Cambiar las categorías iniciales (D12), el DAO o el repositorio | `data/Category.kt`, `data/CategoryDao.kt`, `data/CategoryRepository.kt`, `data/GastosMigrations.kt` |
| Cambiar la elección inicial de categorías o Ajustes → Categorías | `ui/categories/CategoryOnboardingScreen.kt`, `ui/categories/CategoryOnboardingViewModel.kt`, `ui/categories/CategoriesSettingsScreen.kt`, `ui/categories/CategoriesSettingsViewModel.kt`, `settings/SetupPreferencesStore.kt` |
| Cambiar la lista de capturas (Ajustes → Capturas), miniaturas o reproducción de audio | `ui/captures/CapturesScreen.kt`, `ui/captures/CapturesViewModel.kt`, `ui/captures/CaptureThumbnailLoader.kt`, `ui/captures/CaptureAudioPlayer.kt` |
| Cambiar qué hace el toque del botón flotante (pasos del gesto) | `capture/CaptureFlow.kt` (y su test); el servicio solo conecta Android (`CaptureAccessibilityService.kt`, `ServiceCaptureHost`) |
| Cambiar qué se guarda según banca/efectivo y el resultado de la grabación | `capture/CapturePolicy.kt` (y su test) |
| Cambiar cómo se habla con OpenAI (pedidos, timeouts, errores) | `processing/openai/HttpOpenAiClient.kt`, `processing/openai/OpenAiException.kt` (y su test) |
| Cambiar cuándo y cómo se procesan las capturas (disparadores, cola de WorkManager, reintentos, etapas, errores) | `processing/ProcessingScheduler.kt` (`ProcessingScheduler`, `ProcessingWorker`, `ProcessingKickWorker`), `processing/CaptureProcessor.kt`, `processing/CaptureStages.kt`; disparadores en `AppContainer.kt` (captura guardada), `MainActivity.kt` (abrir la app), `ui/settings/AiSettingsViewModel.kt` (key) y `ui/categories/CategoryOnboardingViewModel.kt` (categorías) |
| Cambiar qué se le pide a la IA o cómo se arman los gastos (prompt, esquema, montos bolivianos, categorías, fechas) | `processing/extraction/ExtractionPrompt.kt`, `processing/extraction/ExtractionRules.kt`, `processing/extraction/BolivianAmount.kt` (y sus tests) |
| Cambiar el OCR local (ML Kit, regla de cuándo corre, etapa y decodificación acotada) | `processing/ocr/OcrEngine.kt`, `processing/ocr/MlKitOcrEngine.kt`, `processing/ocr/OcrBitmapDecoder.kt`, `processing/ocr/OcrPolicy.kt`, `processing/ocr/CaptureOcrProcessor.kt` |
| Cambiar cómo se arman las dependencias (base, archivos, DataStore) | `AppContainer.kt` (`AppContainer`, `GastosApp`) |
| Cambiar cómo se ve o se mueve el botón flotante | `capture/FloatingButtonController.kt`, `capture/FloatingButtonGeometry.kt`, `res/drawable/floating_button.xml`, `res/values/dimens.xml` |
| Cambiar cómo se recuerda la posición del botón | `settings/ButtonPositionStore.kt` |
| Cambiar qué eventos recibe o qué puede hacer el servicio | `res/xml/capture_accessibility_service.xml` |
| Cambiar cómo se elige la app en pantalla | `capture/ForegroundAppDetector.kt` (y su test) |
| Cambiar cómo se decide si la app en pantalla es una banca | `capture/BankAppDetector.kt` (y su test) |
| Cambiar la lista de bancas conocidas o cómo se guardan | `settings/BankApp.kt`, `settings/BankAppsRepository.kt`, `settings/InstalledAppsProvider.kt` |
| Cambiar el asistente de instalación, los pasos o el chequeo de revocación automática | `ui/setup/SetupStep.kt`, `ui/setup/SetupWizardViewModel.kt`, `ui/setup/SetupWizardScreen.kt`, `ui/setup/UnusedAppRestrictionsChecker.kt`, `settings/SetupPreferencesStore.kt` |
| Cambiar qué entra en el zip de exportación, su JSON o cómo se comparte | `export/CaptureExporter.kt`, `export/ExportSharing.kt`, `res/xml/file_paths.xml`, `<provider>` en `AndroidManifest.xml` |
| Cambiar la pantalla *Ajustes → Exportar capturas* | `ui/export/ExportScreen.kt`, `ui/export/ExportViewModel.kt` |
| Cambiar Ajustes → Inteligencia artificial (key, modelos, esfuerzo, "Probar conexión") | `ui/settings/AiSettingsScreen.kt`, `ui/settings/AiSettingsSections.kt`, `ui/settings/AiSettingsViewModel.kt`, `settings/ApiKeyRepository.kt`, `settings/KeyCipher.kt`, `settings/AndroidKeystoreKeyCipher.kt`, `settings/AiSettingsStore.kt` (valores por defecto) |
| Cambiar la pantalla de Ajustes o el selector de bancas | `ui/settings/SettingsScreen.kt`, `ui/settings/BankAppsScreen.kt`, `ui/settings/BankAppsViewModel.kt` |
| Cambiar cómo se lee el texto de la pantalla | `capture/ScreenTextReader.kt` (y su test) |
| Cambiar la captura de pantalla, el antirrebote o el espaciado entre capturas | `capture/ScreenshotCapturer.kt`, `capture/TapDebouncer.kt`, `capture/ScreenshotPacer.kt` |
| Cambiar el diagnóstico avanzado (Ajustes) | `capture/CaptureDiagnostics.kt` (registro en memoria, solo bancas), `ui/diagnostics/DiagnosticsScreen.kt` |
| Cambiar colores o tema | `ui/theme/Theme.kt` (Compose) y `res/values*/colors.xml`, `res/values/themes.xml` (ventana) |
| Cambiar el ícono | `res/drawable/ic_launcher_foreground.xml`, `res/mipmap-anydpi/` |
| Cambiar qué entra en el respaldo de Android | `app/src/main/AndroidManifest.xml`, `res/xml/backup_rules.xml` (API 30), `res/xml/data_extraction_rules.xml` (API 31+) |
| Cambiar cómo se graba el audio (formato, calidad) | `recording/AudioRecorder.kt` (`MediaRecorderAudioRecorder`) |
| Cambiar qué corta una grabación y si guarda o descarta, o el tope de 30 s | `recording/RecordingPolicy` (en `RecordingOutcome.kt`), `recording/RecordingController.kt` |
| Cambiar la pantallita de grabación (textos, tamaños) | `recording/RecordingScreen.kt`, `res/values/strings.xml` (`recording_*`), `res/values/themes.xml` (`Theme.Gastos.Recording`) |
| Cambiar cómo abrir la grabación o recibir su resultado | `recording/RecordingActivity.kt` (`createIntent`), `recording/RecordingResultHub.kt`, `recording/RecordingOutcome.kt` |
| Cambiar los campos de un gasto, sus consultas o las reglas de reproceso | `data/Expense.kt`, `data/ExpenseDao.kt`, `data/ExpenseRepository.kt` (y una migración + test, ver `data/GastosMigrations.kt`) |
| Cambiar campos o estados de una captura | `data/Capture.kt`, `data/CaptureStatus.kt` (y una migración + test, ver `data/GastosMigrations.kt` y `app/schemas/`) |
| Agregar una migración de base de datos | `data/GastosDatabase.kt`, `data/GastosMigrations.kt`, `app/schemas/` (y tests `GastosDatabase*Migration*Test`) |
| Cambiar dónde o cómo se guardan imágenes y audios | `data/FileStore.kt` |
| Cambiar cómo se crean, procesan o borran las capturas | `data/CaptureRepository.kt`, `data/CaptureDao.kt` |

## Flujo principal

- **App:** `GastosApp` (aloja el `AppContainer`) → `MainActivity` → `GastosTheme` → `GastosNavigation` (pila chica con `rememberSaveable` y `BackHandler`) entre `HomeRoute` (Inicio, con estado en vivo desde `CaptureReadinessChecker` + `CaptureDiagnostics.serviceConnected`, y redirección inicial a `CategoryOnboardingRoute` mientras `SetupPreferencesStore.categoriesOnboardingCompleted` sea `false`) y `SettingsScreen` (Ajustes) → `SetupWizardRoute` (Asistente de instalación, con acceso directo a `BankAppsRoute`) / `BankAppsRoute` (Bancas) / `CategoriesSettingsRoute` (Categorías) / `CapturesRoute` (Capturas) / `AiSettingsRoute` (Inteligencia artificial) / `ExportRoute` (Exportar capturas) / `DiagnosticsRoute` (Diagnóstico avanzado).
- **Gesto de captura (F2):** el sistema conecta `CaptureAccessibilityService`, que agrega el botón (`FloatingButtonController`, en la posición de `ButtonPositionStore`) y registra su oyente en `RecordingResultHub.shared`. Los cambios de ventana solo deciden si el botón se oculta (Gastos en primer plano, pantalla bloqueada, gesto en curso). Al tocarlo: `TapDebouncer` → `CaptureFlow.onTap`:
  1. oculta el botón y toma la app en pantalla (`findForegroundApp()`, `getWindows()`);
  2. con `BankAppDetector` y las bancas de `BankAppsRepository` decide banca o efectivo;
  3. solo en una banca: `ScreenTextReader` y, tras esperar (`ScreenshotPacer`), `ScreenshotCapturer` (`takeScreenshot` → PNG en `FileStore`; el intento va a `CaptureDiagnostics`);
  4. abre `RecordingActivity` apenas se tomó la captura y espera su `RecordingOutcome` (con tope de 60 s);
  5. `CapturePolicy` decide y `CaptureRepository.create` guarda la `Capture` en `PENDING` (o se borra la imagen si fue "Cancelar"); recién ahí vuelve el botón.
  Un resultado que llega tarde se agrega a su captura o se guarda como efectivo (`attachAudioOrCreate`); el guardado del gesto (`createOrMerge`) es atómico con eso, llegue primero cuál llegue.
- **Exportar capturas (F3):** *Ajustes → Exportar capturas* (`ExportRoute`) → `ExportViewModel` lee las capturas, `CaptureExporter` arma el zip en `cacheDir/exports/` (en IO, serializado con un `Mutex`; si hay imagen sin `screenText` ni `ocrText`, corre `OcrEngine` en el celular, persiste `ocrText` con `saveOcrTextIfAbsent` para no repetirlo en futuros exports ni en el worker, reporta progreso a la UI, anota `ocrError` si falla una imagen y llama a `ocrEngine.release()` al cerrar el lote) → `ExportSharing` abre el chooser con la URI del `FileProvider`. El zip no se borra al volver: lo reemplaza la próxima exportación, lo borra `onScreenLeft` si nunca se compartió y la limpieza de más de 1 hora (`GastosApp.onCreate` y entrada a la pantalla) se encarga del resto.
- **Grabación:** `RecordingActivity` arma un `RecordingController` (máquina de estados con reloj, temporizador y grabador inyectables) sobre `MediaRecorderAudioRecorder` y `FileStore.prepareOutput(AUDIO, "<id>.m4a")`; al terminar publica un único `RecordingOutcome` (`Saved`, `Cancelled` o `Failed`).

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
- `src/main/AndroidManifest.xml`: actividad principal, `RecordingActivity`, servicio de accesibilidad, permisos `RECORD_AUDIO`, `VIBRATE` e `INTERNET`, `<queries>` de apps con ícono (`MAIN`/`LAUNCHER`, sin `QUERY_ALL_PACKAGES`); respaldo de Android apagado, con exclusiones (`backup_rules.xml`); `FileProvider` no exportado para compartir el zip.
- `src/main/kotlin/io/github/glfrancodev/gastos/`
  - `AppContainer.kt`: `AppContainer` (base, `FileStore`, `CaptureRepository`, `CategoryRepository`, `ExpenseRepository`, `OcrEngine`, `CaptureOcrProcessor`, `CaptureExporter`, DataStore, `BankAppsRepository`, `ButtonPositionStore`, `SetupPreferencesStore`, `ApiKeyRepository`, `AiSettingsStore`, un solo `OkHttpClient` y el `OpenAiClient`, `InstalledAppsProvider`, `AppLabelResolver`, `CaptureReadinessChecker` y `UnusedAppRestrictionsChecker`, creados al primer uso, uno por proceso), `GastosApp` (la `Application` que lo aloja y, al arrancar, borra en segundo plano los zips de `cacheDir/exports/` con más de 1 hora) y `Context.appContainer`.
  - `MainActivity.kt`: actividad principal (la grabación vive en `RecordingActivity`); aloja `GastosTheme` y `GastosNavigation`.
  - `capture/`: servicio de accesibilidad, botón flotante y el gesto de captura (ADR 0002).
    - `BankAppDetector.kt`: regla pura que decide si el paquete en primer plano es una banca configurada (devuelve `bankAppId` o `null`).
    - `CaptureAccessibilityService.kt`: arma el botón (y guarda su posición), marca en `SetupPreferencesStore` que el servicio estuvo activo, lo oculta o muestra según la pantalla, conecta el `RecordingResultHub` y le da a `CaptureFlow` las piezas de Android (`ServiceCaptureHost`: app en pantalla, bancas, captura en PNG, abrir la grabación, ocultar el botón).
    - `CaptureFlow.kt`: el gesto completo (toque → banca o efectivo → texto y captura → grabación → guardado), uno a la vez, con tope de espera y rescate de resultados tardíos; interfaces `CaptureHost` y `ScreenSnapshot`.
    - `CapturePolicy.kt`: regla pura de qué se guarda (`TapContext` → `CaptureDecision.Save`/`Discard`) según banca/efectivo y el `RecordingOutcome`.
    - `CaptureReadiness.kt`: consulta en vivo el servicio de accesibilidad (`AccessibilityManager` y `Settings.Secure`, con matching puro de `ComponentName`) y el permiso de micrófono (`CaptureReadinessChecker`, `AndroidCaptureReadinessChecker`).
    - `FloatingButtonController.kt`: la superposición (`TYPE_ACCESSIBILITY_OVERLAY`): toque o arrastre, borde, opacidad, motivos para ocultarse y aviso de la nueva posición (`onMoved`).
    - `FloatingButtonGeometry.kt`: cuentas puras del botón (touch slop, pegarse al borde).
    - `ForegroundAppDetector.kt`: regla pura para elegir la app en primer plano y su adaptador sobre `getWindows()`.
    - `ScreenTextReader.kt`: texto de la ventana (texto + descripción, sin contraseñas, con topes).
    - `ScreenshotCapturer.kt`: `takeScreenshot` (con aviso `onTaken` y versión `awaitCapture` con corrutinas), copia del buffer en un hilo propio y clasificación de errores (`ScreenshotError`).
    - `TapDebouncer.kt`: antirrebote de ≥ 1 s desde el toque.
    - `ScreenshotPacer.kt`: espacia las llamadas a `takeScreenshot` según el intervalo mínimo del sistema (1 s en Android 11).
    - `CaptureDiagnostics.kt`: registro **en memoria** de los últimos 10 intentos sobre bancas configuradas (diagnóstico avanzado), con miniatura y "% negro".
  - `data/`: base de datos y archivos de las capturas y categorías (F2–F4).
    - `Capture.kt`: entidad de Room con todos los campos (incluidos `ocrText`, `transcriptText` y `processingStartedAt`) y los cambios de estado puros (`startProcessing`, `complete`, `fail`, `requeue` para el reproceso manual y `releaseToPending` para worker y recuperación).
    - `CaptureStatus.kt`: estados `PENDING`/`PROCESSING`/`DONE`/`FAILED`, transiciones permitidas y `InvalidCaptureTransitionException`.
    - `Category.kt`: entidad `Category` (`id`, `name`, `enabled`, `sortOrder`; `OTHER_ID = "otros"`, `isFixed`) y `DefaultCategories` (las 7 categorías sugeridas de D12 para `onCreate` en instalaciones nuevas, con `seedInto` usando `INSERT OR IGNORE`).
    - `CategoryDao.kt`, `CategoryRepository.kt`: consultas (`observeAll`, `getEnabled`) y `setEnabled` sin borrado; la protección de `"otros"` vive en el `UPDATE` del DAO y en el repositorio.
    - `Expense.kt`: entidad `Expense` (`amountCents` en centavos `Long`, `occurredAt` en epoch ms con zona `Capture.ZONE`, FK a `captures` con `CASCADE` y FK a `categories`, `editedByUser`, `confidence`) y `PaymentMethod` (`QR`, `CASH`).
    - `ExpenseDao.kt`, `ExpenseRepository.kt`: DAO (con `ExpenseWithCategory` para la lista), `observeAll`/`observeByCapture`, `edit` (marca `editedByUser`), `delete` (ambos marcan `Capture.expensesModifiedByUser`), `hasUserChanges` y `completeWithExpenses` (guarda los gastos y pasa la captura a `DONE` en una transacción; no inserta en capturas marcadas salvo reproceso manual confirmado; lo usa el worker de la tarea 7); `ExpenseDraft`, `ExpenseEdit` y `CompleteWithExpensesResult`.
    - `CaptureDao.kt`, `GastosDatabase.kt`: DAO y base (versión 3, esquema exportado `1.json`, `2.json` y `3.json`; registra `GastosMigrations.ALL`, siembra D12 en instalaciones nuevas con `seedCategoriesCallback` en `onCreate` y rechaza configuraciones destructivas en `init`).
    - `GastosMigrations.kt`: lista ordenada `ALL` de migraciones manuales (`MIGRATION_1_2` crea `categories` y siembra D12 con SQL literal congelado, independiente de `DefaultCategories`; `MIGRATION_2_3` crea `expenses` con sus FK e índices, SQL congelado igual a `3.json`), pasos para subir de versión y criterio entre `@AutoMigration` y `Migration` manual.
    - `CaptureRepository.kt`: crear (con el momento del toque), guardar el gesto y el audio tardío de forma atómica (`createOrMerge`, `attachAudioOrCreate`), pasar de estado (transacciones), guardar OCR/transcripción (`saveOcrText`, `saveOcrTextWhileProcessing` con resultado tipado y `saveOcrTextIfAbsent` condicional para el export), recuperar `PROCESSING` colgadas y borrar en cascada (fila + archivos); `Clock` e id inyectables.
    - `FileStore.kt`: `FileStore` (`resolve` solo calcula la ruta; `prepareOutput` crea la carpeta), `DiskFileStore` (`filesDir/captures/` y `filesDir/audio/`, sobre `Dispatchers.IO`, escritura atómica), `FileKind` y `FileNames` (validación de nombres).
  - `settings/`: preferencias locales en DataStore Preferences (F2).
    - `BankApp.kt`: modelo `BankApp`, lista de bancas bolivianas conocidas (`KnownBankApps`, por confirmar en pruebas del MVP) y `buildBankAppList` (combinar, filtrar y ordenar).
    - `BankAppsRepository.kt`: persistencia en DataStore (`gastos_settings`, con recuperación por archivo corrupto) guardando diferencias respecto a `KnownBankApps` (`added`/`removed`), `currentEnabledPackages()` para el servicio y `resetToDefaults`.
    - `ButtonPositionStore.kt`: posición del botón flotante en el mismo DataStore.
    - `SetupPreferencesStore.kt`: guarda en el mismo DataStore si el permiso de micrófono fue rechazado (`microphoneDenied`), si el servicio de accesibilidad estuvo activo alguna vez (`accessibilityWasEverEnabled`) para distinguir "nunca configurado" de "se apagó" y si la usuaria completó la elección inicial de categorías (`categoriesOnboardingCompleted`).
    - `InstalledAppsProvider.kt`: consulta apps con ícono en el launcher (`PackageManagerInstalledAppsProvider`: `loadLauncherApps` con etiquetas y `loadLauncherPackages` liviano solo con paquetes) y normalización/deduplicación pura (`normalizeInstalledApps`).
    - `AppLabelResolver.kt`: resuelve el nombre visible de un único paquete en `Dispatchers.IO` (`PackageManagerAppLabelResolver`), usado por *Ajustes → Capturas* para no escanear todas las apps.
    - `KeyCipher.kt`, `AndroidKeystoreKeyCipher.kt`: interfaz de cifrado y su implementación real (AES-256-GCM con clave en `AndroidKeyStore`, formato `v1:` + Base64 de IV + ciphertext; relanza toda falla del proveedor como `GeneralSecurityException` y recrea la clave si quedó inválida). No usa `security-crypto` (deprecado).
    - `ApiKeyRepository.kt`: guarda la API key cifrada en el DataStore; `apiKey()` (el `apiKeyProvider` del cliente), `save`, `clear` y `status` (`ApiKeyStatus`: hay key y últimos 4). Si no descifra, es "sin key"; `save` y `clear` devuelven `false` si falla el DataStore.
    - `AiSettingsStore.kt`: `AiSettings` (modelo de extracción, de transcripción y esfuerzo, con los valores por defecto y su fuente en el KDoc) y su persistencia; el worker de F4 lee `settings.first()`.
  - `recording/`: grabación del audio (F2).
    - `RecordingOutcome.kt`: resultado (`Saved`/`Cancelled`/`Failed`), `EndReason`, `FailureReason`, `RecordingEvent`, `RecordingPolicy` (qué evento guarda y cuál descarta) y `RecordingFiles` (nombre del audio).
    - `RecordingController.kt`: máquina de estados pura (`RecordingState`, `RecordingRequest`, `RecordingEnvironment`): arranque, tope de 30 s, eventos y un único resultado, con el grabador en un hilo de IO propio y el corte sin cancelación.
    - `AudioRecorder.kt`: interfaz y `MediaRecorderAudioRecorder` (AAC `.m4a`, 44,1 kHz, 64 kbps, mono; `MediaRecorder(context)` desde Android 12).
    - `AudioFocusMonitor.kt`: avisa en el hilo principal si otra app toma el audio (llamada), de mejor esfuerzo.
    - `RecordingResultHub.kt`: canal en memoria por el que la Activity entrega el resultado al flujo de captura (`setListener`, `clearListener`; el servicio quita su oyente en `onDestroy`).
    - `RecordingActivity.kt`: la actividad translúcida (`excludeFromRecents`, `noHistory`, `taskAffinity` propia); no pide el permiso de micrófono, se cierra al irse de pantalla, ignora la recreación y responde `RECORDER_BUSY` a una segunda captura.
    - `RecordingScreen.kt`, `RecordingScreenState.kt`: UI sin estado (micrófono, tiempo, "Listo", "Cancelar", "Anotado ✓", avisos).
  - `processing/`: procesamiento de capturas (F4).
    - `ProcessingScheduler.kt`: `ProcessingTrigger` (lo que reciben las pantallas), `ProcessingScheduler` (única cola de WorkManager `capture-processing` con red, backoff exponencial y `APPEND_OR_REPLACE`; respaldo diario `capture-processing-daily` que solo la vuelve a encolar), `ProcessingWorker` y `ProcessingKickWorker`.
    - `CaptureProcessor.kt`: una corrida: recupera las colgadas, se frena sin key o sin categorías (`BatchResult.Blocked`), espera 2 minutos a las capturas recién hechas (audio tardío) y aplica la política de errores (intentos devueltos por problemas de la cuenta, corte de la corrida por red o servidor, `FAILED` a los 5 intentos o ante errores definitivos, cancelación que devuelve la captura a `PENDING`). `ProcessingSettings` es lo que lee de los ajustes.
    - `CaptureStages.kt`: las etapas reanudables de una captura (OCR local, transcripción guardada apenas vuelve, extracción y guardado atómico), con respaldo a la otra fuente si una es ilegible.
  - `processing/ocr/`: OCR local con ML Kit empaquetado (F4, ADR 0003). La imagen nunca sale del celular.
    - `OcrEngine.kt`: interfaz `OcrEngine` (`recognize` + `release` por lote), resultado `OcrResult` (`Success`/`Failure`) y errores tipados `OcrError` (`code` sin datos personales y `retryable`).
    - `OcrPolicy.kt`: regla pura (`OcrPolicy`, `OcrDecision`, `OcrSkipReason` incluyendo `NOT_PROCESSING` y `CAPTURE_DELETED`): corre solo cuando hay `screenshotFile`, `screenText` está ausente o en blanco y `ocrText` es `null`.
    - `OcrBitmapDecoder.kt`: decodificación en dos pasadas (`inJustDecodeBounds` + `inSampleSize` por potencias de 2, tope 5 MP y 3200 px para mantener 1:1 en 1080p y QHD+ 1440×3200).
    - `MlKitOcrEngine.kt`: implementación real con `com.google.mlkit:text-recognition` (modelo latino empaquetado, inicialización perezosa, `Mutex` que serializa reconocimientos hasta el callback nativo incluso tras cancelación, `release()` por lote para no dejar el pipeline residente y reciclado garantizado del `Bitmap`); `MlKitBitmapTextRecognizer` + `mapMlKitTask`.
    - `CaptureOcrProcessor.kt`: etapa 1 reanudable para el worker: aplica `OcrPolicy`, valida `PROCESSING`, pasa el archivo local al `OcrEngine` y guarda `ocrText` de forma atómica con `CaptureRepository.saveOcrTextWhileProcessing` (distingue `CAPTURE_DELETED` de `NOT_PROCESSING` devolviendo el estado real releído y propaga errores de base cerrada); ante fallo de OCR devuelve `CaptureOcrOutcome.Failed` sin tocar el estado.
  - `processing/extraction/`: prompt, esquema y reglas locales de la extracción (F4). Sin APIs de Android, para que lo reuse el arnés JVM.
    - `ExtractionPrompt.kt`: arma el `ExtractionRequest` (instrucciones con las categorías habilitadas más "Otros", datos delimitados, texto del comprobante `screenText` u `ocrText` y transcripción recortados, esquema estricto `gastos_items` con `receiptAmount`/`spokenAmount` como texto); `hasContent` y `usableCategories`.
    - `ExtractionRules.kt`: convierte la salida del modelo en `ExtractionOutcome` (`ExpenseDraft` + ítems descartados): el monto del comprobante gana si figura en el texto, categoría fuera de lista → "Otros", medio y banca desde la captura, confianza 0–1, fecha dentro de 31 días, tope de 10 ítems; `MalformedExtractionException` si falta `items`.
    - `BolivianAmount.kt`: montos bolivianos de texto a centavos (`1.250,00`, `1,250.00`, `Bs`, `25.-`…), sin adivinar los ambiguos; `findAllCents` para verificar contra el comprobante (solo números con 2 decimales, con `.-` o junto a `Bs`/`BOB`; sin fechas, horas, referencias ni dólares).
  - `processing/openai/`: cliente de OpenAI (F4). Sin APIs de Android, para que lo reuse el arnés JVM.
    - `OpenAiClient.kt`: interfaz con `transcribe` (`/v1/audio/transcriptions`) y `extract` (`/v1/responses`, `json_schema` estricto), sus pedidos `TranscriptionRequest` (con `language` o `languages[]` según el modelo: `withLanguageHint`) y `ExtractionRequest` (el esquema lo pone quien lo usa) y sus resultados con `TokenUsage` (`TranscriptionResult`, `ExtractionResult`).
    - `HttpOpenAiClient.kt`: implementación con OkHttp y kotlinx.serialization; la API key llega por `suspend () -> String?` (se recorta y se valida ASCII imprimible) y solo va en `Authorization`; `Retry-After` en segundos o fecha, con `Clock` inyectable; timeouts en `OpenAiTimeouts`; no reintenta ni loguea.
    - `OpenAiException.kt`: errores tipados con `retryable` y `code` (key inválida, cuota, límite con `Retry-After`, 5xx, timeout, red, JSON inválido, rechazo, incompleta…) para que decida el worker.
  - `export/`: exportar capturas (F3, para el autor).
    - `CaptureExporter.kt`: arma en streaming (`ZipOutputStream` sobre `FileOutputStream`, copia por buffer, cancelable, en IO) el zip `cacheDir/exports/gastos-capturas-<fecha>.zip` con `captures.json` (`formatVersion`, `exportedAt`, todas las columnas de `Capture`, `missingFiles` y `ocrError` opcional cuando falla el OCR, con `org.json` del SDK), `screenshots/` y `audio/`; si recibe `OcrEngine`, calcula `ocrText` localmente para las capturas con imagen sin `screenText` ni `ocrText`, lo persiste vía `persistOcrText`, avisa progreso (`onOcrProgress`) y libera el motor (`release()`) al terminar el lote; omite y anota los archivos que faltan, borra el zip parcial si falla o se cancela y `clearTemporaries(olderThan)` limpia la carpeta (todo o solo lo más viejo que un plazo), `delete(zip)` borra uno y las tres operaciones van bajo un `Mutex`. `ExportResult` incluye `ocrFailureCount`.
    - `ExportSharing.kt`: `FileProvider` (`uriFor`) y el chooser de `ACTION_SEND` (`application/zip`, `FLAG_GRANT_READ_URI_PERMISSION`).
  - `ui/categories/`: elección inicial de categorías (usuaria principal) y *Ajustes → Categorías*.
    - `CategoryOnboardingViewModel.kt`: observa `CategoryRepository.observeAll()`, persiste cambios sin borrar ni deshabilitar "Otros" y, al confirmar con "Listo", marca `SetupPreferencesStore.categoriesOnboardingCompleted` bajo `Mutex`.
    - `CategoryOnboardingScreen.kt`: `CategoryOnboardingRoute` y pantalla sin estado `CategoryOnboardingScreen` (lista grande con D12 premarcadas, filas ≥ 64 dp, "Otros" fija y botón único "Listo" ≥ 64 dp).
    - `CategoriesSettingsViewModel.kt`: observa todas las categorías y su conteo de activas, y habilita/deshabilita sin borrar ni deshabilitar "Otros".
    - `CategoriesSettingsScreen.kt`: `CategoriesSettingsRoute` y pantalla sin estado `CategoriesSettingsScreen` con interruptores, aviso de que los gastos anteriores conservan su categoría y botón "Volver" ≥ 48 dp.
  - `ui/captures/`: pantalla *Ajustes → Capturas*.
    - `CapturesScreen.kt`: `CapturesRoute` (detiene el audio al salir y en `ON_STOP`) y pantalla sin estado `CapturesScreen` (hora en `America/La_Paz`, banca o "Efectivo", miniatura, reproducción de audio, estado, borrado con confirmación y estado vacío).
    - `CapturesViewModel.kt`: observa `CaptureRepository.observeAll()`, resuelve una sola vez por paquete los nombres de bancas con `AppLabelResolver`, maneja la reproducción de un solo audio y el borrado en cascada, más funciones puras de formato y origen.
    - `CaptureThumbnailLoader.kt`: decodifica miniaturas en `Dispatchers.IO` en dos pasadas (`inJustDecodeBounds` + `inSampleSize` + `RGB_565`) sin cargar la imagen completa en RAM, con `LruCache` acotado por bytes (4 MiB), `peekThumbnail` síncrono y manejo seguro de `OutOfMemoryError`.
    - `CaptureAudioPlayer.kt`: interfaz `CaptureAudioPlayer` y `MediaPlayerCaptureAudioPlayer` (se libera al terminar, al cambiar de audio o al salir).
  - `ui/export/`: pantalla *Ajustes → Exportar capturas*.
    - `ExportScreen.kt`: `ExportRoute` (abre el selector de "Compartir", libera el botón en `ON_RESUME` y cancela/descarta al salir de la pantalla sin rotar) y pantalla sin estado `ExportScreen` (cantidad, aviso de datos personales sin cifrar, botón ≥ 48 dp, progreso, error y lista vacía).
    - `ExportViewModel.kt`: `ExportPhase` (`Idle`, `Exporting`, `ReadyToShare`, `Sharing`, `Failed`) y `ExportUiState`; arma el zip con `CaptureExporter` y cancela o descarta al salir de la pantalla.
  - `ui/diagnostics/DiagnosticsScreen.kt`: diagnóstico avanzado: estado del servicio y lista de intentos sobre bancas.
  - `ui/home/`: pantalla de Inicio.
    - `HomeReadiness.kt`: regla pura que traduce el estado de accesibilidad, conexión en vivo del servicio (`serviceConnected`), período de gracia, micrófono y si el servicio estuvo activo alguna vez a `Loading`, "Todo listo ✓", aviso de servicio apagado (`ServiceTurnedOff`) o qué falta configurar (`NeedsAttention`) con su acción principal única.
    - `HomeViewModel.kt`: arranca en `Loading` hasta leer `SetupPreferencesStore` (sin parpadeo), señala `needsCategoriesOnboarding` mientras `categoriesOnboardingCompleted` sea `false`, combina `CaptureReadinessChecker` (refrescado en `ON_RESUME`) y `CaptureDiagnostics.serviceConnected`, y dispara `ServiceTurnedOff` si el servicio figura habilitado sin conectar tras 3 s de gracia.
    - `HomeScreen.kt`: `HomeRoute` (redirige a categorías iniciales si falta el onboarding y abre Ajustes de Android con respaldo seguro según lo que falte) y pantalla sin estado `HomeScreen` (sin avisos en `Loading`, engranaje a Ajustes y aviso "El botón se apagó").
  - `ui/navigation/GastosNavigation.kt`: navegación completa Inicio / elección inicial de categorías / Ajustes (Asistente de instalación, Bancas, Categorías, Capturas, Inteligencia artificial, Exportar capturas, Diagnóstico avanzado) con pila guardada en `rememberSaveable` y `BackHandler`.
  - `ui/settings/SettingsScreen.kt`: pantalla de Ajustes con accesos directos a Asistente de instalación, Bancas, Categorías, Capturas, Inteligencia artificial, Exportar capturas y Diagnóstico avanzado.
  - `ui/settings/AiSettingsViewModel.kt`: estado de Ajustes → IA (key, modelos, esfuerzo) y "Probar conexión": un `extract` mínimo con texto fijo; traduce cada `OpenAiException` a un `ConnectionFailure`.
  - `ui/settings/AiSettingsScreen.kt`, `AiSettingsSections.kt`: `AiSettingsRoute` y pantalla sin estado; campo de key de tipo contraseña que se vacía al guardar, modelos con sugerencias, chips de esfuerzo, botones de 48 dp o más.
  - `ui/settings/BankAppsViewModel.kt`: combina apps instaladas, `BankAppsRepository` y filtro de búsqueda en `BankAppsUiState`, con recarga y estado de error.
  - `ui/settings/BankAppsScreen.kt`: `BankAppsRoute` (refresca al volver y limpia búsqueda al salir) y pantalla sin estado `BankAppsScreen` con confirmación para restablecer.
  - `ui/setup/`: asistente de instalación paso a paso (con pasos por fabricante para Samsung y Tecno/Infinix/itel con HiOS/XOS).
    - `SetupStep.kt`: modelo de pasos (`SetupStep`, `SetupStepId`, `SetupStepStatus`, `SetupStepAction`, `SetupStepDetail`), regla pura de denegación permanente de micrófono (`evaluateMicrophonePermissionState`), detección de fabricantes Transsion (`isTranssionManufacturer`) y armado puro de la lista de pasos (`buildSetupSteps`).
    - `SetupStepCopy.kt`: resolución de textos y etiquetas por paso (`resolveSetupStepCopy`).
    - `SetupIntents.kt`: despacho de acciones e intents seguros de Ajustes de Android (`dispatchSetupStepAction`, sin `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`).
    - `UnusedAppRestrictionsChecker.kt`: mapeo puro de `UnusedAppRestrictionsConstants` (`mapUnusedAppRestrictionsStatus`), consulta en vivo con `PackageManagerCompat.getUnusedAppRestrictionsStatus` e intents con `IntentCompat.createManageUnusedAppRestrictionsIntent` y respaldo a Info de la app.
    - `SetupWizardViewModel.kt`: combina accesibilidad, micrófono, `SetupPreferencesStore`, revocación automática y cantidad de bancas instaladas marcadas, refrescando en `ON_RESUME`.
    - `SetupWizardScreen.kt`: `SetupWizardRoute` (launchers `RequestPermission` y `StartActivityForResult` y refresco en `ON_RESUME`) y pantalla sin estado `SetupWizardScreen` con previews.
  - `ui/theme/Theme.kt`: `GastosTheme` (Material 3, claro/oscuro).
- `src/main/res/`: textos, colores, tema de la ventana, ícono adaptativo, reglas de respaldo (`xml/backup_rules.xml`, `xml/data_extraction_rules.xml`) y rutas del `FileProvider` (`xml/file_paths.xml`, solo `cacheDir/exports/`).
  - `xml/capture_accessibility_service.xml`: configuración del servicio (eventos, `getWindows()`, captura, `isAccessibilityTool=false`).
  - `drawable/floating_button.xml`, `drawable/ic_floating_button_glyph.xml`, `drawable/ic_settings.xml`, `drawable/ic_mic.xml`, `values/dimens.xml`: el botón flotante y los íconos de Ajustes y micrófono.
- `src/debug/res/values/strings.xml`: nombre "Gastos (debug)" para la versión de prueba.
- `src/test/`: tests JVM con Robolectric (`robolectric.properties` fija la API 35).
  - `MainActivityTest.kt`: prueba de humo de la redirección inicial a categorías, Inicio (con estado en vivo) y navegación a Ajustes → Asistente / Bancas / Categorías / Capturas / Inteligencia artificial / Exportar capturas / Diagnóstico avanzado (incluida recreación de Activity).
  - `capture/`: `CaptureFlowTest` (el gesto con un `CaptureHost` falso, Room en memoria y tiempo virtual: banca, efectivo, cancelar, sin micrófono, captura fallida o lenta, errores al leer la pantalla o al guardar, tope de espera, resultados tardíos y cierre del servicio), `CapturePolicyTest`, `CaptureReadinessTest` (matching puro de `ComponentName` y `AndroidCaptureReadinessChecker` con Robolectric), tests JVM de la lógica pura (app en pantalla, detector de bancas, texto, antirrebote, espaciado de capturas, geometría del botón, registro y errores) y de la miniatura (`ScreenshotSummaryTest`, con Robolectric).
  - `data/`: `CaptureStatusTest` (transiciones válidas e inválidas), `CaptureRepositoryTest` (Room en memoria con Robolectric: ciclo de estados, recuperación, cascada de archivos, momento del toque, `createOrMerge` y `attachAudioOrCreate` en los dos órdenes), `CategoryRepositoryTest` (siembra D12, habilitadas, deshabilitar sin borrar y protección de "Otros"), `ExpenseRepositoryTest` (insertar, editar, borrar, observar, cierre atómico con estado, capturas marcadas (no duplica ni resucita), reproceso manual confirmado, rollback, FK de categoría, monto exacto y cascada al borrar la captura con sus archivos), `GastosDatabaseMigrationTest` (`MigrationTestHelper` en Robolectric: migración 2→3 con capturas y categorías preservadas y tabla `expenses` operativa, migración 1→2 con capturas preservadas y categorías D12 sembradas, instalación nueva con siembra sin duplicados, rechazo de migraciones destructivas en `init`, cadena completa `1..VERSION` sin huecos ni duplicados y `IllegalStateException` sin pérdida de filas ante downgrade sin migración), `GastosDatabaseAllMigrationsTest` (plantilla parametrizada de `1..VERSION` con siembra y expectativas para v1, v2 y v3), `DiskFileStoreTest`, `FakeFileStore`.
  - `settings/`: `ApiKeyRepositoryTest` (con `FakeKeyCipher`: guardar, leer, borrar, descifrado fallido, últimos 4), `AiSettingsStoreTest` (valores por defecto), `ButtonPositionStoreTest`, `SetupPreferencesStoreTest` (micrófono, accesibilidad y marca de onboarding de categorías tras actualizar desde F3), `BankAppTest` (bancas conocidas, filtrado/orden, normalización), `BankAppsRepositoryTest` (DataStore real con persistencia, restablecimiento y detector), `PackageManagerInstalledAppsProviderTest` y `PackageManagerAppLabelResolverTest` (Robolectric).
  - `recording/`: `RecordingControllerTest` (con `FakeAudioRecorder` y `FakeFileStore`, tiempo virtual), `RecordingPolicyTest`, `RecordingResultHubTest`, `RecordingScreenTest` y `RecordingActivityTest` (Robolectric).
  - `ui/categories/`: `CategoryOnboardingViewModelTest` (carga, toggles rápidos en FIFO antes de confirmar, protección de "Otros", confirmación y recuperación ante error de SQLite o DataStore), `CategoryOnboardingScreenTest` (Compose UI: filas y botón "Listo" ≥ 64 dp, "Otros" fija con indicador "✓ Siempre activa" y semántica), `CategoriesSettingsViewModelTest` y `CategoriesSettingsScreenTest` (Compose UI: interruptores, conteo, "Otros" fija y botón "Volver" ≥ 48 dp).
  - `ui/navigation/`: `GastosNavigationTest` (guarda `onboardingCompletedInSession` ante estado viejo y Back en la pantalla inicial de categorías).
  - `ui/captures/`: `CapturesViewModelTest` (formato `America/La_Paz`, origen banca/efectivo, Room en memoria, reproducción y borrado en cascada), `CapturesScreenTest` (Compose UI con Robolectric), `CaptureThumbnailLoaderTest` (`calculateInSampleSize` y decodificación reducida de PNG) y `MediaPlayerCaptureAudioPlayerTest`.
  - `export/`: `CaptureExporterTest` (contenido del zip y JSON con todos los campos, cálculo local y persistencia de `ocrText` sin repetir OCR en el segundo export, progreso, `ocrError` opcional + `ocrFailureCount`, liberación de `OcrEngine`, cancelación durante OCR, archivo faltante, nombres inválidos, borrado del parcial por falla y por cancelación, limpieza de la carpeta) y `ExportSharingTest` (el `FileProvider` resuelve la URI y rechaza lo que está fuera de `exports/`, y el intent del chooser).
  - `processing/ocr/`: `OcrPolicyTest` (regla pura de cuándo corre el OCR), `OcrBitmapDecoderTest` (cálculo de `inSampleSize` con tope 5 MP / 3200 px y decodificación acotada de PNG generados), `MlKitOcrEngineTest` (Robolectric: decodificación acotada, reciclado de `Bitmap`, mapeo de `Task` con `Tasks.forResult`/`forException`/`forCanceled`, mapeo de errores, serialización por `Mutex` tras cancelación, `release()` por lote y `close`), `CaptureOcrProcessorTest` (Room en memoria + `DiskFileStore` + `FakeOcrEngine`: guardado atómico, reanudación, reintento tras falla, cancelación, distinción `CAPTURE_DELETED` vs `NOT_PROCESSING` con estado releído, propagación de base cerrada y aislamiento local de imágenes) y `FakeOcrEngine` (reutilizable en el worker).
  - `processing/`: `CaptureProcessorTest` (Room en memoria + `FakeOpenAiClient` + `FakeOcrEngine`: sin key o sin categorías no toca nada, comprobante, efectivo con transcripción, OCR local, audio en silencio, espera de capturas recientes, recuperación de colgadas, errores de cuenta con intento devuelto, red que corta la corrida, límite de velocidad, errores pasajeros y definitivos, tope de 5 intentos, salida sin `items`, audio que falta, OCR que falla, gastos corregidos por la usuaria, cancelación y captura borrada) y `ProcessingSchedulerTest` (WorkManager de prueba: cola única con red, pedido encadenado, respaldo diario único y que solo encola, y el worker real sin key termina sin reintentar).
  - `processing/extraction/`: `BolivianAmountTest` (formatos con coma y punto, miles sin decimales, marcas de moneda, separadores de miles especiales, inválidos y ambiguos —ceros a la izquierda, espacios, guion de débito, `$`—, tope y `findAllCents` con ruido de comprobante), `ExtractionPromptTest` (esquema estricto con nulables y `enum` no vacío, categorías usables, pedido sin identificadores de banca, app ni archivos, delimitadores neutralizados, entrada con OCR, recortes y `hasContent`) y `ExtractionRulesTest` (prioridad del monto verificado, fecha u operación que no verifican, monto sin verificar con confianza bajada, sin comprobante o sin audio, varios ítems, "Otros", medio y banca, fechas en La Paz cerca de medianoche UTC y antes de 1970, confianza, recortes sin partir emojis, tope de ítems y salida malformada).
  - `processing/openai/`: `HttpOpenAiClientTest` (MockWebServer: pedido y encabezados, multipart, `json_schema` estricto, parseo, 401/403, 429 con y sin `Retry-After`, `insufficient_quota`, 5xx, timeout, red, JSON inválido, rechazo, incompleta, topes de gasto, key con caracteres inválidos, `callTimeout`, cancelación y `usage`) y `FakeOpenAiClient` con `FakeOpenAiClientTest` (respuestas programables, `usage = null` por defecto y registro de llamadas, para el worker).
  - `ui/export/`: `ExportViewModelTest` (Room en memoria: conteo, ciclo exportar → compartir → borrar, falla y reintento, archivos omitidos) y `ExportScreenTest` (Compose UI).
  - `ui/diagnostics/DiagnosticsScreenTest.kt`: la pantalla de diagnóstico con intentos de ejemplo.
  - `ui/home/`: `HomeReadinessTest` (regla pura: listo, nunca configurado, servicio apagado y gracia vencida), `HomeViewModelTest` (`Loading` inicial, refresco, `serviceConnected`, período de gracia con tiempo virtual y aviso de servicio apagado) y `HomeScreenTest` (Compose UI, estado `Loading`, aviso de servicio apagado con botón ≥ 64 dp y respaldos de intents en Robolectric).
  - `ui/settings/`: `AiSettingsViewModelTest` (key, estados de "Probar conexión" por cada error), `AiSettingsScreenTest` (campo de contraseña, botones de 48 dp, key no visible), `BankAppsViewModelTest` (carga, toggle, búsqueda y restablecimiento) y `BankAppsScreenTest` (Compose UI con Robolectric).
  - `ui/setup/`: `SetupStepTest` (regla de denegación permanente de micrófono, orden de pasos y filtro por fabricante Samsung, Tecno/Infinix/itel/Transsion y otros), `UnusedAppRestrictionsCheckerTest` (mapeo de `UnusedAppRestrictionsConstants` y chequeo en Robolectric), `SetupIntentsTest` (respaldos ante `UnsupportedOperationException`, `ActivityNotFoundException` y `SecurityException`), `SetupWizardViewModelTest` (estado en vivo, flujo de rechazos/concesión/revocación de micrófono, revocación automática y contador de bancas sin `loadLabel`) y `SetupWizardScreenTest` (Compose UI del asistente con pasos Samsung/HiOS y accesos directos de Ajustes en Robolectric).

### `.github/`

- `workflows/ci.yml`: job `build` en cada PR y push a `main`.
- `workflows/release.yml`: en tags `v*` valida el tag, compila el APK firmado y lo publica en Releases: `vX.Y.Z-beta.N` como pre-release y `vX.Y.Z` como última versión (`mapping.txt` queda como artefacto). A mano (`workflow_dispatch`) firma con versión `0.0.0` y no publica.
- `dependabot.yml`, `release.yml` (categorías de las notas de versión; no confundir con el workflow), plantillas de PR e issues.

### `docs/`

- `planificacion/`: investigación inicial y plan de implementación.
- `adr/`: decisiones de arquitectura.
- `PRUEBAS-MANUALES.md`, `USO.md`, `privacidad/`.
