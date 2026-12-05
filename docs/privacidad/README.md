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
| Últimos intentos del spike de captura (paquete de la app en pantalla, miniatura de la captura, texto leído) | Solo en la memoria de la app: hasta 10 intentos, se borran al cerrarse el proceso o con "Borrar intentos". Nunca se escriben en disco ni en logs | No | Hasta que se cierra la app | F1 (spike) |

**Spike de F1:** para medir, el botón captura cualquier app, no solo bancas. Es una excepción del spike, que solo se instala en el A32 del autor; desde F2 la captura y el texto se limitan a las bancas configuradas ([ADR 0002](../adr/0002-captura-con-servicio-de-accesibilidad.md)). El servicio saltea los campos de contraseña al leer el texto.

Se completa en F2 (capturas y audios), F4 (gastos, categorías, API key, envíos a OpenAI) y F5 (retención).

## Terceros

| Servicio | Qué recibe | Política | Desde |
|---|---|---|---|
| — | — | — | F4: OpenAI ([uso de datos de la API](https://developers.openai.com/api/docs/guides/your-data)) |

## Marco legal

A mediados de 2026, Bolivia no tenía una ley general de protección de datos personales promulgada (hay anteproyectos en trámite; ver la [investigación](../planificacion/INVESTIGACION-INICIAL.md#6-riesgos-e-incógnitas)). Igual se aplican los principios de arriba.
