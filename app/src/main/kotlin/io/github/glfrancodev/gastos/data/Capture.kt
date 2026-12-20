package io.github.glfrancodev.gastos.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Lo que se guarda en el momento del toque (plan, sección 3).
 *
 * - [screenshotFile] y [audioFile] son **nombres** de archivo dentro de la carpeta de cada tipo del
 *   [FileStore], no rutas absolutas.
 * - Si la app en pantalla no es una banca configurada, [screenshotFile], [screenText] y [ocrText]
 *   quedan vacíos.
 * - [lastError] guarda solo un código de error, nunca datos personales.
 * - Los cambios de estado pasan por [startProcessing], [complete], [fail] y [requeue], que respetan
 *   la máquina de [CaptureStatus].
 */
@Entity(
    tableName = "captures",
    indices = [Index("status"), Index("createdAt")]
)
data class Capture(
    @PrimaryKey val id: String,
    /** Instante de la captura, en milisegundos desde epoch. La zona es siempre [ZONE]. */
    val createdAt: Long,
    val sourcePackage: String? = null,
    val bankAppId: String? = null,
    val screenshotFile: String? = null,
    val screenText: String? = null,
    val audioFile: String? = null,
    val audioDurationMs: Long = 0,
    val ocrText: String? = null,
    val transcriptText: String? = null,
    val status: CaptureStatus = CaptureStatus.PENDING,
    val attempts: Int = 0,
    val lastError: String? = null,
    /** Cuándo pasó a `PROCESSING` (milisegundos desde epoch); sirve para recuperar las colgadas. */
    val processingStartedAt: Long? = null,
    /**
     * `true` si la usuaria editó o borró algún gasto de esta captura. Mientras esté en `true`, el
     * procesamiento automático no inserta gastos nuevos (no duplica ni resucita lo que ella
     * corrigió); solo un reproceso manual confirmado lo pisa (ver [ExpenseRepository.completeWithExpenses]).
     */
    @ColumnInfo(defaultValue = "0") val expensesModifiedByUser: Boolean = false
) {
    /** Fecha y hora de la captura en `America/La_Paz`. */
    val createdAtLocal: ZonedDateTime
        get() = Instant.ofEpochMilli(createdAt).atZone(ZONE)

    /** `PENDING → PROCESSING`: cuenta un intento. */
    fun startProcessing(nowMs: Long): Capture =
        moveTo(CaptureStatus.PROCESSING).copy(attempts = attempts + 1, processingStartedAt = nowMs)

    /** `PROCESSING → DONE`. */
    fun complete(): Capture = moveTo(CaptureStatus.DONE).copy(lastError = null, processingStartedAt = null)

    /** `PROCESSING → FAILED`, con un código de error sin datos personales. */
    fun fail(errorCode: String): Capture =
        moveTo(CaptureStatus.FAILED).copy(lastError = errorCode, processingStartedAt = null)

    /**
     * Reproceso manual: `DONE`/`FAILED → PENDING`, con los intentos en cero (un "Reintentar" tiene sus
     * reintentos automáticos de nuevo) y sin el error anterior. Desde `PROCESSING` no se permite.
     */
    fun requeue(): Capture {
        if (status == CaptureStatus.PROCESSING) throw InvalidCaptureTransitionException(status, CaptureStatus.PENDING)
        return moveTo(CaptureStatus.PENDING).copy(attempts = 0, lastError = null)
    }

    /**
     * Worker o recuperación: `PROCESSING → PENDING`. Guarda [errorCode] (sin datos personales) si viene.
     * Con [refundAttempt] devuelve el intento que contó [startProcessing]: el problema no fue de esta
     * captura (falta la key, la cuenta no tiene cuota, se cortó el trabajo) y no debe acercarla a `FAILED`.
     */
    fun releaseToPending(errorCode: String? = null, refundAttempt: Boolean = false): Capture {
        if (status != CaptureStatus.PROCESSING) throw InvalidCaptureTransitionException(status, CaptureStatus.PENDING)
        return moveTo(CaptureStatus.PENDING).copy(
            processingStartedAt = null,
            lastError = errorCode ?: lastError,
            attempts = if (refundAttempt) (attempts - 1).coerceAtLeast(0) else attempts
        )
    }

    private fun moveTo(next: CaptureStatus): Capture {
        if (!status.canMoveTo(next)) throw InvalidCaptureTransitionException(status, next)
        return copy(status = next)
    }

    companion object {
        val ZONE: ZoneId = ZoneId.of("America/La_Paz")
    }
}
