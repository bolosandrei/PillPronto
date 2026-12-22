package com.pillpronto.data.vision

import android.graphics.Bitmap

private const val SAMPLE_SIZE = 48

// Prag empiric — de calibrat pe device in timpul testarii live (Faza 4e). Pornim conservator
// (prag jos) ca sa nu respingem capturi altfel bune inainte de o calibrare reala pe device.
private const val SHARPNESS_THRESHOLD = 4.0

/** Verificare ieftina de claritate pt. gate-ul de capturi ghidate (`EnrollMedicationScreen`,
 * Faza 4e) — NU un Laplacian 2D real (ar cere o convolutie completa), doar varianta gradientului
 * orizontal pe o grila mica in gri, suficienta ca sa respinga cadre vizibil neclare (miscare in
 * timpul rotirii cutiei), fara nicio dependinta noua (OpenCV etc.). Confirmă din direcție
 * independentă de ce acest gate rulează la MOMENTUL capturii, nu ca o reparare ulterioară —
 * vezi `note_studiu_lucrari.md` #93 (Norman & Farid): corecția de calitate/postură post-captură
 * înrăutățește recunoașterea, nu o îmbunătățește. */
fun isSharpEnough(bitmap: Bitmap): Boolean {
    val scaled = Bitmap.createScaledBitmap(bitmap, SAMPLE_SIZE, SAMPLE_SIZE, true)
    val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
    scaled.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)

    val gray = DoubleArray(pixels.size) { i ->
        val pixel = pixels[i]
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        (r + g + b) / 3.0
    }

    val gradients = ArrayList<Double>(SAMPLE_SIZE * (SAMPLE_SIZE - 1))
    for (y in 0 until SAMPLE_SIZE) {
        for (x in 0 until SAMPLE_SIZE - 1) {
            val idx = y * SAMPLE_SIZE + x
            gradients.add(gray[idx + 1] - gray[idx])
        }
    }

    val mean = gradients.sum() / gradients.size
    val variance = gradients.sumOf { (it - mean) * (it - mean) } / gradients.size
    return variance >= SHARPNESS_THRESHOLD
}
