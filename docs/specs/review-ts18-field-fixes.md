# Review — correções de campo TS18 (voz OM, rotação, wallpaper, gaveta, mídia)

- **Plano de referência:** `docs/specs/task-car-launcher.md` (spec mestre; estes commits são correções de campo fora de uma etapa formal)
- **Commits revisados:** `e99cfd7..HEAD` (6 commits: picker de wallpaper via MediaStore, teste de voz + logs TTS, polling de posição 100 ms + mode listener, fallback de scan de arquivos, barra fixa na gaveta, polling de mídia 1 s)
- **Data:** revisão das alterações recentes na branch `feat/organic-maps`

## Hints for a reviewer

Correções reportadas em hardware real (head unit TS18): picker de papel de parede sem DocumentsUI, voz de navegação OM ausente, mapa não girava com o rumo, picker vazio sem media scanner, barra da gaveta subindo no loading e polling de mídia mais rápido. A solução espelha o contrato do app oficial do Organic Maps (NavigationService + LocationState.ModeChangeListener) e adiciona fallback de filesystem para o MediaStore vazio.

## General

Boa rodada de correções — o trabalho de comparar com o fonte oficial do OM (`NavigationService.onStartCommand` → `restartWithNewMode`, `nativeGenerateNotifications` dentro de `onLocationUpdated`, `onMyPositionModeChanged` → `restartWithNewMode`) foi exatamente a abordagem certa, e os comentários no código explicam o porquê de cada decisão não óbvia.

Dois pontos transversais:

1. **Voz e rotação seguem sem validação em dispositivo.** Os fixes são fiéis ao contrato do app oficial, mas a causa raiz real só será confirmada no logcat da TS18 (`OM TTS: N anuncio(s)`, `OM location mode`). Se ainda falhar, o próximo suspeito é o core não gerar notificações (aí o problema está antes do nosso pipeline de síntese, que já provou funcionar com o long-press).

2. **`nativeSetListener` é single-listener.** O `ensureModeListener` assume que ninguém mais registrará um `ModeChangeListener` — verdade hoje (só o MwmActivity oficial usa), mas se um dia outro componente do SDK precisar, o nosso sobrescreve ou é sobrescrito. Vale uma nota no código ou manter como está ciente do risco.

Fora isso, os fixes de UI (AppsScreen, gaveta) e o scan de fallback estão corretos e proporcionais ao problema.

## Comments

**feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/WallpaperPickerDialog.kt:166**

`fromStore.ifEmpty { scanImageFiles() }` — se o MediaStore retornar até 1 imagem (ex.: um screenshot antigo), o scan de filesystem nunca roda e a maioria das fotos do aparelho fica invisível. Numa head unit sem scanner isso não acontece (store vem vazio), mas vale considerar mesclar os dois ou disparar o scan quando `fromStore.size` for pequeno. WDYT?

**feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/WallpaperPickerDialog.kt:208**

As raízes de scan (`DCIM`, `Pictures`, `Download`, `Movies`) não cobrem pastas top-level fora delas — `/sdcard/Wallpapers`, `/sdcard/Camera` (raiz, não `DCIM/Camera`), ou qualquer diretório customizado do usuário ficam de fora. Como o scan já é limitado em profundidade e volume, daria para incluir o próprio external storage root com profundidade menor, ou listar os filhos imediatos de `/sdcard` e escanear cada um. Sem isso, parte dos dispositivos com fotos fora dos diretórios padrão continua com grade vazia.

**feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/WallpaperPickerDialog.kt:213**

`DIRECTORY_MOVIES` está na lista de raízes de *imagens* — provavelmente sobra de uma lista genérica de mídia. Inofensivo (só pega arquivos de imagem lá dentro), mas se a intenção é só foto, remover evita varrer um diretório potencialmente grande à toa.

**feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt:175**

Agora que `locationListener.onLocationUpdated` drena os anúncios a cada posição (~10 Hz na navegação), este poll de 1 Hz no `navInfoLoop` ficou redundante para o caso feliz — a chamada extra só retorna vazio. Manter como rede de segurança é defensável (cobre helper inativo durante navegação), mas se for intencional vale um comentário de uma linha dizendo isso, senão um próximo leitor pode "simplificar" removendo o hook que importa.

**feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt:326**

`announceTurnNotifications()` roda `nativeGenerateNotifications` via JNI a cada update de posição — correto e igual ao oficial, mas confirme que `onLocationUpdated` chega na main thread (o doc do `LocationListener` diz "Main-thread location events", então ok). Se algum caminho entregar off-main, o ThreadChecker nativo pode reclamar — mesmo padrão que já mordemos antes.

**feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt:407**

`restartWithNewMode()` aqui é chamado na thread do callback de `NavigationStateListener`. No app oficial isso roda na main (service); se o callback JNI chegar em outra thread, `LocationManager`/`SensorManager` calls podem falhar silenciosamente dentro do `runCatching`. Se o log mostrar que o intervalo não muda, envolver em `scope.launch` (já é `Main.immediate`) resolve.

**feature/media/src/main/kotlin/app/carlauncher/feature/media/data/MediaRepository.kt:174**

1 s é o pedido do usuário e funciona, mas lembre que o loop é um singleton de processo: `registry.refresh()` (binder `getActiveSessions`) roda 1×/s para sempre enquanto não houver mídia — inclusive com a tela do launcher fechada. Numa head unit sempre ligada é custo pequeno mas permanente; se notar consumo, um backoff (ex.: 1 s por 30 s, depois 5 s) resolve sem perder o caso BT.

## Issue Summary

1. Medium / P2 / Edge case
   Location: `feature/settings/.../WallpaperPickerDialog.kt:166`
   `ifEmpty` no fallback MediaStore→filesystem: uma única imagem indexada esconde todas as fotos reais do aparelho.

2. Medium / P2 / Edge case
   Location: `feature/settings/.../WallpaperPickerDialog.kt:208`
   Raízes de scan não cobrem diretórios top-level fora de DCIM/Pictures/Download/Movies (ex.: `/sdcard/Wallpapers`, `/sdcard/Camera`).

3. Low / P3 / Redundância
   Location: `feature/map/.../OrganicMapsRoute.kt:175`
   Poll de 1 Hz de `announceTurnNotifications` ficou redundante com o hook por posição; manter só se for rede de segurança intencional (documentar).

4. Low / P3 / Threading
   Location: `feature/map/.../OrganicMapsRoute.kt:407`
   `restartWithNewMode()` na thread do callback de navegação — confirmar main thread ou envolver em `scope.launch`.

5. Low / P3 / Consumo
   Location: `feature/media/.../MediaRepository.kt:174`
   Polling de 1 s é vitalício enquanto ocioso; considerar backoff se doer na unidade.
