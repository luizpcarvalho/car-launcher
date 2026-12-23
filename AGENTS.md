# AGENTS.md — regras de trabalho do agente

> Espelho da seção 4 do plano de desenvolvimento. Leia
> `docs/specs/task-car-launcher.md` (seções 1–5) antes de qualquer etapa.
> Recuperação de contexto: leia `docs/historico-sessoes.md` no início da
> sessão e acrescente a entrada da sessão ao final (mais recente primeiro).

1. **Verifique, não invente.** Antes de usar API/biblioteca, leia a doc da
   versão usada. Se não confirmar um nome/parâmetro, registre em `docs/adr/`
   e escolha a abordagem mais segura.
2. **Passos pequenos.** Um commit por tarefa, Conventional Commits
   (`feat:`, `fix:`, `test:`, `docs:`, `chore:`). Etapa concluída → tag `etapa-N`.
3. **Teste antes de declarar pronto.** `./gradlew build`, lint, detekt, ktlint
   e testes ao fim de cada tarefa. Cole resumo no relatório da etapa.
4. **Sem rede em runtime**, exceto a variante `online` (clima). Proibido
   analytics, anúncios, Firebase Analytics, Crashlytics ou similares —
   `verifyNoTelemetry` falha o build se surgirem.
5. **Nunca fixe caminhos de arquivo.** Use `Context.getExternalFilesDir(null)`.
6. **Lógica pura fora do Android** (`core:model`, `core:common` são JVM puro,
   testáveis em segundos).
7. **Strings de UI em `strings.xml` (pt-BR)**. Identificadores em inglês.
   Documentação em pt-BR.
8. **Bloqueado por mais de 2 tentativas** → `docs/BLOQUEIOS.md` e siga para
   tarefa independente.
9. **Tudo que exige o carro/unidade (🧑)** vira item em
   `docs/testes-no-carro.md` com passos claros. Não declarar validado o que só
   foi testado em emulador.
10. **O launcher nunca pode travar a unidade.** Mudanças em ciclo de vida,
    Activity HOME ou serviços exigem teste de recuperação.
11. **Licenças:** tela "Sobre" deve citar OSM (ODbL), Organic Maps e
   fontes/modelos de voz embarcados (sherpa-onnx, piper-phonemize, Piper
   pt-BR e eSpeak NG), cada um com sua licença.
12. **Segurança ao dirigir:** alvos de toque ≥ 56 dp e alto contraste.
13. **Decisões em ADR curto** (`docs/adr/NNNN-titulo.md`).
14. **Baseline Profile é snapshot do código**: regenerar com
    `./gradlew :app:generate<Variante>ReleaseBaselineProfile` após
    refactors que toquem os caminhos quentes — ver `docs/baseline-profile.md`.

## Verificação rápida

```sh
./gradlew build            # tudo
./gradlew ktlintCheck      # formatação
./gradlew detekt           # análise estática
./gradlew koverHtmlReport  # cobertura (abrir build/reports/kover/html/index.html)
```
