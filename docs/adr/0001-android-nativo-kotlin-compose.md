# 0001 · Android nativo con Kotlin + Jetpack Compose

- **Estado:** aceptada
- **Fecha:** 2026-12-04
- **Decisiones relacionadas:** D7, D14 ([investigación](../planificacion/INVESTIGACION-INICIAL.md#8-decisiones-tomadas))

## Contexto

La app solo existe para Android (D7): el botón flotante, la captura de pantalla y la lectura de la pantalla dependen del servicio de accesibilidad, que iOS no tiene. Los celulares son un Samsung A32 (desarrollo) y un Tecno de gama baja con HiOS (la usuaria principal).

## Decisión

App **nativa en Kotlin**, UI en **Jetpack Compose + Material 3**, un solo módulo Gradle (`:app`), sin framework de inyección de dependencias (un `AppContainer` armado a mano).

La toolchain parte de la combinación ya probada en micparty en el mismo VPS y en GitHub Actions: AGP 9.5.2, Kotlin 2.4.21, Gradle 9.9.2, JDK 17, `compileSdk 37`. `minSdk 30`, porque `takeScreenshot` del servicio de accesibilidad existe desde Android 11.

## Alternativas consideradas

- **Flutter / React Native:** lo difícil (servicio de accesibilidad, superposición, captura) es nativo igual; los plugins existentes terminan siendo un servicio Kotlin con una capa encima. Agregan una capa sin beneficio para una app solo Android.
- **Vistas XML:** más código por pantalla que Compose.
- **Varios módulos (como micparty):** innecesario para el tamaño de esta app (YAGNI).

## Consecuencias

- Acceso directo a todas las APIs de plataforma que el producto necesita.
- Sin iOS, nunca (con este enfoque).
- Tests de UI y de Room en la JVM con Robolectric (API 35, porque Robolectric todavía no trae la 37).
