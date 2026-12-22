package com.pillpronto.domain.recognition

/** Versiunea curentă a pipeline-ului de recunoaștere (detector + embedder). Fiecare rând din
 * `enrolled_medications` reține versiunea cu care a fost calculat embedding-ul lui — la o
 * actualizare viitoare a `medication_box_detector.tflite` ȘI/SAU a modelului de embeddings,
 * developerul incrementează această constantă; `ReembedStaleEnrollmentsWorker` recalculează
 * automat, la următoarea pornire a aplicației, embedding-urile rămase în urmă, fără nicio
 * acțiune din partea userului (vezi `data/vision/ReembedStaleEnrollmentsProcessor.kt`). */
object RecognitionPipelineVersion {
    // v2 (2026-12-22): medication_embedder_float32.tflite reexportat FARA L2-normalize final in
    // graf (op incompatibil cu delegate-ul GPU LiteRT, gasit pe device) — vezi
    // EmbeddingNetRawExport in scripts/train_medication_embedder.py. Dimensiunea embedding-ului
    // ramane 128 (neschimbata), doar valorile difera (nenormalizate) — sigur, cosineSimilarity.kt
    // e invariant la scara.
    const val CURRENT = 2
}
