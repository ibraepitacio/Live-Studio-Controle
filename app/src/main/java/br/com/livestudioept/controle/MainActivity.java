package br.com.livestudioept.controle;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.lifecycle.Lifecycle;

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live Studio EPT Controle: controla a live do Live Studio EPT Pro
 * (computador Windows) pelo celular.
 *
 * Pareamento: escaneia o QR Code que o programa mostra na tela
 * (URL do servidor com ?email=...&codigo=...) ou digita e-mail + codigo.
 * Comandos: GET no servidor (Google Apps Script) com acao=enviar.
 */
public class MainActivity extends AppCompatActivity {

    // Servidor do Live Studio EPT Pro (Google Apps Script).
    private static final String SERVIDOR_URL =
            "https://script.google.com/macros/s/AKfycbzM_sAKjP5M-GvDY7_Yf50U6u6wBJVCIyXgyAH3k16OakPR6sKzaq0fv7KgcoNxAMupKQ/exec";

    // Manifesto de atualizacao da release mais recente:
    // {"versao":"1.0.2","versionCode":5,"url":"https://.../LiveStudioEPTControle.apk"}
    // Ao abrir, o app confere sozinho, baixa o APK para o cache interno e
    // abre o instalador do Android por cima (sem navegador nem arquivo
    // solto; so a confirmacao do sistema e, na primeira vez, a permissao
    // de instalar aplicativos). Troque aqui se o repositorio mudar.
    private static final String UPDATE_JSON_URL =
            "https://github.com/ibraepitacio/Live-Studio-Controle/releases/latest/download/update.json";

    // Versao instalada: lida do proprio APK (versionName do build.gradle).
    private String versaoAtual() {
        try {
            String nome = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return nome == null ? "0.0.0" : nome;
        } catch (Exception e) {
            return "0.0.0";
        }
    }
    private static final int PEDIDO_CAMERA = 10;

    private static final int COR_FUNDO = 0xFF10131A;
    private static final int COR_CARTAO = 0xFF171D29;
    private static final int COR_AZUL = 0xFF1F6FEB;
    private static final int COR_VERDE = 0xFF1A7F37;
    private static final int COR_VERMELHO = 0xFFB42318;
    private static final int COR_TEXTO = 0xFFEEEEEE;
    private static final int COR_TEXTO_FRACO = 0xFF9AA4B2;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    // Fila separada: o download da atualizacao nao pode travar os comandos da live.
    private final ExecutorService executorAtualizacao = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private TextView aviso;
    private EditText campoEmail;
    private EditText campoCodigo;
    private boolean atualizacaoVerificada = false;
    private boolean instalacaoAtualizacaoLancada = false;
    private boolean aguardandoPermissaoInstalacao = false;
    private boolean aguardandoPrimeiroPlanoAtualizacao = false;
    private File apkAtualizacaoPendente;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("pareamento", MODE_PRIVATE);
        parearPeloLink(getIntent());
        if (emailSalvo() != null && codigoSalvo() != null) {
            mostrarControle();
        } else {
            mostrarPareamento();
        }
        verificarAtualizacao();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (parearPeloLink(intent)) mostrarControle();
    }

    // Link da pagina do QR (depois de baixar/instalar): abre ja pareado.
    private boolean parearPeloLink(Intent intent) {
        if (intent == null || intent.getData() == null) return false;
        String[] par = extrairPareamento(intent.getData().toString());
        if (par[0] == null || par[1] == null || !par[0].contains("@")) return false;
        salvarPareamento(par[0], par[1]);
        return true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Voltou da tela de permissao de instalacao: se liberou, a
        // atualizacao ja baixada continua sozinha. Se nao liberou, nao
        // insiste nesta abertura (tenta de novo na proxima).
        if (aguardandoPermissaoInstalacao) {
            aguardandoPermissaoInstalacao = false;
            if (apkAtualizacaoPendente != null && podeInstalarAtualizacao()) {
                instalarAtualizacao(apkAtualizacaoPendente);
            }
            return;
        }
        // Download terminou com o app em segundo plano: so abre o
        // instalador quando o usuario voltar para o app.
        if (aguardandoPrimeiroPlanoAtualizacao) {
            aguardandoPrimeiroPlanoAtualizacao = false;
            if (apkAtualizacaoPendente != null) {
                prepararInstalacaoAtualizacao(apkAtualizacaoPendente);
            }
        }
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        executorAtualizacao.shutdownNow();
        super.onDestroy();
    }

    // ---------- Telas ----------

    private void mostrarPareamento() {
        LinearLayout raiz = colunaBase();
        raiz.addView(titulo("Live Studio EPT Controle"));
        raiz.addView(subtitulo("Controle a live do computador pelo celular.\n"
                + "No programa do computador, abra \"Controle pelo celular\" e escaneie o QR Code."));

        Button escanear = botao("Escanear QR Code do computador", COR_AZUL);
        escanear.setOnClickListener(v -> pedirCameraEEscanear());
        raiz.addView(escanear, margens(0, 18, 0, 6));

        raiz.addView(subtitulo("Ou digite na mão:"));
        campoEmail = campo("E-mail do programa", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        campoCodigo = campo("Código do computador (6 dígitos)", InputType.TYPE_CLASS_NUMBER);
        if (emailSalvo() != null) campoEmail.setText(emailSalvo());
        raiz.addView(campoEmail, margens(0, 8, 0, 0));
        raiz.addView(campoCodigo, margens(0, 8, 0, 0));

        Button conectar = botao("Salvar e conectar", COR_VERDE);
        conectar.setOnClickListener(v -> {
            String email = campoEmail.getText().toString().trim();
            String codigo = campoCodigo.getText().toString().trim();
            if (!email.contains("@") || codigo.isEmpty()) {
                mostrarAviso("Confira o e-mail e o código.", true);
                return;
            }
            salvarPareamento(email, codigo);
            mostrarControle();
        });
        raiz.addView(conectar, margens(0, 14, 0, 0));

        aviso = textoAviso();
        raiz.addView(aviso, margens(0, 14, 0, 0));
        setContentView(rolagem(raiz));
    }

    private void mostrarControle() {
        LinearLayout raiz = colunaBase();
        raiz.addView(titulo("Controle da live"));
        raiz.addView(subtitulo("Computador: " + emailSalvo()));

        // Cenas 1 a 6 (o servidor usa 0 a 5).
        for (int linha = 0; linha < 2; linha++) {
            LinearLayout fileira = new LinearLayout(this);
            fileira.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 3; col++) {
                int cena = linha * 3 + col;
                Button b = botao("Cena " + (cena + 1), COR_AZUL);
                b.setOnClickListener(v -> enviarComando("cena", cena));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                fileira.addView(b, lp);
            }
            raiz.addView(fileira, margens(0, linha == 0 ? 18 : 0, 0, 0));
        }

        Button iniciar = botao("▶  Iniciar live", COR_VERDE);
        iniciar.setTextSize(19);
        iniciar.setOnClickListener(v -> enviarComando("iniciar", 0));
        raiz.addView(iniciar, margens(0, 18, 0, 0));

        Button parar = botao("■  Parar live", COR_VERMELHO);
        parar.setTextSize(19);
        parar.setOnClickListener(v -> enviarComando("parar", 0));
        raiz.addView(parar, margens(0, 10, 0, 0));

        aviso = textoAviso();
        raiz.addView(aviso, margens(0, 16, 0, 0));

        Button trocar = botao("Trocar de computador", COR_CARTAO);
        trocar.setTextColor(COR_TEXTO_FRACO);
        trocar.setOnClickListener(v -> {
            prefs.edit().clear().apply();
            mostrarPareamento();
        });
        raiz.addView(trocar, margens(0, 28, 0, 0));

        setContentView(rolagem(raiz));
    }

    // ---------- QR Code ----------

    private void pedirCameraEEscanear() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            abrirLeitorQr();
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.CAMERA}, PEDIDO_CAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PEDIDO_CAMERA) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                abrirLeitorQr();
            } else {
                mostrarAviso("Sem permissão da câmera não dá para escanear. "
                        + "Você pode digitar o e-mail e o código na mão.", true);
            }
        }
    }

    private void abrirLeitorQr() {
        new IntentIntegrator(this)
                .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
                .setPrompt("Aponte para o QR Code do computador")
                .setBeepEnabled(false)
                .setOrientationLocked(true)
                .initiateScan();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        IntentResult resultado = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (resultado == null) return;
        String conteudo = resultado.getContents();
        if (conteudo == null) {
            mostrarAviso("Leitura cancelada.", true);
            return;
        }
        String[] par = extrairPareamento(conteudo);
        if (par[0] != null && par[1] != null) {
            salvarPareamento(par[0], par[1]);
            mostrarControle();
            mostrarAviso("Pareado com " + par[0] + " ✔", false);
        } else {
            if (par[0] != null && campoEmail != null) campoEmail.setText(par[0]);
            if (par[1] != null && campoCodigo != null) campoCodigo.setText(par[1]);
            mostrarAviso("Não reconheci esse QR Code. Confira se é o QR do "
                    + "\"Controle pelo celular\" do programa, ou digite na mão.", true);
        }
    }

    /**
     * Aceita a URL completa do QR (?email=...&codigo=...) e tambem texto
     * solto contendo e-mail e codigo. Retorna {email, codigo} (pode vir null).
     */
    static String[] extrairPareamento(String texto) {
        String email = null;
        String codigo = null;
        if (texto == null) return new String[]{null, null};
        String bruto = texto.trim();

        try {
            Uri uri = Uri.parse(bruto);
            email = uri.getQueryParameter("email");
            codigo = uri.getQueryParameter("codigo");
        } catch (Exception ignorado) {
            // Segue para a busca no texto.
        }

        String decodificado = bruto;
        try {
            decodificado = URLDecoder.decode(bruto, "UTF-8");
        } catch (Exception ignorado) {
            // Mantem o texto original.
        }

        if (email == null) {
            Matcher m = Pattern.compile("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
                    .matcher(decodificado);
            if (m.find()) email = m.group();
        }
        if (codigo == null) {
            Matcher m = Pattern.compile("(?i)c[oó]digo\\s*[=:]?\\s*([0-9]{4,8})")
                    .matcher(decodificado);
            if (m.find()) codigo = m.group(1);
        }
        if (codigo == null) {
            String semEmail = email != null ? decodificado.replace(email, " ") : decodificado;
            Matcher m = Pattern.compile("\\b[0-9]{6}\\b").matcher(semEmail);
            if (m.find()) codigo = m.group();
        }
        if (email != null) email = email.trim();
        if (codigo != null) codigo = codigo.trim();
        return new String[]{email, codigo};
    }

    // ---------- Envio de comandos ----------

    private void enviarComando(String comando, int cena) {
        String email = emailSalvo();
        String codigo = codigoSalvo();
        if (email == null || codigo == null) {
            mostrarPareamento();
            return;
        }
        mostrarAviso("Enviando...", false);
        executor.execute(() -> {
            try {
                String url = SERVIDOR_URL
                        + "?acao=enviar"
                        + "&email=" + URLEncoder.encode(email, "UTF-8")
                        + "&codigo=" + URLEncoder.encode(codigo, "UTF-8")
                        + "&comando=" + URLEncoder.encode(comando, "UTF-8")
                        + "&cena=" + cena;
                JSONObject resposta = getJson(url);
                if (resposta.optBoolean("ok", false)) {
                    runOnUiThread(() -> mostrarAviso("Comando enviado ✔", false));
                } else {
                    String erro = resposta.optString("erro", "O servidor não aceitou o comando.");
                    runOnUiThread(() -> mostrarAviso(erro, true));
                }
            } catch (Exception e) {
                runOnUiThread(() -> mostrarAviso(
                        "Sem resposta do servidor. Confira a internet do celular e tente de novo.",
                        true));
            }
        });
    }

    private JSONObject getJson(String urlTexto) throws Exception {
        HttpURLConnection conexao = (HttpURLConnection) new URL(urlTexto).openConnection();
        conexao.setConnectTimeout(8000);
        conexao.setReadTimeout(10000);
        conexao.setInstanceFollowRedirects(true); // o Apps Script redireciona o GET
        conexao.setRequestProperty("Accept", "application/json");
        try {
            int status = conexao.getResponseCode();
            InputStream entrada = status >= 200 && status < 400
                    ? conexao.getInputStream() : conexao.getErrorStream();
            StringBuilder corpo = new StringBuilder();
            if (entrada != null) {
                try (BufferedReader leitor = new BufferedReader(
                        new InputStreamReader(entrada, StandardCharsets.UTF_8))) {
                    String linha;
                    while ((linha = leitor.readLine()) != null) corpo.append(linha);
                }
            }
            return new JSONObject(corpo.toString());
        } finally {
            conexao.disconnect();
        }
    }

    // ---------- Atualizacao ----------

    /**
     * Ao abrir: confere o update.json sozinho e, havendo versao maior,
     * baixa e instala internamente, sem pedir toque em "Baixar" e sem
     * abrir navegador/arquivo solto. Qualquer erro (sem internet, manifesto
     * nao publicado, download incompleto) e silencioso: o app segue normal
     * e tenta de novo na proxima abertura.
     */
    private void verificarAtualizacao() {
        if (atualizacaoVerificada) return;
        atualizacaoVerificada = true;
        executorAtualizacao.execute(() -> {
            try {
                JSONObject manifesto = getJson(UPDATE_JSON_URL);
                String versaoNova = primeiroTexto(manifesto, "versao", "versionName");
                String urlApk = primeiroTexto(manifesto, "url", "apkUrl");
                long codigoNovo = manifesto.optLong("versionCode", 0);
                boolean nomeMaior = !versaoNova.isEmpty()
                        && versaoMaior(versaoNova, versaoAtual());
                boolean codigoMaior = codigoNovo > codigoVersaoAtual();
                // Com versionCode no manifesto, ele tambem precisa ser maior
                // (senao o Android recusaria instalar por cima).
                boolean temNova = (nomeMaior || (versaoNova.isEmpty() && codigoMaior))
                        && (codigoNovo == 0 || codigoMaior);
                if (temNova && urlApkValida(urlApk)) {
                    baixarAtualizacao(urlApk, versaoNova);
                }
            } catch (Exception ignorado) {
                // Silencioso: sem internet ou sem release, segue normal.
                limparAvisoAtualizacao();
            }
        });
    }

    private static String primeiroTexto(JSONObject json, String... chaves) {
        for (String chave : chaves) {
            String valor = json.optString(chave, "").trim();
            if (!valor.isEmpty()) return valor;
        }
        return "";
    }

    private long codigoVersaoAtual() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    // So aceita APK https do proprio repositorio no GitHub.
    private static boolean urlApkValida(String urlApk) {
        try {
            URL url = new URL(urlApk);
            return "https".equalsIgnoreCase(url.getProtocol())
                    && "github.com".equalsIgnoreCase(url.getHost());
        } catch (Exception e) {
            return false;
        }
    }

    /** Baixa para o cache interno do app (thread de fundo) e valida o APK. */
    private void baixarAtualizacao(String urlApk, String versaoNova) {
        File parcial = null;
        try {
            mostrarProgressoAtualizacao(versaoNova, -1);
            File pasta = new File(getCacheDir(), "atualizacao");
            if (!pasta.exists() && !pasta.mkdirs()) {
                throw new Exception("sem pasta de cache");
            }
            parcial = new File(pasta, "LiveStudioEPTControle.apk.parcial");
            File destino = new File(pasta, "LiveStudioEPTControle.apk");

            HttpURLConnection conexao = abrirDownloadSeguindo(urlApk);
            long total = conexao.getContentLengthLong();
            long baixado = 0;
            int ultimoPct = -1;
            try (InputStream entrada = conexao.getInputStream();
                 FileOutputStream saida = new FileOutputStream(parcial, false)) {
                byte[] buffer = new byte[16384];
                int lidos;
                while ((lidos = entrada.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new Exception("download interrompido");
                    }
                    saida.write(buffer, 0, lidos);
                    baixado += lidos;
                    if (total > 0) {
                        int pct = (int) Math.min(100, baixado * 100 / total);
                        if (pct != ultimoPct) {
                            ultimoPct = pct;
                            mostrarProgressoAtualizacao(versaoNova, pct);
                        }
                    }
                }
                saida.flush();
            } finally {
                conexao.disconnect();
            }

            if (baixado < 100000 || (total > 0 && baixado != total)
                    || !apkAtualizacaoValido(parcial)) {
                throw new Exception("download incompleto ou APK invalido");
            }
            if (destino.exists() && !destino.delete()) {
                throw new Exception("nao consegui substituir o APK anterior");
            }
            if (!parcial.renameTo(destino)) {
                throw new Exception("nao consegui guardar o APK");
            }
            runOnUiThread(() -> prepararInstalacaoAtualizacao(destino));
        } catch (Exception ignorado) {
            // Silencioso: apaga o parcial e segue usando a versao atual.
            if (parcial != null && parcial.exists()) parcial.delete();
            limparAvisoAtualizacao();
        }
    }

    // O GitHub redireciona o download da release; segue ate o arquivo final,
    // sempre em https.
    private HttpURLConnection abrirDownloadSeguindo(String urlApk) throws Exception {
        String atual = urlApk;
        for (int i = 0; i < 6; i++) {
            URL url = new URL(atual);
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                throw new Exception("download fora de https");
            }
            HttpURLConnection conexao = (HttpURLConnection) url.openConnection();
            conexao.setConnectTimeout(20000);
            conexao.setReadTimeout(60000);
            conexao.setInstanceFollowRedirects(false);
            conexao.setRequestProperty("User-Agent", "LiveStudioEPTControle-Android");
            int status = conexao.getResponseCode();
            if (status == 301 || status == 302 || status == 303
                    || status == 307 || status == 308) {
                String local = conexao.getHeaderField("Location");
                conexao.disconnect();
                if (local == null) throw new Exception("redirecionamento sem destino");
                atual = new URL(url, local).toString();
                continue;
            }
            if (status != 200) {
                conexao.disconnect();
                throw new Exception("servidor respondeu " + status);
            }
            return conexao;
        }
        throw new Exception("redirecionamentos demais");
    }

    // Confere que o arquivo baixado e mesmo este app e mais novo que o
    // instalado; se nao for, nao abre o instalador (evita erro/loop).
    private boolean apkAtualizacaoValido(File apk) {
        try {
            PackageInfo info = getPackageManager()
                    .getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            if (info == null || !getPackageName().equals(info.packageName)) {
                return false;
            }
            long codigo = Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
            return codigo > codigoVersaoAtual();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean podeInstalarAtualizacao() {
        return Build.VERSION.SDK_INT < 26
                || getPackageManager().canRequestPackageInstalls();
    }

    private void prepararInstalacaoAtualizacao(File apk) {
        if (isFinishing() || isDestroyed() || instalacaoAtualizacaoLancada) return;
        apkAtualizacaoPendente = apk;
        if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
            aguardandoPrimeiroPlanoAtualizacao = true;
            return;
        }
        if (podeInstalarAtualizacao()) {
            instalarAtualizacao(apk);
            return;
        }
        // Primeira vez: o Android exige liberar "instalar aplicativos" para
        // este app. Explica uma vez, abre a tela do sistema e, ao voltar
        // com a permissao ligada, o onResume continua sozinho.
        try {
            new AlertDialog.Builder(this)
                    .setTitle("Permissão para atualizar")
                    .setMessage("A versão nova já foi baixada dentro do aplicativo. "
                            + "Para instalar direto, o Android pede uma permissão "
                            + "uma única vez: permitir que o Live Studio EPT "
                            + "Controle instale aplicativos.\n\nToque em Abrir "
                            + "permissão, ligue a chave e volte: a atualização "
                            + "continua sozinha, sem baixar arquivo solto.")
                    .setPositiveButton("Abrir permissão", (dialogo, qual) -> {
                        try {
                            aguardandoPermissaoInstalacao = true;
                            startActivity(new Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception ignorado) {
                            aguardandoPermissaoInstalacao = false;
                            limparAvisoAtualizacao();
                        }
                    })
                    .setNegativeButton("Depois", (dialogo, qual) -> {
                        apkAtualizacaoPendente = null;
                        limparAvisoAtualizacao();
                    })
                    .setOnCancelListener(dialogo -> limparAvisoAtualizacao())
                    .show();
        } catch (Exception ignorado) {
            // Silencioso: tenta de novo na proxima abertura.
            limparAvisoAtualizacao();
        }
    }

    /** Abre o instalador do Android por cima; so resta a confirmacao dele. */
    private void instalarAtualizacao(File apk) {
        if (isFinishing() || isDestroyed() || instalacaoAtualizacaoLancada) return;
        try {
            Uri uri = FileProvider.getUriForFile(this,
                    getPackageName() + ".fileprovider", apk);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            instalacaoAtualizacaoLancada = true;
            startActivity(intent);
        } catch (Exception ignorado) {
            instalacaoAtualizacaoLancada = false;
            limparAvisoAtualizacao();
        }
    }

    private void mostrarProgressoAtualizacao(String versaoNova, int pct) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            String rotulo = versaoNova == null || versaoNova.isEmpty()
                    ? "" : " " + versaoNova;
            mostrarAviso(pct >= 0
                    ? "Baixando atualização" + rotulo + "... " + pct + "%"
                    : "Baixando atualização" + rotulo + "...", false);
        });
    }

    private void limparAvisoAtualizacao() {
        runOnUiThread(() -> {
            if (aviso != null && aviso.getText() != null
                    && aviso.getText().toString().startsWith("Baixando atualização")) {
                aviso.setText("");
            }
        });
    }

    static boolean versaoMaior(String nova, String atual) {
        String[] a = nova.trim().split("\\.");
        String[] b = atual.trim().split("\\.");
        int total = Math.max(a.length, b.length);
        for (int i = 0; i < total; i++) {
            int na = i < a.length ? numeroOuZero(a[i]) : 0;
            int nb = i < b.length ? numeroOuZero(b[i]) : 0;
            if (na != nb) return na > nb;
        }
        return false;
    }

    private static int numeroOuZero(String texto) {
        try {
            return Integer.parseInt(texto.replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------- Pareamento guardado ----------

    private void salvarPareamento(String email, String codigo) {
        prefs.edit().putString("email", email).putString("codigo", codigo).apply();
    }

    private String emailSalvo() {
        String email = prefs.getString("email", null);
        return email == null || email.trim().isEmpty() ? null : email;
    }

    private String codigoSalvo() {
        String codigo = prefs.getString("codigo", null);
        return codigo == null || codigo.trim().isEmpty() ? null : codigo;
    }

    // ---------- Pecas da tela (layout programatico, visual escuro) ----------

    private LinearLayout colunaBase() {
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(COR_FUNDO);
        raiz.setPadding(dp(20), dp(28), dp(20), dp(28));
        return raiz;
    }

    private ScrollView rolagem(LinearLayout raiz) {
        ScrollView rolagem = new ScrollView(this);
        rolagem.setBackgroundColor(COR_FUNDO);
        rolagem.setFillViewport(true);
        rolagem.addView(raiz, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return rolagem;
    }

    private TextView titulo(String texto) {
        TextView t = new TextView(this);
        t.setText(texto);
        t.setTextColor(COR_TEXTO);
        t.setTextSize(24);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView subtitulo(String texto) {
        TextView t = new TextView(this);
        t.setText(texto);
        t.setTextColor(COR_TEXTO_FRACO);
        t.setTextSize(15);
        t.setPadding(0, dp(8), 0, 0);
        return t;
    }

    private TextView textoAviso() {
        TextView t = new TextView(this);
        t.setTextColor(COR_TEXTO);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void mostrarAviso(String texto, boolean erro) {
        if (aviso == null) return;
        aviso.setText(texto);
        aviso.setTextColor(erro ? 0xFFF85149 : 0xFF3FB950);
    }

    private Button botao(String texto, int cor) {
        Button b = new Button(this);
        b.setText(texto);
        b.setTextColor(Color.WHITE);
        b.setTextSize(17);
        b.setAllCaps(false);
        b.setPadding(dp(12), dp(14), dp(12), dp(14));
        GradientDrawable fundo = new GradientDrawable();
        fundo.setColor(cor);
        fundo.setCornerRadius(dp(12));
        b.setBackground(fundo);
        return b;
    }

    private EditText campo(String dica, int tipo) {
        EditText e = new EditText(this);
        e.setHint(dica);
        e.setHintTextColor(COR_TEXTO_FRACO);
        e.setTextColor(COR_TEXTO);
        e.setTextSize(17);
        e.setInputType(tipo);
        e.setSingleLine(true);
        e.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable fundo = new GradientDrawable();
        fundo.setColor(COR_CARTAO);
        fundo.setCornerRadius(dp(12));
        fundo.setStroke(dp(1), 0xFF2A3345);
        e.setBackground(fundo);
        return e;
    }

    private LinearLayout.LayoutParams margens(int esquerda, int topo, int direita, int baixo) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(esquerda), dp(topo), dp(direita), dp(baixo));
        return lp;
    }

    private int dp(int valor) {
        return Math.round(valor * getResources().getDisplayMetrics().density);
    }
}
