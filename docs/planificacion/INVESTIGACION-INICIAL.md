# Investigación inicial — Gastos

> **Idea (resumida):** manejar los gastos del día a día sin ninguna fricción, para alguien que paga a veces con QR y a veces en efectivo y no sabe en qué se le va la plata.
> **Fecha:** 2026-12-03 · **Estado:** aprobada (2026-12-04)

---

## 0. Concepto (resultado de la lluvia de ideas)

**Qué es.** Una app para Android con un **botoncito flotante y translúcido** que está siempre a mano. Un toque → la app saca una **captura de pantalla** y deja grabar un **audio** ("veinticinco de carne"). Más tarde, la app convierte eso en un gasto (monto, fecha, destinatario, categoría) y muestra el análisis en una pantalla aparte.

**Para quién.** Primero la usuaria principal; si funciona, también el autor. **Cada persona usa su celular y ve solo su propio análisis.**
- Celular: un Tecno de gama baja (Android con HiOS).
- Usa con soltura WhatsApp, Facebook, TikTok y audios.
- Le cuestan los flujos con muchas instrucciones o pasos "que se dan por sentado" (por ejemplo, pedir un taxi por app).

**El problema.** Paga casi siempre con QR, pero desde **cuatro bancas distintas** (Banco Unión, Banco Económico, Altoke de BancoSol y Yape); si el QR no anda, paga en efectivo. No anota nada en ningún lado. Resultado: no hay un lugar donde ver todo junto y no sabe en qué se va la plata.

**El flujo principal (lo único que importa en el momento):**
- **Pago con QR:** paga → con el comprobante en pantalla toca el botón → dice "carne" → listo.
- **Pago en efectivo:** toca el botón → dice "cincuenta de verdura" → listo.
- Nunca escribe, nunca elige de una lista, nunca espera. Si no hay internet, se guarda igual y se procesa después.

**Lo que viene después (aparte):** procesar capturas y audios para armar los gastos, y una app con gráficos y cuentas.

**Qué NO es:**
- No se conecta a los bancos ni lee notificaciones.
- No tiene cuentas de usuario ni servidor de sincronización.
- No es para iPhone.
- No se publica en la Play Store: es un APK que instala el autor.

**Principio de diseño.** Lo difícil (permisos, configuración del sistema) lo hace el autor **una sola vez**. Ella solo toca y habla.

### Direcciones consideradas

| Dirección | Por qué no / por qué sí |
|---|---|
| A. Captura automática leyendo notificaciones bancarias | Descartada: según el autor, **al pagar no llega notificación** (solo al recibir dinero), y aunque llegara no diría *en qué* se gastó. |
| B. Bot de WhatsApp (audio y captura reenviada; resumen por chat) | Fuerte porque WhatsApp es "su terreno", pero cada pago con QR exige reenviar una captura. Además necesita un servidor 24/7 y usar la API de WhatsApp (oficial con requisitos o no oficial con riesgo de bloqueo). |
| C. App de un toque con teclado y categorías | Depende 100 % de que ella se acuerde y elija; es lo que hoy no pasa. |
| **A2 → elegida: botón flotante + captura + audio** | Un solo gesto sirve para QR y para efectivo. Se registra en el momento, cuando el gasto está fresco, y habla como en WhatsApp. |

---

## 1. La idea, entendida

**Qué hace:** registra gastos con un gesto mínimo (toque + voz) en el momento de pagar y después los procesa con IA para mostrar en qué se va la plata.

**Qué la hace distinta:**
- Captura *en el momento* con un botón que no hay que ir a buscar.
- Funciona igual para QR de cualquier banca y para efectivo.
- Está pensada para alguien que no se lleva bien con formularios ni con pasos implícitos.

**Fuera de alcance en v1:**
- Integración con bancos.
- Lectura de notificaciones o SMS.
- Presupuestos y metas.
- Multiusuario o compartir datos entre personas.
- iPhone y Play Store.
- Ingresos (solo gastos).

---

## 2. ¿Ya existe?

| Producto / proyecto | Tipo | Qué hace bien | Qué hace mal / no encaja | Enlace |
|---|---|---|---|---|
| Exp Tracker | Comercial (Play Store) | Captura gastos desde notificaciones de bancos y billeteras (SMS y correo) sin registro manual | Depende de que el banco avise cada pago; acá, según el autor, al pagar no llega aviso. No encontré mención a bancos bolivianos | [Play Store](https://play.google.com/store/apps/details?id=com.ak.exptracker) |
| Money Adjust | Comercial, solo Android | Convierte notificaciones bancarias compatibles en transacciones; datos locales en el teléfono | Mismo problema: depende de notificaciones y de bancos "compatibles" | [Product Hunt](https://www.producthunt.com/products/money-adjust) |
| Pennywise | Código abierto (F-Droid) | Referencia de código abierto para leer notificaciones financieras | Mismo enfoque basado en notificaciones | [F-Droid](https://f-droid.org/es/packages/com.pennywiseai.tracker) |
| Gasti, Dinta (bots de WhatsApp, Argentina) | Comercial | Registro por audio o foto del comprobante; la IA categoriza, pone descripción, moneda y fecha | Cada gasto lo tiene que iniciar el usuario en WhatsApp; servidor y datos de terceros | [iProfesional](https://www.iprofesional.com/tecnologia/423343-chau-excel-como-funciona-app-viral-para-registrar-tus-gastos-solo-usando-whatsapp), [iProUP](https://www.iproup.com/innovacion/53055-como-gestionar-tus-finanzas-con-ia-gracias-a-este-bot-de-whatsapp) |
| Mi Gestor (bot de WhatsApp) | Comercial (Hotmart) | Foto de recibo, audio o texto, con categorización por IA | Mismo modelo que los bots; no está pensado para Bolivia | [Hotmart](https://hotmart.com/es/marketplace/productos/mi-gestor-mx/B105812394S) |
| Fintonic | Comercial | Se conecta a las cuentas bancarias y categoriza | Disponible en España, Chile y México (nota de 2019); no en Bolivia | [Expansión](https://expansion.mx/tecnologia/2019/04/29/esta-app-te-ayuda-a-controlar-tus-gastos-a-traves-de-alertas) |
| Altoke (BancoSol) | Billetera de un banco | Pagos QR y seguimiento de ingresos y gastos | Solo ve lo que pasa por Altoke; no une las otras bancas ni el efectivo | [FinDev Gateway](https://www.findevgateway.org/es/noticias/altoke-de-bancosol-gana-el-premio-oro-de-fintech-americas-por-impulsar-la-inclusion) |

**Conclusión:**
- **El hueco:** no encontré nada que combine (1) captura en el momento con un solo gesto, (2) las cuatro bancas bolivianas más el efectivo en un solo lugar y (3) una experiencia pensada para alguien con poca tolerancia a los pasos.
- **Qué copiar:** la entrada por voz al estilo de los bots de WhatsApp y la categorización automática con IA.
- **Qué evitar:** depender de notificaciones y los formularios con varios campos.

---

## 3. Conceptos clave

**QR interoperable en Bolivia.**
- Bolivia adoptó un QR único e interoperable, de cumplimiento obligatorio para todo el sistema financiero ([ASFI](https://asfi.gob.bo/sites/default/files/2025-07/El%20uso%20del%20QR%20ha%20dinamizado%20el%20sistema%20de%20pagos%20en%20Bolivia.pdf); [BCB, informe BID](https://www.bcb.gob.bo/webdocs/10_notas_prensa/CP-48%20Informe%20BID%20sistema%20de%20pagos_okok.pdf)).
- El uso es masivo: según el BCB, citado por [eju.tv](https://eju.tv/?p=5009558), se registraron cientos de millones de transacciones QR en un año.
- Yape llegó a Bolivia en 2023 de la mano del BCP ([Gestión](https://gestion.pe/economia/empresas/yape-ingresa-a-bolivia-su-primer-paso-hacia-la-internacionalizacion-noticia/)); Altoke es la billetera de BancoSol ([App Store](https://apps.apple.com/bo/app/altoke-bancosol/id6479173387)).
- **Por qué importa:** la mayoría de los gastos de la usuaria principal deja un comprobante en pantalla. Si podemos capturarlo, el monto y el destinatario salen solos.

**Servicio de accesibilidad.**
- Es un tipo especial de componente de Android pensado para ayudar a personas con discapacidad. Puede **leer lo que hay en pantalla y actuar en nombre del usuario**, por eso Google recomienda activarlo solo en apps de confianza ([Google](https://support.google.com/android/answer/12623953?hl=en-NZ)).
- Desde Android 11 (API 30) puede **sacar capturas de pantalla** sin pedir permiso cada vez ([TakeScreenshotCallback](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService.TakeScreenshotCallback)).
- Puede dibujar ventanas propias del tipo `TYPE_ACCESSIBILITY_OVERLAY` ([LayoutParams](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_ACCESSIBILITY_OVERLAY)). Android las trata como **ventanas confiables**, a diferencia de las superposiciones comunes.
- Si hace falta, puede abrir una pantalla propia aunque la app esté en segundo plano ([inicios en segundo plano](https://developer.android.com/guide/components/activities/background-starts)).
- **Trade-off:** es la pieza que hace posible "un toque y listo", pero es un permiso delicado y algunos bancos lo miran con desconfianza (ver riesgos).

**"Configuración restringida" (Android 13+).**
- Las apps instaladas a mano (fuera de una tienda) no pueden activar accesibilidad hasta que el usuario entra a *Ajustes → Apps → la app → ⋮ → Permitir configuración restringida* ([Google](https://support.google.com/android/answer/12623953?hl=en-NZ); [Kaspersky](https://www.kaspersky.com/blog/android-restricted-settings/49991/)).
- La ruta exacta varía según el fabricante ([CleanBrowsing](https://cleanbrowsing.org/support/mobile/disable-restricted-settings-android)).
- **Por qué importa:** es un paso que hace el autor una vez, durante la instalación.

**Superposición común vs. superposición de accesibilidad.**
- **Superposición común:** la ventana de "mostrar sobre otras apps" (`TYPE_APPLICATION_OVERLAY`, permiso `SYSTEM_ALERT_WINDOW`). Desde Android 12, una app de banco puede **ocultar todas las superposiciones "no del sistema"** mientras está en pantalla, con `setHideOverlayWindows` ([Window](https://developer.android.com/reference/android/view/Window#setHideOverlayWindows(boolean))). Los expertos en seguridad lo recomiendan para las pantallas sensibles de las apps bancarias ([OneSpan](https://www.onespan.com/cybersecurity/blog/detect-prevent-overlay-attacks); [Android](https://developer.android.com/security/fraud-prevention/activities)).
- **Superposición de accesibilidad:** según la documentación, las ventanas de accesibilidad son "confiables" y las `TYPE_APPLICATION_OVERLAY` no ([LayoutParams](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_NOT_TOUCHABLE)). **Inferencia no confirmada:** un botón dibujado como superposición de accesibilidad no debería ser ocultado por el banco. Se valida en el spike.

**FLAG_SECURE (pantallas que no se pueden capturar).**
- Es una marca que una app pone en sus ventanas para impedir capturas; la captura sale en blanco o negro ([Android](https://developer.android.com/security/fraud-prevention/activities); [Sauce Labs](https://docs.saucelabs.com/mobile-apps/features/bypass-screenshot/)).
- Para el servicio de accesibilidad existe un error específico: "la ventana tiene contenido seguro" ([ScreenshotResult / código AOSP](https://gitlab.e.foundation/e/os/android_frameworks_base/-/commit/22b4f81bf06b603f029a2b3c80ff68db4a1bd229)).
- **Por qué importa:** si alguna de las cuatro bancas lo usa en el comprobante, en esa banca no hay captura posible.

**Texto de pantalla vía accesibilidad (alternativa al OCR).**
- Además de la imagen, el servicio puede leer el **texto** de la pantalla, igual que un lector de pantalla. Si funciona en las bancas, es más exacto que el OCR y no cuesta procesamiento.
- Riesgo: desde Android 14 (API 34) las apps pueden marcar vistas como "datos sensibles de accesibilidad" (`accessibilityDataSensitive`), y entonces solo las herramientas de accesibilidad declaradas pueden leerlas ([API diff 34](https://developer.android.com/sdk/api_diff/34/changes/android.view.accessibility.AccessibilityNodeInfo); [Android Developers Blog](https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html?hl=es_419)).
- **No confirmado** si `FLAG_SECURE` también bloquea la lectura de texto. Se mide en el spike.

**OCR local (reconocimiento de texto en el celular).**
- ML Kit Text Recognition v2 de Google corre en el dispositivo y reconoce alfabeto latino ([ML Kit](https://developers.google.com/ml-kit/vision/text-recognition/android)).
- **No tiene costo por uso.** Google lo presenta como un SDK gratuito que corre en el dispositivo y funciona sin conexión ([guía de ML Kit](https://developers.google.com/ml-kit/guides)). Firebase marca la opción en el dispositivo como gratis; solo la versión en la nube tiene límite mensual gratuito ([Firebase](https://firebase.google.com/docs/ml-kit/recognize-text)). El único "costo" es el tamaño de la app y un poco de batería y procesador del celular.
- Text Recognition v2 figura como **beta** en la guía de ML Kit ([guía](https://developers.google.com/ml-kit/guides)).
- Hay dos formas de incluirlo: **empaquetado**, que agranda la app pero arranca más rápido, o **descargado por Google Play Services**, que deja la app más chica ([rutas de instalación](https://developers.google.com/ml-kit/tips/installation-paths)). Los tamaños exactos no están claros en la documentación.
- Una captura de pantalla tiene texto nítido, así que es el mejor caso para un OCR.

**Transcripción y "salida estructurada".**
- El audio se convierte a texto con un modelo de transcripción.
- Después, un modelo de texto barato recibe la transcripción más el texto de la captura y devuelve un JSON con forma fija: monto, fecha, destinatario, categoría y medio de pago. La categoría sale *solo de la lista que eligió la usuaria*.

**Ahorro agresivo de batería en Tecno/HiOS.**
- [dontkillmyapp.com](https://dontkillmyapp.com/tecno) califica a Tecno con **3/5** en agresividad para cerrar apps en segundo plano y dice que "no hay solución conocida del lado del desarrollador".
- Lo que propone son pasos del lado del usuario: desactivar "Power Saving Management For Apps", habilitar el inicio automático en Phone Master, bloquear la app en Recientes y apagar Power Boost.
- Además, en algunos Tecno/Infinix/Itel, deslizar la app fuera de Recientes la **fuerza a detenerse** ([Nala Money](https://medium.com/nala-money/the-bifurcation-of-android-6fa1cced074d)).

**Local-first con cola.**
- Todo se guarda primero en el celular. El procesamiento con IA se encola y corre cuando hay internet.
- Ella nunca espera a la red.

---

## 4. Tecnologías recomendadas

| Área | Recomendación | Por qué | Alternativa principal y por qué no | Licencia / restricciones |
|---|---|---|---|---|
| Plataforma | **Android nativo, Kotlin** | El botón, el servicio de accesibilidad y la captura son APIs nativas de Android. Los plugins de Flutter para esto terminan con un servicio Kotlin nativo y una capa Dart encima ([TypeMate](https://peerlist.io/ratulhasan/articles/typemate-building-a-systemwide-writing-assistant-for-flutter); [bubble_accessibility](https://pub.dev/packages/bubble_accessibility)) | **Flutter / React Native:** agregan una capa sin beneficio, porque la app es solo Android y lo difícil es nativo igual | Solo Android |
| UI | **Jetpack Compose** | Toolkit moderno oficial de Android para UI ([Compose](https://developer.android.com/compose)) | Vistas XML: más código para pantallas nuevas | Apache-2.0 |
| Botón flotante | **Superposición de accesibilidad** (`TYPE_ACCESSIBILITY_OVERLAY`) | Ventana "confiable"; probablemente el banco no la oculta (a validar) | `TYPE_APPLICATION_OVERLAY`: el banco puede ocultarla con `setHideOverlayWindows` ([Window](https://developer.android.com/reference/android/view/Window#setHideOverlayWindows(boolean))) | Requiere habilitar accesibilidad y "configuración restringida" |
| Captura | **`AccessibilityService.takeScreenshot`** (API 30+) | Sin diálogo de permiso en cada captura ([doc](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService.TakeScreenshotCallback)) | **MediaProjection:** pide consentimiento **antes de cada sesión** y el permiso no se puede reutilizar ([Media projection](https://developer.android.com/media/grow/media-projection)), o sea, fricción en cada gasto. **Plan B (revisión cruzada):** que la app sea destino de "Compartir comprobante" de la banca. Esquiva `FLAG_SECURE`, el ocultamiento del botón y la detección del servicio | minSdk 30 |
| Texto del comprobante | **1º texto de pantalla vía accesibilidad; 2º OCR local con ML Kit** | El texto directo es exacto y gratis; si la banca lo oculta, OCR sobre la captura ([ML Kit](https://developers.google.com/ml-kit/vision/text-recognition/android)) | Mandar la imagen a OpenAI: descartado por decisión (costo) | ML Kit: gratis, términos de Google |
| Audio | **Grabación local AAC/M4A**, en una pantallita translúcida con micrófono grande | La pantalla propia en primer plano evita las restricciones de micrófono en segundo plano; el servicio de accesibilidad puede abrirla ([inicios en segundo plano](https://developer.android.com/guide/components/activities/background-starts)) | Grabar desde un servicio en segundo plano: más restricciones de Android | — |
| Transcripción | **OpenAI `gpt-4o-mini-transcribe`** (US$ 0,003 por minuto estimado) | Barato y no guarda los audios para monitoreo de abuso (retención "None" en `/v1/audio/transcriptions`) ([precios](https://developers.openai.com/api/docs/pricing); [datos](https://developers.openai.com/api/docs/guides/your-data)) | `gpt-transcribe` (US$ 0,0045 por minuto) si la calidad no alcanza. Transcripción local: no evaluada, queda en el backlog | API key del autor |
| Estructuración | **Modelo de texto barato de OpenAI con salida JSON**; candidatos `gpt-5-nano` (US$ 0,05 / 0,40 por millón de tokens de entrada / salida), `gpt-6-luna` (0,10 / 0,50), `gpt-5-mini` (0,25 / 2,00) ([precios](https://developers.openai.com/api/docs/pricing)) | Se elige el más barato que pase las pruebas con comprobantes reales. Modelo configurable | Reglas fijas por banco: frágiles si el banco cambia su diseño. Se pueden sumar más adelante como atajo | La API no usa los datos para entrenar por defecto; guarda registros de abuso hasta 30 días ([datos](https://developers.openai.com/api/docs/guides/your-data)) |
| Cliente HTTP | **Llamadas HTTP directas (OkHttp + kotlinx.serialization)** | Son solo dos endpoints; menos dependencias | SDK oficial `openai-java` (escrito en Kotlin, Apache-2.0) ([referencia](https://developers.openai.com/api/reference/java)): no confirmé que esté soportado en Android | — |
| Base de datos | **Room (SQLite)** | Estándar en Android, funciona sin red ([Room](https://developer.android.com/training/data-storage/room)) | DataStore: no sirve para consultas de gastos | Apache-2.0 |
| Procesamiento en segundo plano | **WorkManager** | Cola con reintentos y condición "con internet" ([WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager)) | Servicio propio: más código y más expuesto a que HiOS lo cierre | Apache-2.0 |
| Gráficos (fase de análisis) | **Compose `Canvas`, sin librería** *(cambiado tras la revisión cruzada, 2026-12-04)* | Son pocas visualizaciones simples (barras); sin dependencias ni licencias que revisar | Vico ([Maven](https://central.sonatype.com/artifact/com.patrykandpatrick.vico/compose)): centrado en gráficos cartesianos y con cambios fuertes entre v2 y v3 | — |
| Distribución | **APK instalado a mano** | Sin Play Store; las políticas de la tienda complican el uso de accesibilidad | Play Store: fuera de alcance | Requiere "Permitir configuración restringida" |

**Costo estimado de IA** con OCR local, unos 5 gastos por día (150 por mes) y `gpt-5-mini`:

| Parte | Cálculo | Por mes |
|---|---|---|
| Audio | ~25 min × 0,003 | ≈ US$ 0,08 |
| Estructuración | ~100 mil tokens de entrada y ~25 mil de salida | ≈ US$ 0,08 |
| **Total por persona** | | **≈ US$ 0,15** |

Puede subir si el modelo "razona", porque esos tokens se cobran como salida. Con `gpt-5-nano` baja.

---

## 5. Arquitectura propuesta (alto nivel)

```
            ┌──────────────────────────────┐
            │ Botón flotante translúcido   │  (superposición de accesibilidad)
            └──────────────┬───────────────┘
                           │ toque
                           ▼
            ┌──────────────────────────────┐
            │ Servicio de accesibilidad    │
            │ ¿la app en pantalla es una   │
            │ de las 4 bancas?             │
            │  sí → captura + texto        │
            │  no → sin captura            │
            └──────────────┬───────────────┘
                           ▼
            ┌──────────────────────────────┐
            │ Pantallita de grabación      │  micrófono grande, "Listo"
            └──────────────┬───────────────┘
                           ▼
            ┌──────────────────────────────┐
            │ Room: "captura pendiente"    │  ← nunca se pierde, aun sin internet
            └──────────────┬───────────────┘
                           ▼  WorkManager (cuando hay internet)
   ┌──────────────────┐  ┌──────────────────┐  ┌───────────────────────────┐
   │ OCR local        │→ │ Transcripción    │→ │ Estructuración (JSON):    │
   │ (si no hubo      │  │ OpenAI           │  │ monto, fecha, destinatario,│
   │ texto directo)   │  │                  │  │ categoría ∈ elegidas,     │
   └──────────────────┘  └──────────────────┘  │ medio (QR/efectivo, banca) │
                                               └─────────────┬─────────────┘
                                                             ▼
                                               ┌───────────────────────────┐
                                               │ Room: "gasto"             │
                                               └─────────────┬─────────────┘
                                                             ▼
                                               Pantallas: lista, análisis,
                                               gráficos (fase aparte)
```

**Datos:**
- Todo vive en el celular. Solo salen hacia OpenAI el **texto** del comprobante y el **audio** (para transcribirlo).
- La captura de una pantalla que **no es una banca** no se guarda, así se evita capturar por accidente un chat u otra cosa privada.

---

## 6. Riesgos e incógnitas

| # | Riesgo | Impacto | Cómo lo validamos temprano (spike) |
|---|---|---|---|
| R1 | Alguna banca **bloquea capturas** (`FLAG_SECURE`) en el comprobante | Alto: sin captura en esa banca | **Sin código:** que la usuaria principal intente una captura normal (encendido + bajar volumen) en el comprobante de cada banca. Después, el APK de prueba con `takeScreenshot` |
| R2 | Alguna banca **se niega a funcionar** con un servicio de accesibilidad activo (pasa con Wise, Bangkok Bank, Nordea y otros) ([Bitdefender](https://community.bitdefender.com/en/discussion/100498/banking-apps-flag-bitdefender-as-unauthorised); [Wise](https://wise.com/help/articles/2VY1UipwbdHKjqRdXzq2t6/the-wise-app-does-not-work-due-to-an-accessibility-setting-what-can-i-do); [Norton](https://community.norton.com/t/app-lock-prevents-bangkok-bank-app-from-working/229119); [Guardsquare](https://guardsquare.com/blog/protecting-against-android-accessibility-services-threats)) | **Muy alto:** rompería su forma de pagar | APK de prueba con un servicio de accesibilidad vacío; abrir las 4 bancas, ver saldo y comprobantes. Si alguna se queja, se desactiva al instante. Plan B: superposición común + MediaProjection (con su confirmación), o solo audio para esa banca |
| R3 | La banca **oculta el botón** flotante en el comprobante | Alto: no hay dónde tocar | En el APK de prueba, verificar que el botón (superposición de accesibilidad) se ve sobre cada comprobante |
| R4 | No se puede leer el **texto** de la pantalla (vistas sensibles o pantalla segura) | Medio: hay que depender del OCR | APK de prueba: volcar el texto leído en cada comprobante |
| R5 | **HiOS cierra** el servicio o el botón desaparece | Medio | Aplicar los pasos de [dontkillmyapp](https://dontkillmyapp.com/tecno) y probar varios días de uso real |
| R6 | La **transcripción falla** con ruido de mercado o con su forma de hablar | Medio | Grabar 10–20 audios reales y medir los errores |
| R7 | La **estructuración se equivoca** con montos o categorías | Medio | Juego de comprobantes y audios reales; elegir el modelo más barato que acierte |
| R8 | **No adopción:** se olvida del botón o le resulta raro | Alto | Prueba de uso de una semana con ella; observar sin explicarle de más |
| R9 | La **API key** queda dentro del APK | Bajo hoy, alto si se publica | Key cargada en ajustes (no compilada) y un límite de gasto en el proyecto de OpenAI. **Antes de publicar: proxy** |
| R10 | Las pruebas se hacen en el **Galaxy A32 (Android 13)** del autor, no en el Tecno. Las bancas solo se pueden probar hasta el comprobante si hay cuenta en ellas, y el ahorro de batería de HiOS no se reproduce en Samsung | Medio | Spikes en el A32 con las bancas donde el autor tenga cuenta. **Validación final en el Tecno** con la usuaria principal: las bancas que falten y HiOS. La versión de Android del Tecno (13 o 14 según la variante) se mira en *Ajustes → Acerca del teléfono* |

**Privacidad:**
- No encontré una ley general de protección de datos promulgada en Bolivia a mediados de 2026; hay anteproyectos en trámite ([DLA Piper](https://www.dlapiperdataprotection.com/?c=BO&t=law); [AGETIC](https://agetic.gob.bo/wp-content/uploads/2024/08/DATOS-PERSONALES-PRESENTACION-ANTEPROYECTO-DE-LEY-2024-firmado.pdf)). Son fuentes secundarias y no está confirmado.
- Igual se documenta qué datos se guardan y adónde van, en `docs/privacidad/`.

---

## 7. Alcance propuesto

**Fase 0: spikes (antes de construir la app de verdad).**
1. Prueba manual sin código: capturas en el comprobante de cada banca disponible.
2. APK de prueba: servicio de accesibilidad + botón + `takeScreenshot` + lectura de texto. Se prueba en el **Galaxy A32 (Android 13)** del autor con **Banco Unión y Altoke**, las bancas que comparte con la usuaria principal (R1–R4). Si se quiere, también con Mercantil y Ganadero, que usa él.
3. Validación final en el Tecno de la usuaria principal: **Banco Económico y Yape**, que el autor no tiene, y la persistencia en HiOS (R5, R10).

**Nota de diseño:** la lista de "apps que son bancas" tiene que ser **configurable en cada celular**. La usuaria principal usa Unión, Económico, Altoke y Yape; el autor, Unión, Altoke, Mercantil y Ganadero.

**MVP: el flujo principal.**
- Botón flotante → captura (si es banca) → audio → guardado local.
- Una lista simple de "capturas" para verificar que todo quedó.
- Asistente de instalación para el autor: permisos y ajustes de HiOS, paso a paso.

**Después, en orden:**
1. **Procesamiento:**
   - OCR o texto directo, transcripción y estructuración.
   - Elegir categorías en la primera apertura.
   - Pantalla de gastos con corrección rápida.
2. **Análisis:** totales por semana y mes, por categoría y por medio de pago, con gráficos.
3. **Extras:**
   - Resumen semanal narrado por la IA.
   - Recordatorio nocturno de "¿gastaste en efectivo?".
   - Exportar a CSV.
   - Proxy para la API key.
   - Reglas fijas por banco como atajo.
   - Transcripción local.

---

## 8. Decisiones tomadas

| # | Decisión | Por qué | Fecha |
|---|---|---|---|
| D1 | Captura con **botón flotante translúcido**: un toque → captura + audio. Análisis y gráficos van aparte | Es el gesto mínimo, sirve para QR y efectivo | 2026-12-03 |
| D2 | **Cada persona ve su propio análisis** en su celular; sin cuentas ni sincronización | Lo pidió el autor; simplifica (sin servidor) | 2026-12-03 |
| D3 | **OCR local** sobre la captura; a OpenAI solo va texto (OCR + transcripción) | Ahorra procesamiento de imagen (costo) y la captura no sale del celular | 2026-12-03 |
| D4 | **Transcripción y estructuración con OpenAI** usando la API key del autor | Calidad en español boliviano y costo bajo | 2026-12-03 |
| D5 | **API key en el celular por ahora.** Antes de publicar, quitarla y usar un proxy | Prueba personal; tarea obligatoria si se publica | 2026-12-03 |
| D6 | **Categorías:** se eligen en la primera apertura; la IA clasifica solo entre las elegidas | Ella no elige nada al registrar | 2026-12-03 |
| D7 | Solo Android, **APK instalado a mano**, sin Play Store | Accesibilidad y uso personal | 2026-12-03 |
| D8 | **Sin integración bancaria ni lectura de notificaciones** | Al pagar no llega aviso; no dice "en qué" | 2026-12-03 |
| D9 | Docs y UI en español (voseo); código en inglés. **Repo público `Glfrancodev/gastos`** con CI, protección de `main`, releases SemVer y APK firmado en GitHub Releases | Configuración de la Fase 0, actualizada cuando el proyecto dejó de ser una prueba | 2026-12-03 |
| D10 | **Solo bolivianos (Bs)** | Es la única moneda que usa | 2026-12-03 |
| D11 | **Grabación:** empieza sola al tocar el botón y termina con un botón grande "Listo", con un tope de 30 s. Al terminar, vibración corta + "Anotado ✓" un segundo, sin pantallas extra | Cero decisiones en el momento | 2026-12-03 |
| D12 | **Categorías sugeridas en el primer inicio:** Mercado/comida, Casa, Transporte, Salud, Servicios (luz, agua, internet), Ropa, Otros | Punto de partida; se ajusta después con el uso | 2026-12-03 |
| D13 | **Desarrollo y spikes en el Galaxy A32 (Android 13)** del autor; validación final en el Tecno de la usuaria principal | Iterar sin depender de su celular | 2026-12-03 |

| D14 | **Stack:** Android nativo (Kotlin + Jetpack Compose), botón como superposición de accesibilidad, captura con `takeScreenshot`, texto directo de pantalla primero y OCR (ML Kit) como respaldo, Room y WorkManager | Recomendación de la sección 4, aprobada con la investigación | 2026-12-04 |
| D15 | **La lista de "apps que son bancas" es configurable en cada celular** | La usuaria principal y el autor usan bancas distintas | 2026-12-04 |

---

## 9. Preguntas abiertas

1. **Resultado de la prueba manual** de capturas en el comprobante de cada banca (R1). Es la primera tarea del plan.
2. ~~¿En qué bancas tiene cuenta el autor?~~ Respondida: Unión, Altoke, Mercantil y Ganadero. En el A32 se prueban Unión y Altoke; Económico y Yape quedan para el Tecno.
3. **Versión de Android del Tecno** (Ajustes → Acerca del teléfono). Solo hace falta para la validación final.

---

## 10. Fuentes

- ASFI — [El uso del QR ha dinamizado el sistema de pagos en Bolivia](https://asfi.gob.bo/sites/default/files/2025-07/El%20uso%20del%20QR%20ha%20dinamizado%20el%20sistema%20de%20pagos%20en%20Bolivia.pdf)
- BCB — [Informe BID sistema de pagos](https://www.bcb.gob.bo/webdocs/10_notas_prensa/CP-48%20Informe%20BID%20sistema%20de%20pagos_okok.pdf)
- eju.tv — [El BCB resalta uso del QR](https://eju.tv/?p=5009558)
- Gestión — [Yape ingresa a Bolivia](https://gestion.pe/economia/empresas/yape-ingresa-a-bolivia-su-primer-paso-hacia-la-internacionalizacion-noticia/)
- App Store — [Altoke BancoSol](https://apps.apple.com/bo/app/altoke-bancosol/id6479173387)
- FinDev Gateway — [Altoke gana premio Fintech Americas](https://www.findevgateway.org/es/noticias/altoke-de-bancosol-gana-el-premio-oro-de-fintech-americas-por-impulsar-la-inclusion)
- Play Store — [Exp Tracker](https://play.google.com/store/apps/details?id=com.ak.exptracker)
- Product Hunt — [Money Adjust](https://www.producthunt.com/products/money-adjust)
- F-Droid — [Pennywise](https://f-droid.org/es/packages/com.pennywiseai.tracker)
- iProfesional — [App para registrar gastos por WhatsApp](https://www.iprofesional.com/tecnologia/423343-chau-excel-como-funciona-app-viral-para-registrar-tus-gastos-solo-usando-whatsapp)
- iProUP — [Finanzas con IA en WhatsApp](https://www.iproup.com/innovacion/53055-como-gestionar-tus-finanzas-con-ia-gracias-a-este-bot-de-whatsapp)
- Hotmart — [Mi Gestor MX](https://hotmart.com/es/marketplace/productos/mi-gestor-mx/B105812394S)
- Expansión — [Fintonic](https://expansion.mx/tecnologia/2019/04/29/esta-app-te-ayuda-a-controlar-tus-gastos-a-traves-de-alertas)
- Android Developers:
  - [TakeScreenshotCallback](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService.TakeScreenshotCallback)
  - [WindowManager.LayoutParams](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_ACCESSIBILITY_OVERLAY)
  - [Window.setHideOverlayWindows](https://developer.android.com/reference/android/view/Window#setHideOverlayWindows(boolean))
  - [Secure sensitive activities](https://developer.android.com/security/fraud-prevention/activities)
  - [Background activity starts](https://developer.android.com/guide/components/activities/background-starts)
  - [Media projection](https://developer.android.com/media/grow/media-projection)
  - [API diff 34: AccessibilityNodeInfo](https://developer.android.com/sdk/api_diff/34/changes/android.view.accessibility.AccessibilityNodeInfo)
  - [Compose](https://developer.android.com/compose)
  - [Room](https://developer.android.com/training/data-storage/room)
  - [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager)
- Android Developers Blog — [Enhancing Android security (accessibilityDataSensitive)](https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html?hl=es_419)
- e Foundation (AOSP) — [commit sobre capturas y ventanas seguras](https://gitlab.e.foundation/e/os/android_frameworks_base/-/commit/22b4f81bf06b603f029a2b3c80ff68db4a1bd229)
- Sauce Labs — [Bypass Screenshot Restriction](https://docs.saucelabs.com/mobile-apps/features/bypass-screenshot/)
- Google — [Permitir configuración restringida](https://support.google.com/android/answer/12623953?hl=en-NZ)
- Kaspersky — [Restricted Settings in Android 13 and 14](https://www.kaspersky.com/blog/android-restricted-settings/49991/)
- CleanBrowsing — [Allow Restricted Settings](https://cleanbrowsing.org/support/mobile/disable-restricted-settings-android)
- OneSpan — [Overlay attacks against banking apps](https://www.onespan.com/cybersecurity/blog/detect-prevent-overlay-attacks)
- Guardsquare — [Protecting the Android Accessibility Service](https://guardsquare.com/blog/protecting-against-android-accessibility-services-threats)
- Bitdefender Community — [Banking apps flag Bitdefender](https://community.bitdefender.com/en/discussion/100498/banking-apps-flag-bitdefender-as-unauthorised)
- Wise — [The Wise app does not work due to an accessibility setting](https://wise.com/help/articles/2VY1UipwbdHKjqRdXzq2t6/the-wise-app-does-not-work-due-to-an-accessibility-setting-what-can-i-do)
- Norton Community — [App Lock prevents Bangkok Bank app](https://community.norton.com/t/app-lock-prevents-bangkok-bank-app-from-working/229119)
- dontkillmyapp — [Tecno](https://dontkillmyapp.com/tecno)
- Nala Money (Medium) — [The Bifurcation of Android](https://medium.com/nala-money/the-bifurcation-of-android-6fa1cced074d)
- Google ML Kit:
  - [Text recognition v2 Android](https://developers.google.com/ml-kit/vision/text-recognition/android)
  - [Installation paths](https://developers.google.com/ml-kit/tips/installation-paths)
  - [Guías de ML Kit](https://developers.google.com/ml-kit/guides)
- Firebase — [Text Recognition (on-device vs. cloud)](https://firebase.google.com/docs/ml-kit/recognize-text)
- OpenAI:
  - [API pricing](https://developers.openai.com/api/docs/pricing)
  - [Your data](https://developers.openai.com/api/docs/guides/your-data)
  - [Java reference](https://developers.openai.com/api/reference/java)
- Flutter:
  - [bubble_accessibility](https://pub.dev/packages/bubble_accessibility)
  - [TypeMate](https://peerlist.io/ratulhasan/articles/typemate-building-a-systemwide-writing-assistant-for-flutter)
- Vico:
  - [Maven Central](https://central.sonatype.com/artifact/com.patrykandpatrick.vico/compose)
  - [mirror v3.0.0](https://sourceforge.net/projects/vico.mirror/files/v3.0.0)
- DLA Piper — [Data Protection in Bolivia](https://www.dlapiperdataprotection.com/?c=BO&t=law)
- AGETIC — [Anteproyecto de Ley de Datos Personales 2024](https://agetic.gob.bo/wp-content/uploads/2024/08/DATOS-PERSONALES-PRESENTACION-ANTEPROYECTO-DE-LEY-2024-firmado.pdf)

---

## Historial de cambios

- 2026-12-03 — Primera versión: concepto de la lluvia de ideas, investigación técnica (accesibilidad, capturas, superposiciones, HiOS, OCR, OpenAI), riesgos con spikes y decisiones D1–D9.
- 2026-12-03 — Ronda 2:
  - El OCR local (ML Kit) no tiene costo por uso.
  - Decisiones D10–D13: solo Bs, grabación y confirmación, categorías iniciales, pruebas en el Galaxy A32.
  - R10 reescrito: qué cubre el A32 y qué queda para el Tecno.
  - Preguntas abiertas reducidas.
- 2026-12-03 — Ronda 3:
  - El proyecto deja de ser una prueba: repo público en GitHub (D9 actualizada).
  - Bancas del autor (Unión, Altoke, Mercantil, Ganadero) → qué se prueba en el A32 y qué en el Tecno.
  - La lista de bancas tiene que ser configurable en cada celular.
- 2026-12-04 — **Aprobada.** La recomendación de stack pasa a D14 y la lista configurable de bancas a D15.
- 2026-12-04 — Ajustes tras la revisión cruzada del plan (Gemini 4 Neon):
  - Gráficos con Compose `Canvas` en lugar de Vico.
  - Plan B de captura por "Compartir comprobante" en lugar de MediaProjection.
  - El resto de los cambios está en el historial del plan.
- 2026-12-04 — Antes de publicar el repo: la primera usuaria se generaliza como "la usuaria principal" y se quita el modelo exacto de su celular (privacidad).
