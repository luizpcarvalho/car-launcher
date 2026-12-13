# Plano: centralizar favoritos e exibir ícones na barra inferior

**Gerado:** 12/12/2026  
**Complexidade estimada:** baixa

## Visão geral

Ajustar a barra inferior para que o grupo de até quatro apps favoritos fique centralizado horizontalmente entre os limites da tela, independentemente da largura diferente dos grupos de status e de navegação. Aplicar ao grupo um retângulo de fundo cinza `#9EA1BB`, com bordas arredondadas, ajustado ao conteúdo sem ultrapassar os limites da barra. Substituir as letras atuais pelos ícones reais dos apps, reutilizando o carregamento e o cache já usados pela grade.

## Pré-requisitos

- Preservar os indicadores de conectividade e GPS à esquerda, e os atalhos de mapa e configurações à direita.
- Remover da barra inferior os controles visuais de volume; não alterar o controle de volume do sistema nem os comandos do volante.
- Manter o limite atual de quatro favoritos e o fluxo existente para adicionar e abrir apps.
- Usar os identificadores e modelos existentes de `LauncherApp`; não alterar persistência dos favoritos.

## Sprint 1: Dock de favoritos centralizado e destacado

**Objetivo:** apresentar cada favorito com seu ícone real dentro de um fundo cinza arredondado e em um grupo centralizado, sem sobrepor os controles laterais.

**Demo/validação:** abrir a HOME com zero, um e quatro favoritos; confirmar alinhamento central, cor e cantos do fundo, encaixe do grupo no fundo, ícones corretos e acesso aos controles laterais.

### Tarefa 1.1: Reorganizar a composição da barra em três regiões

- **Local:** `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/StatusBar.kt`
- **Descrição:** separar a barra em grupo inicial de status, grupo central de favoritos e grupo final de ações. Centralizar os favoritos em relação à largura total disponível, não em relação ao espaço restante entre grupos de larguras diferentes. Preservar o botão `+` e seu diálogo no grupo central quando ainda houver espaço para favoritos.
- **Dependências:** nenhuma.
- **Critérios de aceite:**
  - O centro geométrico do grupo de favoritos coincide com o centro horizontal da barra.
  - Indicadores e atalhos mantêm as posições laterais atuais.
  - Com quatro favoritos, nenhum item central cobre os controles laterais nas larguras landscape de 1024×600 e 1280×720.
  - Sem favoritos, o botão `+` continua disponível e centralizado.
- **Validação:** teste de UI Compose para posições/alinhamento com estados vazios e preenchidos; conferir manualmente nos dois perfis landscape.

### Tarefa 1.2: Aplicar o fundo arredondado ao grupo de favoritos

- **Local:** `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/StatusBar.kt`
- **Descrição:** desenhar atrás dos itens favoritos um retângulo com cor `#9EA1BB` e bordas arredondadas. Ajustar largura e altura pelo tamanho dos ícones, alvos de toque e espaçamento do grupo, com padding visual; limitar explicitamente suas dimensões à área da barra inferior. O botão `+` permanece separado do fundo dos favoritos.
- **Dependências:** Tarefa 1.1.
- **Critérios de aceite:**
  - O fundo usa exatamente `#9EA1BB` e cantos arredondados.
  - O fundo envolve todos os favoritos com margem interna visível, sem sobrar uma área excessiva.
  - A largura e altura do fundo nunca ultrapassam a largura e altura disponíveis da barra.
  - Com zero favoritos, o fundo não aparece; o botão `+` continua acessível.
- **Validação:** teste de UI para tamanho, cor, forma e presença/ausência do fundo; conferir com um e quatro favoritos nas duas larguras landscape.

### Tarefa 1.3: Renderizar o ícone de cada app favorito

- **Local:** `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/StatusBar.kt`, `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/LauncherViewModel.kt`
- **Descrição:** carregar o ícone por `LauncherViewModel.iconFor(app)`, reutilizando o cache de `LauncherRepository` e o padrão assíncrono de `produceState` usado pela grade. Converter/desenhar o drawable no tamanho de exibição, apresentar placeholder enquanto carrega e fallback acessível se o pacote não fornecer ícone. Definir descrição de conteúdo com o nome do app.
- **Dependências:** Tarefa 1.2.
- **Critérios de aceite:**
  - Cada favorito mostra o ícone correspondente ao pacote; nenhuma letra inicial permanece como representação normal.
  - Carregamento dos ícones não faz I/O na main thread nem decodifica bitmaps em resolução integral.
  - Falha ao resolver um ícone não quebra a barra nem impede abrir o favorito.
  - Toque no ícone continua abrindo o app correto.
- **Validação:** teste de UI com apps favoritos distintos, incluindo estado de carregamento/fallback; verificar acessibilidade e abertura dos apps no emulador.

### Tarefa 1.4: Remover os controles de volume da barra inferior

- **Local:** `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/StatusBar.kt`
- **Descrição:** remover os botões de aumentar/diminuir volume da composição e as funções/imports usados exclusivamente por eles. Manter os indicadores de conectividade/GPS, atalhos de mapa/configurações e o controle de volume do sistema fora desta barra.
- **Dependências:** Tarefa 1.1.
- **Critérios de aceite:**
  - A barra inferior não mostra os botões de aumentar/diminuir volume.
  - Os ícones de Wi-Fi, Bluetooth quando disponível e GPS continuam funcionando.
  - Mapa, configurações e favoritos mantêm suas ações.
  - A remoção não intercepta nem altera comandos de volume do sistema ou do volante.
- **Validação:** teste de UI que confirma ausência dos controles de volume e presença dos demais itens; conferir visualmente a distribuição dos grupos na HOME.

## Estratégia de testes

- Testes de UI para alinhamento geométrico, quantidade variável de favoritos, dimensões/forma/cor do fundo, ausência dos controles de volume e ausência de sobreposição com controles laterais.
- Teste do fluxo de renderização para confirmar ícone associado ao app correto e fallback quando não houver drawable.
- Build, lint, ktlint, detekt e testes da feature launcher.
- Conferência manual em landscape 1024×600 e 1280×720; validação física na TS18 fica registrada em `docs/testes-no-carro.md` se necessária.

## Riscos e cuidados

- Centralizar com uma `Row` simples e espaçadores pode deslocar o dock quando os grupos laterais têm larguras diferentes. Usar uma região central alinhada ao centro da barra e testar colisões.
- Ao remover os controles de volume, manter a largura do grupo esquerdo baseada apenas nos indicadores restantes e confirmar que o dock continua centralizado em relação à barra inteira.
- O fundo pode ultrapassar a barra em telas estreitas se usar tamanho fixo. Dimensioná-lo a partir dos itens e limitar a largura à área disponível.
- Acessibilidade de layout estreito: os quatro alvos dos favoritos devem continuar com tamanho de toque adequado; validar que os controles laterais não ficam encobertos.
- Ícones adaptativos podem ter drawables grandes; converter para o tamanho exibido, seguindo a grade existente.

## Rollback

Reverter o commit da tarefa restaura a disposição e as letras atuais; não há migração de dados nem mudanças no formato dos favoritos.
