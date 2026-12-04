#!/usr/bin/env python3
"""6.7 — Gera pack/manifest.json com checksums SHA-256 e versoes.

Uso: python3 scripts/make_manifest.py   (dentro do container, cwd = pipeline)
"""

import hashlib
import json
import os
import sys
from datetime import datetime, timezone

PACK_DIR = "pack"
PBF_META = "work/brazil-latest.osm.pbf.meta"
INDEX_SCHEMA_VERSION = 1

# Bbox do pipeline.env (manter sincronizado).
BBOX = {"lon_min": -74.0, "lat_min": -34.0, "lon_max": -34.7, "lat_max": 5.4}
REGION = "brasil"


def sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def iter_pack_files() -> list[str]:
    out = []
    for root, _dirs, files in os.walk(PACK_DIR):
        for name in sorted(files):
            if name == "manifest.json":
                continue
            out.append(os.path.join(root, name))
    return sorted(out)


def osm_extract_date() -> str:
    try:
        for line in open(PBF_META, encoding="utf-8"):
            if line.startswith("downloaded_at="):
                return line.split("=", 1)[1].strip()
    except OSError:
        pass
    return "unknown"


def env_val(key: str) -> str:
    try:
        for line in open("pipeline.env", encoding="utf-8"):
            if line.startswith(f"{key}="):
                return line.split("=", 1)[1].strip()
    except OSError:
        pass
    return "unknown"


def main() -> int:
    files = iter_pack_files()
    if not files:
        print("ERRO: pack/ vazio — rode os passos anteriores", file=sys.stderr)
        return 1

    entries = []
    for path in files:
        rel = os.path.relpath(path, PACK_DIR).replace(os.sep, "/")
        entries.append(
            {
                "path": rel,
                "size": os.path.getsize(path),
                "sha256": sha256(path),
            },
        )

    manifest = {
        "region": REGION,
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "osm_extract": osm_extract_date(),
        "valhalla_version": env_val("VALHALLA_VERSION"),
        "index_schema_version": INDEX_SCHEMA_VERSION,
        "bbox": BBOX,
        "files": entries,
        "total_bytes": sum(e["size"] for e in entries),
    }

    out = os.path.join(PACK_DIR, "manifest.json")
    with open(out, "w", encoding="utf-8") as f:
        json.dump(manifest, f, indent=2, ensure_ascii=False)
        f.write("\n")
    print(f"OK: {out} ({len(entries)} arquivos, "
          f"{manifest['total_bytes'] / 1e9:.2f} GB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
