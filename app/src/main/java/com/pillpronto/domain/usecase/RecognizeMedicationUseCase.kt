package com.pillpronto.domain.usecase

import com.pillpronto.domain.model.RecognitionResult
import com.pillpronto.domain.recognition.EmbeddingCentroid
import com.pillpronto.domain.recognition.centered
import com.pillpronto.domain.recognition.cosineSimilarity
import com.pillpronto.domain.repository.EnrolledMedicationRepository
import com.pillpronto.domain.repository.NomenclatureRepository
import javax.inject.Inject

// Prag de similaritate cosinus minim, ca FLOOR absolut — niciun prag adaptiv (vezi
// `adaptiveThreshold`) nu poate coborî sub acesta. Confirmat empiric insuficient de sigur SINGUR
// (Faza 4d Pas 0, 2026-12-22): un obiect NEÎNROLAT a dat 66%/70% pe rând, exact pe muchia lui.
private const val SIMILARITY_THRESHOLD = 0.7f

// Marja minima ceruta intre cel mai bun candidat si urmatorul cel mai bun candidat DINTR-UN
// MEDICAMENT DIFERIT — gaseste real la testarea live (2026-09-18): un obiect neinrolat poate
// cadea intamplator aproape de granita dintre doua clase cunoscute (ex. 72% vs 73%), iar
// castigatorul "sare" de la o captura la alta (unghi/lumina usor diferite -> embedding usor
// diferit). Fara marja, pragul simplu accepta orice castigator marginal, chiar ambiguu. Cu
// marja, o potrivire "la limita, disputata" e respinsa ca "necunoscut" in loc de aleasa la
// noroc. NOTA (Faza 4d Pas 0): cu UN SINGUR medicament inrolat, aceasta marja NU ofera nicio
// protectie reala — nu exista al 2-lea candidat de comparat (runnerUpSimilarity cade pe -1f,
// verificarea trece mereu trivial). Protectia reala in acel caz vine din `adaptiveThreshold`.
private const val SIMILARITY_MARGIN = 0.05f

// Percentila folosita pt. auto-consistenta unui medicament (Faza 4d Pas 0 — Swiss DINO,
// note_studiu_lucrari.md #5, reconfirmat independent de ANCHOR #95): cea mai conservatoare
// statistica onesta din putine capturi proprii, apropiata de minimul perechilor.
private const val SELF_CONSISTENCY_PERCENTILE = 0.05

/** Un candidat de recunoaștere, cu pragul SĂU adaptiv (nu unul global fix) — vezi
 * `adaptiveThreshold`. */
data class RankedCandidate(val codCim: String, val similarity: Float, val threshold: Float)

/** Nearest-neighbor pe galeria locală de embeddings (Faza 4b) — gaseste cea mai similara captura
 * inrolata fata de un embedding interogat, si intoarce intrarea Nomenclator corespunzatoare daca
 * similaritatea trece PRAGUL ADAPTIV al acelui medicament (Faza 4d Pas 0) SI e suficient de
 * departe de al doilea cel mai bun medicament (vezi SIMILARITY_MARGIN). Scop restrans (Faza 4c-i):
 * recunoastere pe UN SINGUR obiect central in cadru (fara detectie multi-obiect — acolo intra
 * `VisionScanScreen`/Faza 5a, cu agregare pe multiple cadre, vezi `VisionScanViewModel`). */
class RecognizeMedicationUseCase @Inject constructor(
    private val enrolledMedicationRepository: EnrolledMedicationRepository,
    private val nomenclatureRepository: NomenclatureRepository
) {
    suspend operator fun invoke(queryEmbedding: FloatArray): RecognitionResult {
        val ranked = rankedCandidates(queryEmbedding)

        val best = ranked.firstOrNull() ?: return RecognitionResult.NoMatch
        if (best.similarity < best.threshold) return RecognitionResult.NoMatch

        val runnerUpSimilarity = ranked.getOrNull(1)?.similarity ?: -1f
        if (best.similarity - runnerUpSimilarity < SIMILARITY_MARGIN) return RecognitionResult.NoMatch

        val entry = nomenclatureRepository.getByCodCim(best.codCim) ?: return RecognitionResult.NoMatch
        return RecognitionResult.Match(entry, best.similarity)
    }

    // TEMPORAR (diagnostic, Faza 4c-i, extins Faza 4d Pas 0) — expune similaritatea CU pragul
    // adaptiv pt. TOATE medicamentele inrolate, nu doar castigatorul, pt. verificare live. De
    // sters dupa ce confirmam pe device ca hardening-ul reduce fals-pozitivele.
    suspend fun rankedCandidates(queryEmbedding: FloatArray): List<RankedCandidate> =
        enrolledMedicationRepository.findAll()
            .groupBy { it.codCim }
            .map { (codCim, entries) ->
                val ownEmbeddings = entries.map { it.embedding }
                RankedCandidate(
                    codCim = codCim,
                    similarity = ownEmbeddings.maxOf { similarity(queryEmbedding, it) },
                    threshold = adaptiveThreshold(ownEmbeddings)
                )
            }
            .sortedByDescending { it.similarity }

    private fun similarity(a: FloatArray, b: FloatArray): Float =
        cosineSimilarity(a.centered(EmbeddingCentroid.MEAN), b.centered(EmbeddingCentroid.MEAN))

    /** Prag adaptiv per-medicament (Faza 4d Pas 0): cu <2 capturi proprii, nu exista nicio pereche
     * de calculat auto-consistenta -> cade pe `SIMILARITY_THRESHOLD`, identic cu comportamentul
     * dinaintea acestui fix. Cu >=2 capturi, calculeaza percentila 5 a similaritatilor PERECHE
     * intre capturile proprii ale medicamentului si ia maximul cu pragul fix — NICIODATA mai slab
     * decat azi, posibil mai strict daca medicamentul e auto-consistent (capturi apropiate). */
    private fun adaptiveThreshold(ownEmbeddings: List<FloatArray>): Float {
        if (ownEmbeddings.size < 2) return SIMILARITY_THRESHOLD

        val pairwise = buildList {
            for (i in ownEmbeddings.indices) {
                for (j in i + 1 until ownEmbeddings.size) {
                    add(similarity(ownEmbeddings[i], ownEmbeddings[j]))
                }
            }
        }.sorted()

        val rank = SELF_CONSISTENCY_PERCENTILE * (pairwise.size - 1)
        val lowerIndex = rank.toInt()
        val upperIndex = minOf(lowerIndex + 1, pairwise.size - 1)
        val fraction = (rank - lowerIndex).toFloat()
        val percentile5 = pairwise[lowerIndex] + (pairwise[upperIndex] - pairwise[lowerIndex]) * fraction

        return maxOf(SIMILARITY_THRESHOLD, percentile5)
    }
}
