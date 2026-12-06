#!/usr/bin/env python3
"""Converte um arquivo PMTiles v3 para MBTiles (schema lido pelo
`mbtiles://` do MapLibre Native 13.8+, que abre o SQLite diretamente —
diferente do `pmtiles://file://`, quebrado no Android por falta de
suporte a Range requests; ver issue maplibre-native#3304).

Uso: pmtiles_to_mbtiles.py entrada.pmtiles saida.mbtiles

O tile_data e copiado sem recompressao (PMTiles ja guarda tiles gzip;
o leitor do MapLibre detecta e descomprime). tile_row segue a convencao
MBTiles/TMS: y_tms = 2^z - 1 - y_xyz (o tile_id do PMTiles codifica y
em XYZ, conforme zxy_to_tileid usado pelo maplibre-native).
"""

import gzip
import json
import sqlite3
import struct
import sys

COMP_NONE = 1
COMP_GZIP = 2


def _varint(buf: bytes, pos: int):
    result = 0
    shift = 0
    while True:
        b = buf[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if not b & 0x80:
            return result, pos
        shift += 7


def _decode_directory(data: bytes):
    """Decodifica um diretorio PMTiles ja descomprimido.

    Retorna lista de tuplas (tile_id, offset, length, run_length).
    run_length == 0 => ponteiro para leaf directory (offset relativo a
    leaf_dirs_offset).
    """
    n, pos = _varint(data, 0)
    ids = []
    last = 0
    for _ in range(n):
        delta, pos = _varint(data, pos)
        last += delta
        ids.append(last)
    run_lengths = []
    for _ in range(n):
        v, pos = _varint(data, pos)
        run_lengths.append(v)
    lengths = []
    for _ in range(n):
        v, pos = _varint(data, pos)
        lengths.append(v)
    offsets = []
    for i in range(n):
        v, pos = _varint(data, pos)
        if v == 0 and i > 0:
            offsets.append(offsets[i - 1] + lengths[i - 1])
        else:
            offsets.append(v - 1)
    return list(zip(ids, offsets, lengths, run_lengths))


def _decompress(data: bytes, comp: int) -> bytes:
    if comp == COMP_GZIP:
        return gzip.decompress(data)
    if comp == COMP_NONE:
        return data
    raise ValueError(f"compressao interna nao suportada: {comp}")


def _bit_width(n: int) -> int:
    return n.bit_length()


def _rotate(n: int, x: int, y: int, rx: int, ry: int):
    if ry == 0:
        if rx != 0:
            x = n - 1 - x
            y = n - 1 - y
        x, y = y, x
    return x, y


def tileid_to_zxy(tileid: int):
    """Port de pmtiles::tileid_to_zxy (pmtiles.hpp)."""
    z = (_bit_width(3 * tileid + 1) - 1) // 2
    acc = ((1 << (z * 2)) - 1) // 3
    pos = tileid - acc
    x = y = 0
    for a in range(z):
        s = 1 << a
        rx = s & (pos // 2)
        ry = s & (pos ^ rx)
        x, y = _rotate(s, x, y, rx, ry)
        pos >>= 1
        x += rx
        y += ry
    return z, x, y


def convert(src_path: str, dst_path: str) -> int:
    blob = open(src_path, "rb").read()
    if blob[:7] != b"PMTiles" or blob[7] != 3:
        raise SystemExit("nao e um arquivo PMTiles v3")

    header = struct.unpack("<11Q", blob[8:96])
    (root_off, root_bytes, meta_off, meta_bytes, leaf_off, leaf_bytes,
     tile_off, tile_bytes, _addr, _entries, _contents) = header
    internal_comp = blob[97]
    min_zoom, max_zoom = blob[100], blob[101]
    min_lon, min_lat, max_lon, max_lat = struct.unpack("<4i", blob[102:118])

    def read_dir(off: int, length: int):
        raw = blob[off:off + length]
        return _decode_directory(_decompress(raw, internal_comp))

    def iter_tile_entries():
        stack = [(root_off, root_bytes)]
        while stack:
            off, length = stack.pop()
            for tile_id, offset, length_, run_length in read_dir(off, length):
                if run_length == 0:
                    # leaf directory: offset relativo a leaf_dirs_offset
                    stack.append((leaf_off + offset, length_))
                else:
                    yield tile_id, offset, length_, run_length

    metadata = _decompress(
        blob[meta_off:meta_off + meta_bytes], internal_comp)
    tilejson = json.loads(metadata)

    con = sqlite3.connect(dst_path)
    con.execute("PRAGMA journal_mode=OFF")
    con.execute("PRAGMA synchronous=OFF")
    con.execute(
        "CREATE TABLE metadata (name TEXT, value TEXT)")
    con.execute(
        "CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER,"
        " tile_row INTEGER, tile_data BLOB)")
    con.execute(
        "CREATE UNIQUE INDEX tile_index ON tiles"
        " (zoom_level, tile_column, tile_row)")

    meta_rows = {
        "name": tilejson.get("name", "mapa"),
        "format": "pbf",
        "minzoom": str(min_zoom),
        "maxzoom": str(max_zoom),
        "bounds": ",".join(
            str(v / 1e7) for v in (min_lon, min_lat, max_lon, max_lat)),
        "description": tilejson.get("description", ""),
        "type": tilejson.get("type", "baselayer"),
        "version": tilejson.get("version", ""),
        "attribution": tilejson.get("attribution", ""),
        "json": json.dumps(tilejson),
    }
    con.executemany(
        "INSERT INTO metadata (name, value) VALUES (?, ?)",
        meta_rows.items())

    count = 0
    pending = []
    BATCH = 5000
    for tile_id, offset, length_, run_length in iter_tile_entries():
        data = blob[tile_off + offset: tile_off + offset + length_]
        first = tile_id
        for i in range(run_length):
            z, x, y = tileid_to_zxy(first + i)
            # MBTiles guarda tile_row em TMS (y invertido vs XYZ)
            pending.append((z, x, (1 << z) - 1 - y, data))
            count += 1
            if len(pending) >= BATCH:
                con.executemany(
                    "INSERT OR REPLACE INTO tiles VALUES (?, ?, ?, ?)",
                    pending)
                pending.clear()
    if pending:
        con.executemany(
            "INSERT OR REPLACE INTO tiles VALUES (?, ?, ?, ?)", pending)

    con.commit()
    # VACUUM fora: arquivo ja sai grande; journal off mantem simples.
    con.close()
    return count


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("uso: pmtiles_to_mbtiles.py entrada.pmtiles saida.mbtiles")
    n = convert(sys.argv[1], sys.argv[2])
    print(f"{n} tiles gravados em {sys.argv[2]}")
