# Pipeline de dados — pacote offline do Brasil (Etapa 6)
#
# Uso (na raiz do repo, Git Bash/WSL):
#   make -C tools/data-pipeline docker-build   # uma vez (~30-60 min)
#   make -C tools/data-pipeline download       # OSM do Geofabrik (~1-2 GB)
#   make -C tools/data-pipeline valhalla       # tiles Valhalla (horas)
#   make -C tools/data-pipeline map            # pmtiles + assets
#   make -C tools/data-pipeline search         # places.db (FTS5)
#   make -C tools/data-pipeline manifest       # manifest.json
#   make -C tools/data-pipeline verify         # verify_pack.py
#   make -C tools/data-pipeline all            # tudo
#   make -C tools/data-pipeline install        # adb push para a unidade

SHELL := /bin/bash
# WSL2/Git Bash: o volume precisa ser o caminho Linux do repo.
# No WSL, $(CURDIR) ja vem como /mnt/d/... — funciona direto.
PACK_DIR := pack
IMAGE := carlauncher-pipeline

.PHONY: docker-build download valhalla map search manifest verify all install clean

docker-build:
	docker build -t $(IMAGE) .

define run
	docker run --rm -v "$(CURDIR):/work" -w /work $(IMAGE) $(1)
endef

download:
	$(call run,scripts/download.sh)

valhalla:
	$(call run,scripts/valhalla_tiles.sh)

map:
	$(call run,scripts/map_assets.sh)

search:
	$(call run,scripts/build_search.sh)

manifest:
	$(call run,python3 scripts/make_manifest.py)

verify:
	$(call run,python3 scripts/verify_pack.py --valhalla)

all: download valhalla map search manifest verify

install:
	bash install_to_device.sh $(DEVICE)

clean:
	rm -rf work $(PACK_DIR)
