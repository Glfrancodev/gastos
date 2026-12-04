# 0002 · Captura con servicio de accesibilidad; plan B por "Compartir comprobante"

- **Estado:** aceptada; se valida banca por banca en F1 (ADR 0005)
- **Fecha:** 2026-12-04
- **Decisiones relacionadas:** D1, D8, D14 ([investigación](../planificacion/INVESTIGACION-INICIAL.md#8-decisiones-tomadas))

## Contexto

Al pagar con QR no llega notificación (D8), así que el gasto se tiene que capturar en el momento con un gesto mínimo: un botón flotante que, al tocarlo, saca una captura del comprobante y graba un audio (D1). La usuaria no tolera pasos extra ni diálogos.

## Decisión

Un **servicio de accesibilidad** propio que:

- Dibuja el botón como superposición `TYPE_ACCESSIBILITY_OVERLAY`. Android trata esas ventanas como confiables; las apps de banco pueden ocultar las superposiciones comunes con `setHideOverlayWindows`, y probablemente no estas (a validar).
- Al tocar el botón, detecta la app en pantalla con `getWindows()`. Solo si es una banca configurada, saca la captura con `takeScreenshot` (API 30+, sin diálogo) y lee el texto de la pantalla.
- Se declara con `isAccessibilityTool=false`, lee la pantalla solo al tocar el botón y no hace llamadas de red.

**Plan B por banca** (si F1 muestra que una banca bloquea la captura, oculta el botón o se niega a funcionar con el servicio activo): la app se registra como destino de "Compartir" (`ACTION_SEND`, `image/*`). Desde "Compartir comprobante" de la banca se elige Gastos y se abre la grabación con la imagen adjunta. Para efectivo, un botón flotante común (`SYSTEM_ALERT_WINDOW`) que solo graba audio.

**Plan C:** solo audio para esa banca.

## Alternativas consideradas

- **Leer notificaciones bancarias:** no llegan al pagar (D8).
- **MediaProjection** para capturar: pide confirmación antes de cada sesión y el permiso no se reutiliza; fricción en cada gasto. Tampoco captura ventanas con `FLAG_SECURE`.
- **Bot de WhatsApp:** cada pago con QR exige reenviar una captura; requiere servidor.

## Consecuencias

- Requiere "Permitir configuración restringida" (Android 13+, APK instalado a mano) y activar la accesibilidad: lo hace el autor una vez.
- Riesgos a validar en F1 y F3: bancas que bloquean capturas (`FLAG_SECURE`), que ocultan superposiciones o que detectan servicios de accesibilidad; HiOS cerrando el servicio.
- La regla de privacidad (no guardar nada de apps que no son bancas) se cumple en el propio servicio.
