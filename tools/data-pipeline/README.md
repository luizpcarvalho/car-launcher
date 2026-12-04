# Data pipeline — pacote offline do Brasil

> Escopo: Etapa 6 do plano. **Ainda não implementado** — este diretório é o
> ponto de entrada criado na Etapa 1.

O pipeline gera, de forma reproduzível, o pacote de dados offline:

- `brasil.pmtiles` — mapa vetorial (Protomaps/Planetiler);
- tiles de roteamento Valhalla (mesma versão do `valhalla-mobile`);
- `places.db` — índice SQLite FTS5 de busca;
- `manifest.json` — checksums SHA-256 e versões.

## Pré-requisitos (🧑)

- PC com Docker, dezenas de GB livres em disco e bastante RAM.
- Extrato `brazil-latest.osm.pbf` do Geofabrik.
- Versão/commit do Valhalla usada pelo `valhalla-mobile` fixada (risco R6).

## Uso previsto

```sh
make download   # baixar OSM do Geofabrik
make valhalla   # gerar tiles de roteamento
make map        # gerar brasil.pmtiles + assets do estilo
make search     # gerar places.db (FTS5)
make manifest   # gerar manifest.json com SHA-256
make verify     # conferir checksums e consultas de teste
make all        # tudo acima
```

Instalação na unidade: `install_to_device.sh` (adb push para
`/sdcard/Android/data/{APP_ID}/files/maps/brasil/`).
