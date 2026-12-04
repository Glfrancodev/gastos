# Pruebas manuales

Lo que no se puede probar en el CI (celulares reales, bancas, accesibilidad, micrófono, HiOS) se prueba a mano. El agente escribe los pasos; los resultados los anota el autor.

## Cómo instalar una versión para probar

- **Versión de un PR (debug):** en el PR, *Checks → build → Artifacts → `gastos-debug-apk`*. Se instala como "Gastos (debug)", al lado de la versión normal. Desde la laptop: `adb install -r app-debug.apk`.
- **Versión publicada (release):** bajar `gastos-vX.Y.Z.apk` de [Releases](../../../releases) e instalarlo encima de la anterior.
- **Antes de llevar una versión al Tecno de la usuaria principal:** instalarla primero en tu A32 **encima de la versión anterior, con datos**, y verificar que no se perdió nada.

## Keystore de release (F0, una sola vez)

1. Crear la keystore (te pide las contraseñas; guardalas en tu gestor de contraseñas):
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

## F0 · Prueba sin código: ¿las bancas dejan sacar captura del comprobante?

En la pantalla del comprobante de un pago, sacar una captura normal (**encendido + bajar volumen**) y fijarse si cada banca tiene un botón **"Compartir comprobante"**.

| Banca | Celular | ¿Captura normal? (sí / sale negra / "no se permite") | ¿Tiene "Compartir comprobante"? | Notas |
|---|---|---|---|---|
| Banco Unión | A32 |  |  |  |
| Altoke (BancoSol) | A32 |  |  |  |
| Banco Mercantil | A32 |  |  |  |
| Banco Ganadero | A32 |  |  |  |
| Banco Económico | Tecno (usuaria principal) |  |  |  |
| Yape | Tecno (usuaria principal) |  |  |  |

## F0 · Instalar `v0.1.0`

- [ ] El APK de `v0.1.0` se baja de Releases y se instala en el A32.
- [ ] Abre la pantalla "Gastos".

## Próximas fases

Los pasos de F1 (spike de captura), F2 (flujo completo) y F3 (prueba con la usuaria principal) se agregan acá en los PRs de cada fase.
