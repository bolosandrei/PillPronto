"""
Copy-paste augmentation pt. detectorul de cutii (Faza 4d, PillPronto) — compune cutiile deja
decupate (masca SAM) din `auto_annotate_boxes.py` peste fundaluri DTD (texturi/scene generice,
CC BY 4.0, descarcate de `download_background_textures.py`), generand poze de antrenare
SINTETICE suplimentare, fara nicio poza noua si fara risc de copyright.

DE CE: dataset-ul actual (80 poze/2 sesiuni foto) e mic si OMOGEN ca fundal — cauza confirmata a
acuratetii slabe a detectorului (CLAUDE.md, Faza 5), nu un bug de cod. Copy-paste augmentation e o
tehnica STABILITA in literatura (vezi plan_consolidare_research.md, sectiunea J.2) pt. exact acest
gol: imbogateste variabilitatea de context FARA sa afecteze consistenta adnotarii — masca SAM deja
confirmata de utilizator ramane exacta, doar fundalul din spatele ei se schimba.

DE CE reconstruiesc masca din polygon + cv2.warpAffine pe IMAGINE SI masca cu ACEEASI matrice (nu
transform manual de puncte): elimina orice risc de eroare de semn/conventie la rotatie — polygonul
final se extrage din masca DEJA transformata (cv2.findContours, exact ca `mask_to_contour` din
`auto_annotate_boxes.py`), nu se calculeaza separat prin matematica de coordonate.

DE CE fara flip orizontal: identic cu restul proiectului (`train_medication_embedder.py`,
`train_box_detector.py`) — textul de pe o cutie reala nu apare niciodata oglindit.

DE CE STRICT in `train`, niciodata `val`: setul de validare trebuie sa ramana pe poze REALE, ca
mAP-ul masurat sa reflecte generalizarea reala, nu "cat de bine se recunoaste propriul fundal
sintetic".

RULARE (venv .venv-train, acelasi ca `auto_annotate_boxes.py`):

    scripts\\.venv-train\\Scripts\\activate
    pip install opencv-python pillow numpy   # deja instalate daca auto_annotate_boxes.py a rulat

    python scripts/download_background_textures.py   # o singura data, inainte
    python scripts/copy_paste_augment.py              # implicit 5 variante per poza confirmata

PREREQUISITE: ruleaza `auto_annotate_boxes.py` + review manual INAINTE (acest script citeste
`box_annotation_review/`, exact pozele CONFIRMATE ca avand masca buna — nu cele sterse de
utilizator). Independent de `--finalize` (poate rula inainte sau dupa).

NOTA (gasita la testare, 2026-12-20): daca folderele din `Poze Antrenare Model/` au fost
redenumite DUPA rularea initiala a `auto_annotate_boxes.py`, calea exacta salvata in
`.source.txt` nu mai exista (69/80 din setul curent, verificat empiric) — scriptul recupereaza
automat prin numele de fisier al camerei (unic, neafectat de redenumirea folderului), cu un
mesaj explicit la fiecare recuperare. Acelasi risc exista si pt. `auto_annotate_boxes.py
--finalize`, nereparat acolo (in afara scopului acestei bucati).

REZULTAT: `scripts/artifacts/box_dataset/images/train/augmented_*.jpg` +
`.../labels/train/augmented_*.txt` (YOLO-seg, clasa 0) — adaugate, nu inlocuiesc, fisierele
existente (consistent cu `auto_annotate_boxes.py --finalize`, care nici el nu curata directorul).
"""

from __future__ import annotations

import argparse
import random
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

SCRIPT_DIR = Path(__file__).resolve().parent
REVIEW_DIR = SCRIPT_DIR / "artifacts" / "box_annotation_review"
BACKGROUNDS_DIR = SCRIPT_DIR / "artifacts" / "backgrounds" / "dtd"
DATASET_DIR = SCRIPT_DIR / "artifacts" / "box_dataset"
# "Poze Antrenare Model/" -> "PillPronto App/" -> "Disertatie/" (acelasi folder sursa ca restul scripturilor).
SOURCE_ROOT_DIR = SCRIPT_DIR.parent.parent / "Poze Antrenare Model"

DEFAULT_MULTIPLIER = 5
CANVAS_MAX_SIDE = 960  # dimensiune rezonabila de fisier/procesare, oricum letterboxed la 640 la antrenare
CUTOUT_SCALE_RANGE = (0.35, 0.65)  # fractiune din latura MICA a canvasului, pt. latura MARE a cutiei
ROTATION_DEGREES_RANGE = (-15.0, 15.0)  # usor mai mult decat augmentarea live (degrees=10.0), pre-copt o singura data
SPLIT = "train"  # NICIODATA "val" — vezi motivatia din docstring


def collect_confirmed_reviews() -> list[Path]:
    images = sorted(
        p for p in REVIEW_DIR.rglob("*.jpg")
        if not p.name.endswith((".polygon.npy", ".source.txt"))
    )
    return images


def build_source_fallback_index() -> dict[str, Path]:
    """Mapare nume-fisier -> cale reala, pt. recuperarea pozelor sursa cand calea exacta
    inregistrata in `.source.txt` nu mai exista (foldere redenumite dupa adnotare — gasit la
    testare: 69/80 cu folderul rescris intre timp, ex. "calcivid_600mg_400ui" ->
    "CALCIVID 600 mg_400 UI"). Numele de fisier al camerei (ex. IMG_20260925_114305535.jpg)
    ramane unic chiar daca folderul parinte e redenumit — verificat empiric, fara nicio
    coliziune pe setul curent."""
    index: dict[str, Path] = {}
    duplicates: set[str] = set()
    for path in SOURCE_ROOT_DIR.rglob("*.jpg"):
        if path.name in index:
            duplicates.add(path.name)
        else:
            index[path.name] = path
    for name in duplicates:
        del index[name]  # ambiguu, mai bine sarit decat folosit gresit
    return index


def resolve_source_path(recorded_path: Path, fallback_index: dict[str, Path]) -> Path | None:
    if recorded_path.is_file():
        return recorded_path
    fallback = fallback_index.get(recorded_path.name)
    if fallback is not None:
        print(f"  [recuperat prin nume fisier] {recorded_path.name} -> {fallback}")
    return fallback


def collect_background_images() -> list[Path]:
    images = sorted(BACKGROUNDS_DIR.rglob("*.jpg"))
    if not images:
        raise SystemExit(
            f"Nu gasesc fundaluri in {BACKGROUNDS_DIR} — ruleaza intai "
            "python scripts/download_background_textures.py"
        )
    return images


def polygon_to_mask(polygon_normalized: np.ndarray, width: int, height: int) -> np.ndarray:
    points = polygon_normalized.reshape(-1, 2)
    points_px = np.empty_like(points)
    points_px[:, 0] = points[:, 0] * width
    points_px[:, 1] = points[:, 1] * height
    mask = np.zeros((height, width), dtype=np.uint8)
    cv2.fillPoly(mask, [points_px.astype(np.int32)], 255)
    return mask


def mask_to_contour(mask: np.ndarray) -> np.ndarray | None:
    """Identic cu `auto_annotate_boxes.py::mask_to_contour` — extrage cel mai mare contur,
    in coordonate pixel. Duplicat deliberat (scripturile din acest proiect nu importa unul din
    altul, fiecare e autonom — consistent cu restul `scripts/`)."""
    contours, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    if not contours:
        return None
    largest = max(contours, key=cv2.contourArea)
    if len(largest) < 3:
        return None
    return largest.reshape(-1, 2)


def extract_cutout(source_image: np.ndarray, mask: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """Decupeaza bbox-ul mastii dintr-o imagine BGR + masca, cu o mica margine de siguranta."""
    ys, xs = np.where(mask > 0)
    pad = 4
    x0, x1 = max(0, xs.min() - pad), min(mask.shape[1], xs.max() + pad)
    y0, y1 = max(0, ys.min() - pad), min(mask.shape[0], ys.max() + pad)
    return source_image[y0:y1, x0:x1].copy(), mask[y0:y1, x0:x1].copy()


def build_placement_matrix(
    cutout_w: int, cutout_h: int, canvas_w: int, canvas_h: int, rng: random.Random
) -> np.ndarray | None:
    """Matrice afina 2x3: scaleaza+roteste cutia in jurul propriului centru, apoi o plaseaza
    intr-o pozitie aleatoare, garantand (prin alegerea conservatoare a scalei) ca incape in canvas."""
    canvas_min_side = min(canvas_w, canvas_h)
    cutout_long_side = max(cutout_w, cutout_h)
    scale_fraction = rng.uniform(*CUTOUT_SCALE_RANGE)
    scale = (canvas_min_side * scale_fraction) / cutout_long_side
    angle = rng.uniform(*ROTATION_DEGREES_RANGE)

    center = (cutout_w / 2.0, cutout_h / 2.0)
    rotation_scale = cv2.getRotationMatrix2D(center, angle, scale)

    # Extinde unghiurile originale prin partea LINIARA a matricei (fara translatie), ca sa
    # aflu cat de mare devine efectiv cutia dupa rotatie+scalare — necesar ca sa aleg o pozitie
    # care sa o tina in intregime in canvas.
    corners = np.array(
        [[0, 0], [cutout_w, 0], [cutout_w, cutout_h], [0, cutout_h]], dtype=np.float32
    )
    linear = rotation_scale[:, :2]
    translation = rotation_scale[:, 2]
    transformed_corners = corners @ linear.T + translation
    effective_half_w = (transformed_corners[:, 0].max() - transformed_corners[:, 0].min()) / 2.0
    effective_half_h = (transformed_corners[:, 1].max() - transformed_corners[:, 1].min()) / 2.0

    if effective_half_w * 2 >= canvas_w or effective_half_h * 2 >= canvas_h:
        return None  # nu incape, variantei i se da skip (foarte rar, cu CUTOUT_SCALE_RANGE conservator)

    target_cx = rng.uniform(effective_half_w, canvas_w - effective_half_w)
    target_cy = rng.uniform(effective_half_h, canvas_h - effective_half_h)
    current_cx = (transformed_corners[:, 0].max() + transformed_corners[:, 0].min()) / 2.0
    current_cy = (transformed_corners[:, 1].max() + transformed_corners[:, 1].min()) / 2.0

    final_matrix = rotation_scale.copy()
    final_matrix[0, 2] += target_cx - current_cx
    final_matrix[1, 2] += target_cy - current_cy
    return final_matrix


def composite_one(
    cutout_bgr: np.ndarray, cutout_mask: np.ndarray, background_path: Path, rng: random.Random
) -> tuple[np.ndarray, list[float]] | None:
    with Image.open(background_path) as bg_img:
        bg = bg_img.convert("RGB")
    bg_w, bg_h = bg.size
    scale_to_canvas = CANVAS_MAX_SIDE / max(bg_w, bg_h)
    canvas_w, canvas_h = max(1, int(bg_w * scale_to_canvas)), max(1, int(bg_h * scale_to_canvas))
    canvas = cv2.cvtColor(np.array(bg.resize((canvas_w, canvas_h))), cv2.COLOR_RGB2BGR)

    cutout_h, cutout_w = cutout_mask.shape
    matrix = build_placement_matrix(cutout_w, cutout_h, canvas_w, canvas_h, rng)
    if matrix is None:
        return None

    warped_cutout = cv2.warpAffine(cutout_bgr, matrix, (canvas_w, canvas_h))
    warped_mask = cv2.warpAffine(cutout_mask, matrix, (canvas_w, canvas_h))

    contour = mask_to_contour(warped_mask)
    if contour is None:
        return None

    alpha = (warped_mask.astype(np.float32) / 255.0)[:, :, None]
    composited = (warped_cutout.astype(np.float32) * alpha + canvas.astype(np.float32) * (1 - alpha))
    composited = composited.astype(np.uint8)

    polygon_normalized: list[float] = []
    for x, y in contour:
        polygon_normalized.append(float(x) / canvas_w)
        polygon_normalized.append(float(y) / canvas_h)

    return composited, polygon_normalized


def run(multiplier: int, seed: int) -> None:
    rng = random.Random(seed)
    confirmed = collect_confirmed_reviews()
    if not confirmed:
        raise SystemExit(
            f"Nu gasesc poze confirmate in {REVIEW_DIR} — ruleaza intai "
            "python scripts/auto_annotate_boxes.py (si confirma manual masca)."
        )
    backgrounds = collect_background_images()
    source_fallback_index = build_source_fallback_index()
    print(f"{len(confirmed)} poze confirmate, {len(backgrounds)} fundaluri DTD, "
          f"{multiplier} variante/poza => pana la {len(confirmed) * multiplier} imagini noi.")

    out_images_dir = DATASET_DIR / "images" / SPLIT
    out_labels_dir = DATASET_DIR / "labels" / SPLIT
    out_images_dir.mkdir(parents=True, exist_ok=True)
    out_labels_dir.mkdir(parents=True, exist_ok=True)

    written, skipped = 0, 0
    for review_path in confirmed:
        polygon_path = review_path.with_suffix(".polygon.npy")
        source_path_file = review_path.with_suffix(".source.txt")
        if not polygon_path.is_file() or not source_path_file.is_file():
            print(f"  [lipsesc metadate, sarit] {review_path.name}")
            continue

        recorded_source_path = Path(source_path_file.read_text(encoding="utf-8").strip())
        source_path = resolve_source_path(recorded_source_path, source_fallback_index)
        if source_path is None:
            print(f"  [poza sursa lipsa, sarita] {recorded_source_path}")
            continue

        polygon_normalized = np.load(polygon_path)
        with Image.open(source_path) as src_img:
            source_bgr = cv2.cvtColor(np.array(src_img.convert("RGB")), cv2.COLOR_RGB2BGR)
        height, width = source_bgr.shape[:2]

        full_mask = polygon_to_mask(polygon_normalized, width, height)
        cutout_bgr, cutout_mask = extract_cutout(source_bgr, full_mask)

        base_name = f"{review_path.parent.name}_{review_path.stem}"
        for i in range(multiplier):
            background_path = rng.choice(backgrounds)
            result = composite_one(cutout_bgr, cutout_mask, background_path, rng)
            if result is None:
                skipped += 1
                continue
            composited_bgr, polygon = result

            out_name = f"augmented_{base_name}_{background_path.stem}_{i}"
            cv2.imwrite(str(out_images_dir / f"{out_name}.jpg"), composited_bgr, [cv2.IMWRITE_JPEG_QUALITY, 92])
            coords = " ".join(f"{v:.6f}" for v in polygon)
            (out_labels_dir / f"{out_name}.txt").write_text(f"0 {coords}\n", encoding="utf-8")
            written += 1

    print(f"\nGata: {written} imagini sintetice scrise in {out_images_dir}, {skipped} sarite (nu incapeau in canvas).")
    print("Urmatorul pas: python scripts/import_roboflow_box_dataset.py (optional) apoi "
          "python scripts/train_box_detector.py")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--multiplier", type=int, default=DEFAULT_MULTIPLIER,
                         help="Cate variante sintetice generezi per poza confirmata (implicit 5)")
    parser.add_argument("--seed", type=int, default=42)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    run(args.multiplier, args.seed)


if __name__ == "__main__":
    main()
