# Decisiones de arquitectura (ADRs)

Cada decisión importante queda en un archivo corto: contexto, decisión, alternativas y consecuencias. Una decisión aceptada no se vuelve a discutir salvo que se reabra a propósito; en ese caso se escribe un ADR nuevo que la reemplaza.

| # | Decisión | Estado | Fecha |
|---|---|---|---|
| [0001](0001-android-nativo-kotlin-compose.md) | Android nativo con Kotlin + Jetpack Compose | Aceptada | 2026-12-04 |
| [0002](0002-captura-con-servicio-de-accesibilidad.md) | Captura con servicio de accesibilidad, plan B por "Compartir comprobante" | Aceptada (a validar en F1) | 2026-12-04 |
| [0003](0003-ocr-local-y-solo-texto-a-openai.md) | OCR local; a OpenAI solo va texto y audio | Aceptada | 2026-12-04 |
| [0004](0004-todo-local-sin-servidor.md) | Todo local y sin servidor; API key en el celular hasta E4 | Aceptada | 2026-12-04 |

Próximos previstos: 0005 (resultados del spike de captura por banca, F1) y 0006 (modelo de IA elegido, F4).

## Plantilla

```markdown
# NNNN · Título

- **Estado:** propuesta | aceptada | reemplazada por NNNN
- **Fecha:** AAAA-MM-DD

## Contexto
## Decisión
## Alternativas consideradas
## Consecuencias
```
