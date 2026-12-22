package com.pillpronto.ui.recognition

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pillpronto.R
import com.pillpronto.core.permissions.Permissions
import com.pillpronto.core.ui.components.BackTopAppBar
import com.pillpronto.core.ui.components.NomenclatureSuggestions
import com.pillpronto.data.vision.MedicationEmbedderModel
import com.pillpronto.data.vision.YoloSegModel
import com.pillpronto.data.vision.cropToBox
import com.pillpronto.data.vision.isSharpEnough
import com.pillpronto.domain.vision.StabilityState
import com.pillpronto.domain.vision.isHeldFor
import com.pillpronto.domain.vision.pickBestDetection
import com.pillpronto.domain.vision.updateStability
import com.pillpronto.ui.vision.CameraPreview
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "EnrollMedicationScreen"

// Proportia ghidajului central fata de intreg cadrul previzualizat — ramane doar ca ajutor vizual
// de aliniere (Faza 4e: captura reala e acum decisa de detectorul propriu + stability gate, NU de
// acest dreptunghi static — vezi mai jos `onFrame`/`updateStability`).
private const val GUIDE_WIDTH_FRACTION = 0.7f
private const val GUIDE_HEIGHT_FRACTION = 0.5f

// Secventa ghidata de capturi (Faza 4e, inspirata de fluxuri KYC + fundamentata in
// note_studiu_lucrari.md #92/#93): aliniere + N-1 rotatii, auto-capture cand detectorul propriu
// confirma o cutie bine incadrata TINUTA stabil — nu un buton apasat liber de userul la orice unghi.
private const val ENROLLMENT_STEP_COUNT = 4
private const val STABILITY_HOLD_MS = 500L
private const val CAPTURE_LOCKOUT_MS = 1500L

private enum class EnrollStep { CAPTURE, CONFIRM }

/** Ecran experimental de înrolare a unui medicament nou (Faza 4b, redesign Faza 4e) — capturează
 * embeddings dintr-o secvență GHIDATĂ de unghiuri (aliniere + rotații), apoi userul alege manual
 * produsul corect din Nomenclator (human-in-the-loop, decizia stabilă din arhitectura de teză).
 * Salvează CÂTE UN RÂND per captură (nu un vector mediat — vezi `EnrolledMedicationRepository`),
 * STRICT local, fără sincronizare Supabase (health-adjacent).
 *
 * **Captură ghidată + auto-capture** (Faza 4e, înlocuiește crop-ul static din Faza 4b/4c-i —
 * motivarea de atunci era corectă pt. modelul COCO generic de la vremea respectivă, dar e azi
 * stale: `YoloSegModel` folosește detectorul PROPRIU de cutii din Faza 4c-ii încoace, exact ce
 * folosește deja `VisionScanScreen`). Fiecare pas afișează o instrucțiune, iar captura se
 * declanșează automat când detectorul confirmă o cutie bine încadrată, TINUTĂ stabilă câteva
 * cadre consecutive (`updateStability`/`isHeldFor` — un "stability gate" adaptat de la ghidajul
 * mobil de capturi din literatură, vezi `note_studiu_lucrari.md` #92, dar bazat pe stabilitatea
 * cutiei DETECTATE, nu pe IMU — aici cutia se mișcă în mână, nu telefonul în jurul unui obiect
 * static). Buton manual de rezervă per pas, pt. robustețe dacă detectorul nu prinde cutia pe un
 * fundal/lumină dificilă. Deliberat FĂRĂ nicio normalizare de unghi post-captură — corectitudinea
 * vine din ghidaj, nu din reparare ulterioară (`note_studiu_lucrari.md` #93).
 *
 * Pasul de confirmare (căutare + salvare) folosește `EnrollMedicationViewModel`, pattern identic
 * `AssociateGtinViewModel`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnrollMedicationScreen(
    padding: PaddingValues,
    onBack: () -> Unit,
    vm: EnrollMedicationViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    var step by remember { mutableStateOf(EnrollStep.CAPTURE) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    var embedderLoadFailed by remember { mutableStateOf(false) }
    var detectorLoadFailed by remember { mutableStateOf(false) }
    val embedderHolder = remember { mutableStateOf<MedicationEmbedderModel?>(null) }
    val detectorHolder = remember { mutableStateOf<YoloSegModel?>(null) }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val scope = rememberCoroutineScope()

    // Ultimul cadru analizat — citit si de butonul de rezerva "Captura manuala" (apasat pe
    // thread-ul UI), scris din thread-ul executorului de analiza (State Compose e thread-safe).
    var latestBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val capturedCaptures = remember { mutableStateListOf<EnrollmentCapture>() }
    var stability by remember { mutableStateOf(StabilityState()) }
    var lockoutUntilMs by remember { mutableStateOf(0L) }
    var showLowQualityHint by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        embedderHolder.value = runCatching { MedicationEmbedderModel(context) }
            .onFailure { e ->
                Log.e(TAG, "Nu s-a putut incarca modelul de embeddings (.tflite lipsa din assets/?)", e)
                embedderLoadFailed = true
            }
            .getOrNull()
        detectorHolder.value = runCatching { YoloSegModel(context) }
            .onFailure { e ->
                Log.e(TAG, "Nu s-a putut incarca detectorul de cutii (.tflite lipsa din assets/?)", e)
                detectorLoadFailed = true
            }
            .getOrNull()

        onDispose {
            runCatching { embedderHolder.value?.close() }
            runCatching { detectorHolder.value?.close() }
            analyzerExecutor.shutdown()
        }
    }

    // Odata ce secventa ghidata s-a incheiat (sau userul a oprit-o mai devreme din "Continua"),
    // trece automat la pasul de confirmare.
    LaunchedEffect(capturedCaptures.size) {
        if (capturedCaptures.size >= ENROLLMENT_STEP_COUNT && step == EnrollStep.CAPTURE) {
            vm.onCapturesReady(capturedCaptures.toList())
            step = EnrollStep.CONFIRM
        }
    }

    Scaffold(
        topBar = { BackTopAppBar(stringResource(R.string.enroll_medication_title), onBack) }
    ) { innerPadding ->
        if (!hasCameraPermission) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(innerPadding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.vision_scan_permission_denied))
                Button(onClick = { Permissions.openAppSettings(context) }) {
                    Text(stringResource(R.string.vision_scan_open_settings))
                }
            }
            return@Scaffold
        }

        when (step) {
            EnrollStep.CAPTURE -> Column(
                Modifier.fillMaxSize().padding(padding).padding(innerPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val stepIndex = capturedCaptures.size
                Text(
                    stringResource(R.string.enroll_medication_capture_hint),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = if (stepIndex == 0) {
                        stringResource(R.string.enroll_medication_step_align)
                    } else {
                        stringResource(R.string.enroll_medication_step_rotate, minOf(stepIndex + 1, ENROLLMENT_STEP_COUNT), ENROLLMENT_STEP_COUNT)
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.titleMedium
                )

                Box(Modifier.fillMaxWidth().weight(1f)) {
                    CameraPreview(
                        modifier = Modifier.fillMaxSize(),
                        analyzerExecutor = analyzerExecutor,
                        onFrame = { imageProxy ->
                            try {
                                val rotation = imageProxy.imageInfo.rotationDegrees
                                val bitmap = rotateIfNeeded(imageProxy.toBitmap(), rotation)
                                latestBitmap = bitmap

                                val now = System.currentTimeMillis()
                                val detector = detectorHolder.value
                                val embedder = embedderHolder.value
                                val inLockout = now < lockoutUntilMs
                                val sequenceDone = capturedCaptures.size >= ENROLLMENT_STEP_COUNT

                                if (inLockout || sequenceDone || detector == null || embedder == null) {
                                    stability = StabilityState()
                                } else {
                                    val detection = pickBestDetection(detector.detect(bitmap))
                                    stability = updateStability(stability, detection, now)
                                    if (detection != null && stability.isHeldFor(now, STABILITY_HOLD_MS)) {
                                        if (isSharpEnough(bitmap)) {
                                            val crop = cropToBox(bitmap, detection)
                                            if (crop != null) {
                                                val embedding = embedder.embed(crop)
                                                capturedCaptures.add(EnrollmentCapture(embedding, bitmapToJpeg(bitmap)))
                                                lockoutUntilMs = now + CAPTURE_LOCKOUT_MS
                                                stability = StabilityState()
                                                showLowQualityHint = false
                                            }
                                        } else {
                                            showLowQualityHint = true
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Eroare la procesarea unui cadru", e)
                            } finally {
                                imageProxy.close()
                            }
                        }
                    )
                    // Ghidaj vizual (ajutor de aliniere, NU mai alimenteaza direct captura) — bordura
                    // se coloreaza cat timp o cutie e tinuta stabila (feedback tip "stai asa").
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth(GUIDE_WIDTH_FRACTION)
                            .fillMaxHeight(GUIDE_HEIGHT_FRACTION)
                            .border(
                                BorderStroke(
                                    2.dp,
                                    if (stability.stableSinceMs != null) MaterialTheme.colorScheme.primary else Color.White
                                )
                            )
                    )
                    if (embedderLoadFailed || detectorLoadFailed) {
                        Text(
                            text = stringResource(R.string.enroll_medication_model_missing),
                            color = Color.White,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.6f))
                                .padding(8.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else if (showLowQualityHint) {
                        Text(
                            text = stringResource(R.string.enroll_medication_low_quality_hint),
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.6f))
                                .padding(8.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.enroll_medication_capture_count, capturedCaptures.size),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    // Rezerva pt. cazul cand detectorul nu prinde cutia (fundal/lumina dificila) —
                    // forteaza o captura imediat, FARA stability/claritate gate (override explicit).
                    OutlinedButton(
                        onClick = {
                            val bitmap = latestBitmap
                            val detector = detectorHolder.value
                            val embedder = embedderHolder.value
                            if (bitmap != null && detector != null && embedder != null) {
                                scope.launch(Dispatchers.Default) {
                                    val detection = pickBestDetection(detector.detect(bitmap))
                                    val crop = detection?.let { cropToBox(bitmap, it) }
                                    if (crop != null) {
                                        val embedding = embedder.embed(crop)
                                        capturedCaptures.add(EnrollmentCapture(embedding, bitmapToJpeg(bitmap)))
                                        lockoutUntilMs = System.currentTimeMillis() + CAPTURE_LOCKOUT_MS
                                        stability = StabilityState()
                                    }
                                }
                            }
                        },
                        enabled = latestBitmap != null && detectorHolder.value != null && embedderHolder.value != null &&
                            capturedCaptures.size < ENROLLMENT_STEP_COUNT,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.enroll_medication_manual_capture_fallback_button))
                    }
                    Button(
                        onClick = {
                            vm.onCapturesReady(capturedCaptures.toList())
                            step = EnrollStep.CONFIRM
                        },
                        enabled = capturedCaptures.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.enroll_medication_continue_button))
                    }

                    // Necesar dupa fiecare retrenare a modelului de embeddings (dimensiune noua,
                    // incomparabila cu randurile vechi) — vezi ClearEnrolledMedicationsUseCase.
                    OutlinedButton(
                        onClick = vm::clearGallery,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.enroll_medication_clear_gallery_button))
                    }
                    if (state.galleryCleared) {
                        Text(
                            stringResource(R.string.enroll_medication_gallery_cleared),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            EnrollStep.CONFIRM -> {
                Column(
                    Modifier.fillMaxSize().padding(padding).padding(innerPadding).padding(16.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.lastSaved != null) {
                        Text(
                            stringResource(R.string.enroll_medication_saved, state.lastSaved!!.denumireComerciala, state.captureCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedButton(
                            onClick = {
                                vm.reset()
                                capturedCaptures.clear()
                                step = EnrollStep.CAPTURE
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.enroll_medication_reset_button))
                        }
                    } else {
                        Text(
                            stringResource(R.string.enroll_medication_confirm_hint, state.captureCount),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedTextField(
                            state.query, vm::onQuery,
                            label = { Text(stringResource(R.string.enroll_medication_search_label)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (state.suggestions.isNotEmpty()) {
                            NomenclatureSuggestions(suggestions = state.suggestions, onPick = vm::onSuggestionPicked)
                        }
                    }
                }
            }
        }
    }
}

/** `ImageAnalysis` nu pre-roteste bufferul — `rotationDegrees` trebuie aplicat manual, ca in
 * `VisionScanScreen`. */
private fun rotateIfNeeded(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
    if (rotationDegrees == 0) return bitmap
    val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

/** Comprima cadrul BRUT (nu crop-ul) la JPEG — pastrat lânga embedding ca sa poata fi
 * RE-procesat integral (detect->crop->embed) de ReembedStaleEnrollmentsProcessor la o viitoare
 * actualizare de model (Faza 4e), fara ca userul sa reinroleze manual. */
private fun bitmapToJpeg(bitmap: Bitmap): ByteArray {
    val stream = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
    return stream.toByteArray()
}
