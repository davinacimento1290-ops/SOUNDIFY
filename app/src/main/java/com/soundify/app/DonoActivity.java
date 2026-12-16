package com.soundify.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.SurfaceView;
import android.widget.Button;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import java.util.HashMap;
import java.util.Map;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class DonoActivity extends Activity {
    private static final int GOLD = 0xFFD6B15C;
    private static final int BG = 0xFF08090B;
    private static final int PICK_MEDIA = 7401;
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private LinearLayout root, list, adminPanel;
    private TextView status, adminStatus;
    private EditText passwordInput;
    private boolean ownerAuthenticated = false;
    private ExoPlayer sharedPlayer;
    private SurfaceView videoSurface;
    private TextView nowPlaying;
    private Button playPause;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        initializeSharedPlayer();
        verifyOwnerSession();
    }

    private String baseUrl() {
        String base = BuildConfig.SOUNDIFY_API_BASE_URL;
        if (base == null || base.trim().isEmpty()) base = "https://soundify-api-production.up.railway.app";
        return base.replaceAll("/+$", "");
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(22), dp(20), dp(16));
        root.setBackgroundColor(BG);

        TextView back = text("‹  VOLTAR", 12, GOLD, true);
        back.setPadding(0, 0, 0, dp(18));
        back.setOnClickListener(v -> finish());
        root.addView(back);

        TextView logo = text("♛  DONO", 28, GOLD, true);
        root.addView(logo);
        TextView subtitle = text("BIBLIOTECA COMPARTILHADA", 10, 0xFFB8B0A0, true);
        LinearLayout.LayoutParams sub = wrap(); sub.topMargin = dp(5); root.addView(subtitle, sub);

        TextView description = text("A biblioteca central do Soundify. O acesso administrativo é separado da sua conta comum.", 13, 0xFF9A9DA4, false);
        LinearLayout.LayoutParams desc = wrap(); desc.topMargin = dp(13); root.addView(description, desc);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, 0, 1);
        scrollLp.topMargin = dp(12);
        root.addView(scroll, scrollLp);

        LinearLayout playbackPanel = new LinearLayout(this);
        playbackPanel.setOrientation(LinearLayout.VERTICAL);
        playbackPanel.setPadding(dp(12), dp(12), dp(12), dp(12));
        playbackPanel.setBackground(shape(0xFF151719, 0xFF66532D, 16));
        content.addView(playbackPanel, wrap());
        nowPlaying = text("Selecione uma faixa da biblioteca compartilhada.", 12, 0xFFAAA39A, false);
        playbackPanel.addView(nowPlaying, wrap());
        videoSurface = new SurfaceView(this);
        videoSurface.setBackgroundColor(Color.BLACK);
        playbackPanel.addView(videoSurface, new LinearLayout.LayoutParams(-1, dp(170)));
        videoSurface.setVisibility(View.GONE);
        playPause = compactButton("PAUSAR");
        playPause.setEnabled(false);
        LinearLayout.LayoutParams pp = wrap(); pp.topMargin = dp(8);
        playbackPanel.addView(playPause, pp);
        playPause.setOnClickListener(v -> {
            if (sharedPlayer == null) return;
            if (sharedPlayer.isPlaying()) sharedPlayer.pause(); else sharedPlayer.play();
        });

        adminPanel = new LinearLayout(this);
        adminPanel.setOrientation(LinearLayout.VERTICAL);
        adminPanel.setPadding(dp(15), dp(15), dp(15), dp(15));
        adminPanel.setBackground(shape(0xFF151719, 0xFF66532D, 16));
        content.addView(adminPanel, wrap());

        TextView adminTitle = text("ACESSO DO ADMINISTRADOR", 13, GOLD, true);
        adminPanel.addView(adminTitle);
        adminStatus = text("Verificando sessão administrativa...", 11, 0xFFAAA39A, false);
        LinearLayout.LayoutParams as = wrap(); as.topMargin = dp(7); adminPanel.addView(adminStatus, as);

        passwordInput = input("Senha DONO", true);
        LinearLayout.LayoutParams pi = wrap(); pi.topMargin = dp(13); adminPanel.addView(passwordInput, pi);

        Button login = button("ENTRAR COMO DONO");
        LinearLayout.LayoutParams li = wrap(); li.topMargin = dp(12); adminPanel.addView(login, li);
        login.setOnClickListener(v -> loginOwner());

        Button logout = button("SAIR DA CONTA DONO");
        LinearLayout.LayoutParams lo = wrap(); lo.topMargin = dp(8); adminPanel.addView(logout, lo);
        logout.setOnClickListener(v -> {
            SessionStore.clearDonoToken(this);
            ownerAuthenticated = false;
            updateAdminMode();
            loadCatalog();
        });

        Button upload = button("＋  ENVIAR MP3 / MP4");
        LinearLayout.LayoutParams up = wrap(); up.topMargin = dp(10); adminPanel.addView(upload, up);
        upload.setOnClickListener(v -> chooseMedia());

        status = text("Aguardando biblioteca...", 12, GOLD, false);
        LinearLayout.LayoutParams st = wrap(); st.topMargin = dp(18); content.addView(status, st);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listLp = wrap(); listLp.topMargin = dp(10); content.addView(list, listLp);

        Button refresh = button("ATUALIZAR BIBLIOTECA  ↻");
        LinearLayout.LayoutParams rf = wrap(); rf.topMargin = dp(14); content.addView(refresh, rf);
        refresh.setOnClickListener(v -> loadCatalog());

        setContentView(root);
        updateAdminMode();
    }

    private void initializeSharedPlayer() {
        try {
            Map<String, String> headers = new HashMap<>();
            String userToken = SessionStore.getToken(this);
            if (userToken == null || userToken.isEmpty()) throw new IllegalStateException("Entre na conta Soundify para ouvir a biblioteca.");
            headers.put("Authorization", "Bearer " + userToken);
            DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers);
            sharedPlayer = new ExoPlayer.Builder(this)
                    .setMediaSourceFactory(new DefaultMediaSourceFactory(http)).build();
            sharedPlayer.setVideoSurfaceView(videoSurface);
            sharedPlayer.addListener(new Player.Listener() {
                @Override public void onIsPlayingChanged(boolean isPlaying) {
                    if (playPause != null) playPause.setText(isPlaying ? "PAUSAR" : "REPRODUZIR");
                }
                @Override public void onPlaybackStateChanged(int state) {
                    if (state == Player.STATE_READY && playPause != null) playPause.setEnabled(true);
                    if (state == Player.STATE_IDLE && playPause != null) playPause.setEnabled(false);
                }
                @Override public void onPlayerError(androidx.media3.common.PlaybackException error) {
                    if (nowPlaying != null) nowPlaying.setText("Não foi possível reproduzir este arquivo: " + error.getErrorCodeName());
                }
            });
        } catch (Exception error) {
            if (nowPlaying != null) nowPlaying.setText(message(error, "Player compartilhado indisponível."));
        }
    }

    private void playSharedFile(String fileId, String name, String type) {
        if (sharedPlayer == null) {
            initializeSharedPlayer();
            if (sharedPlayer == null) return;
        }
        try {
            boolean video = "MP4".equalsIgnoreCase(type);
            videoSurface.setVisibility(video ? View.VISIBLE : View.GONE);
            if (video) sharedPlayer.setVideoSurfaceView(videoSurface); else sharedPlayer.clearVideoSurface();
            String url = baseUrl() + "/dono/files/" + Uri.encode(fileId) + "/stream";
            MediaItem item = new MediaItem.Builder().setUri(url)
                    .setMimeType(video ? "video/mp4" : "audio/mpeg").build();
            nowPlaying.setText("Reproduzindo: " + name);
            playPause.setEnabled(true);
            sharedPlayer.setMediaItem(item);
            sharedPlayer.prepare();
            sharedPlayer.play();
        } catch (Exception error) {
            nowPlaying.setText(message(error, "Não foi possível iniciar a reprodução."));
        }
    }

    private void verifyOwnerSession() {
        String token = SessionStore.getDonoToken(this);
        if (token == null || token.isEmpty()) {
            ownerAuthenticated = false;
            updateAdminMode();
            loadCatalog();
            return;
        }
        adminStatus.setText("Validando sessão do administrador...");
        network.execute(() -> {
            try {
                JSONObject me = request("GET", "/dono/auth/me", token, null);
                runOnUiThread(() -> {
                    ownerAuthenticated = "owner".equals(me.optString("role"));
                    adminStatus.setText(ownerAuthenticated ? "Administrador autenticado: " + me.optString("email") : "Sessão administrativa inválida.");
                    updateAdminMode();
                    loadCatalog();
                });
            } catch (Exception error) {
                SessionStore.clearDonoToken(this);
                runOnUiThread(() -> {
                    ownerAuthenticated = false;
                    adminStatus.setText("Entre com a conta administrativa DONO.");
                    updateAdminMode();
                    loadCatalog();
                });
            }
        });
    }

    private void updateAdminMode() {
        if (passwordInput == null) return;
        int visibility = ownerAuthenticated ? View.GONE : View.VISIBLE;
        passwordInput.setVisibility(visibility);
        adminPanel.getChildAt(3).setVisibility(visibility);
        adminPanel.getChildAt(4).setVisibility(ownerAuthenticated ? View.VISIBLE : View.GONE);
        adminPanel.getChildAt(5).setVisibility(ownerAuthenticated ? View.VISIBLE : View.GONE);
        if (ownerAuthenticated) passwordInput.setText("");
    }

    private void loginOwner() {
        String password = passwordInput.getText().toString();
        if (password.isEmpty()) {
            Toast.makeText(this, "Informe a senha DONO.", Toast.LENGTH_LONG).show();
            return;
        }
        adminStatus.setText("Autenticando administrador...");
        network.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("password", password);
                JSONObject result = request("POST", "/dono/auth/login", null, body);
                String token = result.optString("access_token", "");
                if (token.isEmpty()) throw new IllegalStateException("O servidor não retornou uma sessão administrativa.");
                SessionStore.saveDonoToken(this, token);
                JSONObject me = request("GET", "/dono/auth/me", token, null);
                runOnUiThread(() -> {
                    ownerAuthenticated = "owner".equals(me.optString("role"));
                    adminStatus.setText(ownerAuthenticated ? "Administrador autenticado: " + me.optString("email") : "Não foi possível validar o administrador.");
                    updateAdminMode();
                    loadCatalog();
                    Toast.makeText(this, "Acesso DONO autenticado.", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception error) {
                runOnUiThread(() -> adminStatus.setText(message(error, "Falha na autenticação administrativa.")));
            }
        });
    }

    private void loadCatalog() {
        status.setText("Sincronizando biblioteca...");
        String token = ownerAuthenticated ? SessionStore.getDonoToken(this) : SessionStore.getToken(this);
        if (token == null || token.isEmpty()) {
            status.setText("Entre na sua conta Soundify para consultar a biblioteca compartilhada.");
            list.removeAllViews();
            return;
        }
        String path = ownerAuthenticated ? "/dono/admin/files" : "/dono/files";
        network.execute(() -> {
            try {
                JSONObject result = request("GET", path, token, null);
                JSONArray items = result.optJSONArray("items");
                runOnUiThread(() -> renderItems(items == null ? new JSONArray() : items));
            } catch (Exception error) {
                runOnUiThread(() -> status.setText(message(error, "Não foi possível carregar a biblioteca.")));
            }
        });
    }

    private void renderItems(JSONArray items) {
        list.removeAllViews();
        status.setText(items.length() + (items.length() == 1 ? " arquivo publicado" : " arquivos publicados"));
        if (items.length() == 0) {
            TextView empty = text("A biblioteca ainda não possui arquivos publicados.", 13, 0xFF9A9DA4, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(25), dp(12), dp(25));
            list.addView(empty);
            return;
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String id = item.optString("id");
            String name = item.optString("name", "Arquivo DONO");
            String type = item.optString("type", "mídia").toUpperCase(java.util.Locale.ROOT);
            long size = item.optLong("size_bytes", 0);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(13), dp(12), dp(13), dp(12));
            card.setBackground(shape(0xFF151719, 0xFF303034, 15));

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView symbol = text("MP4".equals(type) ? "▣" : "♫", 23, GOLD, true);
            symbol.setGravity(Gravity.CENTER);
            row.addView(symbol, new LinearLayout.LayoutParams(dp(40), dp(42)));
            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            details.setPadding(dp(9), 0, 0, 0);
            details.addView(text(name, 13, Color.WHITE, true));
            TextView meta = text(type + "  •  " + formatSize(size), 10, 0xFF9A9DA4, false);
            LinearLayout.LayoutParams mp = wrap(); mp.topMargin = dp(4); details.addView(meta, mp);
            row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(row);
            Button play = compactButton("▶  REPRODUZIR");
            LinearLayout.LayoutParams playLp = wrap(); playLp.topMargin = dp(8);
            card.addView(play, playLp);
            play.setOnClickListener(v -> playSharedFile(id, name, type));

            if (ownerAuthenticated) {
                LinearLayout actions = new LinearLayout(this);
                actions.setGravity(Gravity.END);
                Button rename = compactButton("RENOMEAR");
                Button delete = compactButton("EXCLUIR");
                LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, dp(38)); ap.leftMargin = dp(7);
                actions.addView(rename, ap); actions.addView(delete, ap);
                LinearLayout.LayoutParams actionLp = wrap(); actionLp.topMargin = dp(9); card.addView(actions, actionLp);
                rename.setOnClickListener(v -> renameFile(id, name));
                delete.setOnClickListener(v -> confirmDelete(id, name));
            }
            LinearLayout.LayoutParams cp = wrap(); cp.bottomMargin = dp(9); list.addView(card, cp);
        }
    }

    private void renameFile(String id, String currentName) {
        EditText field = input("Novo nome da faixa", false);
        field.setText(currentName);
        new AlertDialog.Builder(this).setTitle("Renomear arquivo").setView(field)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", (dialog, which) -> {
                    String name = field.getText().toString().trim();
                    if (name.isEmpty()) { Toast.makeText(this, "Digite um nome.", Toast.LENGTH_SHORT).show(); return; }
                    network.execute(() -> {
                        try {
                            JSONObject body = new JSONObject(); body.put("name", name);
                            request("PATCH", "/dono/files/" + id, SessionStore.getDonoToken(this), body);
                            runOnUiThread(() -> { Toast.makeText(this, "Nome atualizado.", Toast.LENGTH_SHORT).show(); loadCatalog(); });
                        } catch (Exception error) { runOnUiThread(() -> Toast.makeText(this, message(error, "Falha ao renomear."), Toast.LENGTH_LONG).show()); }
                    });
                }).show();
    }

    private void confirmDelete(String id, String name) {
        new AlertDialog.Builder(this).setTitle("Excluir da biblioteca?")
                .setMessage("“" + name + "” será removida da biblioteca compartilhada para todos os usuários.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir", (dialog, which) -> network.execute(() -> {
                    try {
                        request("DELETE", "/dono/files/" + id, SessionStore.getDonoToken(this), null);
                        runOnUiThread(() -> { Toast.makeText(this, "Arquivo excluído da biblioteca.", Toast.LENGTH_SHORT).show(); loadCatalog(); });
                    } catch (Exception error) { runOnUiThread(() -> Toast.makeText(this, message(error, "Falha ao excluir."), Toast.LENGTH_LONG).show()); }
                })).show();
    }

    private void chooseMedia() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/mpeg", "video/mp4", "application/octet-stream"});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(intent, PICK_MEDIA);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_MEDIA && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            String filename = displayName(uri);
            String lower = filename.toLowerCase(java.util.Locale.ROOT);
            if (!lower.endsWith(".mp3") && !lower.endsWith(".mp4")) {
                Toast.makeText(this, "Selecione um arquivo MP3 ou MP4.", Toast.LENGTH_LONG).show();
                return;
            }
            uploadMedia(uri, filename);
        }
    }

    private void uploadMedia(Uri uri, String filename) {
        status.setText("Enviando " + filename + " para a biblioteca DONO...");
        String token = SessionStore.getDonoToken(this);
        network.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String boundary = "SoundifyBoundary" + System.currentTimeMillis();
                URL url = new URL(baseUrl() + "/dono/files?name=" + URLEncoder.encode(stripExtension(filename), "UTF-8"));
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(120000);
                connection.setDoOutput(true);
                connection.setChunkedStreamingMode(64 * 1024);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                try (OutputStream out = connection.getOutputStream()) {
                    write(out, "--" + boundary + "\r\n");
                    write(out, "Content-Disposition: form-data; name=\"file\"; filename=\"" + safeHeader(filename) + "\"\r\n");
                    write(out, "Content-Type: " + (filename.toLowerCase(java.util.Locale.ROOT).endsWith(".mp3") ? "audio/mpeg" : "video/mp4") + "\r\n\r\n");
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IllegalStateException("Não foi possível abrir o arquivo selecionado.");
                        byte[] buffer = new byte[64 * 1024]; int count;
                        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                    }
                    write(out, "\r\n--" + boundary + "--\r\n");
                    out.flush();
                }
                int code = connection.getResponseCode();
                String response = readAll(code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream());
                if (code < 200 || code >= 300) throw new IllegalStateException(errorDetail(response, "Falha no envio (HTTP " + code + ")."));
                runOnUiThread(() -> { status.setText("Arquivo publicado na biblioteca compartilhada."); Toast.makeText(this, "Upload concluído.", Toast.LENGTH_SHORT).show(); loadCatalog(); });
            } catch (Exception error) {
                runOnUiThread(() -> status.setText(message(error, "Não foi possível enviar o arquivo.")));
            } finally { if (connection != null) connection.disconnect(); }
        });
    }

    private JSONObject request(String method, String path, String token, JSONObject body) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(baseUrl() + path).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("Accept", "application/json");
            if (token != null && !token.isEmpty()) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = connection.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int code = connection.getResponseCode();
            String response = readAll(code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream());
            if (code < 200 || code >= 300) throw new IllegalStateException(errorDetail(response, "Erro HTTP " + code));
            return new JSONObject(response);
        } finally { if (connection != null) connection.disconnect(); }
    }

    private String errorDetail(String body, String fallback) {
        try { return new JSONObject(body).optString("detail", fallback); } catch (Exception ignored) { return fallback; }
    }
    private String readAll(InputStream input) throws Exception {
        if (input == null) return "{}";
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return out.toString("UTF-8");
        }
    }
    private void write(OutputStream out, String value) throws Exception { out.write(value.getBytes(StandardCharsets.UTF_8)); }
    private String displayName(Uri uri) {
        String result = "arquivo";
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) result = cursor.getString(index);
            }
        } catch (Exception ignored) { }
        return result;
    }
    private String stripExtension(String name) { int dot = name.lastIndexOf('.'); return dot > 0 ? name.substring(0, dot) : name; }
    private String safeHeader(String name) { return name.replace("\\", "_").replace("\"", "_").replace("\r", "_").replace("\n", "_"); }
    private String message(Exception error, String fallback) { return error.getMessage() == null || error.getMessage().trim().isEmpty() ? fallback : error.getMessage(); }
    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
    private EditText input(String hint, boolean password) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setTextSize(14);
        field.setTextColor(Color.WHITE);
        field.setHintTextColor(0xFF858585);
        field.setHint(hint);
        field.setPadding(dp(12), dp(8), dp(12), dp(8));
        field.setBackground(shape(0xFF0C0D0F, 0xFF51462D, 10));
        if (password) field.setInputType(129);
        else if (hint.toLowerCase(java.util.Locale.ROOT).contains("e-mail")) field.setInputType(33);
        return field;
    }
    private Button button(String label) {
        Button b = new Button(this); b.setText(label); b.setTextSize(11); b.setTextColor(0xFF17130B);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD); b.setAllCaps(false); b.setBackground(shape(GOLD, GOLD, 11));
        return b;
    }
    private Button compactButton(String label) {
        Button b = new Button(this); b.setText(label); b.setTextSize(9); b.setTextColor(GOLD);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD); b.setAllCaps(false); b.setPadding(dp(8), 0, dp(8), 0);
        b.setBackground(shape(0xFF22201B, 0xFF66532D, 9)); return b;
    }
    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); d.setStroke(dp(1), stroke); return d;
    }
    private LinearLayout.LayoutParams wrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onDestroy() {
        network.shutdownNow();
        if (sharedPlayer != null) { sharedPlayer.release(); sharedPlayer = null; }
        super.onDestroy();
    }
}
