package io.github.glfrancodev.gastos.capture

import io.github.glfrancodev.gastos.settings.BankApp

/**
 * Decide si la app en primer plano es una banca configurada (plan, sección 3).
 *
 * Regla pura: recibe el paquete que devolvió [findForegroundApp] y las bancas habilitadas, sin
 * depender de Android ni de DataStore.
 */
object BankAppDetector {
    /** Devuelve `true` si [foregroundPackage] corresponde a una banca habilitada. */
    fun isConfiguredBank(foregroundPackage: String?, enabledBankPackages: Set<String>): Boolean =
        detectBankAppId(foregroundPackage, enabledBankPackages) != null

    /**
     * Devuelve el identificador de banca (`bankAppId`, igual al paquete) si [foregroundPackage]
     * está habilitada, o `null` si corresponde tratar la captura como efectivo (o no hay app).
     */
    fun detectBankAppId(foregroundPackage: String?, enabledBankPackages: Set<String>): String? {
        if (foregroundPackage.isNullOrBlank()) return null
        return foregroundPackage.takeIf { it in enabledBankPackages }
    }

    /** Variante sobre una colección de [BankApp] (solo considera las que tienen `enabled = true`). */
    fun detectBankAppIdFromApps(foregroundPackage: String?, bankApps: Collection<BankApp>): String? {
        if (foregroundPackage.isNullOrBlank()) return null
        return bankApps.firstOrNull { it.enabled && it.packageName == foregroundPackage }?.packageName
    }
}

/** Atajo para consultar el detector directo con el resultado de [findForegroundApp]. */
fun ForegroundApp?.detectBankAppId(enabledBankPackages: Set<String>): String? =
    BankAppDetector.detectBankAppId(this?.packageName, enabledBankPackages)
