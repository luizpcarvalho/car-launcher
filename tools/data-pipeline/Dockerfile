# Imagem do pipeline de dados (Etapa 6): Valhalla 3.9.2 (mesma versao do
# submodule do valhalla-mobile 0.6.6 — risco R6), pmtiles CLI, osmium e
# Python para o indice places.db.
#
# Base Ubuntu 24.04: o Valhalla 3.9 exige C++20 <format>, que so existe a
# partir do GCC 13 (o GCC 12 do Debian bookworm nao tem).
#
# prime_server so e exigido com ENABLE_SERVICES=ON; o pipeline usa apenas as
# data tools (build_config/build_tiles/build_extract), entao services,
# tools, bindings e testes ficam desligados (compile muito mais rapido).
#
# Build (uma vez, ~30-60 min na primeira compilacao do Valhalla):
#   docker build -t carlauncher-pipeline tools/data-pipeline

FROM ubuntu:24.04 AS valhalla-build

ARG VALHALLA_VERSION=3.9.2
ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y --no-install-recommends \
        build-essential cmake git ca-certificates pkg-config \
        libprotobuf-dev protobuf-compiler \
        libcurl4-openssl-dev libsqlite3-dev libluajit-5.1-dev \
        libspatialite-dev spatialite-bin \
        libgeos-dev libgeos++-dev libbz2-dev \
        libzip-dev zlib1g-dev libxml2-dev libssl-dev libexpat1-dev \
        libboost-all-dev nlohmann-json3-dev rapidjson-dev \
        liblz4-dev \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /src
# --recurse-submodules: third_party/ (unordered_dense, date, rapidjson,
# libosmium, vtzero...) sao submodulos — sem eles o build falha com
# headers inexistentes.
RUN git clone --depth 1 --recurse-submodules \
        --branch ${VALHALLA_VERSION} \
        https://github.com/valhalla/valhalla.git

# Patches locais sobre o upstream 3.9.2 (ver patches/ e ADR 0004).
COPY patches/ /tmp/valhalla-patches/
RUN git -C /src/valhalla apply /tmp/valhalla-patches/*.patch

WORKDIR /src/valhalla
RUN mkdir build && cd build \
    && cmake .. -DCMAKE_BUILD_TYPE=Release \
        -DENABLE_DATA_TOOLS=ON -DENABLE_SERVICES=OFF \
        -DENABLE_TOOLS=OFF -DENABLE_PYTHON_BINDINGS=OFF \
        -DENABLE_NODE_BINDINGS=OFF -DENABLE_TESTS=OFF \
        -DENABLE_CCACHE=OFF \
    && make -j$(nproc) \
    && make install

# ---------- estagio final ----------
FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive

# Mesmas libs -dev do estagio de build (puxam as .so de runtime corretas —
# evita chutar sonames com sufixo t64). gcc/g++/python3-dev sao necessarios
# para compilar o pyosmium (pip install osmium nao tem wheel).
RUN apt-get update && apt-get install -y --no-install-recommends \
        ca-certificates curl unzip bzip2 xz-utils git \
        osmium-tool libsqlite3-0 python3 python3-pip python3-dev \
        gcc g++ \
        libprotobuf-dev \
        libcurl4-openssl-dev libsqlite3-dev libluajit-5.1-dev \
        libspatialite-dev libgeos-dev libgeos++-dev \
        libbz2-dev libzip-dev zlib1g-dev libxml2-dev \
        libssl-dev libexpat1-dev liblz4-dev \
        libboost-all-dev \
    && rm -rf /var/lib/apt/lists/*

# Ferramentas do Valhalla compiladas no estagio anterior.
COPY --from=valhalla-build /usr/local/bin/valhalla_* /usr/local/bin/
COPY --from=valhalla-build /usr/local/lib/libvalhalla* /usr/local/lib/
RUN ldconfig

# pmtiles CLI (release oficial; sha256 fixado do asset v1.26.0).
ARG PMTILES_VERSION=1.26.0
ARG PMTILES_SHA256=5f5b226539348d8deda31c212acb195f81e57db73c3f3f63019ca392c1d3f2a3
RUN curl -fsSL -o /tmp/pmtiles.tar.gz \
        "https://github.com/protomaps/go-pmtiles/releases/download/v${PMTILES_VERSION}/go-pmtiles_${PMTILES_VERSION}_Linux_x86_64.tar.gz" \
    && echo "${PMTILES_SHA256}  /tmp/pmtiles.tar.gz" | sha256sum -c - \
    && tar -xzf /tmp/pmtiles.tar.gz -C /usr/local/bin pmtiles \
    && rm /tmp/pmtiles.tar.gz

# Python: osmium (pyosmium) para o indice places.db.
RUN pip3 install --break-system-packages --no-cache-dir \
        osmium==4.3.1

WORKDIR /work
ENTRYPOINT ["/bin/bash"]
