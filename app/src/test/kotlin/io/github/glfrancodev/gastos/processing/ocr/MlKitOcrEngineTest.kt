package io.github.glfrancodev.gastos.processing.ocr

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isLessThanOrEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.text.Text
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MlKitOcrEngineTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun recognizesGeneratedPngAndRecyclesBitmap() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val png = writeGeneratedPng("receipt.png", width = 120, height = 240)
        var capturedBitmap: Bitmap? = null
        var recognizerCalls = 0
        val engine =
            MlKitOcrEngine(
                ioDispatcher = dispatcher,
                maxDimensionPx = OcrBitmapDecoder.DEFAULT_MAX_DIMENSION_PX,
                maxPixels = OcrBitmapDecoder.DEFAULT_MAX_PIXELS,
                recognizerFactory = {
                    object : BitmapTextRecognizer {
                        override fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit) {
                            recognizerCalls++
                            capturedBitmap = bitmap
                            assertThat(bitmap.isRecycled).isFalse()
                            onComplete(Result.success("Bs 42,50\nAlmuerzo"))
                        }

                        override fun close() = Unit
                    }
                }
            )

        val result = engine.recognize(png)

        assertThat(result).isEqualTo(OcrResult.Success("Bs 42,50\nAlmuerzo"))
        assertThat(recognizerCalls).isEqualTo(1)
        assertThat(capturedBitmap).isNotNull()
        assertThat(capturedBitmap!!.isRecycled).isTrue()
        engine.close()
    }

    @Test
    fun downsamplesLargeImageBeforePassingToRecognizerAndRecyclesIt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val png = writeGeneratedPng("huge.png", width = 400, height = 400)
        var receivedWidth = 0
        var receivedHeight = 0
        var capturedBitmap: Bitmap? = null
        val engine =
            MlKitOcrEngine(
                ioDispatcher = dispatcher,
                maxDimensionPx = 100,
                maxPixels = 10_000,
                recognizerFactory = {
                    object : BitmapTextRecognizer {
                        override fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit) {
                            receivedWidth = bitmap.width
                            receivedHeight = bitmap.height
                            capturedBitmap = bitmap
                            onComplete(Result.success("texto"))
                        }

                        override fun close() = Unit
                    }
                }
            )

        val result = engine.recognize(png)

        assertThat(result).isEqualTo(OcrResult.Success("texto"))
        assertThat(receivedWidth).isLessThanOrEqualTo(100)
        assertThat(receivedHeight).isLessThanOrEqualTo(100)
        assertThat(capturedBitmap!!.isRecycled).isTrue()
        engine.close()
    }

    @Test
    fun missingOrCorruptImageFailsWithoutInitializingRecognizer() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var initialized = false
        val engine =
            MlKitOcrEngine(
                ioDispatcher = dispatcher,
                maxDimensionPx = OcrBitmapDecoder.DEFAULT_MAX_DIMENSION_PX,
                maxPixels = OcrBitmapDecoder.DEFAULT_MAX_PIXELS,
                recognizerFactory = {
                    initialized = true
                    error("should not initialize")
                }
            )
        val missing = File(tmp.root, "missing.png")
        val corrupt = tmp.newFile("bad.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

        assertThat(engine.recognize(missing)).isEqualTo(OcrResult.Failure(OcrError.FileMissing))
        assertThat(engine.recognize(corrupt)).isEqualTo(OcrResult.Failure(OcrError.InvalidImage))
        assertThat(initialized).isFalse()
    }

    @Test
    fun mapsMlKitIoAndOutOfMemoryFailuresAndRecyclesBitmap() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val png = writeGeneratedPng("receipt.png", width = 64, height = 64)
        val failures =
            listOf(
                MlKitException("internal", MlKitException.INTERNAL) to
                    OcrError.EngineFailure(engineCode = MlKitException.INTERNAL),
                IOException("disk") to OcrError.IoFailure,
                OutOfMemoryError("ram") to OcrError.OutOfMemory,
                IllegalStateException("boom") to OcrError.EngineFailure()
            )

        for ((throwable, expectedError) in failures) {
            var bitmapRef: Bitmap? = null
            val engine =
                MlKitOcrEngine(
                    ioDispatcher = dispatcher,
                    maxDimensionPx = OcrBitmapDecoder.DEFAULT_MAX_DIMENSION_PX,
                    maxPixels = OcrBitmapDecoder.DEFAULT_MAX_PIXELS,
                    recognizerFactory = {
                        object : BitmapTextRecognizer {
                            override fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit) {
                                bitmapRef = bitmap
                                onComplete(Result.failure(throwable))
                            }

                            override fun close() = Unit
                        }
                    }
                )

            val result = engine.recognize(png)

            assertThat(result).isEqualTo(OcrResult.Failure(expectedError))
            assertThat(expectedError.retryable).isTrue()
            assertThat(bitmapRef!!.isRecycled).isTrue()
            engine.close()
        }
    }

    @Test
    fun cancellationWhileInFlightSerializesNextRecognitionAndRecyclesWhenTaskFinishes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val png1 = writeGeneratedPng("first.png", width = 64, height = 64)
        val png2 = writeGeneratedPng("second.png", width = 64, height = 64)
        var firstBitmap: Bitmap? = null
        var completeFirst: ((Result<String>) -> Unit)? = null
        var calls = 0
        val engine =
            MlKitOcrEngine(
                ioDispatcher = dispatcher,
                maxDimensionPx = OcrBitmapDecoder.DEFAULT_MAX_DIMENSION_PX,
                maxPixels = OcrBitmapDecoder.DEFAULT_MAX_PIXELS,
                recognizerFactory = {
                    object : BitmapTextRecognizer {
                        override fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit) {
                            calls++
                            if (calls == 1) {
                                firstBitmap = bitmap
                                completeFirst = onComplete
                            } else {
                                // El primero ya tiene que haber reciclado su bitmap antes de empezar el segundo.
                                assertThat(firstBitmap!!.isRecycled).isTrue()
                                onComplete(Result.success("segundo"))
                            }
                        }

                        override fun close() = Unit
                    }
                }
            )

        var caughtCancellation = false
        val job1 =
            launch(dispatcher) {
                try {
                    engine.recognize(png1)
                } catch (e: CancellationException) {
                    caughtCancellation = true
                    throw e
                }
            }
        advanceUntilIdle()
        val bitmap1 = requireNotNull(firstBitmap)
        assertThat(bitmap1.isRecycled).isFalse()

        job1.cancel()
        advanceUntilIdle()
        assertThat(caughtCancellation).isTrue()
        assertThat(bitmap1.isRecycled).isFalse()

        // Un segundo reconocimiento espera al Mutex hasta que la tarea cancelada termine.
        var secondResult: OcrResult? = null
        val job2 = launch(dispatcher) { secondResult = engine.recognize(png2) }
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)
        assertThat(secondResult).isEqualTo(null)

        completeFirst!!.invoke(Result.success("tarde"))
        advanceUntilIdle()
        job2.join()

        assertThat(bitmap1.isRecycled).isTrue()
        assertThat(calls).isEqualTo(2)
        assertThat(secondResult).isEqualTo(OcrResult.Success("segundo"))
        engine.close()
    }

    @Test
    fun releaseWaitsForInFlightTaskClosesNativeRecognizerAndAllowsNextBatch() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val png = writeGeneratedPng("batch.png", width = 64, height = 64)
        var created = 0
        var closed = 0
        var completeFirst: ((Result<String>) -> Unit)? = null
        val engine =
            MlKitOcrEngine(
                ioDispatcher = dispatcher,
                maxDimensionPx = OcrBitmapDecoder.DEFAULT_MAX_DIMENSION_PX,
                maxPixels = OcrBitmapDecoder.DEFAULT_MAX_PIXELS,
                recognizerFactory = {
                    created++
                    val instance = created
                    object : BitmapTextRecognizer {
                        override fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit) {
                            if (instance == 1) {
                                completeFirst = onComplete
                            } else {
                                onComplete(Result.success("lote-2"))
                            }
                        }

                        override fun close() {
                            closed++
                        }
                    }
                }
            )

        val job = launch(dispatcher) { engine.recognize(png) }
        advanceUntilIdle()
        job.cancel()
        advanceUntilIdle()

        val releaseJob = launch(dispatcher) { engine.release() }
        advanceUntilIdle()
        // No se cierra mientras el primer reconocimiento sigue en vuelo.
        assertThat(closed).isEqualTo(0)

        completeFirst!!.invoke(Result.success("tarde"))
        advanceUntilIdle()
        releaseJob.join()
        assertThat(closed).isEqualTo(1)

        // El siguiente lote vuelve a crear un reconocedor fresco y luego lo libera.
        assertThat(engine.recognize(png)).isEqualTo(OcrResult.Success("lote-2"))
        assertThat(created).isEqualTo(2)
        engine.release()
        assertThat(closed).isEqualTo(2)
    }

    @Test
    fun recognizeAfterCloseReturnsEngineFailureAndRecyclesBitmap() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val png = writeGeneratedPng("closed.png", width = 64, height = 64)
        var closedCount = 0
        val engine =
            MlKitOcrEngine(
                ioDispatcher = dispatcher,
                maxDimensionPx = OcrBitmapDecoder.DEFAULT_MAX_DIMENSION_PX,
                maxPixels = OcrBitmapDecoder.DEFAULT_MAX_PIXELS,
                recognizerFactory = {
                    object : BitmapTextRecognizer {
                        override fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit) {
                            onComplete(Result.success("ok"))
                        }

                        override fun close() {
                            closedCount++
                        }
                    }
                }
            )

        assertThat(engine.recognize(png)).isEqualTo(OcrResult.Success("ok"))
        engine.close()
        assertThat(closedCount).isEqualTo(1)

        val afterClose = engine.recognize(png)
        assertThat(afterClose).isInstanceOf(OcrResult.Failure::class)
        assertThat((afterClose as OcrResult.Failure).error).isEqualTo(OcrError.EngineFailure())
    }

    @Test
    fun mlKitBitmapTextRecognizerMapsSuccessFailureAndCanceledTasks() = runTest {
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            var closeCount = 0
            val successRecognizer =
                MlKitBitmapTextRecognizer(
                    processBitmap = { Tasks.forResult(Text("Bs 55,00", emptyList<Text.TextBlock>())) },
                    onClose = { closeCount++ }
                )
            var successResult: Result<String>? = null
            successRecognizer.recognize(bitmap) { successResult = it }
            assertThat(successResult?.getOrNull()).isEqualTo("Bs 55,00")
            successRecognizer.close()
            assertThat(closeCount).isEqualTo(1)

            val mlKitError = MlKitException("boom", MlKitException.UNAVAILABLE)
            val failureRecognizer =
                MlKitBitmapTextRecognizer(
                    processBitmap = { Tasks.forException(mlKitError) },
                    onClose = {}
                )
            var failureResult: Result<String>? = null
            failureRecognizer.recognize(bitmap) { failureResult = it }
            assertThat(failureResult?.exceptionOrNull()).isEqualTo(mlKitError)

            val canceledRecognizer =
                MlKitBitmapTextRecognizer(
                    processBitmap = { Tasks.forCanceled() },
                    onClose = {}
                )
            var canceledResult: Result<String>? = null
            canceledRecognizer.recognize(bitmap) { canceledResult = it }
            assertThat(canceledResult?.exceptionOrNull()).isNotNull().isInstanceOf(CancellationException::class)
        } finally {
            bitmap.recycle()
        }
    }

    private fun writeGeneratedPng(name: String, width: Int, height: Int): File {
        val file = tmp.newFile(name)
        val source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.WHITE)
        try {
            FileOutputStream(file).use { out ->
                source.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            source.recycle()
        }
        return file
    }
}
