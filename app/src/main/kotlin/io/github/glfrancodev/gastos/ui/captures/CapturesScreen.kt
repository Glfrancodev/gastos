package io.github.glfrancodev.gastos.ui.captures

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.appContainer
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private val ThumbnailWidth = 72.dp
private val ThumbnailHeight = 96.dp
private val MinActionTouchHeight = 48.dp

/** Ajustes → Capturas connected to [CapturesViewModel] and [FileStoreThumbnailLoader]. */
@Composable
fun CapturesRoute(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val container = remember(context) { context.appContainer }
    val thumbnailLoader = remember(container) { FileStoreThumbnailLoader(container.fileStore) }
    val factory =
        remember(container) {
            CapturesViewModel.factory(
                captureRepository = container.captureRepository,
                fileStore = container.fileStore,
                appLabelResolver = container.appLabelResolver
            )
        }
    val capturesViewModel: CapturesViewModel = viewModel(factory = factory)
    val state by capturesViewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        capturesViewModel.stopAudio()
    }
    DisposableEffect(capturesViewModel) {
        onDispose { capturesViewModel.stopAudio() }
    }

    val density = LocalDensity.current
    val thumbWidthPx = remember(density) { with(density) { ThumbnailWidth.roundToPx() } }
    val thumbHeightPx = remember(density) { with(density) { ThumbnailHeight.roundToPx() } }

    CapturesScreen(
        state = state,
        onTogglePlayAudio = capturesViewModel::onTogglePlayAudio,
        onDeleteCapture = capturesViewModel::onDeleteCapture,
        onDismissPlaybackError = capturesViewModel::onDismissPlaybackError,
        onBack = onBack,
        peekThumbnail = { fileName -> thumbnailLoader.peekThumbnail(fileName, thumbWidthPx, thumbHeightPx) },
        loadThumbnail = { fileName -> thumbnailLoader.loadThumbnail(fileName, thumbWidthPx, thumbHeightPx) },
        modifier = modifier
    )
}

/**
 * Stateless screen listing saved captures with timestamp, bank or cash origin, downsampled
 * screenshot thumbnail, audio playback, status, and delete with confirmation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CapturesScreen(
    state: CapturesUiState,
    onTogglePlayAudio: (captureId: String) -> Unit,
    onDeleteCapture: (captureId: String) -> Unit,
    onDismissPlaybackError: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    peekThumbnail: (fileName: String) -> Bitmap? = { null },
    loadThumbnail: suspend (fileName: String) -> Bitmap? = { null }
) {
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }

    pendingDeleteId?.let { idToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.captures_delete_dialog_title)) },
            text = { Text(stringResource(R.string.captures_delete_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteId = null
                        onDeleteCapture(idToDelete)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = MinActionTouchHeight)
                ) {
                    Text(stringResource(R.string.captures_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteId = null },
                    modifier = Modifier.heightIn(min = MinActionTouchHeight)
                ) {
                    Text(stringResource(R.string.captures_delete_cancel))
                }
            }
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.captures_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = MinActionTouchHeight)) {
                        Text(stringResource(R.string.settings_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.playbackError) {
                PlaybackErrorBanner(onDismiss = onDismissPlaybackError)
            }
            CapturesBody(
                state = state,
                onTogglePlayAudio = onTogglePlayAudio,
                onRequestDelete = { pendingDeleteId = it },
                peekThumbnail = peekThumbnail,
                loadThumbnail = loadThumbnail
            )
        }
    }
}

@Composable
private fun PlaybackErrorBanner(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.captures_audio_error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinActionTouchHeight)) {
                Text(
                    text = stringResource(R.string.captures_dismiss_error),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@Composable
private fun CapturesBody(
    state: CapturesUiState,
    onTogglePlayAudio: (captureId: String) -> Unit,
    onRequestDelete: (captureId: String) -> Unit,
    peekThumbnail: (fileName: String) -> Bitmap?,
    loadThumbnail: suspend (fileName: String) -> Bitmap?,
    modifier: Modifier = Modifier
) {
    when {
        state.isLoading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.captures_loading))
                }
            }
        }

        state.items.isEmpty() -> {
            Box(
                modifier = modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.captures_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.captures_empty_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        else -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.items, key = { it.id }) { item ->
                    CaptureCard(
                        item = item,
                        onTogglePlayAudio = { onTogglePlayAudio(item.id) },
                        onRequestDelete = { onRequestDelete(item.id) },
                        peekThumbnail = peekThumbnail,
                        loadThumbnail = loadThumbnail
                    )
                }
            }
        }
    }
}

@Composable
private fun CaptureCard(
    item: CaptureItemUi,
    onTogglePlayAudio: () -> Unit,
    onRequestDelete: () -> Unit,
    peekThumbnail: (fileName: String) -> Bitmap?,
    loadThumbnail: suspend (fileName: String) -> Bitmap?,
    modifier: Modifier = Modifier
) {
    val originText =
        when (val origin = item.origin) {
            CaptureOrigin.Cash -> stringResource(R.string.captures_cash)
            is CaptureOrigin.Bank -> origin.displayName
        }

    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (item.screenshotFile != null) {
                    CaptureThumbnail(
                        fileName = item.screenshotFile,
                        peekThumbnail = peekThumbnail,
                        loadThumbnail = loadThumbnail
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(text = originText, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = item.formattedDateTime,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusBadge(status = item.status)
                }
            }
            CaptureActionsRow(
                item = item,
                originLabel = originText,
                onTogglePlayAudio = onTogglePlayAudio,
                onRequestDelete = onRequestDelete
            )
        }
    }
}

private sealed interface ThumbnailLoadState {
    data object Loading : ThumbnailLoadState

    data class Loaded(val bitmap: Bitmap) : ThumbnailLoadState

    data object Unavailable : ThumbnailLoadState
}

@Composable
private fun CaptureThumbnail(
    fileName: String,
    peekThumbnail: (fileName: String) -> Bitmap?,
    loadThumbnail: suspend (fileName: String) -> Bitmap?,
    modifier: Modifier = Modifier
) {
    val cached = remember(fileName) { peekThumbnail(fileName) }
    val initialState: ThumbnailLoadState =
        if (cached != null) ThumbnailLoadState.Loaded(cached) else ThumbnailLoadState.Loading
    val currentLoadThumbnail by rememberUpdatedState(loadThumbnail)
    val state by produceState(initialValue = initialState, key1 = fileName) {
        if (value !is ThumbnailLoadState.Loaded) {
            val bitmap = currentLoadThumbnail(fileName)
            value = if (bitmap != null) ThumbnailLoadState.Loaded(bitmap) else ThumbnailLoadState.Unavailable
        }
    }

    Box(
        modifier =
            modifier
                .size(width = ThumbnailWidth, height = ThumbnailHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        when (val current = state) {
            ThumbnailLoadState.Loading -> Unit

            is ThumbnailLoadState.Loaded -> {
                val imageBitmap = remember(current.bitmap) { current.bitmap.asImageBitmap() }
                Image(
                    bitmap = imageBitmap,
                    contentDescription = stringResource(R.string.captures_thumbnail_description),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            ThumbnailLoadState.Unavailable -> {
                Text(
                    text = stringResource(R.string.captures_thumbnail_missing),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(4.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(status: CaptureStatus, modifier: Modifier = Modifier) {
    val labelRes =
        when (status) {
            CaptureStatus.PENDING -> R.string.captures_status_pending
            CaptureStatus.PROCESSING -> R.string.captures_status_processing
            CaptureStatus.DONE -> R.string.captures_status_done
            CaptureStatus.FAILED -> R.string.captures_status_failed
        }
    val containerColor =
        when (status) {
            CaptureStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
            CaptureStatus.DONE -> MaterialTheme.colorScheme.primaryContainer
            CaptureStatus.PENDING, CaptureStatus.PROCESSING -> MaterialTheme.colorScheme.secondaryContainer
        }
    val contentColor =
        when (status) {
            CaptureStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
            CaptureStatus.DONE -> MaterialTheme.colorScheme.onPrimaryContainer
            CaptureStatus.PENDING, CaptureStatus.PROCESSING -> MaterialTheme.colorScheme.onSecondaryContainer
        }

    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun CaptureActionsRow(
    item: CaptureItemUi,
    originLabel: String,
    onTogglePlayAudio: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val deleteDescription = stringResource(R.string.captures_delete_cd, originLabel, item.formattedDateTime)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (item.hasAudio) {
            val label =
                when {
                    item.isPlaying -> stringResource(R.string.captures_stop_audio)

                    item.audioDurationSeconds != null ->
                        stringResource(R.string.captures_play_audio_duration, item.audioDurationSeconds)

                    else -> stringResource(R.string.captures_play_audio)
                }
            val audioDescription =
                when {
                    item.isPlaying ->
                        stringResource(R.string.captures_stop_audio_cd, originLabel, item.formattedDateTime)

                    item.audioDurationSeconds != null ->
                        stringResource(
                            R.string.captures_play_audio_duration_cd,
                            originLabel,
                            item.formattedDateTime,
                            item.audioDurationSeconds
                        )

                    else ->
                        stringResource(R.string.captures_play_audio_cd, originLabel, item.formattedDateTime)
                }
            FilledTonalButton(
                onClick = onTogglePlayAudio,
                modifier =
                    Modifier
                        .heightIn(min = MinActionTouchHeight)
                        .semantics { contentDescription = audioDescription }
            ) {
                Text(label)
            }
        } else {
            Text(
                text = stringResource(R.string.captures_no_audio),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
            onClick = onRequestDelete,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier =
                Modifier
                    .heightIn(min = MinActionTouchHeight)
                    .semantics { contentDescription = deleteDescription }
        ) {
            Text(stringResource(R.string.captures_delete))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CapturesScreenPreview() {
    GastosTheme {
        CapturesScreen(
            state =
                CapturesUiState(
                    items =
                        listOf(
                            CaptureItemUi(
                                id = "cap-1",
                                formattedDateTime = "19/12/2026 · 15:30",
                                origin = CaptureOrigin.Bank("Altoke (BancoSol)"),
                                screenshotFile = "cap-1.png",
                                hasAudio = true,
                                audioDurationSeconds = 7,
                                status = CaptureStatus.PENDING,
                                isPlaying = false
                            ),
                            CaptureItemUi(
                                id = "cap-2",
                                formattedDateTime = "19/12/2026 · 12:15",
                                origin = CaptureOrigin.Cash,
                                screenshotFile = null,
                                hasAudio = true,
                                audioDurationSeconds = 4,
                                status = CaptureStatus.PENDING,
                                isPlaying = true
                            )
                        ),
                    isLoading = false
                ),
            onTogglePlayAudio = {},
            onDeleteCapture = {},
            onDismissPlaybackError = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CapturesScreenEmptyPreview() {
    GastosTheme {
        CapturesScreen(
            state = CapturesUiState(items = emptyList(), isLoading = false),
            onTogglePlayAudio = {},
            onDeleteCapture = {},
            onDismissPlaybackError = {},
            onBack = {}
        )
    }
}
