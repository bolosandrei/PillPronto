package com.pillpronto.domain.recognition

/** Scade un vector de referință ("centroid") dintr-un embedding, ÎNAINTE de similaritate cosinus
 * (CL2N — Centered + L2-Normalized, Wang et al. 2019 "SimpleShot", `note_studiu_lucrari.md` #8,
 * Faza 4d Pas 0). `CosineSimilarity.kt` face deja normalizarea (L2N) implicit, prin împărțirea la
 * normă — partea NEACOPERITĂ era centrarea, aplicată aici separat, înaintea acelui calcul.
 * `mean == null` → no-op (centrare dezactivată, comportament identic cu înainte de acest fix —
 * degradare sigură până la popularea `EmbeddingCentroid.MEAN`). */
fun FloatArray.centered(mean: FloatArray?): FloatArray {
    if (mean == null) return this
    require(mean.size == size) { "mean are dimensiune diferita: mean.size=${mean.size}, this.size=$size" }
    return FloatArray(size) { i -> this[i] - mean[i] }
}
