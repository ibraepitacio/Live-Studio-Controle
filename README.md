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

## Atualização automática

Ao abrir, o aplicativo consulta o `update.json` da release mais recente deste
repositório. Se houver versão maior que a instalada, ele mostra um aviso com
botão **Baixar** (abre o link do APK novo; a instalação é manual, como a
primeira). A URL do manifesto fica na constante `UPDATE_JSON_URL` em
`app/src/main/java/br/com/livestudioept/controle/MainActivity.java`.

## Como compila e publica

Não precisa de Java/Android SDK no computador de quem publica: a compilação
roda no **GitHub Actions** (`.github/workflows/publicar.yml`), com JDK 17,
Gradle 8.9 instalado pelo `setup-gradle` (o projeto não usa wrapper) e o
Android SDK que já vem no runner `ubuntu-latest`.

- Ao enviar uma **tag** `v*` (ex.: `v1.0.0`), o workflow compila com
  `gradle assembleDebug`, renomeia para `LiveStudioEPTControle.apk`, gera o
  `update.json` com a versão da tag e publica a release com os dois arquivos.
- Também dá para rodar na mão pela aba **Actions** (`workflow_dispatch`),
  informando a tag.
- O APK é o **debug assinado**: instalável direto no celular para teste e uso,
  sem Play Store. Não é um APK de produção assinado com chave própria; se um
  dia for para a loja, será preciso gerar chave de assinatura e usar
  `assembleRelease`.

Detalhes do projeto: Java puro (sem Kotlin), `applicationId`
`br.com.livestudioept.controle`, `minSdk 24`, `targetSdk/compileSdk 34`,
AGP 8.5.2. Leitor de QR: `zxing-android-embedded` 4.3.0 + ZXing core 3.5.3
(tela de câmera pronta, leve, sem CameraX/ML Kit).

## Passos para publicar (agente principal)

Repositório sugerido: **`ibraepitacio/Live-Studio-Controle`** (o mesmo nome
que já está na constante de atualização do aplicativo).

1. Criar o repositório público `ibraepitacio/Live-Studio-Controle` no GitHub.
2. Subir **todo o conteúdo desta pasta** (`live-controle-android/`) para a raiz
   do repositório, incluindo a pasta oculta `.github/`.
3. Antes ou junto, implantar no Google Apps Script a nova rota `acao=enviar`
   do `Codigo.gs` atualizado (pasta `live-studio-pro-servidor/`), publicando
   uma nova versão da implantação — sem isso o aplicativo recebe a página do
   painel em vez de JSON e mostra erro. As rotas antigas não mudam.
4. Criar e enviar a tag **`v1.0.0`** (ou rodar o workflow manualmente pela aba
   Actions com a tag `v1.0.0`).
5. Esperar o workflow terminar e conferir a release `v1.0.0` com
   `LiveStudioEPTControle.apk` e `update.json`.
6. Enviar ao Reginaldo o link direto do APK:
   `https://github.com/ibraepitacio/Live-Studio-Controle/releases/download/v1.0.0/LiveStudioEPTControle.apk`
   avisando do passo de permitir "fonte desconhecida" na instalação.
7. Testar com ele: instalar, escanear o QR Code do Pro, trocar de cena e
   iniciar/parar uma live de teste.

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
