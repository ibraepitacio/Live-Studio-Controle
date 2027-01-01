# Live Studio EPT Controle (Android)

Aplicativo Android para controlar a live do **Live Studio EPT Pro** (programa
do computador Windows) pelo celular: trocar de cena (Cena 1 a 6), iniciar e
parar a live.

## Como usar (parear pelo QR Code)

1. Instale o APK `LiveStudioEPTControle.apk` no celular. Como ele vem de fora
   da Play Store, o Android pode pedir permissão para instalar de "fonte
   desconhecida" — é só permitir para o navegador/arquivos e concluir.
2. No computador, abra o Live Studio EPT Pro e clique em
   **"Controle pelo celular"** para mostrar o QR Code.
3. Abra o aplicativo, toque em **"Escanear QR Code do computador"**, permita o
   uso da câmera e aponte para o QR Code da tela. Pronto: pareou, sem digitar.
4. Se não der para escanear, digite o e-mail do programa e o código de
   6 dígitos na mão e toque em **"Salvar e conectar"**.
5. O pareamento fica guardado: ao reabrir o aplicativo, ele já entra direto
   no controle. Para parear outro computador, use **"Trocar de computador"**.

Os comandos vão para o servidor do Live Studio EPT Pro (Google Apps Script)
na rota `acao=enviar`, e o programa do computador busca os comandos novos a
cada poucos segundos, como já fazia com o controle pelo navegador.

## Atualização automática (interna, a partir da 1.0.2)

Ao abrir, o aplicativo consulta sozinho o `update.json` da release mais
recente deste repositório. Havendo versão maior, ele **baixa o APK para o
cache interno e abre o instalador do Android por cima** — sem navegador, sem
arquivo solto e sem botão "Baixar": só resta a confirmação do próprio
instalador do sistema. Na primeira atualização interna, o Android pode pedir
uma única vez a permissão de "instalar aplicativos" para o Live Studio EPT
Controle; o app explica, abre essa tela e, ao voltar com a chave ligada, a
instalação continua sozinha. Sem internet ou com erro no download, nada é
mostrado: o app segue normal e tenta de novo na próxima abertura.

Antes de instalar, o app confere que o arquivo baixado é mesmo este
aplicativo (`applicationId` igual) e com `versionCode` maior que o instalado.
A URL do manifesto fica na constante `UPDATE_JSON_URL` em
`app/src/main/java/br/com/livestudioept/controle/MainActivity.java`.

**Transição:** quem ainda está na 1.0.1 (ou anterior) recebe esta 1.0.2 pelo
caminho antigo daquela versão (botão Baixar abre o link). É a última vez:
da 1.0.2 em diante, a atualização é interna como descrito acima.

## Como compila e publica

Não precisa de Java/Android SDK no computador de quem publica: a compilação
roda no **GitHub Actions** (`.github/workflows/publicar.yml`), com JDK 17,
Gradle 8.9 instalado pelo `setup-gradle` (o projeto não usa wrapper) e o
Android SDK que já vem no runner `ubuntu-latest`.

- A versão é **fixa no `app/build.gradle`** (`versionCode 5`,
  `versionName '1.0.2'`), não vem da tag: o workflow confere que a tag bate
  com o `versionName` e para se não bater. A cada versão nova, suba os dois
  números no `build.gradle` antes de publicar.
- Ao enviar uma **tag** `v*` (ex.: `v1.0.2`), o workflow compila com
  `gradle assembleDebug`, renomeia para `LiveStudioEPTControle.apk`, gera o
  `update.json` (`versao`, `versionCode` e `url` do APK da tag) e publica a
  release com os dois arquivos.
- Também dá para rodar na mão pela aba **Actions** (`workflow_dispatch`),
  informando a tag.
- O APK é o `assembleDebug` assinado com a **chave fixa** `app/controle.p12`
  (ver seção abaixo): instalável direto no celular e atualizável por cima,
  sem Play Store.

Detalhes do projeto: Java puro (sem Kotlin), `applicationId`
`br.com.livestudioept.controle`, `minSdk 24`, `targetSdk/compileSdk 34`,
AGP 8.5.2. Leitor de QR: `zxing-android-embedded` 4.3.0 + ZXing core 3.5.3
(tela de câmera pronta, leve, sem CameraX/ML Kit).

## Passos para publicar (ordem — 1.0.2)

Repositório: **`ibraepitacio/Live-Studio-Controle`** (o mesmo nome que já
está na constante de atualização do aplicativo).

1. Subir **todo o conteúdo desta pasta** (`live-controle-android/`) para a
   raiz do repositório, incluindo a pasta oculta `.github/` e a chave
   `app/controle.p12` **sem trocar** (mesma assinatura da 1.0.1).
2. Conferir no `app/build.gradle`: `versionCode 5` e `versionName '1.0.2'`
   (fixos; o `versionCode` precisa ser maior que o 4 instalado).
3. Criar e enviar a tag **`v1.0.2`** (ou rodar o workflow manualmente pela
   aba Actions com a tag `v1.0.2`). Não criar a tag antes de subir o código.
4. Esperar o workflow terminar e conferir a release `v1.0.2` como a mais
   recente, com `LiveStudioEPTControle.apk` e `update.json` contendo
   `{"versao":"1.0.2","versionCode":5,"url":".../v1.0.2/LiveStudioEPTControle.apk"}`.
   Só depois disso os celulares enxergam a versão nova ao abrir o app.
5. No celular com a 1.0.1: abrir o app e aceitar a atualização pelo caminho
   antigo dessa versão (última vez com link/arquivo). Da 1.0.2 em diante, a
   atualização baixa e instala por dentro; na primeira vez, liberar a
   permissão de instalar aplicativos quando o app pedir.
6. Testar com ele: abrir o app já na 1.0.2, escanear o QR Code do Pro,
   trocar de cena e iniciar/parar uma live de teste.

## Assinatura fixa do APK (importante)

O APK é assinado sempre com a mesma chave: `app/controle.p12` (PKCS12,
alias `controle`, senha `controle123`), configurada em `signingConfigs.fixa`
no `app/build.gradle` para debug e release.

Motivo: sem chave fixa, o `assembleDebug` no GitHub Actions gera uma chave
debug nova a cada compilação e o Android recusa instalar a versão nova por
cima da antiga ("App não instalado"), quebrando a atualização direta.

A chave fica no repositório do Reginaldo (distribuição direta, sem loja).
**Não trocar nem apagar a chave**, senão os celulares voltam a não aceitar
atualização por cima.
