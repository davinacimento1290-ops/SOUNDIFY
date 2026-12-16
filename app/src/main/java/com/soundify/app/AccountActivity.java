package com.soundify.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AccountActivity extends Activity {
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private EditText usernameInput, passwordInput;
    private TextView heading, hint;
    private Button action, switchMode;
    private boolean creating;
    private boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(26), dp(28), dp(26), dp(28));
        root.setBackgroundColor(0xFF08090B);

        TextView logo = text("S O U N D I F Y", 29, 0xFFF2D68A, true);
        logo.setGravity(Gravity.CENTER);
        root.addView(logo, params(-1, dp(64)));

        heading = text("", 22, Color.WHITE, true);
        heading.setGravity(Gravity.CENTER);
        root.addView(heading, params(-1, dp(48)));

        hint = text("", 13, 0xFFAAA39A, false);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint, params(-1, dp(54)));

        usernameInput = input("Nome de usuário", false);
        root.addView(usernameInput, params(-1, dp(54)));
        passwordInput = input("Senha", true);
        LinearLayout.LayoutParams pass = params(-1, dp(54)); pass.topMargin = dp(10);
        root.addView(passwordInput, pass);

        action = new Button(this);
        action.setOnClickListener(v -> submit());
        LinearLayout.LayoutParams actionParams = params(-1, dp(54)); actionParams.topMargin = dp(18);
        root.addView(action, actionParams);

        switchMode = new Button(this);
        switchMode.setOnClickListener(v -> { creating = !creating; updateMode(); });
        root.addView(switchMode, params(-1, dp(48)));

        TextView rules = text("Nome: 3 a 20 caracteres (letras, números ou _). Senha: 10 a 128 caracteres. Não compartilhe sua senha.", 12, 0xFF858078, false);
        rules.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rp = params(-1, dp(66)); rp.topMargin = dp(12);
        root.addView(rules, rp);
        setContentView(root);
        updateMode();
    }

    private EditText input(String label, boolean password) {
        EditText field = new EditText(this);
        field.setSingleLine(true); field.setTextSize(15);
        field.setTextColor(Color.WHITE); field.setHintTextColor(0xFF858078);
        field.setHint(label); field.setPadding(dp(14), 0, dp(14), 0);
        field.setBackground(shape(0xFF151719, 0xFF66532D, 12));
        field.setInputType(password
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        return field;
    }

    private void updateMode() {
        heading.setText(creating ? "Criar sua conta" : "Entrar na sua conta");
        hint.setText(creating ? "Crie um perfil para acessar sua biblioteca." : "Entre com seu nome de usuário e senha.");
        action.setText(creating ? "CRIAR CONTA" : "ENTRAR");
        switchMode.setText(creating ? "Já tenho uma conta · Entrar" : "Ainda não tenho conta · Criar");
        action.setEnabled(!busy);
        switchMode.setEnabled(!busy);
    }

    private void submit() {
        if (busy) return;
        String username = usernameInput.getText().toString().trim().toLowerCase(Locale.ROOT);
        String password = passwordInput.getText().toString();
        if (!username.matches("[a-z0-9_]{3,20}")) {
            usernameInput.setError("Use 3 a 20 letras, números ou _.");
            return;
        }
        if (password.length() < 10 || password.length() > 128) {
            passwordInput.setError("A senha deve ter de 10 a 128 caracteres.");
            return;
        }
        busy = true; updateMode();
        action.setText("CONECTANDO...");
        final String endpoint = creating ? "/auth/register" : "/auth/login";
        network.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String base = BuildConfig.SOUNDIFY_API_BASE_URL;
                if (base == null || base.trim().isEmpty())
                    throw new IllegalStateException("Endereço da API não configurado no aplicativo.");
                URL url = new URL(base.replaceAll("/+$", "") + endpoint);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(15000); connection.setReadTimeout(20000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                JSONObject payload = new JSONObject();
                payload.put("username", username); payload.put("password", password);
                byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
                int code = connection.getResponseCode();
                String body = readAll(code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream());
                JSONObject response = new JSONObject(body);
                if (code < 200 || code >= 300)
                    throw new IllegalStateException(response.optString("detail", "Não foi possível autenticar."));
                String token = response.optString("access_token", "");
                if (token.isEmpty()) throw new IllegalStateException("O servidor não retornou uma sessão válida.");
                SessionStore.saveToken(getApplicationContext(), token);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, creating ? "Conta criada com sucesso." : "Login realizado.", Toast.LENGTH_SHORT).show();
                    Intent home = new Intent(this, MainActivity.class);
                    home.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(home); finish();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, error.getMessage() == null ? "Falha de conexão com o servidor." : error.getMessage(), Toast.LENGTH_LONG).show();
                    busy = false; updateMode();
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private String readAll(InputStream input) throws Exception {
        if (input == null) return "{}";
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return out.toString("UTF-8");
        }
    }
    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); d.setStroke(dp(1), stroke); return d;
    }
    private LinearLayout.LayoutParams params(int width, int height) { return new LinearLayout.LayoutParams(width, height); }
    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onDestroy() {
        network.shutdownNow();
        super.onDestroy();
    }
}
