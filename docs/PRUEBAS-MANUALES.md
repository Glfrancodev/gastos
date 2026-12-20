# Pruebas manuales

Lo que no se puede probar en el CI (celulares reales, bancas, accesibilidad, micrófono, HiOS) se prueba a mano. El agente escribe los pasos; los resultados los anota el autor.

## Cómo instalar una versión para probar

Las pruebas van en dos etapas:

- **Prueba rápida antes del merge (debug, opcional):** solo cuando un PR toca algo que el CI no cubre. En el PR, *Checks → build → Artifacts → `gastos-debug-apk`*. Se instala como "Gastos (debug)", al lado de la versión normal y sin tocar sus datos. Desde la laptop: `adb install -r app-debug.apk`. Al terminar, conviene desinstalarla para no tener dos servicios de accesibilidad.
- **Pruebas completas en la beta:** bajar `gastos-vX.Y.Z-beta.N.apk` de [Releases](../../../releases) (marcada como *Pre-release*) e instalarla encima de la versión normal: es la misma app "Gastos", con los mismos datos y firma. Acá se corren todos los pasos de la fase. Si algo falla, sale `beta.N+1`.
- **Versión estable:** cuando la beta pasa, se publica `gastos-vX.Y.Z.apk` como última versión. Es la única que va al Tecno de la usuaria principal. El enlace [última versión](../../../releases/latest) nunca muestra betas.
- **Antes de llevar una versión al Tecno de la usuaria principal:** instalarla primero en tu A32 **encima de la versión anterior, con datos**, y verificar que no se perdió nada.

## Keystore de release (F0, una sola vez)

1. Crear la keystore (te pide la contraseña; guardala en tu gestor de contraseñas). Cuando pregunte por la contraseña de la clave, apretá Enter para que sea la misma que la de la keystore (con el formato por defecto, PKCS12, la clave queda con la contraseña de la keystore), y cargá esa misma contraseña en los dos secrets:
   ```bash
   keytool -genkeypair -v -keystore gastos-release.jks -alias gastos \
     -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Glfrancodev, C=BO"
   ```
2. **Guardar copias de `gastos-release.jks` fuera del VPS** (por ejemplo, en tu laptop y en un disco o nube personal). Si se pierde, ninguna versión nueva se puede instalar encima de la anterior.
3. Cargar los secrets en GitHub (*Settings → Secrets and variables → Actions*), o con `gh secret set`:
   - `GASTOS_KEYSTORE_BASE64`: `base64 -w0 gastos-release.jks`
   - `GASTOS_KEYSTORE_PASSWORD`
   - `GASTOS_KEY_ALIAS`: `gastos`
   - `GASTOS_KEY_PASSWORD`
4. Nunca subir el `.jks` al repo (el `.gitignore` lo bloquea).

Alternativa que se usó en F0: que el agente la genere en el VPS con una contraseña aleatoria guardada en un archivo `600` fuera del repo, y cargue los secrets con `gh secret set … < archivo` sin imprimir ningún valor. Después bajás el `.jks` y la contraseña (por ejemplo con WinSCP), verificás el hash con `sha256sum` / `Get-FileHash`, guardás una segunda copia fuera del VPS y recién ahí se borra todo del VPS.

## F0 · Probar el release firmado (antes de crear `v0.1.0`)

Compila y firma con versión `0.0.0`, sin publicar nada. Necesita los 4 secrets cargados y el workflow ya mergeado en `main`.

1. Correr el workflow: *Actions → Release → Run workflow* (rama `main`), o `gh workflow run release.yml --ref main`.
2. Esperar a que el job `release` termine en verde. Si falta algún secret, el error dice cuál.
3. Bajar el artefacto `gastos-apk-firmado` (*Actions → la corrida → Artifacts*), descomprimirlo e instalar `gastos-v0.0.0.apk` en el A32 por `adb install -r`.
4. Resultado esperado:
   - [x] El job verificó que la firma es la de la keystore de release y que `versionName` es `0.0.0`. *(2026-12-05)*
   - [x] Existe el artefacto `mapping-v0.0.0`. *(2026-12-05)*
   - [x] El job `publish` figura como omitido y no se creó ninguna release. *(2026-12-05)*
   - [x] El APK se instala y abre la pantalla "Gastos". *(2026-12-05: se probó directamente con el de `v0.1.0`, que sale del mismo workflow)*

Con el tag `v0.1.0`, el mismo workflow además crea la release con `gastos-v0.1.0.apk`.

## F0 · Prueba sin código: ¿las bancas dejan sacar captura del comprobante?

En la pantalla del comprobante de un pago, sacar una captura normal (**encendido + bajar volumen**) y fijarse si cada banca tiene un botón **"Compartir comprobante"**.

| Banca | Celular | ¿Captura normal? (sí / sale negra / "no se permite") | ¿Tiene "Compartir comprobante"? | Notas |
|---|---|---|---|---|
| Banco Unión | A32 | Sí | Sí | Sin bloqueo (2026-12-05, informado por el autor); F1 lo confirma con `takeScreenshot` |
| Altoke (BancoSol) | A32 | Sí | Sí | Sin bloqueo (2026-12-05, informado por el autor); F1 lo confirma con `takeScreenshot` |
| Banco Mercantil | A32 | Sí | Sí | Sin bloqueo (2026-12-05, informado por el autor); F1 lo confirma con `takeScreenshot` si se prueba (es opcional en F1) |
| Banco Ganadero | A32 | Sí | Sí | Sin bloqueo (2026-12-05, informado por el autor); F1 lo confirma con `takeScreenshot` si se prueba (es opcional en F1) |
| Banco Económico | Tecno (usuaria principal) | Sí | Sí | Sin bloqueo (2026-12-05, informado por el autor); F3 lo confirma con `takeScreenshot` en el Tecno |
| Yape | Tecno (usuaria principal) | Sí | Sí | Sin bloqueo (2026-12-05, informado por el autor); F3 lo confirma con `takeScreenshot` en el Tecno |

## F0 · Instalar `v0.1.0`

- [x] El APK de `v0.1.0` se baja de Releases y se instala en el A32. *(2026-12-05)*
- [x] Abre la pantalla "Gastos". *(2026-12-05)*

## F1 · Spike de captura (A32)

Se prueba con la beta **`v0.2.0-beta.1`** (o la última `beta.N`), que se instala como **"Gastos"** encima de `v0.1.0`. Si tenés instalada "Gastos (debug)" de un PR, desinstalala antes para no tener dos botones. En el spike el botón captura **cualquier app**, y lo capturado queda **solo en memoria** (los últimos 10 intentos) hasta que se cierra la app o tocás "Borrar intentos".

> **Datos reales:** el diagnóstico muestra el texto del comprobante. Para pasarme los resultados, contestá sí/no (y el paquete), no copies montos, nombres ni cuentas. Al terminar, "Borrar intentos" o forzar la detención de Gastos.

> **Desde F2 (flujo de captura, se prueba con la beta de `v1.0.0`):** el diagnóstico está en **Ajustes → Diagnóstico avanzado** y solo registra toques sobre **bancas configuradas**; cada toque además abre la grabación. Para B5 y B7, marcá temporalmente *Ajustes* del celular como banca en *Ajustes → Bancas* (y desmarcala al terminar), o hacelos directo sobre una banca.

### 1. Instalar y activar el servicio

1. Bajar `gastos-v0.2.0-beta.1.apk` de [Releases](../../../releases) (en el celular, o desde la laptop con `adb install -r gastos-v0.2.0-beta.1.apk`) e instalarlo encima de `v0.1.0`.
2. Abrir **Gastos** → **Diagnóstico de captura**. Tiene que decir "Servicio inactivo".
3. Tocar **Abrir ajustes de accesibilidad** → *Aplicaciones instaladas* → **Gastos** e intentar activarlo. Si el APK se instaló desde el navegador o el administrador de archivos, Android 13 lo bloquea con "Configuración restringida".
4. **Permitir configuración restringida** (solo si apareció ese bloqueo): *Ajustes → Aplicaciones → Gastos → ⋮ (arriba a la derecha) → Permitir configuración restringida* (pide huella o PIN). Se hace una sola vez.
5. Volver a *Accesibilidad → Aplicaciones instaladas → Gastos*, activarlo y aceptar el aviso de permisos ("ver y controlar la pantalla").
6. Volver a Gastos → Diagnóstico de captura: tiene que decir "Servicio activo".
7. Las betas siguientes (`beta.2`, …) se instalan encima: el servicio queda activado.

### 2. El botón (cualquier app, por ejemplo Ajustes o Chrome)

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| B1 | Salir de Gastos al inicio del celular | Aparece un círculo verde con "+" en el borde derecho, translúcido | |
| B2 | Volver a abrir Gastos | El botón desaparece mientras Gastos está en pantalla | |
| B3 | Arrastrar el botón y soltarlo cerca de la mitad izquierda | Sigue al dedo, se ve opaco mientras se toca y al soltarlo se pega al borde izquierdo. Arrastrar **no** cuenta como toque (no aparece un intento nuevo) | |
| B4 | Bloquear el celular y prenderlo sin desbloquear | El botón no aparece sobre la pantalla de bloqueo. Al desbloquear, vuelve en el mismo lugar | |
| B5 | Abrir Ajustes del celular, tocar el botón una vez y volver a Gastos → Diagnóstico | Un intento con `com.android.settings`, "Captura: OK", la miniatura **sin el botón**, "% negro" bajo y el texto de la pantalla | |
| B6 | Tocar el botón dos veces seguidas, rápido (menos de 1 s) | Se registra un solo intento (antirrebote) | |
| B7 | Abrir el teclado en cualquier app (por ejemplo, el buscador de Ajustes) y tocar el botón | El paquete del intento es el de la app, no el del teclado | |

### 3. Bancas (R1–R4 del plan)

Para cada banca: abrirla con el servicio activo, hacer un pago chico (o abrir un comprobante anterior), tocar el botón sobre el comprobante, y mirar el intento en el diagnóstico.

- **R2 · ¿Opera normal?** La banca abre, deja entrar y pagar sin quejarse del servicio. **Si se queja o se cierra, desactivar el servicio enseguida** (*Accesibilidad → Gastos → apagado*) y anotarlo.
- **R3 · ¿Se ve el botón** sobre el comprobante?
- **R1 · ¿Captura?** "Captura: OK" con miniatura legible. En Android 13 una pantalla protegida (`FLAG_SECURE`) **no da error: sale negra**, así que un "% negro" cerca de 90–100 % cuenta como bloqueada. "Error de ventana segura" solo aparece en Android 14 o más nuevo.
- **R4 · ¿Se lee el texto** con el monto y el destinatario? Tocá el texto para verlo completo.
- **Paquete:** el diagnóstico lo muestra arriba de cada intento (sirve para la lista de bancas de F2).

| Banca | Paquete | R2 opera normal | R3 botón visible | R1 captura (OK / % negro / error) | R4 texto con monto y destinatario | Tiempos (texto / captura, ms) | Notas |
|---|---|---|---|---|---|---|---|
| Banco Unión | | | | | | | |
| Altoke (BancoSol) | | | | | | | |
| Banco Mercantil (opcional) | | | | | | | |
| Banco Ganadero (opcional) | | | | | | | |

### 4. Económico y Yape en el A32 (R2 parcial)

Instalarlas aunque no tengas cuenta y abrirlas hasta el login con el servicio activo. Si alguna se queja del servicio, desactivarlo enseguida y anotarlo.

| App | Paquete | ¿Abre hasta el login sin quejarse? | Notas |
|---|---|---|---|
| Banco Económico | | | |
| Yape | | | |

Con estos resultados se escribe el ADR 0005 (rama `docs/f1-adr-captura`).

## F2 · Bancas configurables

> Las pruebas de F1–F5 se postergaron hasta la beta de `v1.0.0`. Estos pasos sirven para confirmar los paquetes reales en el A32 y en el Tecno cuando se pruebe el MVP.

### 1. Confirmar los paquetes de las bancas conocidas

Los paquetes pre-marcados en `KnownBankApps` salieron de Google Play y hay que confirmarlos contra las apps instaladas en el A32 (Unión, Altoke, Mercantil, Ganadero) y en el Tecno (Unión, Económico, Altoke, Yape):

1. Abrir **Gastos** → ícono de engranaje (**Ajustes**) → **Bancas**.
2. Verificar que las bancas instaladas en el celular aparezcan arriba de todo y ya marcadas, y comparar el nombre de paquete (en letra chica debajo del nombre) con esta tabla:

| Banca | Paquete pre-marcado (Google Play) | ¿Coincide en el celular? | Paquete real (si difiere) |
|---|---|---|---|
| Banco Unión (UNImóvil Plus) | `com.bancounion.unimovilplus` | | |
| Altoke (BancoSol) | `com.bancosol.altoke` | | |
| Banco Mercantil Santa Cruz (BMSC Móvil) | `bo.com.bmsc.bancamovil` | | |
| Banco Ganadero (GanaMóvil) | `com.bg.ganamovil` | | |
| Banco Económico | `com.baneco.application` | | |
| Yape Bolivia | `com.bcp.bo.wallet` | | |

3. Si alguna banca usa un paquete distinto al pre-marcado, anotarlo en la tabla y marcarla a mano en la lista.

### 2. Persistencia y búsqueda en Ajustes → Bancas

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| C1 | Escribir el nombre de una app (por ejemplo, "WhatsApp" o una banca) en el buscador | La lista filtra por nombre o por paquete sin cambiar el contador total de bancas marcadas | |
| C2 | Marcar una app cualquiera (por ejemplo, una billetera nueva) y desmarcar una banca conocida | Los switches cambian y la lista actualiza el contador | |
| C3 | Cerrar Gastos por completo (forzar detención o cerrar de Recientes) y volver a abrir *Ajustes → Bancas* | La app nueva sigue marcada y la banca conocida desmarcada sigue apagada | |
| C4 | Tocar **Restablecer** | Vuelven a quedar marcadas solo las bancas conocidas instaladas | |

## F2 · Grabación

> Las pruebas de F1–F5 se postergaron hasta la beta de `v1.0.0`. Desde F2 tarea 4 la pantalla de grabación se abre desde el botón flotante. Antes: conceder el micrófono a Gastos (*Ajustes de Android → Apps → Gastos → Permisos → Micrófono*) y excluir la app de la revocación automática de permisos.

Tocar el botón flotante (sobre una banca o sobre otra app) y esperar a que aparezca la pantallita con el micrófono. Luego revisar en *Ajustes → Capturas* (F2 tarea 5) o con `adb shell run-as io.github.glfrancodev.gastos.debug ls files/audio` que el audio quedó (`<id>.m4a`).

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| G1 | Abrir la grabación, decir una frase y tocar **Listo** | Vibra, aparece "Anotado ✓" un instante y se cierra; el audio queda guardado con la duración aproximada de lo hablado | |
| G2 | Abrir y tocar **Listo** sin decir nada | Se guarda igual (audio de silencio) | |
| G3 | Hablar sin tocar nada durante 30 s | A los 30 s se corta sola, vibra y muestra "Anotado ✓"; el contador nunca pasa de "30 s de 30 s" | |
| G4 | Abrir y tocar **Cancelar** (el botón chico) | La pantalla se cierra sin vibrar y no queda ningún audio ni captura | |
| G5 | Grabar 5 s y apretar **Atrás** (botón o gesto) | Se guarda lo grabado (5 s aprox.) | |
| G6 | Grabar 5 s y apretar **Home** | Se corta y se guarda lo grabado; la banca sigue como estaba, sin que aparezca "Gastos" en Recientes | |
| G7 | Grabar 5 s y bloquear la pantalla con el botón de encendido | Se guarda lo grabado; al desbloquear no queda la grabación abierta | |
| G8 | Grabar y recibir una llamada (llamar desde otro celular) | Se corta y se guarda lo grabado hasta la llamada | |
| G9 | Revocar el permiso de micrófono y tocar el botón | Aparece "Falta permiso de micrófono" y se cierra solo a los 4 s o con **Cerrar**; sobre una banca la captura se guarda sin audio, sobre otra app no se guarda nada | |
| G10 | Rotar el celular mientras graba | La grabación sigue sin cortarse | |
| G11 | Tocar el botón dos veces seguidas muy rápido | Hay una sola grabación abierta | |
| G12 | Después de grabar sobre una banca, volver a la banca | La banca sigue en la misma pantalla (la grabación no tocó su sesión) | |
| G13 | Grabar con la pantalla de la banca en modo oscuro y claro | La pantallita se lee bien en los dos | |
| G14 | Probar en el A32 **y** en el Tecno (HiOS): ¿la pantalla se abre desde el servicio sin que el sistema la bloquee? | Se abre siempre, también con la app de fondo | |
| G15 | Poner la letra del sistema al máximo y girar el celular a horizontal | La pantallita se puede desplazar y "Listo" sigue accesible | |
| G16 | En el A32 y el Tecno, bloquear la pantalla durante la grabación (varias veces) | Se guarda; al desbloquear no queda ninguna pantalla de grabación abierta ni el audio de otras apps en pausa | |
| G17 | Con la grabación abierta, abrir Recientes | Gastos no aparece en Recientes y la banca conserva su tarea | |

## F2 · Flujo de captura

> Se prueba con la beta de `v1.0.0`. Antes: servicio de accesibilidad activo, micrófono concedido y al menos Unión y Altoke marcadas en *Ajustes → Bancas*. Para ver lo guardado: *Ajustes → Capturas* (F2 tarea 5) o, con el APK de debug, `adb shell run-as io.github.glfrancodev.gastos.debug ls files/captures files/audio`. No copies montos ni nombres en los resultados: alcanza con sí/no.

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| F1 | Sobre un comprobante de **Unión**, tocar el botón, decir "almuerzo" y tocar **Listo** | El botón desaparece, se abre la grabación casi enseguida y al terminar vuelve el botón. Queda una captura con imagen (sin el botón en la imagen), texto y audio | |
| F2 | Lo mismo sobre **Altoke** (y, si querés, Mercantil y Ganadero) | Igual que F1 | |
| F3 | Sobre **WhatsApp** (o cualquier app que no sea banca), tocar el botón y hablar | Queda una captura **solo con audio**: sin imagen ni texto | |
| F4 | Sin internet (modo avión), repetir F1 y F3 | Se guardan igual | |
| F5 | Sobre una banca, tocar el botón y luego **Cancelar** | No queda ninguna captura ni imagen | |
| F6 | Sobre una banca, tocar el botón y apretar **Home** o bloquear la pantalla mientras graba | Se guarda la captura con la imagen, el texto y lo grabado | |
| F7 | Sin permiso de micrófono: tocar el botón sobre una banca y después sobre WhatsApp | Aparece "Falta permiso de micrófono"; sobre la banca queda la captura con imagen y texto, sin audio; sobre WhatsApp no queda nada | |
| F8 | Tocar el botón dos o tres veces muy rápido | Una sola captura y una sola grabación | |
| F9 | Mover el botón al borde izquierdo, apagar y volver a activar el servicio (o reiniciar el celular) | El botón vuelve donde lo dejaste | |
| F10 | Con Gastos abierto (o con la grabación en pantalla) | El botón no aparece | |
| F11 | Diez capturas seguidas, mezclando bancas y efectivo; después cerrar Gastos desde Recientes y reiniciar el celular | Las diez siguen guardadas, cada una con su audio (y las de banca con imagen y texto) | |
| F12 | Ajustes → **Diagnóstico avanzado** después de F1 y F3 | Aparece el intento de la banca (con miniatura) y **no** el de WhatsApp | |

## F2 · Inicio y Capturas

> Se prueba con la beta de `v1.0.0`. Cubre lo que depende del sistema real (estado del servicio tras cerrar/abrir la app, accesos a Ajustes de Android y reproducción real de `.m4a` con `MediaPlayer`).

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| I1 | Con accesibilidad apagada y sin permiso de micrófono, abrir **Gastos** | Muestra que falta activar el botón y el micrófono, con un botón grande **Activar botón** que abre los ajustes de Accesibilidad de Android | |
| I2 | Activar el servicio en Accesibilidad y volver a **Gastos** | Al volver (`ON_RESUME`), pasa a mostrar **Falta permiso de micrófono** y el botón grande **Permitir micrófono** que abre la pantalla de la app en Ajustes de Android | |
| I3 | Conceder permiso de micrófono y volver a **Gastos** | Al volver, muestra **"Todo listo ✓"** y **"El botón está activo…"** | |
| I4 | Con todo activo, reiniciar el celular y volver a abrir **Gastos** | Sigue mostrando **"Todo listo ✓"** enseguida, aunque el proceso sea nuevo (en cambio, si forzaste la detención de Gastos, Android desactiva el servicio de accesibilidad y debe mostrar que el botón todavía no está listo) | |
| I5 | Abrir el engranaje (**Ajustes**) → **Capturas** sin haber hecho capturas | Muestra el estado vacío ("Todavía no hay capturas.") | |
| I6 | Hacer al menos una captura sobre una banca y otra sobre WhatsApp (efectivo), y entrar a *Ajustes → Capturas* | Aparece la captura de la banca con su nombre, fecha y hora en hora de Bolivia, estado "Sin procesar" y miniatura del comprobante; la de WhatsApp aparece como "Efectivo" sin miniatura | |
| I7 | Tocar **Escuchar** en la primera captura y, mientras suena, tocar **Escuchar** en la segunda | El primer audio se corta y empieza a sonar el segundo sin superponerse; al tocar **Detener** o salir de la pantalla (Atrás o Home), el audio se corta enseguida | |
| I8 | Tocar **Borrar** en una captura, primero elegir **Cancelar** y luego confirmar **Borrar** | Con "Cancelar" la captura sigue ahí; al confirmar desaparece de la lista y sus archivos (`captures/<id>.png` y `audio/<id>.m4a`) dejan de existir | |

## F2 · Asistente de instalación

> Se prueba con la beta de `v1.0.0`. Cubre lo que depende del sistema real (configuración restringida en Android 13+, diálogo de permiso en tiempo de ejecución y rechazo permanente, API de revocación automática de permisos y ajustes de batería de Samsung).

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| A1 | Instalar el APK a mano en el A32 (Android 13), abrir **Gastos** → engranaje (**Ajustes**) → **Asistente de instalación**. En el paso **1. Accesibilidad** (`Falta ✗`), tocar **Abrir Accesibilidad** e intentar activar Gastos | Si Android 13+ muestra el aviso de configuración restringida, volver al asistente y revisar el paso **2. Configuración restringida** (aparece como instrucción **sin ✓ ni ✗**). Al tocar **Abrir info de la app**, se abre Información de la app donde ya aparece *⋮ → Permitir configuración restringida* | |
| A2 | Tras permitir la configuración restringida, volver a **1. Accesibilidad**, activar Gastos y volver atrás | Al volver (`ON_RESUME`), el paso 1 pasa a **Listo ✓** (sin botón) y el paso 2 muestra la nota de que ya podés saltearlo | |
| A3 | En el paso **3. Micrófono** (recién instalada la app), tocar **Permitir micrófono** y elegir **No permitir** una primera vez | Se abrió el diálogo del sistema (no Ajustes de la app). Al volver, el botón sigue diciendo **Permitir micrófono** | |
| A4 | Tocar **Permitir micrófono** una segunda vez y elegir **No permitir** de nuevo | Ahora el paso explica que quedó bloqueado y el botón cambia a **Abrir ajustes de la app**. Al tocarlo se abre *Info de la app*; activar *Permisos → Micrófono → Mientras la app está en uso* (no *Solo esta vez*) y volver: el paso 3 pasa a **Listo ✓** | |
| A5 | En el paso **4. Revocación automática de permisos**, verificar el estado inicial y tocar **Abrir ajustes de permisos** | Si el celular informa que está activa, muestra **Falta ✗** y abre el ajuste (*Quitar permisos y liberar espacio* en Android 11–12 o *Pausar la actividad de la app si no se usa* en Android 13+) vía `StartActivityForResult`; al desactivarlo y volver, pasa a **Listo ✓**. Si el celular no tiene esa función (`FEATURE_NOT_AVAILABLE`), muestra **Listo ✓** sin botón; si falla la consulta (`ERROR`), muestra la instrucción manual sin ✓/✗ | |
| A6 | En el paso **5. Bancas**, verificar el contador de bancas marcadas, tocar **Elegir bancas**, marcar o desmarcar una app y tocar **Volver** | Vuelve al asistente (no a Ajustes) y el contador del paso 5 se actualiza al instante | |
| A7 | En el A32 (Samsung), revisar el paso **6. Batería en Samsung** y tocar **Abrir optimización de batería**; verificar en otro fabricante (p. ej. el Tecno) que este paso no aparece | En Samsung abre optimización de batería (o Info de la app como respaldo) sin pedir `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, y la ruta *Batería y cuidado del dispositivo → Batería → Límites de uso en segundo plano* coincide con One UI 5+. En otro fabricante el paso no se muestra | |
| A8 | Abrir el ícono de engranaje (**Ajustes**) desde Inicio | Aparecen los 5 accesos directos: **Asistente de instalación**, **Bancas**, **Capturas**, **Exportar capturas** y **Diagnóstico avanzado**, y cada uno abre su pantalla y vuelve a Ajustes con **Volver** | |

## F3 · Ajustes de HiOS y aviso de servicio apagado

> Se prueba con la beta de `v1.0.0`, en el **Samsung A32** (para verificar que los pasos de HiOS no aparecen ahí y probar el aviso de servicio apagado) y en el **Tecno Spark 20 Pro de la usuaria principal (HiOS)** (para confirmar el valor real de `Build.MANUFACTURER` y las rutas exactas en español de los menús de HiOS).

### 1. Pasos de Tecno/HiOS en el asistente y confirmación de rutas en el Tecno Spark 20 Pro

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| H1 | En el **Tecno Spark 20 Pro**, abrir **Gastos** → engranaje (**Ajustes**) → **Asistente de instalación** | Debajo de *5. Bancas* aparecen los 4 pasos de Tecno/HiOS (*6. Ahorro de energía (Tecno / HiOS)*, *7. Inicio automático en Phone Master*, *8. Bloquear Gastos en Recientes* y *9. Power Marathon y ajustes avanzados*), sin mostrar el paso de Samsung | |
| H2 | En el **Samsung A32**, abrir *Ajustes → Asistente de instalación* | Aparece únicamente *6. Batería en Samsung* y **no** aparecen los pasos de Tecno/HiOS | |
| H3 | En el Tecno, tocar **Abrir optimización de batería** en el paso 6 (*Ahorro de energía*) | Abre Optimización de batería (o Info de la app como respaldo) sin mostrar diálogo de `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` ni cerrarse | |
| H4 | En el Tecno Spark 20 Pro, seguir cada paso y **anotar la ruta exacta de los menús en español** de su versión de HiOS (para afinar los textos si algún nombre cambia): (a) *Battery Lab → Battery Saving Settings → Power Saving Management For Apps* (global), (b) *Phone Master → Toolbox → Auto-start management* (dejar Gastos activado), (c) candado (🔒) en *Recientes*, (d) *Power Marathon → Power Boost* OFF y *Advanced Settings* (*Screen off push block / sleep / scheduled push* y *Battery Saver* en OFF) | Los 4 ajustes se pueden completar; anotar acá las rutas literales que muestra HiOS en el Spark 20 Pro y la versión de Android/HiOS | |

### 2. Aviso visible en Inicio cuando el servicio de accesibilidad se apaga

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| H5 | En una instalación limpia (o tras *Borrar datos* de Gastos), abrir **Gastos** con accesibilidad apagada | Inicio muestra **"El botón todavía no está listo"** y el botón grande **Activar botón** (sin parpadeo previo) | |
| H6 | Activar Gastos en Accesibilidad (y conceder micrófono) y volver a **Gastos** | Inicio muestra **"Todo listo ✓"** (y `onServiceConnected` persiste la marca local de que el servicio ya estuvo activo) | |
| H7 | Apagar Gastos en Accesibilidad (o usar *Forzar detención* sobre Gastos) y volver a abrir **Gastos** | Inicio muestra **"El botón se apagó"** sin parpadear antes "todavía no está listo", con una sola acción principal grande (≥ 64 dp) **Prender botón de nuevo** que abre Accesibilidad; al reactivar Gastos y volver, regresa a **"Todo listo ✓"** | |
| H8 | **Caso R5 sin tocar el interruptor:** con el servicio activo, matar el proceso con `adb shell am kill io.github.glfrancodev.gastos.debug` (o con la limpieza de HiOS) sin apagar el interruptor de Accesibilidad, y abrir **Gastos** | Si el servicio reconecta dentro de los ~3 s de gracia, queda en **"Todo listo ✓"**; si sigue sin conectar pasados ~3 s aunque figure activo en Ajustes, Inicio muestra **"El botón se apagó"** indicando que si ya figura activo se apague y se vuelva a prender, y al reactivarlo vuelve a **"Todo listo ✓"** | |
| H9 | Repetir H7 tras reiniciar el celular (con el servicio todavía apagado) | Aunque sea un proceso nuevo, la marca persistida en DataStore sigue mostrando **"El botón se apagó"** | |
| H10 | En *Ajustes de Android → Apps → Gastos → Almacenamiento*, elegir **Borrar datos** (o reinstalar) y abrir Gastos | La marca se pierde e Inicio vuelve al estado inicial **"El botón todavía no está listo"** / **Activar botón** | |
| H11 | En el Tecno Spark 20 Pro, dejar el servicio activo con los 4 pasos de HiOS aplicados y verificar día a día durante la prueba de uso | El botón flotante sigue activo sin que HiOS lo apague; si alguna vez lo apaga, al abrir Gastos la usuaria ve **"El botón se apagó"** y puede reactivarlo en un toque | |

## F3 · Exportar capturas

> Se prueba con la beta de `v1.0.0`, en el **Samsung A32** (tené algunas capturas de banca y de efectivo guardadas) y, al final de la semana de uso, en el **Tecno de la usuaria principal** para sacar su set de evaluación (queda **fuera del repo**).

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| X1 | **Ajustes** debe mostrar **Exportar capturas** y abrirla | Muestra "Capturas guardadas: N" con el N de *Ajustes → Capturas*, el aviso **"Ojo: datos personales sin cifrar"** y el botón **Exportar y compartir** (grande) | |
| X2 | Sin capturas (o tras borrarlas todas), abrir la pantalla | Dice "Todavía no hay capturas para exportar." y el botón está apagado | |
| X3 | Tocar **Exportar y compartir** | Se ve "Armando el zip…" un instante y se abre el selector de Android para compartir | |
| X4 | Compartir a **Drive** (o "Guardar en Drive") y, en otra prueba, por **WhatsApp** a vos mismo | El archivo `gastos-capturas-AAAAMMDD-HHMMSS.zip` llega completo (el tamaño tiene sentido) | |
| X5 | Abrir el zip en la compu | Trae `captures.json`, la carpeta `screenshots/` y la carpeta `audio/`; el JSON abre bien, tiene `formatVersion`, `exportedAt` y una fila por captura con todos los campos; las imágenes se ven y los audios `.m4a` se reproducen | |
| X6 | Compartir a **Drive** ("Guardar en Drive") y volver a Gastos enseguida | La subida termina bien aunque ya hayas vuelto a la app (el zip **no** se borra al volver). Con el **APK debug del PR** (`gastos-debug-apk`, no la beta release), `adb shell run-as io.github.glfrancodev.gastos.debug ls cache/exports` todavía lista el zip | |
| X7 | Exportar, compartir y cerrar la app; abrir Gastos **pasada más de 1 hora** (o con `adb shell run-as io.github.glfrancodev.gastos.debug touch -d '2 hours ago' cache/exports/<zip>` antes de abrirla) | Al arrancar o al abrir *Exportar capturas* el zip viejo desaparece de `cache/exports`; uno de menos de 1 hora sigue ahí | |
| X8 | Borrar a mano con `adb` una imagen de `files/captures/` y exportar | Sale igual; la pantalla avisa "1 archivo(s) ya no estaban…" y esa captura trae `"missingFiles": ["screenshot"]` en `captures.json` | |
| X9 | Con el celular casi sin espacio (o con modo avión, da igual) exportar | Si no se puede armar el zip aparece "No se pudo armar el zip…" en rojo y no queda ningún zip a medias; al liberar espacio, el botón sirve de nuevo | |
| X10 | Tocar **Volver** mientras dice "Armando el zip…" (con muchas capturas) | Cancela la exportación: no se cuelga, no queda un zip a medias y al volver a entrar no se abre solo el selector | |
| X11 | Exportar, dejar el selector abierto, volver sin elegir nada y salir de la pantalla con **Volver** | El zip que no se compartió se borra de `cache/exports` | |
| X12 | Rotar el celular mientras arma el zip | La exportación sigue y termina normalmente (la rotación no la cancela) | |

## F4 · Ajustes de IA

> Se prueba con la beta de `v1.0.0`, en el **Samsung A32**. Necesitás una API key de OpenAI de un proyecto con límite de gasto (nunca la pegues en el chat, en issues ni en el repo).

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| A1 | **Ajustes → Inteligencia artificial** | Aparece el acceso directo; la pantalla dice "Todavía no hay una key cargada", los modelos son `gpt-6-luna` y `gpt-transcribe`, el esfuerzo `low` está marcado y **Probar conexión** está apagado | |
| A2 | Pegar la key en el campo | Se ve con puntitos (no en texto); el teclado no sugiere ni autocompleta | |
| A3 | Tocar **Guardar key** | El campo queda vacío y dice "Key cargada: …" con los **últimos 4** caracteres correctos; la key completa no aparece en ningún lado | |
| A4 | **Keystore real:** cerrar la app del todo y volver a abrirla | Sigue "Key cargada: …abcd" (la key se descifra bien con el Keystore del celular) | |
| A5 | **Probar conexión** con la key válida | Dice "Probando…" y después "Todo bien: la key, el modelo y la conexión funcionan." | |
| A6 | Borrar la key, pegar una inválida (por ejemplo `sk-prueba-123`) y **Probar conexión** | Dice que OpenAI no aceptó la key | |
| A7 | Con modo avión, **Probar conexión** | Dice "No hay conexión a internet." | |
| A8 | Poner un modelo que no existe (por ejemplo `gpt-no-existe`), **Guardar modelos** y probar | Dice que el modelo no existe o no hay acceso | |
| A9 | Marcar `none` y `high` como esfuerzo y probar con `gpt-6-luna` | Anda o muestra el mensaje de OpenAI si el modelo no acepta ese valor; el resultado anterior se borra al cambiar de esfuerzo | |
| A10 | Dejar un modelo vacío y **Guardar modelos** | Vuelve al modelo por defecto | |
| A11 | **Borrar key** | Desaparece "Key cargada" y **Probar conexión** se apaga | |
| A12 | Cargar la key, **desinstalar la app e instalarla de nuevo** (o borrar sus datos) | Vuelve sin key (el respaldo está apagado y el Keystore no sobrevive); no se cierra ni falla | |
| A13 | Con la key cargada, `adb shell run-as io.github.glfrancodev.gastos.debug cat files/datastore/gastos_settings.preferences_pb` (APK debug) | La key **no** aparece en texto plano; solo se ve `v1:` seguido de Base64 | |

## F4 · Categorías

> Se prueba con la beta de `v1.0.0`, en el **Samsung A32** (actualización encima de `v0.4.0` con capturas guardadas e instalación limpia) y en el **Tecno de la usuaria principal** (claridad de la pantalla inicial).

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| C1 | **Actualización desde `v0.4.0` (migración 1→2):** en un celular con `v0.4.0` y al menos 2 capturas guardadas (una de banca y una de efectivo), instalar la versión nueva encima sin desinstalar y abrir **Gastos** | La app no se cierra ni pierde datos. Al abrir, Inicio redirige automáticamente a **"Elegí tus categorías"** (aunque la app ya estaba configurada en F3) mostrando las 7 categorías sugeridas de D12 premarcadas (*Mercado/comida*, *Casa*, *Transporte*, *Salud*, *Servicios (luz, agua, internet)*, *Ropa*, *Otros*) | |
| C2 | En **"Elegí tus categorías"**, verificar el tamaño de las filas y del botón **Listo**, intentar desmarcar **Otros**, desmarcar una categoría (por ejemplo *Ropa*) y tocar **Listo** | Las filas y el botón **Listo** son grandes y cómodos (≥ 64 dp); **Otros** figura fija con "✓ Siempre activa" y "Para gastos que no encajen en las demás" y no se puede desmarcar; al tocar **Listo** llega a Inicio | |
| C3 | Verificar las capturas previas en **Ajustes → Capturas** después de actualizar desde `v0.4.0` | Todas las capturas anteriores (banca con miniatura y efectivo con audio) siguen intactas y sus audios se reproducen | |
| C4 | Cerrar **Gastos** del todo (y rotar la pantalla) y volver a abrirla | Abre directo en **Inicio**; ya **no** vuelve a pedir la elección inicial de categorías | |
| C5 | Abrir **Ajustes → Categorías** | Aparece el acceso directo; muestra las 7 categorías con *Ropa* desactivada ("6 categorías activas") y *Otros* fija ("✓ Siempre activa" y "Se usa cuando un gasto no encaja en las demás.") | |
| C6 | En **Ajustes → Categorías**, desactivar otra categoría, volver a activar *Ropa*, intentar desactivar *Otros*, cerrar la app y volver a entrar | Los cambios persisten (ninguna categoría se borra), *Otros* no se puede desactivar y el contador de categorías activas coincide | |
| C7 | **Instalación limpia:** borrar los datos de Gastos (o reinstalar) y abrir la app | Vuelve a redirigir a **"Elegí tus categorías"** con las 7 categorías de D12 sembradas por `onCreate` sin duplicados, todas premarcadas | |

## F4 · OCR

> Se prueba con la beta de `v1.0.0`, en el **Samsung A32** y en el **Tecno Spark 20 Pro** (gama baja). ML Kit no corre en Robolectric ni en el CI, así que la precisión real sobre comprobantes bolivianos, el funcionamiento sin conexión y el consumo de memoria con R8 activado se validan acá.

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| O1 | **OCR sin conexión (modelo empaquetado):** activar **modo avión** en el celular, sacar una captura sobre un comprobante (o sobre una imagen de comprobante abierta en la galería marcada temporalmente como banca para que `screenText` quede vacío) y exportar desde **Ajustes → Exportar capturas** | El export termina sin internet ni descargas de Google Play Services; al abrir `captures.json` en la compu, la captura sin `screenText` trae `ocrText` con el monto, la fecha y el destinatario legibles | |
| O2 | **Prioridad al texto directo:** sobre una banca donde accesibilidad sí lee el texto (`screenText` completo), exportar las capturas y revisar `captures.json` | La captura conserva `screenText` y deja `ocrText` en `null` (el OCR no corre cuando ya hay texto directo) | |
| O3 | **Captura en efectivo:** hacer una captura sobre WhatsApp (sin imagen) y exportar | En `captures.json`, `screenshotFile`, `screenText` y `ocrText` quedan en `null` | |
| O4 | **R8 y memoria en gama baja (Tecno):** con el APK de release (`v1.0.0-beta.N`, con R8 activado) y al menos 10 capturas con comprobantes sin `screenText`, medir la memoria con `adb shell dumpsys meminfo io.github.glfrancodev.gastos` antes, durante y después de exportar (o procesar con el worker); luego exportar una segunda vez | No se cierra por `OutOfMemoryError` ni por clases removidas por R8; se ve el progreso "Leyendo comprobantes N/M…", los montos con comas y puntos bolivianos (`1.250,00` / `25,50`) se leen bien, tras terminar el lote la memoria nativa baja al liberarse el reconocedor (`release()`) y la segunda exportación ya no repite el OCR | |
| O5 | **Cancelación:** iniciar una exportación con varias capturas que requieran OCR y tocar **Volver** mientras dice "Armando el zip…" | Se cancela sin colgarse y no queda un zip parcial en `cache/exports` | |

## F4 · Modelo de gasto

> Se prueba con la beta de `v1.0.0`, en el **Samsung A32**. Los tests de Robolectric ya cubren la migración 2→3 y las reglas de reproceso; acá solo se verifica la actualización sobre una base real.

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| G1 | **Actualización desde `v0.5.0-…` (migración 2→3):** en un celular con una versión que ya tenga categorías (la primera con la tabla `categories`) y capturas guardadas, instalar la nueva encima sin desinstalar y abrir la app | No se cierra ni pierde datos: las capturas y sus archivos siguen en **Ajustes → Capturas** y las categorías elegidas se conservan. (Hasta que llegue la lista de gastos, la tabla nueva no se ve; si hace falta, `adb shell run-as io.github.glfrancodev.gastos.debug sqlite3 databases/gastos.db ".tables"` muestra `expenses`; `run-as` solo funciona con el APK de debug, no con el de release.) | |
| G2 | **Actualización desde `v0.4.0` (cadena 1→3):** igual que C1, pero desde una instalación de `v0.4.0` con capturas | La app abre, las capturas siguen y aparece la elección de categorías | |

## F4 · Procesamiento

> Se prueba con la beta de `v1.0.0`, en el **Samsung A32** y después en el **Tecno**, con la API key cargada. Los tests con fakes cubren las etapas y los errores; acá se verifica WorkManager real, la red y OpenAI.

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| P1 | Con key y categorías elegidas, hacer una captura en una banca (pago QR) y esperar unos 3 minutos con internet | En **Ajustes → Capturas** pasa a "lista" y aparece su gasto con el monto del comprobante | |
| P2 | Hacer una captura en efectivo diciendo "pan diez y leche quince" | Quedan dos gastos (Bs 10 y Bs 15) en la categoría de comida | |
| P3 | Hacer una captura en modo avión y sacar el modo avión después de 5 minutos | La captura se procesa sola al volver la red, sin abrir la app | |
| P4 | Sin key cargada, hacer dos capturas; después cargar la key | Quedan pendientes sin gastar intentos y se procesan al guardar la key | |
| P5 | Cargar una key inválida y hacer una captura | La captura queda pendiente (no "fallida"); al corregir la key, se procesa | |
| P6 | Mientras se procesa una captura, matar el proceso (`adb shell am kill io.github.glfrancodev.gastos`) o reiniciar el celular. No usar "Forzar detención": deja la app detenida y Android no corre sus trabajos hasta abrirla | La captura se retoma sola en la próxima corrida y termina | |
| P7 | En el Tecno (HiOS), con ahorro de batería en su valor normal, dejar capturas pendientes y no abrir la app por un día | El respaldo diario las procesa; si no, anotar el resultado para el ADR 0005 | |

## F4 · Arnés de evaluación de IA

> Corre **solo a mano en la JVM**, fuera de `testDebugUnitTest` y del CI. Reusa el código de producción (`ExtractionPrompt`, `ExtractionRules`, `TranscriptionRequest.withLanguageHint` y `HttpOpenAiClient`) sobre tus capturas reales en `samples/` (ignorado por git) y genera un reporte **solo con números** para elegir el modelo del ADR 0006.

### 1. Preparar `samples/` (fuera de git)

1. Exportá tus capturas desde **Ajustes → Exportar capturas** (después de `feat/f4-ocr`, así los comprobantes sin `screenText` ya traen `ocrText` calculado en el celular; ML Kit no corre en la JVM).
2. Armá una carpeta `samples/<captureId>/` por muestra en la raíz del repo (ver sección 7 del plan):
   - `capture.json`: la entrada correspondiente de `captures.json` (`formatVersion = 1`, con `screenText`, `ocrText` —`null` si no corrió, `""` si corrió sin texto—, `transcriptText` y `ocrError` opcional).
   - El archivo de audio (`<audioFile>` o `audio/<audioFile>`) y, si corresponde, la imagen (`<screenshotFile>`, que nunca se envía a OpenAI).
   - `expected.json` etiquetado a mano:
     ```json
     {
       "items": [
         { "amountCents": 2500, "category": "Mercado/comida", "payee": "Opcional" }
       ]
     }
     ```
     - `amountCents` es un entero positivo en centavos de boliviano (Bs 25,00 → `2500`). Si una captura legítimamente no tiene gastos, usá `"items": []`.
     - `category` acepta el nombre de la categoría (por ejemplo `"Mercado/comida"`, `"Servicios (luz, agua, internet)"`, `"Otros"`) o su `id` (`"mercado_comida"`, `"servicios"`, `"otros"`).
     - Por defecto usa las 7 categorías iniciales de D12 (`DefaultCategories.ALL`); si necesitás otra lista, podés poner `samples/categories.json` (arreglo de `{id, name, enabled?, sortOrder?}`) o un campo `categories` dentro de `capture.json`.
   - Las carpetas que tengan `capture.json` pero todavía no tengan `expected.json` se omiten y se informan como "sin etiquetar".

### 2. Correr el arnés

Exportá `OPENAI_API_KEY` en el entorno (solo de un proyecto con límite de gasto; el arnés la lee únicamente del entorno y jamás la imprime ni la guarda) y ejecutá la tarea Gradle `:app:evaluateExtraction`:

```bash
source ~/sdks/env.sh
export OPENAI_API_KEY="sk-..."

# Corrida chica de prueba (5 muestras, barata)
./gradlew evaluateExtraction -Peval.limit=5

# Comparar candidatos del plan (por defecto: gpt-6-luna y gpt-5-mini)
./gradlew evaluateExtraction -Peval.models=gpt-6-luna,gpt-5-mini -Peval.effort=low

# Reutilizar transcriptText del export (no pagar transcripción de nuevo)
./gradlew evaluateExtraction -Peval.reuseTranscript=true
```

### 3. Opciones disponibles

Todas las opciones salvo `OPENAI_API_KEY` se pueden pasar como propiedad Gradle (`-Peval.*`, con prioridad) o variable de entorno (`EVAL_*`):

| Propiedad Gradle | Variable de entorno | Por defecto | Qué controla |
|---|---|---|---|
| *(no existe)* | `OPENAI_API_KEY` | *(obligatoria)* | API key de OpenAI; solo por variable de entorno |
| `-Peval.models` | `EVAL_MODELS` | `gpt-6-luna,gpt-5-mini` | Lista separada por comas de modelos de extracción a comparar (p. ej. `gpt-5-nano,gpt-6-luna,gpt-5-mini`) |
| `-Peval.effort` | `EVAL_REASONING_EFFORT` | `low` | `reasoning.effort` (`none`, `low`, `medium`, `high`, o `unset` para omitir el campo) |
| `-Peval.transcriptionModel` | `EVAL_TRANSCRIPTION_MODEL` | `gpt-transcribe` | Modelo para `/v1/audio/transcriptions` (usa `languages[]` en `gpt-transcribe` y `language` en modelos anteriores) |
| `-Peval.samplesDir` | `EVAL_SAMPLES_DIR` | `samples` | Carpeta de muestras (relativa a la raíz del repo o absoluta) |
| `-Peval.limit` | `EVAL_LIMIT` | *(sin tope)* | Cantidad máxima de muestras etiquetadas (ordenadas por `captureId`) para pruebas baratas |
| `-Peval.reuseTranscript` | `EVAL_REUSE_TRANSCRIPT` | `false` | `true` reutiliza `transcriptText` de `capture.json` si no es `null` |
| `-Peval.outputDir` | `EVAL_OUTPUT_DIR` | `app/build/reports/evaluation` | Carpeta donde se guardan `report-AAAAMMDD-HHMMSS.md` y `latest.md` (dentro de `build/`, ignorada por git) |
| `-Peval.prices` | `EVAL_PRICES` | Tabla interna | Overrides de precios separados por coma: `<modelo>:<inUsd>:<outUsd>` (por millón de tokens) o `transcribe:<modelo>:<usdPorMin>` |

### 4. Cómo leer el reporte (para ADR 0006)

- Los errores pasajeros (límite de velocidad, servidor, timeout, red) se reintentan dos veces (a los 2 y 10 segundos) para que un corte no cuente como desacierto del modelo. Si igual fallan, el código aparece en el reporte: si son muchos, conviene volver a correrlo antes de usar los números para el ADR 0006. Si falla la transcripción de un audio y el export trae `transcriptText`, se usa ese.
- El reporte sale por consola y se guarda en `app/build/reports/evaluation/latest.md` (y una copia con fecha y hora). Solo contiene **números, porcentajes, códigos de error y `captureId`**: nunca imprime textos de comprobantes, transcripciones, destinatarios ni montos.
- **Emparejamiento:** cuando una muestra tiene varios ítems, cada ítem esperado se empareja 1 a 1 con a lo sumo un ítem extraído maximizando primero los montos exactos y, a igual cantidad de montos, las categorías exactas. Los ítems esperados faltantes cuentan como desacierto.
- **Metas de la sección 7:** monto QR con texto ≥ 95 %, monto en audios de efectivo ≥ 90 %, categoría exacta ≥ 80 %.
- La transcripción corre una sola vez por muestra en cada ejecución y se comparte entre todos los modelos comparados. Si una muestra tiene imagen sin `screenText` ni `ocrText`, se cuenta en "imágenes sin texto".
- Con los números de `latest.md` se escribe el **ADR 0006** (`docs/f4-adr-modelo`).

## F4 · Lista de gastos y reproceso

> Se prueba con la beta de `v1.0.0`, en el **Samsung A32** y en el **Tecno de la usuaria principal**, con al menos un gasto de banca (con captura y audio) y uno de efectivo (solo audio) ya procesados. Los tests de Robolectric cubren el formateo, la validación, los ViewModels y `reprocessNow`; acá se verifica la legibilidad real de los comprobantes, el audio con `MediaPlayer`, el `DatePicker` y la experiencia en pantalla chica.

| # | Qué hacer | Qué tiene que pasar | Resultado |
|---|---|---|---|
| L1 | Abrir **Gastos** (con el botón activo y también con el servicio apagado) y tocar **Ver mis gastos** | Se abre **Mis gastos** con los gastos ordenados del más nuevo al más antiguo, mostrando monto en Bs (`Bs 25,50`), categoría, destinatario, fecha en hora de Bolivia y descripción; **Volver** regresa a Inicio | |
| L2 | En un gasto de banca, tocar **Ver captura** | Se abre la imagen del comprobante legible (monto y destinatario se leen bien) sin trabar el celular ni cerrar la app por falta de memoria | |
| L3 | Tocar **Escuchar audio** en un gasto y luego **Detener** (y probar salir con **Atrás** o **Home** mientras suena) | El audio se reproduce claro y se corta al tocar **Detener** o al salir de la pantalla | |
| L4 | Tocar **Qué entendió la IA** en un gasto con audio (y en uno cuyo audio fue silencio) | Muestra la transcripción guardada (o "No se escuchó texto claro en el audio." si fue silencio) | |
| L5 | Tocar **Editar**, probar monto inválido (`0`), cambiar monto con coma (`35,50`) y con punto (`35.50`), cambiar categoría (solo aparecen las habilitadas más "Otros"), destinatario, fecha usando el botón **Calendario** y descripción, y tocar **Guardar cambios** | El monto inválido muestra error sin guardar; al guardar, el botón grande (≥ 64 dp) cierra el editor, la fecha elegida en el calendario coincide exactamente con el día elegido (sin correrse por UTC-4), el gasto aparece con la etiqueta **Corregido** y persiste tras cerrar y abrir la app | |
| L6 | Tocar **Borrar** en un gasto, cancelar primero y confirmar después | Al cancelar sigue en la lista; al confirmar desaparece de **Mis gastos**, mientras la captura original sigue en *Ajustes → Capturas* | |
| L7 | En **Ajustes → Capturas**, revisar una captura fallida (`FAILED`) y tocar **Reintentar** | Debajo de "Error al procesar" aparece el motivo en palabras simples (sin códigos raros ni datos personales); al tocar **Reintentar** vuelve a "Sin procesar" y WorkManager la procesa con internet | |
| L8 | En **Ajustes → Capturas**, tocar **Reprocesar** en una captura `DONE` cuyos gastos **no** fueron editados ni borrados | No pide confirmación: se pone en cola directo y actualiza sus gastos | |
| L9 | En **Ajustes → Capturas**, tocar **Reprocesar** en una captura `DONE` donde editaste un gasto en L5 (o borraste uno en L6); confirmar y salir de la pantalla enseguida con **Volver** | Antes de ejecutar pide confirmación explicando que tus gastos corregidos se conservan y puede quedar algún duplicado; al confirmar sigue corriendo aunque salgas de la pantalla, conserva el gasto editado y agrega el nuevo resultado de la IA | |

## Próximas fases

Los pasos de F4–F5 se agregan acá en sus PRs.
