"""
Descarca + remapeaza 3 dataset-uri publice Roboflow Universe de cutii/ambalaje de medicamente,
la clasa UNICA "cutie_medicament" (clasa 0) folosita de detectorul propriu (Faza 4c-ii/4d,
PillPronto), si le adauga in `box_dataset/images/train` + `labels/train`.

DE CE aceste 8 dataset-uri: identificate in 2 runde (cercetare 2026-12, vezi
plan_consolidare_research.md, sectiunea J.2, + runda suplimentara gasita de user pe Roboflow
Universe) ca fiind pe TEMA cutiilor/ambalajelor de medicamente SI cu licenta permisiva
(CC BY 4.0 sau MIT) — verificate NU doar din metadate API (titlu+clase), CI prin inspectie
VIZUALA directa a esantioanelor remapate (gasit necesar — vezi excluderile de mai jos, 2 din 10
candidate initiale aveau etichete gresite, invizibile doar din metadate):
  - "medicine packv2"    (hfghfg-wzmb7/medicine-packv2-gnn8b)       — Public Domain, 2756 poze (benzi de blister complete)
  - "Medicine-BOX"       (project-fmpby/medicine-box)               — CC BY 4.0, 459 poze (scene reale de farmacie/banda, cutii multiple suprapuse, verificat vizual pe 11 exemple)
  - "drugs"              (issatso/drugs-5rkqr)                      — CC BY 4.0, 1068 poze, 9 clase reale (Xanax, Panadol etc.)
  - "Sample_MIOT_Tracker"(random-walk/sample_miot_tracker)          — MIT, 1409 poze, clasa "medicine"
  - "detecting medicine boxes" (detecting-project/detecting-medicine-boxes) — CC BY 4.0, 243 poze, clasa "Box"
  - "medicine-box"       (yolo-m1fwc/medicine-box-o3he4)            — CC BY 4.0, 2593 poze, clase numerice (coduri produs)
  - "Medicine Box Segmentation" (yolo-2jdc0/medicine-box-segmentation) — CC BY 4.0, 999 poze, SEGMENTARE reala (aceleasi produse ca mai sus)
  - "Medicine box"       (yh1/medicine-box-jdjcw)                   — CC BY 4.0, 217 poze, 5 clase generice

DE CE EXCLUSE explicit 5 dataset-uri gasite in aceeasi cautare (NU din motiv de volum — userul a
cerut explicit sa includem dataset-urile INTREGI, nu subseturi — ci de POTRIVIRE a etichetei,
unele descoperite abia dupa descarcare + inspectie vizuala, nu doar din metadate/titlu):
  - **"medicine packaging" (fyp-hdzz0/medicine-packaging, 2075 poze dupa descarcare)** — EXCLUS
    DUPA descarcare + verificare vizuala (2026-12-20): conform metadatelor parea curat ("Public
    Domain"), dar inspectia a aratat conitnut AMESTECAT — unele poze cutii/blistere (potrivite),
    altele PASTILE INDIVIDUALE izolate pe masa (ex. "Osteocare", comprimate rotunde) — clasele
    Roboflow sunt pe NUME DE MEDICAMENT, nu pe tip de obiect, deci nu se pot filtra programatic.
    Inclus initial, apoi SCOS din `box_dataset` dupa verificare vizuala pe 6 exemple.
  - **"Medicine images" (medicine-wivi6/medicine-images, 5710 poze dupa descarcare)** — EXCLUS
    DUPA descarcare + verificare vizuala (2026-12-20), CEA MAI GRAVA problema gasita: bounding
    box-ul e pus STRICT pe zona de TEXT/LOGO a numelui de produs (verificat pe 7 exemple: intre
    1.4% si 12.1% din suprafata imaginii), NU pe cutia intreaga — e un dataset de "detectie nume
    de produs" (logo/text), NU de "localizare cutie". Antrenarea pe el ar fi invatat modelul
    gresit (clasa "cutie_medicament" = o bucata mica de text, nu intreg obiectul). Inclus
    initial, apoi SCOS din `box_dataset` dupa verificare vizuala — cel mai mare risc gasit (5710
    poze, aproape cat tot restul la un loc).
  - "medicine" (medicine-spswb/medicine-bxywx, 2859 poze) — clasele vin COMPLET goale din API
    (`classes: {}`), semnal de calitate incerta, exclus preventiv fara descarcare.
  - "Object Detection" (work-tq8c3/object-detection-sb1qw, 7761 poze) — amesteca box/packet/
    strip/tube (potrivite) cu vial/ampoule/jar/bottle (fiole mici de sticla, forma/scara FOARTE
    diferita de o cutie tinuta in mana) — ar DILUA priorul de forma al clasei unice, nu l-ar
    intari (mai multe date gresit potrivite scad acuratetea, nu o cresc).
  - "pill detection" (pill-detection-cun5i/pill-detection-fnftd, 3114 poze) — pastile INDIVIDUALE
    (capsule/tablete), nu cutii — obiect complet diferit de scopul acestui detector.

LECTIE RETINUTA: metadatele API (titlu, nume clasa) NU garanteaza ca adnotarea chiar corespunde
scopului dorit — "medicine packaging"/"Medicine images" sunau perfect pe hartie, dar inspectia
VIZUALA directa (suprapunere poligon pe imagine, cateva zeci de exemple) a gasit probleme
invizibile altfel. De repetat acest pas pt. orice dataset extern nou adaugat pe viitor.

Branding-ul lor (nu romanesc) e IRELEVANT pt. scopul lor aici — detectorul nu face identificare
de produs (asta ramane treaba embeddings-urilor, Faza 4a-c-i), face doar LOCALIZARE ("unde e o
cutie in cadru"). Varietatea de forma/unghi/fundal conteaza, nu brandul.

DE CE remapare FORTATA la clasa 0, indiferent de clasele originale: filosofia deja stabilita a
proiectului ("o SINGURA clasa acopera toate formele de ambalaj", vezi `auto_annotate_boxes.py`)
— orice obiect adnotat in aceste dataset-uri reprezinta un ambalaj de medicament, deci devine
clasa 0 in setul nostru, indiferent cum il numeau ele.

DE CE aproximez bounding-box-urile ca poligoane dreptunghiulare: 2 din cele 3 dataset-uri sunt
proiecte de DETECTIE (doar bounding-box), nu segmentare — formatul "yolov8" al Roboflow exporta
`class cx cy w h` pt. acestea, vs. `class x1 y1 x2 y2 ...` (poligon) pt. cele de segmentare.
Scriptul detecteaza automat formatul per linie (4 valori = bbox, par >4 = poligon) — nu e o
eroare, precizia e comparabila cu output-ul de bounding-box al propriului detector.

DE CE STRICT in `train`, niciodata `val`: identic cu `copy_paste_augment.py` — setul de validare
trebuie sa ramana pe poze REALE PROPRII, ca mAP-ul masurat sa reflecte generalizarea reala.

PREREQUISITE — cont gratuit Roboflow (pas manual unic, ca la Colab-ul deja folosit pt. TFLite):
  1. Creeaza cont gratuit pe https://roboflow.com (daca nu ai deja).
  2. Workspace Settings -> API Keys -> copiaza "Private API Key".
  3. Seteaza variabila de mediu (NICIODATA hardcodat/commis):
       Windows (persistent):  setx ROBOFLOW_API_KEY "<key>"   (redeschide terminalul dupa asta)
       PowerShell (sesiune):  $env:ROBOFLOW_API_KEY = "<key>"
       Bash (sesiune):        export ROBOFLOW_API_KEY="<key>"

RULARE (venv .venv-train, acelasi ca celelalte scripturi de antrenare):

    scripts\\.venv-train\\Scripts\\activate
    pip install roboflow

    python scripts/import_roboflow_box_dataset.py

REZULTAT: `scripts/artifacts/box_dataset/images/train/roboflow_*.jpg` + `.../labels/train/...txt`
(YOLO-seg, clasa 0) — adaugate, nu inlocuiesc, fisierele existente. Dataset-urile brute descarcate
raman in `scripts/artifacts/external_box_datasets/<proiect>/` (idempotent — sterse manual daca se
doreste o re-descarcare).
"""

from __future__ import annotations

import os
import re
import shutil
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
RAW_DOWNLOAD_DIR = SCRIPT_DIR / "artifacts" / "external_box_datasets"
DATASET_DIR = SCRIPT_DIR / "artifacts" / "box_dataset"
SPLIT = "train"  # NICIODATA "val" — vezi motivatia din docstring

DATASETS = [
    {"workspace": "hfghfg-wzmb7", "project": "medicine-packv2-gnn8b", "license": "Public Domain"},
    {"workspace": "project-fmpby", "project": "medicine-box", "license": "CC BY 4.0"},
    {"workspace": "issatso", "project": "drugs-5rkqr", "license": "CC BY 4.0"},
    {"workspace": "random-walk", "project": "sample_miot_tracker", "license": "MIT"},
    {"workspace": "detecting-project", "project": "detecting-medicine-boxes", "license": "CC BY 4.0"},
    {"workspace": "yolo-m1fwc", "project": "medicine-box-o3he4", "license": "CC BY 4.0"},
    {"workspace": "yolo-2jdc0", "project": "medicine-box-segmentation", "license": "CC BY 4.0"},
    {"workspace": "yh1", "project": "medicine-box-jdjcw", "license": "CC BY 4.0"},
    # EXCLUSE dupa inspectie vizuala (vezi docstring): fyp-hdzz0/medicine-packaging (pastile
    # amestecate cu cutii), medicine-wivi6/medicine-images (bbox pe text/logo, nu pe cutie).
]


def latest_version_number(project) -> int:
    numbers = []
    for v in project.versions():
        match = re.search(r"(\d+)$", str(v.version))
        if match:
            numbers.append(int(match.group(1)))
    if not numbers:
        raise SystemExit(f"Nu pot determina nicio versiune descarcabila pt. {project}")
    return max(numbers)


def download_dataset(rf, workspace: str, project_slug: str) -> Path:
    target_dir = RAW_DOWNLOAD_DIR / project_slug
    if target_dir.is_dir() and any(target_dir.rglob("*.txt")):
        print(f"  deja descarcat in {target_dir} (sters manual daca vrei din nou)")
        return target_dir

    project = rf.workspace(workspace).project(project_slug)
    version_number = latest_version_number(project)
    print(f"  descarc versiunea {version_number} ...")
    project.version(version_number).download("yolov8", location=str(target_dir))
    return target_dir


def remap_label_line(line: str) -> str | None:
    """Intoarce linia remapata la clasa 0, sau None daca linia nu e un label YOLO valid."""
    parts = line.strip().split()
    if len(parts) < 5:
        return None
    try:
        coords = [float(v) for v in parts[1:]]
    except ValueError:
        return None

    if len(coords) == 4:
        # Format bounding-box Roboflow (yolov8 detectie): cx cy w h -> dreptunghi ca poligon.
        cx, cy, w, h = coords
        x0, y0, x1, y1 = cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2
        polygon = [x0, y0, x1, y0, x1, y1, x0, y1]
    elif len(coords) % 2 == 0 and len(coords) >= 6:
        polygon = coords  # deja poligon (format segmentare)
    else:
        return None

    coords_str = " ".join(f"{v:.6f}" for v in polygon)
    return f"0 {coords_str}"


def merge_dataset_into_training_set(raw_dir: Path, dataset_slug: str) -> tuple[int, int]:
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

            out_name = f"roboflow_{dataset_slug}_{split_dir}_{image_path.stem}"
            shutil.copyfile(image_path, out_images_dir / f"{out_name}{image_path.suffix}")
            (out_labels_dir / f"{out_name}.txt").write_text(
                "\n".join(remapped_lines) + "\n", encoding="utf-8"
            )
            written += 1

    return written, skipped


def main() -> None:
    api_key = os.environ.get("ROBOFLOW_API_KEY")
    if not api_key:
        raise SystemExit(
            "Lipseste variabila de mediu ROBOFLOW_API_KEY. Vezi PREREQUISITE in docstring-ul "
            "acestui script (cont gratuit Roboflow + API key din Workspace Settings)."
        )

    from roboflow import Roboflow

    rf = Roboflow(api_key=api_key)

    total_written, total_skipped = 0, 0
    for entry in DATASETS:
        print(f"\n{entry['project']} ({entry['license']}):")
        raw_dir = download_dataset(rf, entry["workspace"], entry["project"])
        written, skipped = merge_dataset_into_training_set(raw_dir, entry["project"])
        print(f"  {written} imagini adaugate, {skipped} sarite (eticheta invalida/imagine lipsa)")
        total_written += written
        total_skipped += skipped

    print(f"\nGata: {total_written} imagini externe adaugate in total, {total_skipped} sarite.")
    print("Urmatorul pas: python scripts/train_box_detector.py")


if __name__ == "__main__":
    main()
