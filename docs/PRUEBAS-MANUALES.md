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

## Próximas fases

Los pasos restantes de F2 (grabación, flujo completo y casos borde) y F3 (prueba con la usuaria principal) se agregan acá en los PRs de cada fase.
