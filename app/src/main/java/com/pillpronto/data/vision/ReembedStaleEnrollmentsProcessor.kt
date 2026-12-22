package com.pillpronto.data.vision

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import com.pillpronto.data.local.dao.EnrolledMedicationDao
import com.pillpronto.data.local.entity.EnrolledMedicationEntity
import com.pillpronto.domain.recognition.RecognitionPipelineVersion
import com.pillpronto.domain.recognition.toByteArray
import com.pillpronto.domain.vision.pickBestDetection
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private const val TAG = "ReembedStaleEnrollments"

/** Re-rulează pipeline-ul complet de recunoaștere (detect→alege cea mai bună detecție→crop+mască→
 * embed) pe cadrul BRUT stocat la înrolare (`EnrolledMedicationEntity.sourceImage`), pt. rândurile
 * calculate cu o versiune de model veche (Faza 4e) — self-healing automat la orice actualizare
 * viitoare a `medication_box_detector.tflite` ȘI/SAU a embedder-ului, fără nicio acțiune a
 * userului (nici pentru userii netehnici, nici pt. contribuitorii de încredere cu multe
 * medicamente înrolate — cerința explicită care a motivat această arhitectură).
 *
 * Injectat direct (NU printr-un `EnrolledMedicationRepository`) — pattern identic
 * `GtinMappingSeedImporter`: lucru infra pur, fără beneficiu real de abstractizare printr-un
 * repository al cărui contract (`save`/`findAll`/`clearAll`) nu are nevoie de un `updateEmbedding`
 * de nivel scăzut. */
class ReembedStaleEnrollmentsProcessor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: EnrolledMedicationDao
) {
    suspend fun reembedStaleIfNeeded() {
        val stale = dao.findAll().filter { it.pipelineVersion != RecognitionPipelineVersion.CURRENT }
        if (stale.isEmpty()) return

        val detector = YoloSegModel(context)
        val embedder = MedicationEmbedderModel(context)
        try {
            stale.forEach { reembedOne(it, detector, embedder) }
        } finally {
            detector.close()
            embedder.close()
        }
    }

    private suspend fun reembedOne(entity: EnrolledMedicationEntity, detector: YoloSegModel, embedder: MedicationEmbedderModel) {
        runCatching {
            val bitmap = BitmapFactory.decodeByteArray(entity.sourceImage, 0, entity.sourceImage.size)
                ?: return@runCatching
            val detection = pickBestDetection(detector.detect(bitmap)) ?: return@runCatching
            val crop = cropToBox(bitmap, detection) ?: return@runCatching
            val embedding = embedder.embed(crop)
            dao.updateEmbedding(entity.id, embedding.toByteArray(), RecognitionPipelineVersion.CURRENT)
        }.onFailure { e -> Log.e(TAG, "Re-embed esuat pt. randul ${entity.id}", e) }
    }
}
