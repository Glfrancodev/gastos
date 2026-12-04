# Privacidad

> Qué datos guarda la app, dónde y adónde van. Se actualiza en cada PR que cambie los datos guardados o enviados. **Esqueleto:** se completa a medida que avanzan las fases.

## Principios

- **Todo vive en el celular.** Sin cuentas ni servidor ([ADR 0004](../adr/0004-todo-local-sin-servidor.md)).
- **Respaldo automático de Android apagado**: nada va a la nube de Google ni pasa a otro celular en una transferencia.
- **El servicio de accesibilidad lee la pantalla solo cuando se toca el botón**, y solo guarda algo si la app en pantalla es una banca configurada ([ADR 0002](../adr/0002-captura-con-servicio-de-accesibilidad.md)).
- **A OpenAI solo van el audio y el texto del comprobante; nunca la imagen** ([ADR 0003](../adr/0003-ocr-local-y-solo-texto-a-openai.md)).
- **Logs sin datos personales.**
- **Nada real en el repo:** los datos de prueba viven en `samples/`, fuera de git.

## Inventario de datos

| Dato | Dónde se guarda | ¿Sale del celular? | Retención | Desde |
|---|---|---|---|---|
| — | — | — | — | F0: la app todavía no guarda nada |

Se completa en F2 (capturas y audios), F4 (gastos, categorías, API key, envíos a OpenAI) y F5 (retención).

## Terceros

| Servicio | Qué recibe | Política | Desde |
|---|---|---|---|
| — | — | — | F4: OpenAI ([uso de datos de la API](https://developers.openai.com/api/docs/guides/your-data)) |

## Marco legal

A mediados de 2026, Bolivia no tenía una ley general de protección de datos personales promulgada (hay anteproyectos en trámite; ver la [investigación](../planificacion/INVESTIGACION-INICIAL.md#6-riesgos-e-incógnitas)). Igual se aplican los principios de arriba.
