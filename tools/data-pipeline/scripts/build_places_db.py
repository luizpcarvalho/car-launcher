#!/usr/bin/env python3
"""6.6 — Indice de busca places.db (SQLite + FTS5) a partir do OSM PBF.

Extrai localidades, ruas/rodovias nomeadas, POIs relevantes e enderecos
com numero; normaliza (minusculas, sem acentos, abreviaturas pt-BR) e
grava numa tabela FTS5 com colunas geograficas UNINDEXED.

Uso (dentro do container do pipeline):
    python3 scripts/build_places_db.py work/brazil-latest.osm.pbf pack/places.db
"""

import math
import re
import sqlite3
import sys
import unicodedata
from dataclasses import dataclass

import osmium

SCHEMA_VERSION = 1

# Peso de "importancia" para ranking (quanto maior, mais relevante).
PLACE_WEIGHT = {
    "city": 1.00,
    "town": 0.85,
    "village": 0.70,
    "borough": 0.60,
    "suburb": 0.55,
    "quarter": 0.50,
    "neighbourhood": 0.45,
    "hamlet": 0.35,
    "isolated_dwelling": 0.20,
    "farm": 0.15,
}
ROAD_WEIGHT = 0.55
POI_WEIGHT = 0.45
ADDRESS_WEIGHT = 0.35

# Categorias de POI consideradas relevantes para um launcher automotivo.
POI_TAGS = ("amenity", "shop", "tourism", "leisure")
POI_SKIP_VALUES = {
    "bench", "waste_basket", "vending_machine", "post_box", "telephone",
    "recycling", "bicycle_parking", "parking_entrance", "clock",
}
ADDRESS_TAGS = ("addr:housenumber", "addr:street")

# Classes de highway que nao sao destinos de navegacao (ramais de
# estacionamento, calçadas, plataformas etc.) — excluidas do indice para
# nao competirem com POIs na busca.
ROAD_SKIP_CLASSES = {
    "service", "services", "path", "footway", "steps", "pedestrian",
    "cycleway", "platform", "bus_stop", "corridor", "bridleway",
    "dummy", "raceway", "rest_area", "escape", "emergency_bay",
    "via_ferrata", "water_slide", "ladder", "crossing", "disused",
    "planned", "proposed", "construction",
}

# Abreviacoes comuns no Brasil -> forma expandida (indice e busca usam a
# mesma normalizacao; FTS5 remove acentos via remove_diacritics 2).
ABBREVIATIONS = {
    "av": "avenida", "av.": "avenida", "aven": "avenida",
    "r": "rua", "rd": "rua",
    "rod": "rodovia", "rod.": "rodovia", "hwy": "rodovia",
    "pca": "praca", "pça": "praca", "praca": "praca",
    "dr": "doutor", "dra": "doutora", "eng": "engenheiro",
    "pe": "padre", "prof": "professor",
    "est": "estrada", "estr": "estrada",
    "lt": "lote", "qd": "quadra", "bl": "bloco",
    "tv": "travessa", "al": "alameda", "pc": "via",
}

_TOKEN_RE = re.compile(r"[a-zà-ú0-9]+")
_WS_RE = re.compile(r"\s+")


def normalize(text: str) -> str:
    """Minusculas, sem acentos, abreviaturas expandidas, espacos simples."""
    decomposed = unicodedata.normalize("NFD", text.lower())
    stripped = "".join(c for c in decomposed if unicodedata.category(c) != "Mn")
    tokens = _TOKEN_RE.findall(stripped)
    expanded = [ABBREVIATIONS.get(t, t) for t in tokens]
    return _WS_RE.sub(" ", " ".join(expanded)).strip()


@dataclass
class PlaceRow:
    name: str
    kind: str
    lat: float
    lon: float
    importance: float
    addr: str = ""

    def normalized(self) -> "PlaceRow":
        return PlaceRow(
            name=normalize(self.name),
            kind=self.kind,
            lat=self.lat,
            lon=self.lon,
            importance=self.importance,
            addr=normalize(self.addr),
        )


def place_kind(tags) -> str | None:
    value = tags.get("place")
    return f"place/{value}" if value in PLACE_WEIGHT else None


def importance_for_place(tags, kind: str) -> float:
    base = PLACE_WEIGHT[kind.split("/", 1)[1]]
    try:
        pop = float(tags.get("population", "0").replace(",", "."))
    except ValueError:
        pop = 0.0
    return min(1.0, base + min(pop, 5_000_000) / 5_000_000 * 0.2)


def poi_category(tags) -> str | None:
    for key in POI_TAGS:
        value = tags.get(key)
        if value and value not in POI_SKIP_VALUES:
            return f"{key}/{value}"
    return None


def has_address(tags) -> bool:
    return all(tags.get(k) for k in ADDRESS_TAGS)


class PlacesHandler(osmium.SimpleHandler):
    def __init__(self) -> None:
        super().__init__()
        self.rows: list[PlaceRow] = []
        self._node_names: dict[int, tuple[str, str, float]] = {}

    # ---- nos: place, POI e endereco ----
    def node(self, n: osmium.osm.Node) -> None:
        tags = n.tags
        loc = n.location
        if not loc.valid() or math.isnan(loc.lon) or math.isnan(loc.lat):
            return
        lat, lon = loc.lat, loc.lon

        kind = place_kind(tags)
        if kind and tags.get("name"):
            self.rows.append(
                PlaceRow(
                    name=tags["name"], kind=kind, lat=lat, lon=lon,
                    importance=importance_for_place(tags, kind),
                    addr=tags.get("addr:street", ""),
                ).normalized(),
            )
            # Guarda nome do no para montar endereco de vias depois.
            return

        poi = poi_category(tags)
        name = tags.get("name") or tags.get("brand")
        if poi and name:
            self.rows.append(
                PlaceRow(
                    name=name, kind=f"poi/{poi}", lat=lat, lon=lon,
                    importance=POI_WEIGHT,
                    addr=tags.get("addr:street", ""),
                ).normalized(),
            )
            return

        if has_address(tags):
            label = f"{tags['addr:street']}, {tags['addr:housenumber']}"
            self.rows.append(
                PlaceRow(
                    name=label, kind="address", lat=lat, lon=lon,
                    importance=ADDRESS_WEIGHT,
                    addr=tags["addr:street"],
                ).normalized(),
            )

    # ---- vias: place (area), ruas e enderecos ----
    def way(self, w: osmium.osm.Way) -> None:
        tags = w.tags
        # Centro aproximado: media dos nos com coordenada valida.
        coords = [nd.location for nd in w.nodes if nd.location.valid()]
        if not coords:
            return
        lat = sum(c.lat for c in coords) / len(coords)
        lon = sum(c.lon for c in coords) / len(coords)

        kind = place_kind(tags)
        if kind and tags.get("name"):
            self.rows.append(
                PlaceRow(
                    name=tags["name"], kind=kind, lat=lat, lon=lon,
                    importance=importance_for_place(tags, kind),
                    addr=tags.get("addr:street", ""),
                ).normalized(),
            )
            return

        highway = tags.get("highway")
        if highway and highway not in ROAD_SKIP_CLASSES and tags.get("name"):
            ref = tags.get("ref", "")
            name = f"{tags['name']} ({ref})" if ref else tags["name"]
            self.rows.append(
                PlaceRow(
                    name=name, kind=f"road/{highway}", lat=lat, lon=lon,
                    importance=ROAD_WEIGHT,
                    addr=tags["name"],
                ).normalized(),
            )
            return

        poi = poi_category(tags)
        name = tags.get("name") or tags.get("brand")
        if poi and name:
            self.rows.append(
                PlaceRow(
                    name=name, kind=f"poi/{poi}", lat=lat, lon=lon,
                    importance=POI_WEIGHT,
                    addr=tags.get("addr:street", ""),
                ).normalized(),
            )
            return

        if has_address(tags):
            label = f"{tags['addr:street']}, {tags['addr:housenumber']}"
            self.rows.append(
                PlaceRow(
                    name=label, kind="address", lat=lat, lon=lon,
                    importance=ADDRESS_WEIGHT,
                    addr=tags["addr:street"],
                ).normalized(),
            )


def create_db(path: str) -> sqlite3.Connection:
    conn = sqlite3.connect(path)
    conn.execute("PRAGMA journal_mode=OFF")
    conn.execute("PRAGMA synchronous=OFF")
    conn.execute(
        "CREATE VIRTUAL TABLE places USING fts5("
        "name, addr, kind UNINDEXED, lat UNINDEXED, lon UNINDEXED, "
        "importance UNINDEXED, tokenize='unicode61 remove_diacritics 2')",
    )
    conn.execute(
        "CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT)",
    )
    return conn


def main() -> int:
    if len(sys.argv) != 3:
        print(__doc__)
        return 2
    pbf_path, db_path = sys.argv[1], sys.argv[2]

    print(f"Indexando {pbf_path} -> {db_path} ...", flush=True)
    handler = PlacesHandler()
    locations = osmium.NodeLocationsForWays(
        osmium.index.create_map("sparse_mem_map"),
    )
    reader = osmium.io.Reader(pbf_path)
    osmium.apply(reader, locations, handler)
    reader.close()

    rows = [r for r in handler.rows if r.name]
    print(f"{len(rows)} lugares coletados; gravando no FTS5 ...", flush=True)

    conn = create_db(db_path)
    conn.executemany(
        "INSERT INTO places(name, addr, kind, lat, lon, importance) "
        "VALUES (?,?,?,?,?,?)",
        [(r.name, r.addr, r.kind, r.lat, r.lon, r.importance) for r in rows],
    )
    conn.execute(
        "INSERT OR REPLACE INTO meta(key, value) VALUES ('schema_version', ?)",
        (str(SCHEMA_VERSION),),
    )
    conn.execute(
        "INSERT OR REPLACE INTO meta(key, value) VALUES ('osm_source', ?)",
        (pbf_path,),
    )
    conn.commit()
    conn.execute("ANALYZE places")
    conn.close()

    import os
    size_mb = os.path.getsize(db_path) / 1_048_576
    print(f"OK: {db_path} ({size_mb:.0f} MB, {len(rows)} lugares)")
    if size_mb > 1024:
        print("AVISO: places.db passou de 1 GB — avaliar filtro de categorias.",
              file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
