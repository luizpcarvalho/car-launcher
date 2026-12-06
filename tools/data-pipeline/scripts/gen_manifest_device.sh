#!/system/bin/sh
# Gera manifest.json no dispositivo para o pack de teste.
# Uso: sh gen_manifest_device.sh <pack_dir>
set -e
P="$1"
cd "$P"
TMP=manifest.entries
: > "$TMP"
total=0
find . -type f ! -name 'manifest.json' ! -name 'manifest.entries' ! -name 'brasil.pmtiles.full' | LC_ALL=C sort | while IFS= read -r f; do
  rel=${f#./}
  size=$(stat -c %s "$f")
  hash=$(sha256sum "$f" | cut -d' ' -f1)
  printf '%s\t%s\t%s\n' "$rel" "$size" "$hash" >> "$TMP"
done
count=$(wc -l < "$TMP" | tr -d ' ')
total=$(awk -F'\t' '{t+=$2} END {print t}' "$TMP")
{
  printf '{"region":"brasil","generated_at":"%s","osm_extract":"2026-12-04T19:52:40Z","valhalla_version":"3.9.2","index_schema_version":1,"bbox":{"lon_min":-74.0,"lat_min":-34.0,"lon_max":-34.7,"lat_max":5.4},"files":['
  awk -F'\t' 'BEGIN{first=1} { if(!first) printf ","; first=0; printf "{\"path\":\"%s\",\"size\":%s,\"sha256\":\"%s\"}", $1, $2, $3 }' "$TMP"
  printf '],"total_bytes":%s}\n' "$total"
} > manifest.json.new
mv manifest.json.new manifest.json
rm -f "$TMP"
echo "OK: $count arquivos, $total bytes"
