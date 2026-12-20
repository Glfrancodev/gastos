package io.github.glfrancodev.gastos.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.ZonedDateTime

/** Medio de pago de un [Expense]: lo decide la app (banca → [QR], sin banca → [CASH]), no la IA. */
enum class PaymentMethod {
    QR,
    CASH
}

/**
 * Un gasto ya interpretado (plan, sección 3). Una [Capture] puede generar 0, 1 o varios (`items[]`).
 *
 * - **Monto:** [amountCents] son centavos de boliviano en `Long` (D10: solo bolivianos, por eso no
 *   hay moneda). Nunca `Double`: `Bs 12,50` es `1250`.
 * - **Fecha:** [occurredAt] son milisegundos desde epoch, igual que `Capture.createdAt`; la zona es
 *   siempre [Capture.ZONE] (ver [occurredAtLocal]).
 * - **Captura:** `captureId` es una FK con `ON DELETE CASCADE`: borrar la captura borra sus gastos.
 * - **Categoría:** [categoryId] es una FK a `categories.id` sin acción en el borrado. Las categorías
 *   nunca se borran, solo se deshabilitan, así que un gasto histórico siempre conserva su categoría
 *   aunque ya no esté habilitada. El respaldo es [Category.OTHER_ID].
 * - [editedByUser] pasa a `true` cuando la usuaria corrige el gasto; el reproceso lo conserva
 *   (ver [ExpenseRepository.replaceForCapture]).
 * - [confidence] es la confianza de la IA, de 0 a 1.
 */
@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = Capture::class,
            parentColumns = ["id"],
            childColumns = ["captureId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Category::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"]
        )
    ],
    indices = [Index("captureId"), Index("categoryId"), Index("occurredAt")]
)
data class Expense(
    @PrimaryKey val id: String,
    val captureId: String,
    val amountCents: Long,
    /** Instante del gasto, en milisegundos desde epoch. La zona es siempre [Capture.ZONE]. */
    val occurredAt: Long,
    val payee: String? = null,
    val categoryId: String,
    val paymentMethod: PaymentMethod,
    val bankAppId: String? = null,
    val description: String,
    val confidence: Double,
    val editedByUser: Boolean = false
) {
    /** Fecha y hora del gasto en `America/La_Paz`. */
    val occurredAtLocal: ZonedDateTime
        get() = Instant.ofEpochMilli(occurredAt).atZone(Capture.ZONE)
}
