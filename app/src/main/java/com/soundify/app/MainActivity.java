package com.soundify.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final int REQUEST_OVERLAY = 7101;
    private static final int REQUEST_TERMS = 7102;
    private static final int GOLD = 0xFFFF596F;
    private static final int CHAMPAGNE = 0xFFFFB5BF;
    private static final int BG = 0xFF090A0C;
    private static final int SURFACE = 0xFF151619;
    private static final int SURFACE_2 = 0xFF21171C;
    private static final int MUTED = 0xFFAAA69B;
    private TextView permissionStatus;
    private TextView activateButton;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int acceptedVersion = getSharedPreferences(TermsOfUseActivity.PREFS, MODE_PRIVATE)
                .getInt(TermsOfUseActivity.KEY_ACCEPTED_VERSION, 0);
        if (acceptedVersion >= TermsOfUseActivity.TERMS_VERSION) {
            buildHome();
            updatePermissionState();
        } else {
            Intent terms = new Intent(this, TermsOfUseActivity.class);
            terms.putExtra(TermsOfUseActivity.EXTRA_REQUIRED, true);
            startActivityForResult(terms, REQUEST_TERMS);
        }
    }

    private void buildHome() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(30));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = text("S", 22, Color.WHITE, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(gradient(new int[]{0xFFFF596B, 0xFFB91F39}, 14, 0xFFFF596B));
        header.addView(mark, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout brandColumn = new LinearLayout(this);
        brandColumn.setOrientation(LinearLayout.VERTICAL);
        brandColumn.setPadding(dp(10), 0, 0, 0);
        brandColumn.addView(text("SOUNDIFY", 17, Color.WHITE, true));
        TextView edition = text("MUSIC  /  YOUR SPACE", 9, 0xFF9B969D, true);
        LinearLayout.LayoutParams editionParams = wrap();
        editionParams.topMargin = dp(3);
        brandColumn.addView(edition, editionParams);
        header.addView(brandColumn, new LinearLayout.LayoutParams(0, -2, 1));

        TextView account = text("CONTA  ↗", 10, 0xFFFF8290, true);
        account.setGravity(Gravity.CENTER);
        account.setPadding(dp(13), 0, dp(13), 0);
        account.setBackground(shape(0xFF19151A, 0xFF54303A, 30, 1));
        account.setOnClickListener(v -> startActivity(new Intent(this, AccountActivity.class)));
        header.addView(account, new LinearLayout.LayoutParams(-2, dp(38)));
        root.addView(header);

        TextView eyebrow = text("SOUNDIFY  /  MUSIC SPACE", 9, 0xFFFF7889, true);
        LinearLayout.LayoutParams eyebrowParams = wrap();
        eyebrowParams.topMargin = dp(28);
        root.addView(eyebrow, eyebrowParams);

        TextView headline = text("Sua música. Seu espaço.", 27, Color.WHITE, true);
        LinearLayout.LayoutParams headlineParams = wrap();
        headlineParams.topMargin = dp(7);
        root.addView(headline, headlineParams);

        TextView subtitle = text("Acesse suas músicas e ferramentas sem perder tempo procurando.", 12,
            0xFFAAA5AE, false);
        subtitle.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams subtitleParams = wrap();
        subtitleParams.topMargin = dp(6);
        root.addView(subtitle, subtitleParams);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(17), dp(16), dp(17), dp(16));
        hero.setBackground(gradient(new int[]{0xFF451923, 0xFF1B1217}, 20, 0xFF873849));
        LinearLayout.LayoutParams heroParams = wrap();
        heroParams.topMargin = dp(20);
        root.addView(hero, heroParams);

        LinearLayout heroTop = new LinearLayout(this);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        heroTop.addView(text("PLAYER FLUTUANTE", 10, 0xFFFF8794, true),
            new LinearLayout.LayoutParams(0, -2, 1));
        heroTop.addView(text("SOUNDIFY CONTROL", 8, 0xFFB8AAB0, true));
        hero.addView(heroTop);

        TextView heroTitle = text("Sua música sempre por perto.", 19, Color.WHITE, true);
        LinearLayout.LayoutParams heroTitleParams = wrap();
        heroTitleParams.topMargin = dp(10);
        hero.addView(heroTitle, heroTitleParams);

        TextView heroDesc = text("Controle a reprodução enquanto usa outros aplicativos.", 11,
            0xFFC7B9BE, false);
        LinearLayout.LayoutParams heroDescParams = wrap();
        heroDescParams.topMargin = dp(5);
        hero.addView(heroDesc, heroDescParams);

        activateButton = text("ABRIR PLAYER FLUTUANTE  ↗", 11, Color.WHITE, true);
        activateButton.setGravity(Gravity.CENTER);
        activateButton.setBackground(shape(0xFFE83A52, 0xFFE83A52, 11, 0));
        LinearLayout.LayoutParams activateParams = new LinearLayout.LayoutParams(-1, dp(46));
        activateParams.topMargin = dp(14);
        hero.addView(activateButton, activateParams);
        activateButton.setOnClickListener(v -> activatePlayer());

        LinearLayout sectionHeader = new LinearLayout(this);
        sectionHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sectionParams = wrap();
        sectionParams.topMargin = dp(24);
        root.addView(sectionHeader, sectionParams);
        sectionHeader.addView(text("ATALHOS", 11, Color.WHITE, true),
            new LinearLayout.LayoutParams(0, -2, 1));
        sectionHeader.addView(text("ACESSO RÁPIDO", 9, 0xFFFF7887, true));

        LinearLayout shortcutsPanel = new LinearLayout(this);
        shortcutsPanel.setOrientation(LinearLayout.VERTICAL);
        root.addView(shortcutsPanel, wrap());
        renderShortcuts(shortcutsPanel);


        LinearLayout footerCard = new LinearLayout(this);
        footerCard.setOrientation(LinearLayout.VERTICAL);
        footerCard.setPadding(dp(14), dp(13), dp(14), dp(13));
        footerCard.setBackground(shape(0xFF141419, 0xFF302C34, 14, 1));
        LinearLayout.LayoutParams footerParams = wrap();
        footerParams.topMargin = dp(16);
        root.addView(footerCard, footerParams);

        TextView permissionTitle = text("STATUS DO PLAYER", 10, 0xFFFF8794, true);
        footerCard.addView(permissionTitle);
        permissionStatus = text("Verificando permissão...", 11, 0xFFAAA5AE, false);
        LinearLayout.LayoutParams statusParams = wrap();
        statusParams.topMargin = dp(6);
        footerCard.addView(permissionStatus, statusParams);

        TextView terms = text("TERMOS DE USO  ·  SOUNDIFY", 9, 0xFF77737D, true);
        terms.setGravity(Gravity.CENTER);
        terms.setPadding(0, dp(22), 0, dp(5));
        terms.setOnClickListener(v -> {
            Intent intent = new Intent(this, TermsOfUseActivity.class);
            intent.putExtra(TermsOfUseActivity.EXTRA_REQUIRED, false);
            startActivity(intent);
        });
        root.addView(terms);

        scroll.addView(root);
        setContentView(scroll);
    }

    private static final String[] SHORTCUT_IDS = {
        "library", "global", "lyrics", "timer", "backup", "settings"
    };

    private void renderShortcuts(LinearLayout host) {
        host.removeAllViews();
        android.content.SharedPreferences prefs = getSharedPreferences("soundify_home", MODE_PRIVATE);
        String saved = prefs.getString("shortcut_order", "");
        java.util.ArrayList<String> order = new java.util.ArrayList<>();
        if (!saved.isEmpty()) {
            for (String id : saved.split(",")) {
                for (String valid : SHORTCUT_IDS) {
                    if (valid.equals(id) && !order.contains(id)) order.add(id);
                }
            }
        }
        for (String id : SHORTCUT_IDS) if (!order.contains(id)) order.add(id);

        String[] titles = {"Biblioteca", "GLOBAL / DONO", "Letras e idioma",
            "Cronômetro", "Backup e recuperação", "Configurações"};
        String[] descriptions = {"Suas músicas e arquivos", "Catálogo compartilhado",
            "Letras e recursos de idioma", "Temporizador e controle de tempo",
            "Proteja sua coleção", "Ajustes do player flutuante"};
        String[] icons = {"♫", "▤", "≋", "◷", "▣", "⚙"};
        for (int i = 0; i < order.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(140));
            rp.topMargin = dp(10);
            host.addView(row, rp);
            for (int j = i; j < Math.min(i + 2, order.size()); j++) {
                final String id = order.get(j);
                int index = shortcutIndex(id);
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding(dp(14), dp(13), dp(12), dp(12));
                card.setBackground(gradient(new int[]{0xFF21191E, 0xFF121316}, 18, 0xFF59313D));
                card.setClickable(true);
                card.setFocusable(true);
                if (Build.VERSION.SDK_INT >= 21) card.setStateListAnimator(null);

                LinearLayout top = new LinearLayout(this);
                top.setGravity(Gravity.CENTER_VERTICAL);
                TextView icon = text(icons[index], 21, 0xFFFF6578, true);
                icon.setGravity(Gravity.CENTER);
                icon.setBackground(shape(0xFF301B22, 0xFF713544, 12, 1));
                top.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(38)));
                TextView move = text("↗", 12, 0xFF8D7B82, true);
                move.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams moveParams = new LinearLayout.LayoutParams(dp(28), dp(28));
                moveParams.leftMargin = dp(5);
                move.setBackground(shape(0xFF241A20, 0xFF49303A, 10, 1));
                top.addView(move, moveParams);
                card.addView(top);

                TextView name = text(titles[index], 13, Color.WHITE, true);
                LinearLayout.LayoutParams np = wrap();
                np.topMargin = dp(9);
                card.addView(name, np);
                TextView desc = text(descriptions[index], 10, MUTED, false);
                desc.setMaxLines(2);
                LinearLayout.LayoutParams dp = wrap();
                dp.topMargin = dp(4);
                card.addView(desc, dp);

                card.setOnClickListener(v -> openShortcut(id));
                card.setOnLongClickListener(v -> {
                    showShortcutOrderDialog(id);
                    return true;
                });
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -1, 1);
                if (j % 2 == 1) cp.leftMargin = dp(9);
                row.addView(card, cp);
            }
        }
    }

    private int shortcutIndex(String id) {
        for (int i = 0; i < SHORTCUT_IDS.length; i++) {
            if (SHORTCUT_IDS[i].equals(id)) return i;
        }
        return 0;
    }

    private void openShortcut(String id) {
        switch (id) {
            case "library": startActivity(new Intent(this, LocalMediaActivity.class)); break;
            case "global": startActivity(new Intent(this, DonoActivity.class)); break;
            case "lyrics": startActivity(new Intent(this, AiLanguageActivity.class)); break;
            case "timer": activatePlayer(); break;
            case "backup": startActivity(new Intent(this, MusicBackupActivity.class)
                .putExtra("mode", "backup")); break;
            case "settings": activatePlayer(); break;
            default: break;
        }
    }

    private void showShortcutOrderDialog(String id) {
        android.content.SharedPreferences prefs = getSharedPreferences("soundify_home", MODE_PRIVATE);
        String saved = prefs.getString("shortcut_order", "");
        java.util.ArrayList<String> order = new java.util.ArrayList<>();
        if (!saved.isEmpty()) {
            for (String item : saved.split(",")) {
                for (String valid : SHORTCUT_IDS) {
                    if (valid.equals(item) && !order.contains(item)) order.add(item);
                }
            }
        }
        for (String valid : SHORTCUT_IDS) if (!order.contains(valid)) order.add(valid);
        int current = order.indexOf(id);
        String[] options = {"Mover para o início", "Mover uma posição para cima",
            "Mover uma posição para baixo", "Mover para o final"};
        new AlertDialog.Builder(this)
            .setTitle("Organizar atalho")
            .setItems(options, (dialog, choice) -> {
                int target = choice == 0 ? 0 : choice == 1 ? Math.max(0, current - 1)
                    : choice == 2 ? Math.min(order.size() - 1, current + 1) : order.size() - 1;
                if (target != current) {
                    order.remove(id);
                    order.add(target, id);
                    prefs.edit().putString("shortcut_order", android.text.TextUtils.join(",", order))
                        .apply();
                    buildHome();
                    updatePermissionState();
                    Toast.makeText(this, "Ordem dos atalhos salva.", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void addFeatureRow(LinearLayout root, String[] icons, String[] titles,
                               String[] descriptions, Runnable[] actions) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(132));
        rp.topMargin = dp(10);
        root.addView(row, rp);
        for (int i = 0; i < titles.length; i++) {
            final Runnable action = actions[i];
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(14), dp(13), dp(12), dp(12));
            card.setBackground(gradient(new int[]{0xFF21191E, 0xFF141316}, 17, 0xFF59313D));
            card.setClickable(true);
            card.setFocusable(true);
            TextView icon = text(icons[i], 22, GOLD, true);\n            if (Build.VERSION.SDK_INT >= 21) card.setStateListAnimator(null);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(shape(0xFF2A2418, 0xFF57472A, 12, 1));
            card.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(40)));
            TextView name = text(titles[i], 13, Color.WHITE, true);
            LinearLayout.LayoutParams np = wrap();
            np.topMargin = dp(10);
            card.addView(name, np);
            TextView desc = text(descriptions[i], 10, MUTED, false);
            desc.setMaxLines(2);
            LinearLayout.LayoutParams dp = wrap();
            dp.topMargin = dp(4);
            card.addView(desc, dp);
            card.setOnClickListener(v -> action.run());
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i == 1) cp.leftMargin = dp(9);
            row.addView(card, cp);
        }
    }

    private void activatePlayer() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())), REQUEST_OVERLAY);
            return;
        }
        Intent intent = new Intent(this, FloatingPlayerService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
            else startService(intent);
            Toast.makeText(this, "Player flutuante iniciado.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível iniciar o player.", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        updatePermissionState();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_TERMS) {
            int acceptedVersion = getSharedPreferences(TermsOfUseActivity.PREFS, MODE_PRIVATE)
                    .getInt(TermsOfUseActivity.KEY_ACCEPTED_VERSION, 0);
            if (resultCode == RESULT_OK && acceptedVersion >= TermsOfUseActivity.TERMS_VERSION) {
                buildHome();
                updatePermissionState();
            } else finish();
            return;
        }
        if (requestCode == REQUEST_OVERLAY) {
            updatePermissionState();
            if (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)) activatePlayer();
            else Toast.makeText(this, "Permissão não concedida.", Toast.LENGTH_LONG).show();
        }
    }

    private void updatePermissionState() {
        if (permissionStatus == null) return;
        boolean allowed = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        permissionStatus.setText(allowed
                ? "● Permissão ativa · O player pode aparecer sobre outros aplicativos."
                : "○ Autorize a sobreposição para usar o player flutuante.");
        if (activateButton != null) activateButton.setText(allowed
                ? "ABRIR PLAYER FLUTUANTE     ↗" : "AUTORIZAR E ABRIR PLAYER     ↗");
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable shape(int color, int stroke, int radius, int strokeWidth) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (strokeWidth > 0) drawable.setStroke(dp(strokeWidth), stroke);
        return drawable;
    }

    private GradientDrawable gradient(int[] colors, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}