package com.pillpronto.domain.recognition

/** Centroid (medie offline) calculat O SINGURĂ DATĂ din setul de antrenare al embedder-ului
 * (`scripts/compute_embedding_mean.py`, NU din galeria de înrolare on-device — vezi
 * `plan_consolidare_research.md` secțiunea C pt. motivarea respingerii variantei "medie peste
 * galerie": cu 1-10 medicamente înrolate ar fi aproape degenerată, colapsând pe identitatea
 * propriilor clase pe care tocmai vrem să le distingem, și ar aluneca silențios la fiecare
 * înrolare/ștergere).
 *
 * `null` = centrare CL2N dezactivată — `RecognizeMedicationUseCase` se comportă identic cu
 * înainte de Faza 4d Pas 0 (degradare sigură, până la popularea acestei constante cu rezultatul
 * scriptului). De REGENERAT ori de câte ori `RecognitionPipelineVersion.CURRENT` crește — un
 * embedder nou înseamnă un spațiu vectorial nou, centroidul vechi nu mai e valid. */
object EmbeddingCentroid {
    // Calculat 2026-12-22 de scripts/compute_embedding_mean.py, peste 143 poze din
    // "Poze Antrenare Model" (setul de antrenare al embedder-ului curent, RecognitionPipelineVersion.CURRENT = 2).
    val MEAN: FloatArray? = floatArrayOf(
        0.09272687f, -0.04747131f, -0.03476706f, 0.01260818f, 0.03747129f, 0.09195424f, -0.03910335f, 0.00267535f,
        0.11546075f, -0.03197700f, -0.05430903f, -0.03092732f, -0.00032106f, -0.01817843f, -0.17464644f, -0.08034186f,
        0.07144268f, 0.02111983f, -0.06989508f, 0.02107500f, 0.04264185f, 0.06308115f, -0.06903247f, 0.07721108f,
        -0.08413507f, -0.07690135f, -0.02621905f, -0.07698563f, 0.05135693f, 0.04505314f, -0.04874882f, -0.16596518f,
        -0.05919659f, -0.17676072f, 0.13718997f, 0.00942910f, 0.05948918f, -0.25884148f, 0.08587662f, 0.14576668f,
        -0.10298752f, 0.05783939f, 0.06898380f, 0.05786720f, 0.00661134f, 0.05405840f, -0.05612518f, -0.11413421f,
        -0.20934406f, 0.06126691f, 0.14137618f, -0.01828376f, -0.05522746f, 0.16602072f, -0.21457882f, -0.01169863f,
        -0.05449071f, 0.07662264f, -0.13383277f, -0.01471217f, 0.20028116f, 0.21787116f, -0.02029897f, -0.06060498f,
        -0.04527579f, -0.06374060f, 0.02474064f, 0.03631126f, 0.00600005f, 0.03323993f, -0.08073965f, 0.04512687f,
        0.19321954f, 0.15290686f, 0.06213902f, -0.00753179f, -0.01780590f, 0.15829261f, -0.14511964f, 0.01059696f,
        0.03522201f, -0.08821153f, -0.13944259f, 0.10087521f, 0.13848750f, -0.00540176f, -0.13003142f, -0.00116560f,
        0.00330677f, 0.04089200f, -0.13584340f, 0.02082986f, 0.02274611f, 0.08766263f, 0.00193638f, 0.07758009f,
        -0.00266289f, -0.18805793f, -0.12281901f, 0.02798337f, -0.04183996f, 0.03883426f, 0.10540365f, -0.05692723f,
        0.04742210f, -0.04538743f, -0.14192922f, -0.04229048f, -0.08457772f, -0.03710029f, -0.16068038f, -0.08131344f,
        0.16608423f, 0.08691027f, 0.00353290f, 0.16039266f, -0.10042985f, -0.05018283f, 0.09016089f, -0.14515069f,
        0.14794265f, 0.09326121f, -0.03254447f, 0.20078208f, -0.04999396f, 0.11200731f, 0.05418639f, 0.12852190f
    )
}
