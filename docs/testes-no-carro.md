# Checklist de testes no carro

> Espelho da seção 9 do plano. Cada sessão registra: data, versão do app,
> versão do pacote de mapas e resultado. **Nada é declarado validado sem
> passar por aqui com a unidade real.**

## Sessão: ____________  Data: ____/____/______  App: v____  Mapas: ____

### Launcher (Etapa 2)
- [ ] Definir o app como launcher padrão e confirmar que Home abre a grade
- [ ] Voltar ao launcher original pelos ajustes da unidade (registrar em
      `docs/recuperacao.md`)
- [ ] Abrir um app da grade; voltar com Home → retorna ao launcher
- [ ] Instalar/desinstalar um app → grade atualiza sem reiniciar
- [ ] Pressão longa: adicionar/remover do dock, ocultar app, ver informações
- [ ] Apps ocultos aparecem em Configurações e podem ser reexibidos
- [ ] Busca filtra sem acento; ordenações alfabética/mais usados/recentes
- [ ] Barra de status: hora 24h, ícones Wi-Fi/Bluetooth/volume funcionais
- [ ] Abertura a frio ≤ 2 s (meta; registrar medição)
- [ ] Forçar crash 3× em < 60 s → modo de segurança com saída para o
      launcher original
- [ ] Matar o processo (ex.: `adb shell am kill`) e reabrir → rota e busca
      restauradas
- [ ] StrictMode limpo (sem I/O na main thread) em uso normal

### Pendências gerais da Etapa 1 🧑
- [ ] Instalar `app-debug.apk` da variante **offline** na unidade/emulador
- [ ] Confirmar que o app abre e a tela aparece
- [ ] (Quando houver device profile real) re-rodar `tools/device-probe.sh`

### Mídia (Etapa 3)
- [ ] Ativar o acesso do launcher em
      Configurações do sistema → Notificações → acesso às notificações
      (ou via `adb shell cmd notification allow_listener app.carlauncher/app.carlauncher.feature.media.data.MediaNotificationListener`;
      em debug o pacote é `app.carlauncher.debug` — o card mostra o comando exato)
- [ ] Tocar música em app local e via Bluetooth → card mostra título/artista/capa
- [ ] Play/pause/próxima/anterior funcionam nos dois casos
- [ ] Barra de progresso acompanha e não pula ao pausar/retomar
- [ ] Toque no card abre o player; toque na capa abre o app de origem
- [ ] Com 2 apps tocando, o card alterna para o que está tocando
- [ ] Sem permissão: card explicativo com botão de ativação aparece
- [ ] Sem nenhum app tocando: card "Nenhuma mídia tocando" (sem crash)
- [ ] Metadados nulos/capa gigante não causam crash nem OOM

### GPS / Mapa / Navegação
- _(preencher nas etapas correspondentes)_

### Estabilidade
- [ ] Sem crash no arranque (logcat limpo: `adb logcat | grep -i carlauncher`)
