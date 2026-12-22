package com.pillpronto.domain.vision

import kotlin.math.abs

/** "Stability gate" pt. secvența ghidată de capturi la înrolare (Faza 4e) — inspirat de ghidajul
 * mobil de capturi multi-unghi din literatură (Zhang et al. 2026, arXiv:2604.19216, vezi
 * `note_studiu_lucrari.md` #92): acolo telefonul se mișcă în jurul unui obiect static, aici
 * CUTIA se mișcă în mână — gate-ul urmărește deci stabilitatea poziției/dimensiunii cutiei
 * DETECTATE între cadre consecutive, nu senzori IMU ai obiectului (inexistenți pt. o cutie
 * fizică). `anchor` e ultima poziție "de referință"; cât timp detecțiile rămân în interiorul
 * toleranței față de `anchor`, `stableSinceMs` rămâne neschimbat (durata ținerii crește); orice
 * mișcare peste prag resetează ancora. */
data class StabilityState(val anchor: RectF01? = null, val stableSinceMs: Long? = null)

private const val CENTER_TOLERANCE = 0.03f
private const val SIZE_TOLERANCE_FRACTION = 0.1f

fun updateStability(previous: StabilityState, detection: Detection?, nowMs: Long): StabilityState {
    val box = detection?.box ?: return StabilityState()
    val anchor = previous.anchor
    val isStableVsAnchor = anchor != null &&
        abs(box.cx - anchor.cx) <= CENTER_TOLERANCE &&
        abs(box.cy - anchor.cy) <= CENTER_TOLERANCE &&
        abs(box.width - anchor.width) <= SIZE_TOLERANCE_FRACTION * anchor.width &&
        abs(box.height - anchor.height) <= SIZE_TOLERANCE_FRACTION * anchor.height

    return if (isStableVsAnchor) {
        previous.copy(stableSinceMs = previous.stableSinceMs ?: nowMs)
    } else {
        StabilityState(anchor = box, stableSinceMs = nowMs)
    }
}

fun StabilityState.isHeldFor(nowMs: Long, holdMs: Long): Boolean =
    stableSinceMs != null && nowMs - stableSinceMs >= holdMs
