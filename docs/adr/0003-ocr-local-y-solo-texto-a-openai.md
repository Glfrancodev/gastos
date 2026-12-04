# 0003 · OCR local; a OpenAI solo va texto y audio

- **Estado:** aceptada
- **Fecha:** 2026-12-04
- **Decisiones relacionadas:** D3, D4 ([investigación](../planificacion/INVESTIGACION-INICIAL.md#8-decisiones-tomadas))

## Contexto

Cada captura tiene que convertirse en un gasto (monto, fecha, destinatario, categoría). El audio necesita transcripción y el comprobante necesita leerse. El autor prioriza no pagar por procesamiento de imágenes, y las capturas tienen datos personales.

## Decisión

- **Texto del comprobante:** primero, el texto leído directamente de la pantalla por el servicio de accesibilidad; si no hay, **OCR local con ML Kit** (modelo empaquetado, funciona sin conexión y no tiene costo por uso).
- **Audio:** transcripción con OpenAI (`gpt-4o-mini-transcribe`).
- **Extracción:** un modelo de texto barato de OpenAI con salida JSON estricta (`/v1/responses`), elegido con un arnés de evaluación sobre capturas reales (ADR 0006).
- **La imagen nunca sale del celular.** A OpenAI solo van el audio y texto.
- Lo determinístico (medio de pago, banca, fecha por defecto, moneda) lo decide la app, no la IA.

## Alternativas consideradas

- **Mandar la imagen a un modelo con visión:** más simple y robusto ante cambios de diseño de las bancas, pero cuesta procesamiento de imagen y saca la captura del celular.
- **Reglas fijas por banca:** frágiles si la banca cambia su diseño; quedan como extra (E5) para ahorrar llamadas en comprobantes conocidos.
- **Transcripción local:** calidad dudosa con ruido de mercado en un celular de gama baja; queda como extra (E6).

## Consecuencias

- Costo estimado menor a US$ 0,20 por persona por mes (unos 150 gastos).
- El OCR solo corre en Android: el arnés de evaluación usa el `ocrText` calculado en el celular y exportado.
- Modelos configurables para sobrevivir a cambios de OpenAI.
