package com.pillpronto.ui.vision

import com.pillpronto.domain.model.RecognitionResult
import com.pillpronto.domain.usecase.DoseColorState
import com.pillpronto.domain.usecase.RecognizeMedicationUseCase
import com.pillpronto.domain.usecase.ResolveDoseStatusForCodCimUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import javax.inject.Inject

/** Punte subtire intre `VisionScanScreen` (Composable simplu, fara ViewModel pana acum) si
 * use-case-urile injectate Hilt de recunoastere+status (Faza 5a) — ecranul insusi ramane
 * responsabil de camera/tracker/cache (identic modelului YOLO/embedder, instantiate direct cu
 * Context, nu prin Hilt).
 *
 * **Faza 4d Pas 0** (hardening fals-pozitive): recunoasterea NU mai e o singura inferenta pe
 * track confirmat — `VisionScanScreen` acumuleaza pana la 3 esantioane independente (cadre
 * diferite) si apeleaza `finalizeResults` pt. un vot-majoritar INAINTE de a rezolva statusul
 * dozei o singura data, per decizia finala (nu per esantion). */
@HiltViewModel
class VisionScanViewModel @Inject constructor(
    private val recognizeMedication: RecognizeMedicationUseCase,
    private val resolveDoseStatus: ResolveDoseStatusForCodCimUseCase
) : ViewModel() {

    data class TrackInfo(val medicationName: String, val doseColorState: DoseColorState?)

    companion object {
        // Din MAX_SAMPLES_PER_TRACK = 3 (VisionScanScreen.kt) — cel putin 2 esantioane
        // independente trebuie sa fie de acord pe acelasi codCim, altfel ramane neidentificat.
        const val MAJORITY_REQUIRED = 2
    }

    /** O singura inferenta de recunoastere, pe un embedding deja calculat (Context/LiteRT raman
     * in Screen) — un "esantion" din cele agregate de `VisionScanScreen`. */
    suspend fun recognize(embedding: FloatArray): RecognitionResult = recognizeMedication(embedding)

    /** Vot-majoritar STRICT pe codCim intre mostrele independente ale aceluiasi track (Faza 4d
     * Pas 0 — VeriMedi/#49 confirma ca agregarea multi-cadru reduce riscul unui cadru nefavorabil).
     * Dezacordul (sau prea putine Match-uri pe acelasi codCim) implica NEIDENTIFICAT — nu alegem
     * esantionul individual cel mai increzator, exact opusul comportamentului vechi (o inferenta
     * unica, niciodata reverificata). Pura, fara coroutine — testabila direct. */
    fun finalizeResults(results: List<RecognitionResult>): RecognitionResult {
        val (_, matches) = results.filterIsInstance<RecognitionResult.Match>()
            .groupBy { it.entry.codCim }
            .maxByOrNull { (_, matches) -> matches.size }
            ?.takeIf { (_, matches) -> matches.size >= MAJORITY_REQUIRED }
            ?: return RecognitionResult.NoMatch
        return matches.maxBy { it.similarity }
    }

    /** Null daca decizia FINALA (dupa agregare) nu s-a potrivit cu niciun medicament inrolat
     * suficient de increzator — track-ul ramane "neidentificat" (contur gri). */
    suspend fun resolveTrackInfo(result: RecognitionResult): TrackInfo? {
        val match = result as? RecognitionResult.Match ?: return null
        val doseColorState = resolveDoseStatus(match.entry.codCim)
        return TrackInfo(match.entry.denumireComerciala, doseColorState)
    }
}
