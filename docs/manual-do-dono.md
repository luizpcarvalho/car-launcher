# Manual do dono — Car Launcher

Guia de uso diário da unidade com o Car Launcher instalado.
Para itens marcados com 🧑, o procedimento precisa ser feito por uma
pessoa com acesso físico à unidade.

## 1. Instalação (primeira vez)

Pré-requisitos: um PC com `adb` (Android platform-tools) e a unidade
com depuração USB ativada e conectada.

```sh
./tools/install.sh --with-maps
```

O script (idempotente — pode rodar de novo sem medo):

1. Compila o APK release da variante **offline** (sem `INTERNET`);
2. Instala/atualiza com `adb install -r` (dados preservados);
3. Concede as permissões de localização, notificações e Bluetooth;
4. Habilita o listener de notificações usado pelo controle de mídia;
5. Define o app como launcher padrão (role HOME);
6. Com `--with-maps`, copia o pacote de mapas (~10 GB) para
   `/sdcard/Android/data/app.carlauncher/files/maps/brasil/`.

Na primeira abertura, se a unidade perguntar qual launcher usar,
escolha **Car Launcher** e marque "sempre".

> **Assinatura:** o APK release só sai assinado se existir
> `keystore.properties` na raiz do projeto (ver §3). Sem ele o Gradle
> gera `*-unsigned.apk` e o script avisa. Para atualização futura o
> APK precisa ser assinado com o **mesmo** keystore da instalação
> anterior — senão o Android recusa a instalação.

## 2. Uso diário

- **HOME** abre o dashboard; a grade de apps fica na mesma tela.
- **Mapa** (ícone na barra de status): mapa offline + busca + rotas.
- **Busca**: destinos por nome/endereço; "Ir" planeja a rota.
- **Navegação**: iniciada pelo planejamento de rota; voz em pt-BR,
  retomada após desligar a ignição.
- **Configurações** (engrenagem): aparência, unidades, ícones,
  papel de parede, roteamento, viagens gravadas (GPX) e backup.
- **Sobre** (fim de Configurações): versão, data do pacote de mapas
  e licenças.

## 3. Keystore de assinatura (backup obrigatório)

O keystore **não** fica no repositório. Modelo de `keystore.properties`
na raiz (arquivo ignorado pelo git):

```properties
storeFile=/caminho/fora/do/repo/car-launcher.jks
storePassword=...
keyAlias=car-launcher
keyPassword=...
```

- Guarde uma cópia do `.jks` **fora do PC** (pendrive, cofre) — sem ele
  nenhuma atualização futura instala.
- Perder o keystore = ter que desinstalar o app (e perder ajustes) e
  reinstalar como app novo.

## 4. Atualizar o app

```sh
./tools/install.sh          # build + instala, dados preservados
```

Se a versão nova tiver `versionCode` maior, o Android aceita a
atualização por cima. Se falhar com `INSTALL_FAILED_UPDATE_INCOMPATIBLE`,
o APK foi assinado com keystore diferente — reinstale do zero ou use o
APK antigo.

## 5. Atualizar o pacote de mapas

1. Gere um novo pacote com `tools/data-pipeline` (`make pack`);
2. Copie para a unidade:

```sh
./tools/data-pipeline/install_to_device.sh
# ou via ./tools/install.sh --with-maps
```

3. Abra o app → Configurações → Mapas: o app verifica os checksums
   SHA-256 do `manifest.json`. Se aparecer "pacote corrompido", apague
   a pasta `maps/brasil` no armazenamento do app e reinstale.

## 6. Recuperar o launcher original

O launcher de fábrica nunca é desinstalado — o Car Launcher apenas se
registra como HOME. Para voltar:

- **Pela unidade:** Configurações do sistema → Apps → app padrão →
  Launcher → escolher o launcher original; ou
- **Por adb:**

```sh
adb shell cmd package clear-package-preferred-activities app.carlauncher
adb shell cmd role remove-role-holder android.app.role.HOME app.carlauncher
```

- **Desinstalar o Car Launcher** (Configurações → Apps → Car Launcher →
  Desinstalar) também devolve o HOME automaticamente.

## 7. Exportar logs (para diagnóstico)

O app grava um log local de crashes em
`Arquivos do app → files/crash-log.txt` (rotação automática, ~256 KB).

Para copiar para o PC:

```sh
adb pull /sdcard/Android/data/app.carlauncher/files/crash-log.txt .
```

Se o app estiver em **modo de segurança** (tela vermelha após crashes
repetidos), o log explica o motivo — envie o arquivo ao responsável.

## 8. Problemas comuns

| Sintoma | Provável causa | Ação |
|---|---|---|
| Mapa em branco | pacote de mapas ausente/corrompido | Configurações → Mapas → verificar; reinstalar pacote |
| Busca sem resultados | `places.db` ausente no pacote | reinstalar pacote de mapas |
| Navegação não inicia | pacote Valhalla ausente ou corrompido | idem; verificar espaço em disco |
| Sem controle de mídia | listener de notificações desligado | Ajustes do sistema → Acesso a notificações → Car Launcher |
| Sem voz de navegação | voz pt-BR não instalada | Ajustes → Texto para fala → instalar "Português (Brasil)" |
| Teclado de busca não aparece | modo passageiro ativo ou >10 km/h | desligar em Configurações → Busca |
| Ícones não mudaram | pacote de ícones sem `appfilter.xml` ou fallback | manter "Ícones originais" |
| App fecha e volta à tela de segurança | crash repetido | ler `crash-log.txt`, reportar |
| Após atualizar, nada muda | `versionCode` não subiu ou instalação falhou | conferir Sobre → versão |

## 9. Checklist de campo (🧑)

- [ ] Duas semanas de uso diário sem crash (`crash-log.txt` limpo)
- [ ] Navegação real em cidade, rodovia e estrada de terra
- [ ] Retomada de navegação após desligar/ligar a ignição
- [ ] Consumo com carro desligado ≈ 0 (verificar dumpsys se possível)
- [ ] Atualização de mapas executada ao menos uma vez com sucesso
