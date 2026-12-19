package io.github.glfrancodev.gastos.settings

/**
 * App configurable como banca (plan, sección 3, D15).
 *
 * [packageName] identifica la app en Android y sirve también como `bankAppId` en `Capture`.
 */
data class BankApp(val packageName: String, val displayName: String, val enabled: Boolean)

/** Banca boliviana conocida que viene pre-marcada por defecto (plan, sección 3). */
data class KnownBankApp(val packageName: String, val displayName: String)

/**
 * Lista de bancas bolivianas conocidas pre-marcadas por defecto.
 *
 * Todos los `applicationId` salieron de Google Play y quedan por confirmar en las pruebas del MVP
 * (`docs/PRUEBAS-MANUALES.md`); cualquier otra app se puede marcar a mano en Ajustes → Bancas.
 */
object KnownBankApps {
    // Por confirmar en las pruebas del MVP (docs/PRUEBAS-MANUALES.md).
    val all: List<KnownBankApp> =
        listOf(
            KnownBankApp(
                packageName = "com.bancounion.unimovilplus",
                displayName = "Banco Unión (UNImóvil Plus)"
            ),
            KnownBankApp(
                packageName = "com.bancosol.altoke",
                displayName = "Altoke (BancoSol)"
            ),
            KnownBankApp(
                packageName = "bo.com.bmsc.bancamovil",
                displayName = "Banco Mercantil Santa Cruz (BMSC Móvil)"
            ),
            KnownBankApp(
                packageName = "com.bg.ganamovil",
                displayName = "Banco Ganadero (GanaMóvil)"
            ),
            KnownBankApp(
                packageName = "com.baneco.application",
                displayName = "Banco Económico"
            ),
            KnownBankApp(
                packageName = "com.bcp.bo.wallet",
                displayName = "Yape Bolivia"
            )
        )

    /** Conjunto de paquetes pre-marcados por defecto. */
    val packages: Set<String> = all.mapTo(linkedSetOf()) { it.packageName }

    private val byPackage: Map<String, KnownBankApp> = all.associateBy { it.packageName }

    /** Nombre conocido de una banca boliviana, o `null` si no está en la lista por defecto. */
    fun displayNameFor(packageName: String): String? = byPackage[packageName]?.displayName
}

/**
 * Combina las apps instaladas con los paquetes habilitados, filtra por [query] (nombre o paquete)
 * y ordena dejando primero las marcadas y luego alfabéticamente por nombre.
 */
fun buildBankAppList(
    installedApps: List<InstalledApp>,
    enabledPackages: Set<String>,
    query: String = ""
): List<BankApp> {
    val trimmedQuery = query.trim()
    return installedApps
        .asSequence()
        .map { app ->
            BankApp(
                packageName = app.packageName,
                displayName = app.displayName,
                enabled = app.packageName in enabledPackages
            )
        }
        .filter { app ->
            trimmedQuery.isEmpty() ||
                app.displayName.contains(trimmedQuery, ignoreCase = true) ||
                app.packageName.contains(trimmedQuery, ignoreCase = true)
        }
        .sortedWith(
            compareByDescending<BankApp> { it.enabled }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayName }
                .thenBy { it.packageName }
        )
        .toList()
}
