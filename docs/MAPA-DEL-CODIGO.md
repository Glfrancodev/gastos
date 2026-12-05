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
| Cambiar colores o tema | `ui/theme/Theme.kt` (Compose) y `res/values*/colors.xml`, `res/values/themes.xml` (ventana) |
| Cambiar el ícono | `res/drawable/ic_launcher_foreground.xml`, `res/mipmap-anydpi/` |
| Cambiar qué entra en el respaldo de Android | `app/src/main/AndroidManifest.xml`, `res/xml/data_extraction_rules.xml` |

## Flujo principal

Hoy la app solo abre la pantalla de inicio: `MainActivity` → `GastosTheme` → `HomeScreen`. El flujo de captura (botón → captura → audio → guardado) llega en F1–F2; ver el [plan, sección 3](planificacion/PLAN-IMPLEMENTACION.md#3-arquitectura).

## Archivo por archivo

### Raíz

- `AGENTS.md`: reglas para los agentes de IA (Claude, Gemini, Codex); `CLAUDE.md` y `GEMINI.md` solo lo importan.
- `settings.gradle.kts`: repositorios y módulos (solo `:app`).
- `build.gradle.kts`: plugins compartidos, Spotless + ktlint (con reglas de Compose) y detekt.
- `buildSrc/`: código que usan los scripts de Gradle, con sus propios tests (`./gradlew -p buildSrc test`; el CI y el release los corren).
  - `settings.gradle.kts`: le declara el catálogo de versiones, porque buildSrc no hereda el de la raíz.
  - `src/main/kotlin/io/github/glfrancodev/gastos/buildlogic/AppVersion.kt`: `versionCode` a partir de la versión (`MAJOR·10000 + MINOR·100 + PATCH`).
  - `src/test/kotlin/io/github/glfrancodev/gastos/buildlogic/AppVersionTest.kt`: tests de `AppVersion`.
- `gradle.properties`: memoria de Gradle, caché, configuration cache.
- `gradle/libs.versions.toml`: catálogo de versiones (misma combinación de toolchain que micparty).
- `config/detekt/detekt.yml`: diferencias con la configuración por defecto de detekt, cada una con su motivo.

### `app/`

- `build.gradle.kts`: `applicationId`, versión desde `GASTOS_VERSION` (usa `AppVersion`), firma (debug compartida; release desde variables `GASTOS_*`), R8 en release, Compose, Kover.
- `debug.keystore`: keystore de debug **compartida a propósito** (no es secreta) para que los APK de debug del CI se instalen uno encima del otro.
- `proguard-rules.pro`: reglas propias de R8 (vacío por ahora).
- `src/main/AndroidManifest.xml`: actividad principal; respaldo de Android apagado.
- `src/main/kotlin/io/github/glfrancodev/gastos/`
  - `MainActivity.kt`: única actividad; aloja la UI de Compose.
  - `ui/home/HomeScreen.kt`: pantalla de inicio.
  - `ui/theme/Theme.kt`: `GastosTheme` (Material 3, claro/oscuro).
- `src/main/res/`: textos, colores, tema de la ventana, ícono adaptativo, reglas de respaldo.
- `src/debug/res/values/strings.xml`: nombre "Gastos (debug)" para la versión de prueba.
- `src/test/`: tests JVM con Robolectric (`robolectric.properties` fija la API 35).
  - `MainActivityTest.kt`: prueba de humo de la pantalla de inicio.

### `.github/`

- `workflows/ci.yml`: job `build` en cada PR y push a `main`.
- `workflows/release.yml`: en tags `v*` valida el tag, compila el APK firmado y lo publica en Releases (`mapping.txt` queda como artefacto). A mano (`workflow_dispatch`) firma con versión `0.0.0` y no publica.
- `dependabot.yml`, `release.yml` (categorías de las notas de versión; no confundir con el workflow), plantillas de PR e issues.

### `docs/`

- `planificacion/`: investigación inicial y plan de implementación.
- `adr/`: decisiones de arquitectura.
- `PRUEBAS-MANUALES.md`, `USO.md`, `privacidad/`.
