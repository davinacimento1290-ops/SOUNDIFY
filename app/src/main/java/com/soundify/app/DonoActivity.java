package com.soundify.app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class DonoActivity extends Activity {
    private static final int GOLD = 0xFFD6B15C;
    private static final int BG = 0xFF08090B;
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private LinearLayout list;
    private TextView status;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        loadCatalog();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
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
        LinearLayout.LayoutParams sub = wrap();
        sub.topMargin = dp(5);
        root.addView(subtitle, sub);

        TextView description = text("Músicas e vídeos publicados na biblioteca DONO para os usuários do Soundify.", 13, 0xFF9A9DA4, false);
        LinearLayout.LayoutParams desc = wrap();
        desc.topMargin = dp(13);
        root.addView(description, desc);

        status = text("Carregando biblioteca...", 12, GOLD, false);
        LinearLayout.LayoutParams st = wrap();
        st.topMargin = dp(20);
        root.addView(status, st);

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1);
        lp.topMargin = dp(10);
        root.addView(scroll, lp);

        TextView refresh = text("ATUALIZAR BIBLIOTECA  ↻", 12, 0xFF17130B, true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setBackground(shape(GOLD, GOLD, 12));
        root.addView(refresh, new LinearLayout.LayoutParams(-1, dp(48)));
        refresh.setOnClickListener(v -> loadCatalog());
        setContentView(root);
    }

    private void loadCatalog() {
        status.setText("Sincronizando com a biblioteca DONO...");
        network.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String base = BuildConfig.SOUNDIFY_API_BASE_URL;
                if (base == null || base.trim().isEmpty()) base = "https://soundify-api-production.up.railway.app";
                URL url = new URL(base.replaceAll("/+$", "") + "/dono/files");
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("Authorization", "Bearer " + SessionStore.getToken(this));
                int code = connection.getResponseCode();
                InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                String body = readAll(stream);
                if (code < 200 || code >= 300) {
                    JSONObject error = new JSONObject(body);
                    throw new IllegalStateException(error.optString("detail", "Não foi possível carregar a biblioteca."));
                }
                JSONObject result = new JSONObject(body);
                JSONArray items = result.optJSONArray("items");
                runOnUiThread(() -> renderItems(items == null ? new JSONArray() : items));
            } catch (Exception error) {
                runOnUiThread(() -> {
                    status.setText(error.getMessage() == null ? "Falha ao conectar com DONO." : error.getMessage());
                    Toast.makeText(this, status.getText(), Toast.LENGTH_LONG).show();
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void renderItems(JSONArray items) {
        list.removeAllViews();
        status.setText(items.length() + (items.length() == 1 ? " arquivo disponível" : " arquivos disponíveis"));
        if (items.length() == 0) {
            TextView empty = text("A biblioteca ainda não possui arquivos publicados.", 13, 0xFF9A9DA4, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(28), dp(12), dp(28));
            list.addView(empty);
            return;
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String name = item.optString("name", "Arquivo DONO");
            String type = item.optString("type", "mídia").toUpperCase(java.util.Locale.ROOT);
            long size = item.optLong("size_bytes", 0);
            LinearLayout card = new LinearLayout(this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(14), dp(13), dp(14), dp(13));
            card.setBackground(shape(0xFF151719, 0xFF303034, 15));
            TextView symbol = text("MP4".equals(type) ? "▣" : "♫", 23, GOLD, true);
            symbol.setGravity(Gravity.CENTER);
            card.addView(symbol, new LinearLayout.LayoutParams(dp(42), dp(42)));
            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            details.setPadding(dp(10), 0, 0, 0);
            TextView title = text(name, 13, Color.WHITE, true);
            details.addView(title);
            TextView meta = text(type + "  •  " + formatSize(size), 10, 0xFF9A9DA4, false);
            LinearLayout.LayoutParams mp = wrap();
            mp.topMargin = dp(4);
            details.addView(meta, mp);
            card.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams cp = wrap();
            cp.bottomMargin = dp(9);
            list.addView(card, cp);
        }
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

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private LinearLayout.LayoutParams wrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onDestroy() {
        network.shutdownNow();
        super.onDestroy();
    }
}
