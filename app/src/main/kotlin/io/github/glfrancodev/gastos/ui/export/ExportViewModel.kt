package io.github.glfrancodev.gastos.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.export.CaptureExporter
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val STOP_TIMEOUT_MS = 5_000L

/** Fase de la exportación. [ReadyToShare] y [Sharing] llevan el zip temporal que hay que borrar. */
sealed interface ExportPhase {
    data object Idle : ExportPhase

    data object Exporting : ExportPhase

    /** El zip está listo: la pantalla abre el selector de "Compartir" y avisa con `onShareLaunched`. */
    data class ReadyToShare(val file: File) : ExportPhase

    /** El selector ya se abrió; al volver a la app (`onResumed`) se borra el zip. */
    data class Sharing(val file: File) : ExportPhase

    data object Failed : ExportPhase
}

/**
 * Estado de Ajustes → Exportar capturas. [captureCount] es `null` mientras carga;
 * [omittedFiles] cuenta los archivos que faltaban en la última exportación.
 */
data class ExportUiState(
    val captureCount: Int? = null,
    val phase: ExportPhase = ExportPhase.Idle,
    val omittedFiles: Int = 0
)

/** Coordina el conteo de capturas, la exportación en segundo plano y el borrado del zip temporal. */
class ExportViewModel(private val captureRepository: CaptureRepository, private val exporter: CaptureExporter) :
    ViewModel() {
    private val phase = MutableStateFlow<ExportPhase>(ExportPhase.Idle)
    private val omittedFiles = MutableStateFlow(0)

    val uiState: StateFlow<ExportUiState> =
        combine(captureRepository.observeAll().map { it.size }, phase, omittedFiles) { count, currentPhase, omitted ->
            ExportUiState(captureCount = count, phase = currentPhase, omittedFiles = omitted)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ExportUiState())

    /**
     * Arma el zip. Se ignora si ya se está exportando o el zip anterior todavía no se compartió.
     * Cualquier falla (disco lleno, base cerrada, etc.) se muestra igual como "No se pudo exportar";
     * la cancelación se vuelve a lanzar y el exportador borra el zip parcial en ese caso.
     */
    @Suppress("TooGenericExceptionCaught")
    fun onExportClicked() {
        val current = phase.value
        if (current is ExportPhase.Exporting || current is ExportPhase.ReadyToShare) return
        phase.value = ExportPhase.Exporting
        omittedFiles.value = 0
        viewModelScope.launch {
            try {
                val result = exporter.export(captureRepository.observeAll().first())
                omittedFiles.value = result.missingFileCount
                phase.value = ExportPhase.ReadyToShare(result.file)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                phase.value = ExportPhase.Failed
            }
        }
    }

    /** La pantalla abrió el selector de "Compartir". */
    fun onShareLaunched() {
        val current = phase.value
        if (current is ExportPhase.ReadyToShare) phase.value = ExportPhase.Sharing(current.file)
    }

    /** No hay ninguna app que reciba el zip (o el sistema no pudo abrir el selector): se borra y se avisa. */
    fun onShareUnavailable() {
        if (phase.value is ExportPhase.ReadyToShare || phase.value is ExportPhase.Sharing) {
            phase.value = ExportPhase.Failed
            clearTemporaries()
        }
    }

    /** La app volvió a primer plano: si se estaba compartiendo, se borra el zip temporal. */
    fun onResumed() {
        if (phase.value is ExportPhase.Sharing) {
            phase.value = ExportPhase.Idle
            clearTemporaries()
        }
    }

    private fun clearTemporaries() {
        viewModelScope.launch { exporter.clearTemporaries() }
    }

    companion object {
        fun factory(captureRepository: CaptureRepository, exporter: CaptureExporter): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { ExportViewModel(captureRepository, exporter) }
            }
    }
}
