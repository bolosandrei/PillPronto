"""
Descarca + remapeaza dataset-uri publice de pe Kaggle de cutii/ambalaje de medicamente, la
clasa UNICA "cutie_medicament" (clasa 0) folosita de detectorul propriu (Faza 4c-ii/4d,
PillPronto), si le adauga in `box_dataset/images/train` + `labels/train`.

DE CE doar 1 dataset din 3 investigate (gasite de user pe Kaggle, 2026-12-20): verificare
VIZUALA directa (nu doar metadate/titlu — lectie retinuta de la Roboflow, vezi
`import_roboflow_box_dataset.py`) a aratat ca 2 din 3 NU sunt utilizabile pt. acest detector:
  - "The Drug Name Detection Dataset" (pkdarabi) — EXCLUS: bounding box-ul e pus STRICT pe
    textul/numele de produs (verificat pe 3 exemple: 0.7%-23.3% din imagine), NU pe cutia
    intreaga — exact aceeasi problema ca Roboflow "medicine-images", exclusa acolo.
  - "Pharmaceutical Drugs and Vitamins Dataset V2" (vencerlanz09) — EXCLUS: e un dataset de
    CLASIFICARE (foldere pe produs, gen `Poze Antrenare Model/`), FARA niciun fisier de
    eticheta de pozitie (.txt/.json/.xml) — imaginile "sintetice" sunt compozitii cu MAI MULTE
    obiecte mici imprastiate pe fundaluri random (acelasi principiu ca `copy_paste_augment.py`,
    dar fara nicio eticheta per-obiect) — "imaginea intreaga = cutia" ar fi o presupunere
    GRESITA (sunt mai multe obiecte mici pe cadru, nu unul singur). Util POSIBIL pt. o viitoare
    reantrenare a EMBEDDER-ULUI (structura pe foldere compatibila cu
    `train_medication_embedder.py`), NU pt. detector acum — notat ca idee separata, neexecutata.

DATASET INCLUS:
  - "Yolocilin — medicine box detection" (melikeklahc/yolocilin-medicine-box-detection) —
    CC BY 4.0, 395 poze CURATATE manual de autor, format YOLO-seg STANDARD (identic cu
    exporturile Roboflow — train/valid/test + images/labels + data.yaml), clasa unica
    "medicine-box" deja — verificat vizual, cutii reale corect incadrate.

PREREQUISITE — cont gratuit Kaggle (pas manual unic, ca la Roboflow):
  1. kaggle.com -> Account/Settings -> API -> "Create New Token" (descarca kaggle.json).
  2. Seteaza variabilele de mediu (NICIODATA hardcodate/commise):
       Windows (persistent):  setx KAGGLE_USERNAME "<username>"
                               setx KAGGLE_KEY "<key>"
       PowerShell (sesiune):  $env:KAGGLE_USERNAME = "<username>"
                               $env:KAGGLE_KEY = "<key>"

RULARE (venv .venv-train, acelasi ca celelalte scripturi de antrenare):

    scripts\\.venv-train\\Scripts\\activate
    pip install kaggle

    python scripts/import_kaggle_box_dataset.py

REZULTAT: `scripts/artifacts/box_dataset/images/train/kaggle_*.jpg` + `.../labels/train/...txt`
(YOLO-seg, clasa 0) — adaugate, nu inlocuiesc, fisierele existente. STRICT in `train`, niciodata
`val` (identic motiv ca `copy_paste_augment.py`/`import_roboflow_box_dataset.py` — validarea
trebuie sa ramana pe poze reale proprii).
"""

from __future__ import annotations

import os
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
RAW_DOWNLOAD_DIR = SCRIPT_DIR / "artifacts" / "external_box_datasets_kaggle"
DATASET_DIR = SCRIPT_DIR / "artifacts" / "box_dataset"
SPLIT = "train"  # NICIODATA "val"

DATASETS = [
    {"slug": "melikeklahc/yolocilin-medicine-box-detection", "name": "yolocilin", "license": "CC BY 4.0"},
    # EXCLUSE dupa inspectie vizuala (vezi docstring): pkdarabi/the-drug-name-detection-dataset
    # (bbox pe text, nu pe cutie), vencerlanz09/pharmaceutical-drugs-and-vitamins-dataset-v2
    # (fara etichete de pozitie deloc).
]


def remap_label_line(line: str) -> str | None:
    """Identic cu `import_roboflow_box_dataset.py::remap_label_line` — duplicat deliberat
    (scripturile din acest proiect nu importa unul din altul)."""
    parts = line.strip().split()
    if len(parts) < 5:
        return None
    try:
        coords = [float(v) for v in parts[1:]]
    except ValueError:
        return None

    if len(coords) == 4:
        cx, cy, w, h = coords
        x0, y0, x1, y1 = cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2
        polygon = [x0, y0, x1, y0, x1, y1, x0, y1]
    elif len(coords) % 2 == 0 and len(coords) >= 6:
        polygon = coords
    else:
        return None

    coords_str = " ".join(f"{v:.6f}" for v in polygon)
    return f"0 {coords_str}"


def download_dataset(slug: str, name: str) -> Path:
    import kaggle

    target_dir = RAW_DOWNLOAD_DIR / name
    if target_dir.is_dir() and any(target_dir.rglob("*.txt")):
        print(f"  deja descarcat in {target_dir} (sters manual daca vrei din nou)")
        return target_dir

    print(f"  descarc {slug} ...")
    kaggle.api.dataset_download_files(slug, path=str(target_dir), unzip=True)
    return target_dir


def merge_dataset_into_training_set(raw_dir: Path, dataset_name: str) -> tuple[int, int]:
    """Identic ca structura cu `import_roboflow_box_dataset.py` — acelasi format YOLO
    (train/valid/test + images/labels), gasit identic la inspectia Yolocilin."""
    import shutil

    out_images_dir = DATASET_DIR / "images" / SPLIT
    out_labels_dir = DATASET_DIR / "labels" / SPLIT
    out_images_dir.mkdir(parents=True, exist_ok=True)
    out_labels_dir.mkdir(parents=True, exist_ok=True)

    written, skipped = 0, 0
    for split_dir in ("train", "valid", "test"):
        images_dir = raw_dir / split_dir / "images"
        labels_dir = raw_dir / split_dir / "labels"
        if not labels_dir.is_dir():
            continue

        for label_path in sorted(labels_dir.glob("*.txt")):
            image_path = next(
                (images_dir / f"{label_path.stem}{ext}" for ext in (".jpg", ".jpeg", ".png")
                 if (images_dir / f"{label_path.stem}{ext}").is_file()),
                None,
            )
            if image_path is None:
                skipped += 1
                continue

            remapped_lines = [
                remapped for line in label_path.read_text(encoding="utf-8").splitlines()
                if (remapped := remap_label_line(line)) is not None
            ]
            if not remapped_lines:
                skipped += 1
                continue

            out_name = f"kaggle_{dataset_name}_{split_dir}_{image_path.stem}"
            shutil.copyfile(image_path, out_images_dir / f"{out_name}{image_path.suffix}")
            (out_labels_dir / f"{out_name}.txt").write_text(
                "\n".join(remapped_lines) + "\n", encoding="utf-8"
            )
            written += 1

    return written, skipped


def main() -> None:
    if not os.environ.get("KAGGLE_USERNAME") or not os.environ.get("KAGGLE_KEY"):
        raise SystemExit(
            "Lipsesc variabilele de mediu KAGGLE_USERNAME/KAGGLE_KEY. Vezi PREREQUISITE in "
            "docstring-ul acestui script (cont gratuit Kaggle + token din Account Settings)."
        )

    total_written, total_skipped = 0, 0
    for entry in DATASETS:
        print(f"\n{entry['name']} ({entry['license']}):")
        raw_dir = download_dataset(entry["slug"], entry["name"])
        written, skipped = merge_dataset_into_training_set(raw_dir, entry["name"])
        print(f"  {written} imagini adaugate, {skipped} sarite (eticheta invalida/imagine lipsa)")
        total_written += written
        total_skipped += skipped

    print(f"\nGata: {total_written} imagini Kaggle adaugate in total, {total_skipped} sarite.")
    print("Urmatorul pas: python scripts/train_box_detector.py")


if __name__ == "__main__":
    main()
