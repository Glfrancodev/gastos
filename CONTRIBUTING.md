# Cómo contribuir

## Flujo

1. Tomá la siguiente tarea sin marcar del [plan](docs/planificacion/PLAN-IMPLEMENTACION.md).
2. Creá una rama desde `main`: `feat/…`, `fix/…`, `docs/…`, `chore/…`, `ci/…`, `test/…` o `refactor/…`, con la fase y el tema (`feat/f2-grabacion`).
3. Commits con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/): el tipo en inglés y la descripción en español (`feat(capture): guardar el audio aunque falle la captura`).
4. Antes de abrir el PR, corré lo mismo que el CI:
   ```bash
   ./gradlew -p buildSrc test
   ./gradlew spotlessCheck detekt lint testDebugUnitTest
   ```
5. Abrí el PR con la plantilla. `main` está protegida: PR obligatorio, check `build` en verde, historial lineal y rama al día.
6. Un PR activo a la vez. Se mergea con squash. Después de cada merge, se rebasa la siguiente rama.

## Definition of Done

- Tests de lo nuevo y CI en verde.
- [Mapa del código](docs/MAPA-DEL-CODIGO.md) al día si se agregan, mueven o cambian de rol archivos.
- Tareas marcadas `[x]` con el número de PR y estado de la fase actualizado en el plan, en el mismo PR.
- Pasos de prueba manual en [docs/PRUEBAS-MANUALES.md](docs/PRUEBAS-MANUALES.md) cuando algo solo se puede probar en el celular.
- [Privacidad](docs/privacidad/README.md) al día si cambian los datos guardados o enviados.
- ADR nuevo en [docs/adr/](docs/adr/README.md) si hubo una decisión de arquitectura.

## Reglas de código

- Plata en `Long` de centavos; fechas con `java.time` en `America/La_Paz`.
- Sin `!!` ni `GlobalScope` en producción (lo revisa detekt).
- Textos visibles en `strings.xml`, en español con voseo. Código y comentarios en inglés.
- Logs sin datos personales: solo ids, estados y códigos de error.
- **Ningún dato real en el repo:** capturas, audios y comprobantes de prueba van en `samples/` (ignorado por git).

## Releases

- **Pruebas en dos etapas:** antes del merge, prueba rápida en el celular (solo de lo que el CI no cubre) con el APK de debug del PR; las pruebas completas, en una beta.
- **Beta:** tag `vX.Y.Z-beta.N` en `main` (N de 1 a 98). El workflow de release compila, firma y la publica en GitHub Releases como *pre-release*. Si falla algo, PR de corrección y `beta.N+1`.
- **Estable:** cuando una beta pasa las pruebas, tag `vX.Y.Z` en `main`. Se publica como última versión, que es la única que recibe la usuaria principal. No se puede sacar una beta de una versión ya publicada.
- `versionName` sale del tag y `versionCode = (MAJOR*10000 + MINOR*100 + PATCH)*100 + etapa`, con etapa `N` en `beta.N` y `99` en la estable (la función está en `buildSrc`, con sus tests). Así cada beta sube el número, la estable queda arriba de sus betas, y MINOR y PATCH no pasan de 99.
- La firma usa estos secrets del repo: `GASTOS_KEYSTORE_BASE64`, `GASTOS_KEYSTORE_PASSWORD`, `GASTOS_KEY_ALIAS`, `GASTOS_KEY_PASSWORD`. Cómo crear la keystore: [docs/PRUEBAS-MANUALES.md](docs/PRUEBAS-MANUALES.md).
- La keystore de release se guarda con copias fuera del servidor. Si se pierde, ninguna versión nueva se instala encima de la vieja.
