package com.pillpronto.data.work

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MaintenanceScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<AdherenceMaintenanceWorker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            AdherenceMaintenanceWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )

        // Interval separat, mai des decat maintenance-ul de 6h — datele de sync alimenteaza
        // vizibilitatea Apartinator/Medic (Faza 1.5d/e) si continuitatea cross-device. Minimul
        // WorkManager pentru periodic work e 15 min.
        val syncRequest = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            SyncWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            syncRequest
        )

        // Faza 1.5d — no-op daca userul curent nu e Apartinator (vezi CaregiverAlertWorker).
        val caregiverAlertRequest = PeriodicWorkRequestBuilder<CaregiverAlertWorker>(30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            CaregiverAlertWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            caregiverAlertRequest
        )
    }

    /** "Pull la pornire" (docs/user-management-plan.md sectiunea 8, 1.5c) — sigur de rulat
     * necondiționat, SyncManager face no-op daca userul nu e autentificat ca Pacient. REPLACE
     * evita stivuirea la restart-uri rapide de proces. */
    fun scheduleSyncOnStartup() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            SyncWorker.STARTUP_UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** Import Nomenclator ANMDMR (Faza 2a), o singura data — vezi NomenclatureImporter. KEEP, nu
     * REPLACE (spre deosebire de sync): primul import (~32.500 randuri) poate dura cateva secunde;
     * un restart rapid de proces nu trebuie sa anuleze un import deja in desfasurare. */
    fun scheduleNomenclatureImport() {
        val request = OneTimeWorkRequestBuilder<NomenclatureImportWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            NomenclatureImportWorker.STARTUP_UNIQUE_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    /** Import seed gtin_mappings (Faza 2b-i), o singura data per versiune — vezi GtinMappingSeedImporter. */
    fun scheduleGtinMappingSeedImport() {
        val request = OneTimeWorkRequestBuilder<GtinMappingSeedImportWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            GtinMappingSeedImportWorker.STARTUP_UNIQUE_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    /** Pull catalog partajat gtin_mappings — neconditionat, pt. toti userii (vezi GtinCatalogSyncManager). */
    fun scheduleGtinCatalogSync() {
        val request = PeriodicWorkRequestBuilder<GtinCatalogSyncWorker>(30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            GtinCatalogSyncWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )

        val startupRequest = OneTimeWorkRequestBuilder<GtinCatalogSyncWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            GtinCatalogSyncWorker.STARTUP_UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            startupRequest
        )
    }

    /** Alerte expirare tratamente active — nu are nevoie de cadenta 6h/30min a celorlalti
     * workeri, expirarea nu se schimba brusc. */
    fun scheduleExpiryAlerts() {
        val request = PeriodicWorkRequestBuilder<ExpiryAlertWorker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            ExpiryAlertWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** Self-healing la actualizari de model (Faza 4e) — vezi ReembedStaleEnrollmentsProcessor.
     * REPLACE, nu KEEP (spre deosebire de importurile de seed): trebuie sa reusesca garantat la
     * urmatoarea pornire, nu doar o data — un restart rapid de proces nu trebuie sa lase blocata
     * o incercare anterioara nereusita. */
    fun scheduleReembedStaleEnrollments() {
        val request = OneTimeWorkRequestBuilder<ReembedStaleEnrollmentsWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            ReembedStaleEnrollmentsWorker.STARTUP_UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
