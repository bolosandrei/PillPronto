package com.pillpronto.ui.vision

import com.pillpronto.domain.model.NomenclatureEntry
import com.pillpronto.domain.model.RecognitionResult
import com.pillpronto.domain.usecase.RecognizeMedicationUseCase
import com.pillpronto.domain.usecase.ResolveDoseStatusForCodCimUseCase
import com.pillpronto.util.FakeDoseRepository
import com.pillpronto.util.FakeEnrolledMedicationRepository
import com.pillpronto.util.FakeNomenclatureRepository
import com.pillpronto.util.FakeTreatmentRepository
import org.junit.Assert.assertEquals
import org.junit.Test

/** Testeaza DOAR `finalizeResults` (Faza 4d Pas 0) — pura, nu foloseste use-case-urile injectate,
 * de aceea fakes-urile de mai jos raman goale (doar satisfac constructorul). */
class VisionScanViewModelTest {

    private val vm = VisionScanViewModel(
        recognizeMedication = RecognizeMedicationUseCase(FakeEnrolledMedicationRepository(), FakeNomenclatureRepository()),
        resolveDoseStatus = ResolveDoseStatusForCodCimUseCase(FakeTreatmentRepository(), FakeDoseRepository())
    )

    private fun match(codCim: String, similarity: Float = 0.9f) = RecognitionResult.Match(
        entry = NomenclatureEntry(
            codCim = codCim, denumireComerciala = "Test $codCim", dci = "", formaFarmaceutica = "",
            concentratie = "", firmaProducatoare = "", firmaDetinatoare = "", codAtc = "",
            actiuneTerapeutica = "", prescriptie = "", nrDataAmbalajApp = "", ambalaj = "",
            volumAmbalaj = "", valabilitateAmbalaj = "", bulina = "", diez = "", stea = "",
            triunghi = "", dreptunghi = "", dataActualizare = ""
        ),
        similarity = similarity
    )

    @Test
    fun `3 din 3 de acord pe acelasi codCim - Match`() {
        val result = vm.finalizeResults(listOf(match("A"), match("A"), match("A")))
        assertEquals("A", (result as RecognitionResult.Match).entry.codCim)
    }

    @Test
    fun `2 din 3 de acord - Match (majoritate)`() {
        val result = vm.finalizeResults(listOf(match("A"), match("A"), RecognitionResult.NoMatch))
        assertEquals("A", (result as RecognitionResult.Match).entry.codCim)
    }

    @Test
    fun `1 din 3 - NoMatch, sub majoritate`() {
        val result = vm.finalizeResults(listOf(match("A"), RecognitionResult.NoMatch, RecognitionResult.NoMatch))
        assertEquals(RecognitionResult.NoMatch, result)
    }

    @Test
    fun `dezacord intre codCim-uri diferite - NoMatch`() {
        val result = vm.finalizeResults(listOf(match("A"), match("B"), RecognitionResult.NoMatch))
        assertEquals(RecognitionResult.NoMatch, result)
    }

    @Test
    fun `toate NoMatch - NoMatch`() {
        val result = vm.finalizeResults(listOf(RecognitionResult.NoMatch, RecognitionResult.NoMatch, RecognitionResult.NoMatch))
        assertEquals(RecognitionResult.NoMatch, result)
    }

    @Test
    fun `lista goala - NoMatch`() {
        assertEquals(RecognitionResult.NoMatch, vm.finalizeResults(emptyList()))
    }
}
