"""
Calculeaza centroidul (media) embeddings-urilor peste setul de antrenare al modelului de
recunoastere (`train_medication_embedder.py`), pt. centrarea CL2N din Faza 4d Pas 0
(SimpleShot — Wang et al. 2019, `note_studiu_lucrari.md` #8).

DE CE din setul de ANTRENARE, NU din galeria de inrolare on-device: cu 1-10 medicamente inrolate,
media peste galerie ar fi aproape degenerata — colapseaza pe identitatea claselor pe care tocmai
vrem sa le distingem, nu o distributie de baza generica (vezi plan_consolidare_research.md
sectiunea C pt. motivarea completa). Setul de antrenare (`Poze Antrenare Model/`), desi tot mic,
e mai divers si NU e aceeasi distributie ca cele cateva clase inrolate la un moment dat.

IMPORTANT: ruleaza modelul prin `EmbeddingNetRawExport` (graful FARA L2-normalize final, Faza 4e)
— acelasi graf ca cel exportat/rulat efectiv pe device, NU `EmbeddingNet.forward()` (care
normalizeaza, folosit doar la antrenare). Media trebuie calculata in ACELASI spatiu vectorial in
care se face centrarea la runtime (`domain/recognition/EmbeddingCentering.kt`).

Preprocesare DETERMINISTA (fara augmentare — aceasta e o statistica de referinta fixa, nu date de
antrenare): resize 224x224 + normalizare ImageNet, identic cu ce descrie docstring-ul
`train_medication_embedder.py` pt. inferenta.

RULARE (acelasi venv `.venv-train` ca `train_medication_embedder.py`, dupa ce acela a produs deja
`medication_embedder.pt`):

    scripts\\.venv-train\\Scripts\\activate
    python scripts/compute_embedding_mean.py

REZULTAT: printeaza un literal Kotlin `floatArrayOf(...)` gata de lipit in
`domain/recognition/EmbeddingCentroid.kt::MEAN`, si scrie acelasi continut in
`scripts/artifacts/embedding_mean.txt`. Daca scriptul nu ruleaza (lipsesc greutatile etc.),
`EmbeddingCentroid.MEAN` ramane `null` — centrarea CL2N se dezactiveaza sigur, fara nicio eroare
in aplicatie.

DE REGENERAT ori de cate ori `RecognitionPipelineVersion.CURRENT` creste (embedder nou = spatiu
vectorial nou = media veche nu mai e valida).
"""

from __future__ import annotations

import argparse
from pathlib import Path

import torch
from torch.utils.data import DataLoader
from torchvision import datasets, transforms

from train_medication_embedder import (
    DEFAULT_DATA_DIR,
    DEFAULT_OUTPUT_DIR,
    EMBEDDING_DIM,
    IMAGE_SIZE,
    IMAGENET_MEAN,
    IMAGENET_STD,
    EmbeddingNet,
    EmbeddingNetRawExport,
)


def build_inference_transform() -> transforms.Compose:
    return transforms.Compose(
        [
            transforms.Resize((IMAGE_SIZE, IMAGE_SIZE)),
            transforms.ToTensor(),
            transforms.Normalize(mean=IMAGENET_MEAN, std=IMAGENET_STD),
        ]
    )


def compute_mean(data_dir: Path, weights_path: Path, device: torch.device) -> torch.Tensor:
    dataset = datasets.ImageFolder(str(data_dir), transform=build_inference_transform())
    loader = DataLoader(dataset, batch_size=16, shuffle=False)

    model = EmbeddingNet(EMBEDDING_DIM).to(device)
    model.load_state_dict(torch.load(weights_path, map_location=device))
    export_model = EmbeddingNetRawExport(model).to(device)
    export_model.eval()

    total = torch.zeros(EMBEDDING_DIM, device=device)
    count = 0
    with torch.no_grad():
        for images, _ in loader:
            embeddings = export_model(images.to(device))
            total += embeddings.sum(dim=0)
            count += embeddings.shape[0]

    print(f"Medie calculata peste {count} poze din {data_dir}")
    return total / count


def format_kotlin_literal(mean: torch.Tensor) -> str:
    values = ", ".join(f"{v:.8f}f" for v in mean.tolist())
    return f"floatArrayOf({values})"


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data-dir", type=Path, default=DEFAULT_DATA_DIR)
    parser.add_argument("--weights", type=Path, default=DEFAULT_OUTPUT_DIR / "medication_embedder.pt")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT_DIR / "embedding_mean.txt")
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    if not args.data_dir.is_dir():
        raise SystemExit(f"Nu gasesc folderul de poze: {args.data_dir}")
    if not args.weights.is_file():
        raise SystemExit(f"Nu gasesc greutatile antrenate: {args.weights} (ruleaza intai train_medication_embedder.py)")

    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    mean = compute_mean(args.data_dir, args.weights, device)
    literal = format_kotlin_literal(mean)

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(literal, encoding="utf-8")

    print(f"\nScris la: {args.output}")
    print("\nLipeste in domain/recognition/EmbeddingCentroid.kt, val MEAN:")
    print(literal)


if __name__ == "__main__":
    main()
