package br.com.livestudioept.controle;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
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

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

import org.json.JSONObject;

import java.io.BufferedReader;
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

    // Manifesto de atualizacao (mesmo padrao dos programas Windows):
    // {"versao":"1.0.1","url":"https://.../LiveStudioEPTControle.apk"}
    // Troque aqui se o repositorio mudar.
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
    private SharedPreferences prefs;
    private TextView aviso;
    private EditText campoEmail;
    private EditText campoCodigo;
    private boolean atualizacaoVerificada = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("pareamento", MODE_PRIVATE);
        if (emailSalvo() != null && codigoSalvo() != null) {
            mostrarControle();
        } else {
            mostrarPareamento();
        }
        verificarAtualizacao();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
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

    private void verificarAtualizacao() {
        if (atualizacaoVerificada) return;
        atualizacaoVerificada = true;
        executor.execute(() -> {
            try {
                JSONObject manifesto = getJson(UPDATE_JSON_URL);
                String versaoNova = manifesto.optString("versao", "");
                String urlApk = manifesto.optString("url", "");
                if (!versaoNova.isEmpty() && !urlApk.isEmpty()
                        && versaoMaior(versaoNova, versaoAtual())) {
                    runOnUiThread(() -> new AlertDialog.Builder(this)
                            .setTitle("Nova versão disponível")
                            .setMessage("Versão " + versaoNova + " do Live Studio EPT Controle. "
                                    + "Baixar e instalar agora?")
                            .setPositiveButton("Baixar", (dialogo, qual) ->
                                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(urlApk))))
                            .setNegativeButton("Depois", null)
                            .show());
                }
            } catch (Exception ignorado) {
                // Sem internet ou manifesto ainda nao publicado: segue normal.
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
