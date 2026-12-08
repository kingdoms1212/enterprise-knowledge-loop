# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S039] 2026-12-02 로컬 LLM 격리 런타임과 검증 게이트웨이
"""Copy approved models from an existing Ollama store and verify every file by sha256 (registry.json).

usage: python3 import_models.py <source .ollama/models> <destination models dir>

Nothing is downloaded. A file whose hash differs from the registry stops the import, and imported files are made
read-only so the runtime can mount them without write access.
"""
import hashlib
import json
import shutil
import stat
import sys
from pathlib import Path

REGISTRY = Path(__file__).resolve().parents[1] / "models" / "registry.json"


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def place(source: Path, target: Path, expected: str) -> None:
    if target.exists() and sha256(target) == expected:
        print(f"  ok (already) {target.name[:24]}")
        return
    if not source.exists():
        sys.exit(f"missing source file: {source}")
    actual = sha256(source)
    if actual != expected:
        sys.exit(f"checksum mismatch: {source} expected {expected} got {actual}")
    target.parent.mkdir(parents=True, exist_ok=True)
    if target.exists():
        target.chmod(stat.S_IWUSR | stat.S_IRUSR)
    shutil.copyfile(source, target)
    if sha256(target) != expected:
        sys.exit(f"copy corrupted: {target}")
    target.chmod(stat.S_IRUSR | stat.S_IRGRP | stat.S_IROTH)
    print(f"  copied {target.name[:24]} ({target.stat().st_size:,} bytes)")


def main(source_root: Path, destination_root: Path) -> None:
    registry = json.loads(REGISTRY.read_text(encoding="utf-8"))
    for model in registry["models"]:
        if "manifest" not in model:
            continue  # llama.cpp GGUF (RERANKER): checked by `llm.sh rerank-check`, not an Ollama store file
        print(model["name"])
        manifest = model["manifest"]
        place(source_root / manifest["path"], destination_root / manifest["path"], manifest["sha256"])
        listed = json.loads((destination_root / manifest["path"]).read_text())
        referenced = {listed["config"]["digest"]} | {layer["digest"] for layer in listed["layers"]}
        approved = {"sha256:" + blob for blob in model["blobs"]}
        if referenced != approved:
            sys.exit(f"{model['name']}: manifest references {sorted(referenced - approved)} not in registry")
        for blob in model["blobs"]:
            name = "sha256-" + blob
            place(source_root / "blobs" / name, destination_root / "blobs" / name, blob)
    print("all models verified")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(Path(sys.argv[1]), Path(sys.argv[2]))
