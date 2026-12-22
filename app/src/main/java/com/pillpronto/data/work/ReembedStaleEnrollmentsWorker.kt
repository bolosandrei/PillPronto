package com.pillpronto.data.work

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pillpronto.data.vision.ReembedStaleEnrollmentsProcessor
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Self-healing la actualizari de model (Faza 4e) — gaseste randurile din `enrolled_medications`
 * calculate cu o versiune veche de pipeline si le re-proceseaza integral (detect->crop->embed) pe
 * cadrul brut stocat, fara nicio actiune a userului. No-op ieftin (un singur `findAll` + filtrare)
 * daca nu exista randuri stale.
 */
@HiltWorker
class ReembedStaleEnrollmentsWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val processor: ReembedStaleEnrollmentsProcessor
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        processor.reembedStaleIfNeeded()
        Result.success()
    } catch (e: Exception) {
        Log.e("ReembedStaleEnrollmentsWorker", "Re-embed stale enrollments esuat", e)
        Result.retry()
    }

    companion object {
        const val STARTUP_UNIQUE_NAME = "reembed_stale_enrollments_startup"
    }
}
