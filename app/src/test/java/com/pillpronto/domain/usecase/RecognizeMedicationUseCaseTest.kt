package com.pillpronto.domain.usecase

import com.pillpronto.domain.model.NomenclatureEntry
import com.pillpronto.domain.model.RecognitionResult
import com.pillpronto.domain.recognition.EmbeddingCentroid
import com.pillpronto.util.FakeEnrolledMedicationRepository
import com.pillpronto.util.FakeNomenclatureRepository
import kotlinx.coroutines.test.runTest
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun entry(codCim: String) = NomenclatureEntry(
    codCim = codCim,
    denumireComerciala = "Test $codCim",
    dci = "", formaFarmaceutica = "", concentratie = "", firmaProducatoare = "",
    firmaDetinatoare = "", codAtc = "", actiuneTerapeutica = "", prescriptie = "",
    nrDataAmbalajApp = "", ambalaj = "", volumAmbalaj = "", valabilitateAmbalaj = "",
    bulina = "", diez = "", stea = "", triunghi = "", dreptunghi = "", dataActualizare = ""
)

/** Construieste un vector de test ca `EmbeddingCentroid.MEAN + values` (padat cu MEAN pe restul
 * dimensiunilor) — dupa centrare (`centered(MEAN)`), rezultatul e EXACT `values` (restul
 * dimensiunilor devine 0, fara efect pe cosineSimilarity). Asta pastreaza testele independente
 * de valorile REALE ale centroidului (care se schimba la fiecare retrenare a embedder-ului) —
 * matematic echivalent cu `floatArrayOf(values)` dinainte de Faza 4d Pas 0 (CL2N), doar ca
 * foloseste centroidul real, nu un `null` artificial. */
private fun vec(vararg values: Float): FloatArray {
    val mean = EmbeddingCentroid.MEAN ?: return values
    return FloatArray(mean.size) { i -> mean[i] + values.getOrElse(i) { 0f } }
}

class RecognizeMedicationUseCaseTest {

    private val enrolledMedicationRepository = FakeEnrolledMedicationRepository()
    private val nomenclatureRepository = FakeNomenclatureRepository()
    private val useCase = RecognizeMedicationUseCase(enrolledMedicationRepository, nomenclatureRepository)

    @Test
    fun `galerie goala nu are nicio potrivire`() = runTest {
        val result = useCase(vec(1f, 0f))
        assertEquals(RecognitionResult.NoMatch, result)
    }

    @Test
    fun `alege cea mai similara captura, peste prag`() = runTest {
        enrolledMedicationRepository.saved += "DEPARTE" to vec(1f, 0f)
        enrolledMedicationRepository.saved += "APROAPE" to vec(0f, 1f)
        nomenclatureRepository.byCodCim = mapOf("APROAPE" to entry("APROAPE"))

        val result = useCase(vec(0f, 1f))

        assertTrue(result is RecognitionResult.Match)
        assertEquals("APROAPE", (result as RecognitionResult.Match).entry.codCim)
        assertEquals(1f, result.similarity, 1e-5f)
    }

    @Test
    fun `similaritate sub prag nu produce potrivire`() = runTest {
        enrolledMedicationRepository.saved += "W1" to vec(1f, 0f)

        // ortogonal -> similaritate 0, sub pragul de 0.7
        val result = useCase(vec(0f, 1f))

        assertEquals(RecognitionResult.NoMatch, result)
    }

    @Test
    fun `codCim gasit in galerie dar absent din Nomenclator nu produce potrivire`() = runTest {
        enrolledMedicationRepository.saved += "W1" to vec(1f, 0f)
        // nomenclatureRepository.byCodCim ramane gol -> getByCodCim intoarce null

        val result = useCase(vec(1f, 0f))

        assertEquals(RecognitionResult.NoMatch, result)
    }

    @Test
    fun `doi candidati apropiati (ambiguu) resping potrivirea, chiar daca amandoi trec pragul`() = runTest {
        // similaritate 0.75 si 0.72 fata de query (1,0) -> ambele peste prag (0.7), dar diferenta
        // (0.03) e sub marja ceruta (0.05) -> cazul real semnalat la testarea live (72% vs 73%).
        enrolledMedicationRepository.saved += "A" to vec(0.75f, sqrt(1f - 0.75f * 0.75f))
        enrolledMedicationRepository.saved += "B" to vec(0.72f, sqrt(1f - 0.72f * 0.72f))
        nomenclatureRepository.byCodCim = mapOf("A" to entry("A"), "B" to entry("B"))

        val result = useCase(vec(1f, 0f))

        assertEquals(RecognitionResult.NoMatch, result)
    }

    @Test
    fun `mai multe capturi pentru acelasi medicament nu creeaza ambiguitate artificiala`() = runTest {
        // Doua capturi ale ACELUIASI medicament, ambele foarte similare cu query-ul — marja se
        // calculeaza fata de cel mai bun ALT medicament, nu fata de propriile capturi.
        enrolledMedicationRepository.saved += "A" to vec(1f, 0f)
        enrolledMedicationRepository.saved += "A" to vec(0.99f, sqrt(1f - 0.99f * 0.99f))
        enrolledMedicationRepository.saved += "DEPARTE" to vec(0f, 1f)
        nomenclatureRepository.byCodCim = mapOf("A" to entry("A"))

        val result = useCase(vec(1f, 0f))

        assertTrue(result is RecognitionResult.Match)
        assertEquals("A", (result as RecognitionResult.Match).entry.codCim)
    }

    // --- Faza 4d Pas 0: prag adaptiv per-medicament (percentila 5 pe auto-consistenta proprie) ---

    @Test
    fun `un singur medicament cu o singura captura foloseste pragul fix, neschimbat`() = runTest {
        // n<2 capturi -> adaptiveThreshold cade pe fallback-ul SIMILARITY_THRESHOLD, exact
        // comportamentul dinaintea Fazei 4d Pas 0 — cazul empiric real confirmat pe device
        // (2026-12-22: un singur medicament inrolat, 70% a trecut gresit pragul fix de 0.7).
        enrolledMedicationRepository.saved += "A" to vec(1f, 0f)
        nomenclatureRepository.byCodCim = mapOf("A" to entry("A"))

        // similaritate 0.70 fata de query -> exact pe muchie, trece pragul fix (>=0.7)
        val onThreshold = vec(0.70f, sqrt(1f - 0.70f * 0.70f))
        assertTrue(useCase(onThreshold) is RecognitionResult.Match)
    }

    @Test
    fun `medicament cu capturi strans grupate ridica pragul adaptiv peste cel fix`() = runTest {
        // Doua capturi FOARTE apropiate una de alta (auto-consistenta ~0.999) -> pragul adaptiv
        // urca mult peste 0.7. Un query la similaritate 0.72 fata de cea mai buna captura —
        // codul VECHI (prag fix 0.7) l-ar fi ACCEPTAT gresit, exact scenariul empiric confirmat
        // pe device (cutie de ciocolata la 70%).
        enrolledMedicationRepository.saved += "A" to vec(1f, 0f)
        enrolledMedicationRepository.saved += "A" to vec(cos2Deg, sin2Deg)
        nomenclatureRepository.byCodCim = mapOf("A" to entry("A"))

        val query = vec(0.72f, sqrt(1f - 0.72f * 0.72f))
        assertEquals(RecognitionResult.NoMatch, useCase(query))
    }

    @Test
    fun `query foarte apropiat de capturile proprii tot trece, chiar cu prag ridicat`() = runTest {
        // Acelasi medicament strans grupat ca mai sus — dar un query ADEVARAT (aproape identic
        // cu propriile capturi) tot trebuie recunoscut, pragul ridicat nu rupe cazul normal.
        enrolledMedicationRepository.saved += "A" to vec(1f, 0f)
        enrolledMedicationRepository.saved += "A" to vec(cos2Deg, sin2Deg)
        nomenclatureRepository.byCodCim = mapOf("A" to entry("A"))

        val result = useCase(vec(1f, 0f))

        assertTrue(result is RecognitionResult.Match)
        assertEquals("A", (result as RecognitionResult.Match).entry.codCim)
    }

    @Test
    fun `medicament cu capturi raspandite pastreaza floor-ul de 0,7, nu-l coboara`() = runTest {
        // Capturi proprii mai indepartate unele de altele (unghiuri diferite, variatie normala
        // intre poze reale) -> auto-consistenta scazuta (~0.64) -> adaptiveThreshold NU coboara
        // sub pragul fix (max(...) e un floor, niciodata un plafon mai slab).
        enrolledMedicationRepository.saved += "A" to vec(1f, 0f)
        enrolledMedicationRepository.saved += "A" to vec(cosMinus50Deg, sinMinus50Deg)
        nomenclatureRepository.byCodCim = mapOf("A" to entry("A"))

        // similaritate 0.71 fata de prima captura -> peste floor-ul 0.7, identic cu codul vechi
        val query = vec(0.71f, sqrt(1f - 0.71f * 0.71f))
        assertTrue(useCase(query) is RecognitionResult.Match)
    }

    companion object {
        private val cos2Deg = kotlin.math.cos(Math.toRadians(2.0)).toFloat()
        private val sin2Deg = kotlin.math.sin(Math.toRadians(2.0)).toFloat()
        private val cosMinus50Deg = kotlin.math.cos(Math.toRadians(-50.0)).toFloat()
        private val sinMinus50Deg = kotlin.math.sin(Math.toRadians(-50.0)).toFloat()
    }
}
