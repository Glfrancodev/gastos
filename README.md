# Gastos

App para Android que registra gastos con **un toque y la voz**. Un botoncito flotante saca una captura del comprobante (si estás en tu banca) y graba un audio ("veinticinco de carne"). Después, la app arma el gasto con IA y te muestra en qué se va la plata.

Pensada para alguien que paga con QR desde varias bancas (Unión, Económico, Altoke, Yape…) y a veces en efectivo, y que no quiere anotar nada a mano.

> **Estado:** en desarrollo (F0, fundaciones). Ver el [plan de implementación](docs/planificacion/PLAN-IMPLEMENTACION.md).

## Cómo funciona

1. Pagás con QR (o en efectivo).
2. Tocás el botón flotante.
3. Decís qué compraste.
4. La app guarda todo en el celular y, cuando hay internet, lo convierte en un gasto con monto, fecha, destinatario y categoría.

Todo vive en el celular: no hay cuentas ni servidor. Ver [privacidad](docs/privacidad/README.md).

## Instalar

Bajá el APK de la [última release](../../releases/latest) e instalalo. Los pasos de configuración del celular están en [docs/USO.md](docs/USO.md).

## Compilar

Requisitos: JDK 17 y el SDK de Android (API 37).

```bash
./gradlew assembleDebug          # APK de debug en app/build/outputs/apk/debug/
./gradlew -p buildSrc test                              # tests del cálculo de la versión
./gradlew spotlessCheck detekt lint testDebugUnitTest   # lo mismo que revisa el CI
./gradlew spotlessApply          # corrige el formato
```

## Documentación

- [Investigación inicial](docs/planificacion/INVESTIGACION-INICIAL.md)
- [Plan de implementación](docs/planificacion/PLAN-IMPLEMENTACION.md)
- [Mapa del código](docs/MAPA-DEL-CODIGO.md)
- [Decisiones de arquitectura (ADRs)](docs/adr/README.md)
- [Pruebas manuales](docs/PRUEBAS-MANUALES.md)
- [Cómo contribuir](CONTRIBUTING.md)

## Licencia

© 2026 Glfrancodev. **Todos los derechos reservados.** El código es visible, pero no se otorga ninguna licencia de uso, copia, modificación ni distribución.
