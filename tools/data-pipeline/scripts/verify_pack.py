#!/usr/bin/env python3
"""6.8 — Verifica o pacote offline do Brasil.

Confere: checksums SHA-256 do manifest, consultas golden em places.db e
cabecalho/bbox do PMTiles. Opcionalmente (--valhalla) calcula uma rota
de teste com valhalla_service.

Uso (dentro do container): python3 scripts/verify_pack.py [--valhalla]
"""

import hashlib
import json
import os
import sqlite3
import struct
import subprocess
import sys
import tempfile
import time
import urllib.request

PACK_DIR = "pack"
MANIFEST = os.path.join(PACK_DIR, "manifest.json")
GOLDEN = "tests/golden_queries.json"


def sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def check_manifest() -> tuple[bool, dict]:
    if not os.path.exists(MANIFEST):
        print("ERRO: manifest.json ausente", file=sys.stderr)
        return False, {}
    manifest = json.load(open(MANIFEST, encoding="utf-8"))
    ok = True
    for entry in manifest["files"]:
        path = os.path.join(PACK_DIR, entry["path"])
        if not os.path.exists(path):
            print(f"FALTA: {entry['path']}")
            ok = False
            continue
        if os.path.getsize(path) != entry["size"]:
            print(f"TAMANHO DIFERE: {entry['path']}")
            ok = False
            continue
        digest = sha256(path)
        if digest != entry["sha256"]:
            print(f"SHA-256 DIFERE: {entry['path']}")
            ok = False
    print(f"manifest: {len(manifest['files'])} arquivos conferidos")
    return ok, manifest


def normalize(text: str) -> str:
    """Mesma normalizacao de build_places_db.py (minúsculas, sem acentos,
    abreviaturas). Mantida em sincronia — duplicada de proposito para o
    verificador nao depender do import do indexador."""
    import unicodedata
    import re

    decomposed = unicodedata.normalize("NFD", text.lower())
    stripped = "".join(c for c in decomposed if unicodedata.category(c) != "Mn")
    tokens = re.findall(r"[a-z0-9]+", stripped)
    abbrevs = {
        "av": "avenida", "r": "rua", "rod": "rodovia",
        "pca": "praca", "dr": "doutor", "est": "estrada",
    }
    return " ".join(abbrevs.get(t, t) for t in tokens)


def check_places_db() -> bool:
    db = os.path.join(PACK_DIR, "places.db")
    if not os.path.exists(db):
        print("AVISO: places.db ausente — pulando consultas", file=sys.stderr)
        return True
    golden_path = GOLDEN
    if not os.path.exists(golden_path):
        golden_path = os.path.join("tools/data-pipeline", GOLDEN)
    queries = json.load(open(golden_path, encoding="utf-8"))
    conn = sqlite3.connect(db)
    ok = True
    for item in queries:
        q = normalize(item["q"])
        # Ranking de referencia para a busca do app (Etapa 7):
        # place/ primeiro (cidades sao destino primario), depois bm25;
        # importance so como desempate final.
        rows = conn.execute(
            "SELECT kind, name, lat, lon, importance FROM places "
            "WHERE places MATCH ? "
            "ORDER BY CASE WHEN kind LIKE 'place/%' THEN 0 ELSE 1 END, "
            "rank, importance DESC LIMIT 3",
            (q,),
        ).fetchall()
        if not rows:
            print(f"SEM RESULTADO: '{item['q']}'")
            ok = False
            continue
        top_kind = rows[0][0]
        expect = item.get("expect", "")
        status = "ok" if top_kind.startswith(expect.rstrip("/")) else "?"
        print(f"  '{item['q']}' -> {top_kind} ({rows[0][1]}) [{status}]")
        if not any(r[0].startswith(expect.rstrip("/")) for r in rows):
            ok = False
    conn.close()
    return ok


def check_pmtiles() -> bool:
    path = os.path.join(PACK_DIR, "brasil.pmtiles")
    if not os.path.exists(path):
        print("AVISO: brasil.pmtiles ausente — pulando", file=sys.stderr)
        return True
    with open(path, "rb") as f:
        header = f.read(127)
    if len(header) < 96 or header[:7] != b"PMTiles":
        print("ERRO: cabecalho PMTiles invalido", file=sys.stderr)
        return False
    spec_version = header[7]
    # Apos magic(7) + versao(1): 11 uint64 little-endian
    # (root_dir, json_metadata, leaf_dirs, tile_data — offset+bytes —
    #  e addressed_tiles, tile_entries, tile_contents).
    fields = struct.unpack("<11Q", header[8:96])
    tile_data_offset, tile_data_bytes = fields[6], fields[7]
    addressed, entries, contents = fields[8], fields[9], fields[10]
    file_size = os.path.getsize(path)
    sane = (
        tile_data_offset < file_size
        and tile_data_bytes <= file_size - tile_data_offset
        and addressed > 0
        and entries > 0
        and contents > 0
    )
    print(
        f"PMTiles v{spec_version}: {file_size / 1e9:.2f} GB, "
        f"{addressed} tiles enderecados, {entries} entradas — "
        f"cabecalho {'OK' if sane else 'SUSPEITO'}",
    )
    return spec_version in (3,) and sane


def check_valhalla_route() -> bool:
    """Rota de teste BH->Contagem via valhalla_service (opcional)."""
    if not shutil_which("valhalla_service"):
        print("valhalla_service ausente — pulando rota de teste")
        return True
    tiles = os.path.join(PACK_DIR, "brasil.valhalla.tar")
    if not os.path.exists(tiles):
        print("tiles valhalla ausentes — pulando rota de teste")
        return True
    with tempfile.TemporaryDirectory() as td:
        subprocess.run(
            ["tar", "-xf", tiles, "-C", td], check=True,
        )
        cfg_path = os.path.join(td, "valhalla.json")
        if not os.path.exists(cfg_path):
            # tar pode conter so os tiles; reutiliza config do work/
            src = "work/valhalla-config/valhalla.json"
            if not os.path.exists(src):
                print("config valhalla ausente — pulando rota de teste")
                return True
            cfg = json.load(open(src))
            cfg["mjolnir"]["tile_dir"] = td
            cfg["mjolnir"]["tile_extract"] = ""
            json.dump(cfg, open(cfg_path, "w"))
        port = 8002
        proc = subprocess.Popen(
            ["valhalla_service", cfg_path, str(port)],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        try:
            for _ in range(120):
                try:
                    urllib.request.urlopen(f"http://localhost:{port}/status", timeout=2)
                    break
                except Exception:
                    time.sleep(1)
            body = json.dumps({
                "locations": [
                    {"lat": -19.92, "lon": -43.94},   # BH
                    {"lat": -19.77, "lon": -44.05},   # Contagem
                ],
                "costing": "auto", "directions_options": {"units": "kilometers"},
            }).encode()
            req = urllib.request.Request(
                f"http://localhost:{port}/route", data=body,
                headers={"Content-Type": "application/json"},
            )
            resp = json.load(urllib.request.urlopen(req, timeout=60))
            trip = resp["trip"]
            dist_km = trip["summary"]["length"]
            eta_s = trip["summary"]["time"]
            print(f"rota teste: {dist_km:.1f} km em {eta_s / 60:.0f} min — OK")
            return 30 < dist_km < 80
        finally:
            proc.terminate()
            proc.wait(timeout=10)


def shutil_which(name: str) -> bool:
    for d in os.environ.get("PATH", "").split(os.pathsep):
        if os.path.exists(os.path.join(d, name)):
            return True
    return False


def main() -> int:
    with_valhalla = "--valhalla" in sys.argv
    ok = check_manifest()[0]
    ok &= check_places_db()
    ok &= check_pmtiles()
    if with_valhalla:
        ok &= check_valhalla_route()
    print("VERIFY:", "PASS" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
