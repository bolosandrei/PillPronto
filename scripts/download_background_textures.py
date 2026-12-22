"""
Descarca Describable Textures Dataset (DTD) ca sursa de FUNDALURI pt. copy-paste augmentation
(`copy_paste_augment.py`, Faza 4d, PillPronto).

DE CE DTD: dataset public de texturi/scene generice (47 categorii, ~5640 imagini), licenta
CC BY 4.0, FARA autentificare necesara la descarcare (verificat direct, spre deosebire de
dataset-urile Roboflow Universe, care cer API key — vezi `import_roboflow_box_dataset.py`).
Fundalurile sunt GENERICE (lemn, material, iarba, retea/grid etc.), NU poze de produse — risc de
copyright practic zero, exact genul de "varietate de fundal" care lipseste din cele 80 de poze
proprii (2 sesiuni foto) folosite azi la antrenarea detectorului de cutii.

Sursa: Cimpoi, M., Maji, S., Kokkinos, I., Mohamed, S., & Vedaldi, A. (2014). Describing Textures
in the Wild. CVPR. Licenta: CC BY 4.0 (vezi https://www.robots.ox.ac.uk/~vgg/data/dtd/).

RULARE (venv .venv-train, acelasi ca `auto_annotate_boxes.py` — fara dependente Python noi,
doar stdlib: `urllib`, `tarfile`):

    scripts\\.venv-train\\Scripts\\activate
    python scripts/download_background_textures.py

Idempotent: daca folderul de iesire exista deja si contine imagini, scriptul nu reface descarcarea
(sters manual folderul daca se doreste o descarcare din nou).

REZULTAT: `scripts/artifacts/backgrounds/dtd/<categorie>/*.jpg` (structura originala DTD,
pastrata) — consumat de `copy_paste_augment.py`.
"""

from __future__ import annotations

import tarfile
import urllib.request
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
DOWNLOAD_URL = "https://www.robots.ox.ac.uk/~vgg/data/dtd/download/dtd-r1.0.1.tar.gz"
ARCHIVE_PATH = SCRIPT_DIR / "artifacts" / "dtd-r1.0.1.tar.gz"
OUTPUT_DIR = SCRIPT_DIR / "artifacts" / "backgrounds" / "dtd"


def already_downloaded() -> bool:
    return OUTPUT_DIR.is_dir() and any(OUTPUT_DIR.rglob("*.jpg"))


def download_archive() -> None:
    ARCHIVE_PATH.parent.mkdir(parents=True, exist_ok=True)
    print(f"Descarc DTD de la {DOWNLOAD_URL} ...")

    def report(block_num: int, block_size: int, total_size: int) -> None:
        if total_size <= 0:
            return
        downloaded = block_num * block_size
        percent = min(100, downloaded * 100 // total_size)
        print(f"\r  {percent}% ({downloaded // (1024 * 1024)}MB)", end="", flush=True)

    urllib.request.urlretrieve(DOWNLOAD_URL, ARCHIVE_PATH, reporthook=report)
    print()


def extract_archive() -> None:
    OUTPUT_DIR.parent.mkdir(parents=True, exist_ok=True)
    print(f"Extrag {ARCHIVE_PATH.name} ...")
    with tarfile.open(ARCHIVE_PATH, "r:gz") as archive:
        # Arhiva DTD contine un folder "dtd/images/<categorie>/*.jpg" la radacina — extragem
        # direct continutul "images/" in OUTPUT_DIR, fara stratul extra de foldere "dtd/".
        members = [m for m in archive.getmembers() if "/images/" in m.name and m.isfile()]
        for member in members:
            relative = member.name.split("/images/", 1)[1]  # "<categorie>/<fisier>.jpg"
            dest = OUTPUT_DIR / relative
            dest.parent.mkdir(parents=True, exist_ok=True)
            with archive.extractfile(member) as source, open(dest, "wb") as out:
                out.write(source.read())
    print(f"Extras {sum(1 for _ in OUTPUT_DIR.rglob('*.jpg'))} imagini in {OUTPUT_DIR}")


def main() -> None:
    if already_downloaded():
        count = sum(1 for _ in OUTPUT_DIR.rglob("*.jpg"))
        print(f"DTD deja descarcat ({count} imagini in {OUTPUT_DIR}) — nimic de facut.")
        print("(Sterge folderul manual daca vrei o descarcare din nou.)")
        return

    download_archive()
    extract_archive()
    ARCHIVE_PATH.unlink(missing_ok=True)
    print("\nUrmatorul pas: python scripts/copy_paste_augment.py")


if __name__ == "__main__":
    main()
