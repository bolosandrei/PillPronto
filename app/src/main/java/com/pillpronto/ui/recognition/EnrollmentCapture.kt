package com.pillpronto.ui.recognition

/** O captură pregătită în pasul de camera al `EnrollMedicationScreen` (Faza 4e) — leagă
 * embedding-ul calculat de cadrul BRUT (JPEG) din care a fost extras, ca să poată fi salvate
 * împreună prin `EnrollMedicationUseCase` (cadrul brut e necesar pt. re-embedding automat la o
 * viitoare actualizare de model — vezi `ReembedStaleEnrollmentsProcessor`). Carrier UI-tier, NU
 * domain — `domain/model/EnrolledMedication` rămâne lean (doar ce citește
 * `RecognizeMedicationUseCase`, care nu are nevoie de cadrul brut). */
data class EnrollmentCapture(val embedding: FloatArray, val sourceImage: ByteArray)
