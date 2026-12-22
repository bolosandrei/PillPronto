package com.pillpronto.domain.vision

/** Alege cea mai bună detecție dintr-un cadru pt. fluxuri cu UN SINGUR obiect de interes
 * (`EnrollMedicationScreen`/`RecognizeMedicationScreen`, spre deosebire de `VisionScanScreen`
 * care procesează toate detecțiile urmărite simultan). `YoloOutputDecoder.decode` aplică deja
 * NMS intern — acest helper doar alege supraviețuitorul cu scorul maxim, nu mai filtrează. */
fun pickBestDetection(detections: List<Detection>): Detection? =
    detections.maxByOrNull { it.confidence }
