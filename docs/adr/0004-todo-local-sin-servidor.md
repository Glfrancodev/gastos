# 0004 · Todo local y sin servidor; API key en el celular hasta E4

- **Estado:** aceptada
- **Fecha:** 2026-12-04
- **Decisiones relacionadas:** D2, D5 ([investigación](../planificacion/INVESTIGACION-INICIAL.md#8-decisiones-tomadas))

## Contexto

Cada persona ve solo su propio análisis en su celular (D2). Es un proyecto personal, sin cuentas de usuario. Las capturas, los audios y los gastos son datos personales sensibles.

## Decisión

- **Todo vive en el celular:** Room para los datos, archivos en la carpeta privada de la app. Sin servidor, sin cuentas, sin sincronización.
- **Respaldo automático de Android apagado** para archivos y preferencias (incluida la API key). La base se decide en F2 (propuesta: también fuera).
- **API key de OpenAI en el celular** (D5): se carga en Ajustes, se cifra con Android Keystore (AES-GCM) y nunca se exporta ni se loguea. Proyecto de OpenAI propio con límite de gasto mensual.
- **Antes de publicar la app para terceros, la key tiene que salir del celular** (extra E4: proxy).

## Alternativas consideradas

- **Servidor propio con sincronización:** innecesario si cada uno ve lo suyo; agrega costo, mantenimiento y una superficie de datos personales.
- **Proxy desde el día uno:** más seguro, pero innecesario mientras la app la usen solo el autor y la usuaria principal.

## Consecuencias

- Si se pierde el celular, se pierden los datos (salvo el export manual de F3 y, más adelante, el CSV de E3).
- Nada que mantener del lado del servidor.
- E4 es obligatorio antes de cualquier distribución a terceros.
