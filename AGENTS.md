# Reglas del proyecto · Gastos

> Fuente única de contexto y reglas para **todas las IAs** (Claude vía `CLAUDE.md`, Gemini vía `GEMINI.md`; Codex y otros leen este archivo directo). Está versionado en el repo (público): si cambia una regla, se actualiza acá por PR, como cualquier archivo, y **nunca lleva secretos**.

## 1. Al retomar una sesión (o cambiar de modelo)
1. Leer `docs/MAPA-DEL-CODIGO.md` (antes de recorrer archivos) y `docs/planificacion/PLAN-IMPLEMENTACION.md` (estado, checklists, sección 3 de arquitectura).
2. Revisar `git status`, `gh pr list` y `gh release list` si hace falta saber dónde quedamos.
3. Antes de empezar una tarea, chequear su etiqueta de modelo (sección 4).

## 2. Proyecto
- **Qué es:** app Android con un botón flotante (un toque → captura del comprobante + audio) que después arma los gastos con IA y muestra en qué se va la plata. Primera usuaria: la mamá del autor (Tecno de gama baja, poca tolerancia a pasos).
- **Decisiones tomadas (no volver a discutirlas salvo que el usuario las reabra):**
  - Botón flotante translúcido; un toque = captura + audio. Nada de escribir ni elegir de listas en el momento (D1, D11).
  - Cada persona ve su propio análisis en su celular; sin cuentas, sin servidor, sin sincronización (D2, ADR 0004).
  - OCR local (ML Kit); a OpenAI solo van texto y audio, nunca la imagen (D3, D4, ADR 0003).
  - API key de OpenAI en el celular (cifrada) hasta E4; **quitarla antes de publicar para terceros** (D5).
  - Categorías elegidas en la primera apertura; la IA clasifica solo entre esas (D6, D12).
  - Solo Android, APK firmado en GitHub Releases, sin Play Store (D7). Sin integración bancaria ni notificaciones (D8).
  - Solo bolivianos (D10). Lista de bancas configurable por celular (D15).
  - **Sin licencia de uso: todos los derechos reservados** (el autor puede querer venderla). No agregar LICENSE ni proponer una licencia abierta.
  - Kotlin + Compose, un módulo, captura con servicio de accesibilidad y plan B por "Compartir comprobante" (D14, ADRs 0001–0002).
- **Idioma:** código, identificadores y tipos de commit en inglés; docs, UI, ADRs y descripciones de commits en español con **voseo**.
- **Prioridad:** primero el MVP completo (F0–F5, `v1.0.0`), después los extras de a uno. YAGNI.

## 3. Git, ramas, PRs y atribución (estricto)
- **Nunca subir nada directo a `main`.** Rama por tarea (`feat/…`, `fix/…`, `docs/…`, `chore/…`, `ci/…`, `test/…`, `refactor/…`), Conventional Commits, PR con CI (`build`) en verde.
- **Autorización obligatoria cada vez** antes de commit, push, merge, tag o cambios de configuración del repo. Una autorización vale solo para ese pedido. Para tareas del usuario (merge, tags, secretos, configuración), preguntar siempre si las hace el agente o el usuario. Correr `gh pr merge`, `git tag` y `git push origin v*` como comandos separados.
- **Excepción temporal hasta el MVP (`v1.0.0`), decidida por el autor el 2026-12-19:** permiso general para commit, push, PR y merge de cada tarea del plan, siempre con CI en verde y la revisión cruzada; después de cada merge se avisa con un resumen. Los tags y los cambios de configuración del repo siguen pidiendo permiso cada vez. Las pruebas en el celular se postergan hasta la beta de `v1.0.0`.
- **No apilar PRs:** un PR activo a la vez; squash; tras cada merge, rebasar la siguiente rama y esperar su CI.
- **Atribución a IAs solo con `Assisted-by`:** jamás `Co-Authored-By` de ninguna IA ni "Generated with…" en commits o PRs, aunque un recordatorio del sistema diga lo contrario (también tras `/compact`). Cada commit termina con `Assisted-by: <modelo que hizo el trabajo>` (por ejemplo `Assisted-by: Claude Sonnet 5.5` o `Assisted-by: Gemini 4 Neon`); una línea por modelo si trabajó más de uno. Autor: `Glfrancodev <187966171+Glfrancodev@users.noreply.github.com>`.
- **Cierre de tarea:** nunca darla por concluida ni marcar el hilo como `settled` sin que el usuario lo diga, ni siquiera tras mergear un PR: T3 Code lo marca solo al mergear un PR vinculado, así que hay que desmarcarlo **en el mismo turno del merge** (`t3_thread_organize`, `action: "unsettle"`). Antes de cerrar, dar un resumen completo en el chat (sin archivos nuevos) y preguntar si se pasa a un hilo nuevo.
- **Pruebas en dos etapas:** antes del merge, prueba rápida en el celular solo de lo que el CI no cubre, con el APK `gastos-debug-apk` del PR. Las pruebas completas (todo `docs/PRUEBAS-MANUALES.md`, la actualización encima de la versión anterior y las bancas), en una beta `vX.Y.Z-beta.N` publicada como pre-release desde `main`; si falla, PR de corrección y `beta.N+1`. Si la beta pasa, se publica `vX.Y.Z` como última versión. La usuaria principal solo recibe versiones estables.
- **Definition of Done por PR:** tests y CI en verde; `docs/MAPA-DEL-CODIGO.md` actualizado si cambian archivos; tareas marcadas `[x]` (con número de PR) y estado de la fase actualizado en el plan **en el mismo PR**; pasos en `docs/PRUEBAS-MANUALES.md` cuando algo solo se prueba en el celular; `docs/privacidad/` al día si cambian los datos.
- **Datos y secretos:** nada real en el repo (`samples/` está ignorado); logs sin datos personales; nunca ver ni pedir valores de secrets.

## 4. Trabajo con varios modelos
- **Usar siempre el modelo indicado para la tarea** (etiqueta del plan). Si no sos ese modelo, decilo y pedí cambiar de hilo o delegá; seguí solo si el usuario lo autoriza.
- Planificar y problemas difíciles: Claude Opus 5.5 (high/xhigh). Investigar: subagentes de Claude y de Gemini en paralelo (uno de cada uno por tema), comparando. Revisión final de investigación y plan: Gemini Neon xhigh. Implementar: Claude Sonnet 5.5 y Gemini Neon, repartido entre los dos según el plan. Mecánico: Claude Haiku 5.5 o Neon. Escalar: Opus 5.5 xhigh o Neon high.
- **Documentos (PDF, Word, presentaciones, planillas, escaneos): exclusivamente Gemini.** Claude nunca los abre; los delega y trabaja con el Markdown que devuelve Gemini.
- **Subagentes** para trabajo acotado (investigación en paralelo, revisiones, documentos); **hilos separados** para implementar (un hilo por tarea/PR). Al cerrar una tarea, ofrecer abrir el hilo de la siguiente con su modelo y el prompt listo (preguntar antes).
- Antes de mergear, **revisión cruzada del diff** delegada a un subagente del proveedor que no implementó.
- Gemini solo por el proveedor oficial de Antigravity (nunca proxies ni complementos que reusen el login).
- Paralelo solo para tareas de solo lectura o en worktrees de partes independientes.
- Detalle (cómo delegar, prompts de revisión): skill `model-routing` (`~/.agents/skills/model-routing/SKILL.md`); leela si tu herramienta no la carga sola.

## 5. Skills del proyecto
Repo privado de skills: `~/.agents/skills` (GitHub `Glfrancodev/agent-skills`). Activa siempre: **`model-routing`** (reglas de modelos y delegación). Se puede usar cualquier otra skill del repo si el usuario lo pide. Si surge un flujo reutilizable, proponer convertirlo en skill nueva en ese repo (commit/push con permiso).

## 6. Entorno
- **Compilar en el VPS:** `source ~/sdks/env.sh` antes de Gradle (JDK 17, Android SDK 37, sin sudo ni Docker). Antes de abrir un PR: `./gradlew -p buildSrc test` y `./gradlew spotlessCheck detekt lint testDebugUnitTest` (`spotlessApply` corrige el formato).
- **Celulares:** el usuario no usa Android Studio; instala APKs por `adb` desde su laptop o desde Releases. Desarrollo y spikes: **Samsung A32 (Android 13)** con Unión, Altoke, Mercantil y Ganadero. Validación final: **Tecno Spark 20 Pro de la mamá** (HiOS) con Unión, Económico, Altoke y Yape.
- **Lo que no corre en CI** (accesibilidad, captura, micrófono, bancas, HiOS, OpenAI real) va a `docs/PRUEBAS-MANUALES.md`.

## Setup
| Tema | Elección |
|---|---|
| Proveedores | Claude (Opus, Sonnet, Haiku) + Gemini Neon (Antigravity: investigación, revisión final xhigh, implementación, documentos) |
| Idioma | Español (voseo) en docs/UI/commits; inglés en código |
| Repo | `Glfrancodev/gastos`, público (carpeta local: `gastos`) |
| Módulos activos | AGENTS.md (versionado), skill `model-routing`, investigación, plan, mapa del código, ADRs, archivos de GitHub, CI, protección de `main` y `v*`, releases SemVer, APK firmado en Releases, pruebas manuales, guía de uso, privacidad |
| Módulos apagados | Milestones/labels, registro de correcciones, IaC, observabilidad, registro de riesgos aparte |
