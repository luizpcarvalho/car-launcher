# Imagem do pipeline de dados (Etapa 6): Valhalla 3.9.2 (mesma versao do
# submodule do valhalla-mobile 0.6.6 — risco R6), pmtiles CLI, osmium e
# Python para o indice places.db.
#
# Build (uma vez, ~30-60 min na primeira compilacao do Valhalla):
#   docker build -t carlauncher-pipeline tools/data-pipeline

FROM debian:bookworm-slim AS valhalla-build

ARG VALHALLA_VERSION=3.9.2
ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y --no-install-recommends \
        build-essential cmake git ca-certificates pkg-config \
        libprotobuf-dev protobuf-compiler libprime-server-dev \
        libcurl4-openssl-dev libsqlite3-dev libluajit-5.1-dev \
        libspatialite-dev libgeos-dev libgeos++-dev libbz2-dev \
        libzip-dev zlib1g-dev libxml2-dev libboost-all-dev \
        libprime-server-dev libzmq3-dev libwebsocketpp-dev \
        nlohmann-json3-dev libsqlite3-dev rapidjson-dev \
        libudunits2-dev libwebp-dev libjemalloc-dev \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /src
RUN git clone --depth 1 --branch ${VALHALLA_VERSION} \
        https://github.com/valhalla/valhalla.git

WORKDIR /src/valhalla
RUN mkdir build && cd build \
    && cmake .. -DCMAKE_BUILD_TYPE=Release \
        -DENABLE_TOOLS=ON -DENABLE_SERVICES=ON -DENABLE_DATA_TOOLS=ON \
    && make -j$(nproc) \
    && make install

# ---------- estagio final ----------
FROM debian:bookworm-slim

ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y --no-install-recommends \
        ca-certificates curl unzip bzip2 xz-utils \
        osmium-tool libsqlite3-0 python3 python3-pip \
        libprotobuf32 libprime-server0.6.4 \
        libcurl4 libgeos-c1v5 libluajit-5.1-2 libspatialite7 \
        libsqlite3-0 libzip4 zlib1g libbz2-1.0 libwebp7 \
        libxml2 libboost-iostreams1.74.0 \
    && rm -rf /var/lib/apt/lists/*

# Ferramentas do Valhalla compiladas no estagio anterior.
COPY --from=valhalla-build /usr/local/bin/valhalla_* /usr/local/bin/
COPY --from=valhalla-build /usr/local/lib/libvalhalla* /usr/local/lib/
RUN ldconfig

# pmtiles CLI (release oficial, verificado por checksum no Makefile).
ARG PMTILES_VERSION=1.26.0
RUN curl -fsSL -o /tmp/pmtiles.tar.gz \
        "https://github.com/protomaps/go-pmtiles/releases/download/v${PMTILES_VERSION}/go-pmtiles_Linux_x86_64.tar.gz" \
    && tar -xzf /tmp/pmtiles.tar.gz -C /usr/local/bin pmtiles \
    && rm /tmp/pmtiles.tar.gz

# Python: osmium (pyosmium) para o indice places.db.
RUN pip3 install --break-system-packages --no-cache-dir \
        osmium==4.3.1 \

WORKDIR /work
ENTRYPOINT ["/bin/bash"]
