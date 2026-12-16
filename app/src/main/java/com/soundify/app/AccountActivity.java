package com.soundify.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AccountActivity extends Activity {
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private EditText usernameInput, passwordInput;
    private TextView heading, hint;
    private Button action, switchMode;
    private boolean creating = false;
    private boolean busy = false;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(26), dp(28), dp(26), dp(28));
        root.setBackgroundColor(0xFF070D19);

        TextView logo = new TextView(this);
        logo.setText("SOUNDIFY");
        logo.setTextColor(0xFF38BDF8);
        logo.setTextSize(30);
        logo.setGravity(Gravity.CENTER);
        logo.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(logo, params(-1, dp(58)));

        heading = new TextView(this);
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(22);
        heading.setGravity(Gravity.CENTER);
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(heading, params(-1, dp(48)));

        hint = new TextView(this);
        hint.setTextColor(0xFFB8C7DA);
        hint.setTextSize(13);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint, params(-1, dp(54)));

        usernameInput = new EditText(this);
        usernameInput.setSingleLine(true);
        usernameInput.setHint("Nome de usuário");
        usernameInput.setTextColor(Color.WHITE);
        usernameInput.setHintTextColor(0xFF8193AA);
        usernameInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        usernameInput.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF38BDF8));
        root.addView(usernameInput, params(-1, dp(56)));

        passwordInput = new EditText(this);
        passwordInput.setSingleLine(true);
        passwordInput.setHint("Senha");
        passwordInput.setTextColor(Color.WHITE);
        passwordInput.setHintTextColor(0xFF8193AA);
        passwordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF38BDF8));
        LinearLayout.LayoutParams passParams = params(-1, dp(56));
        passParams.topMargin = dp(10);
        root.addView(passwordInput, passParams);

        action = new Button(this);
        action.setOnClickListener(v -> submit());
        LinearLayout.LayoutParams actionParams = params(-1, dp(54));
        actionParams.topMargin = dp(18);
        root.addView(action, actionParams);

        switchMode = new Button(this);
        switchMode.setOnClickListener(v -> {
            creating = !creating;
            updateMode();
        });
        root.addView(switchMode, params(-1, dp(48)));

        TextView rules = new TextView(this);
        rules.setText("Use um nome único com 3 a 20 caracteres (letras, números ou _). A senha deve ter pelo menos 10 caracteres. Guarde seus dados para entrar novamente.");
        rules.setTextColor(0xFF8193AA);
        rules.setTextSize(12);
        rules.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rulesParams = params(-1, dp(72));
        rulesParams.topMargin = dp(12);
        root.addView(rules, rulesParams);

        setContentView(root);
        updateMode();
    }

    private void updateMode() {
        heading.setText(creating ? "Criar sua conta" : "Entrar na sua conta");
        hint.setText(creating ? "Crie seu perfil para acessar sua biblioteca em qualquer instalação." : "Entre com seu nome de usuário e senha.");
        action.setText(creating ? "CRIAR CONTA" : "ENTRAR");
        switchMode.setText(creating ? "Já tenho uma conta · Entrar" : "Ainda não tenho conta · Criar");
    }

    private void submit() {
        if (busy) return;
        String username = usernameInput.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        String password = passwordInput.getText().toString();
        if (!username.matches("[a-z0-9_]{3,20}")) {
            usernameInput.setError("Use 3 a 20 letras, números ou _.");
            return;
        }
        if (password.length() < 10 || password.length() > 128) {
            passwordInput.setError("A senha deve ter de 10 a 128 caracteres.");
            return;
        }
        busy = true;
        action.setEnabled(false);
        action.setText("CONECTANDO...");
        final String endpoint = creating ? "/auth/register" : "/auth/login";
        network.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String base = BuildConfig.SOUNDIFY_API_BASE_URL;
                if (base == null || base.trim().isEmpty()) base = "https://soundify-api-production.up.railway.app";
                URL url = new URL(base.replaceAll("/+$", "") + endpoint);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                JSONObject payload = new JSONObject();
                payload.put("username", username);
                payload.put("password", password);
                byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
                int code = connection.getResponseCode();
                InputStream input = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                String body = readAll(input);
                JSONObject response = new JSONObject(body);
                if (code < 200 || code >= 300) {
                    String detail = response.optString("detail", "Não foi possível autenticar.");
                    throw new IllegalStateException(detail);
                }
                String token = response.optString("access_token", "");
                if (token.isEmpty()) throw new IllegalStateException("O servidor não retornou uma sessão válida.");
                SessionStore.saveToken(this, token);
                runOnUiThread(() -> {
                    Toast.makeText(this, creating ? "Conta criada com sucesso!" : "Login realizado!", Toast.LENGTH_SHORT).show();
                    Intent home = new Intent(this, MainActivity.class);
                    home.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(home);
                    finish();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    Toast.makeText(this, error.getMessage() == null ? "Falha de conexão com o servidor." : error.getMessage(), Toast.LENGTH_LONG).show();
                    busy = false;
                    action.setEnabled(true);
                    updateMode();
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private String readAll(InputStream input) throws Exception {
        if (input == null) return "{}";
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return out.toString("UTF-8");
        }
    }

    private LinearLayout.LayoutParams params(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onDestroy() {
        network.shutdownNow();
        super.onDestroy();
    }
}
