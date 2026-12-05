# Pruebas manuales

Lo que no se puede probar en el CI (celulares reales, bancas, accesibilidad, micrófono, HiOS) se prueba a mano. El agente escribe los pasos; los resultados los anota el autor.

## Cómo instalar una versión para probar

- **Versión de un PR (debug):** en el PR, *Checks → build → Artifacts → `gastos-debug-apk`*. Se instala como "Gastos (debug)", al lado de la versión normal. Desde la laptop: `adb install -r app-debug.apk`.
- **Versión publicada (release):** bajar `gastos-vX.Y.Z.apk` de [Releases](../../../releases) e instalarlo encima de la anterior.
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

## Próximas fases

Los pasos de F1 (spike de captura), F2 (flujo completo) y F3 (prueba con la usuaria principal) se agregan acá en los PRs de cada fase.
