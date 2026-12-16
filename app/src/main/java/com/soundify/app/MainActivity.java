package com.soundify.app;

import android.app.Activity;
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
    private static final int GOLD = 0xFFD6B15C;
    private static final int CHAMPAGNE = 0xFFF0D99B;
    private static final int BG = 0xFF090A0C;
    private static final int SURFACE = 0xFF151619;
    private static final int SURFACE_2 = 0xFF1D1D1B;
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
        root.setPadding(dp(20), dp(20), dp(20), dp(28));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = text("S", 23, CHAMPAGNE, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(shape(0xFF292216, GOLD, 15, 1));
        header.addView(mark, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout brandColumn = new LinearLayout(this);
        brandColumn.setOrientation(LinearLayout.VERTICAL);
        brandColumn.setPadding(dp(11), 0, 0, 0);
        brandColumn.addView(text("SOUNDIFY", 18, Color.WHITE, true));
        TextView edition = text("MUSIC  /  YOUR SPACE", 9, MUTED, true);
        LinearLayout.LayoutParams ep = wrap();
        ep.topMargin = dp(3);
        brandColumn.addView(edition, ep);
        header.addView(brandColumn, new LinearLayout.LayoutParams(0, -2, 1));
        TextView account = text("CONTA  ↗", 10, CHAMPAGNE, true);
        account.setGravity(Gravity.CENTER);
        account.setPadding(dp(13), 0, dp(13), 0);
        account.setBackground(shape(SURFACE, 0xFF514326, 30, 1));
        account.setOnClickListener(v -> startActivity(new Intent(this, AccountActivity.class)));
        header.addView(account, new LinearLayout.LayoutParams(-2, dp(38)));
        root.addView(header);

        TextView eyebrow = text("SUA EXPERIÊNCIA MUSICAL", 10, GOLD, true);
        LinearLayout.LayoutParams ep2 = wrap();
        ep2.topMargin = dp(31);
        root.addView(eyebrow, ep2);
        TextView headline = text("Sua trilha.\nDo seu jeito.", 34, Color.WHITE, true);
        headline.setLineSpacing(dp(1), 1f);
        LinearLayout.LayoutParams hp = wrap();
        hp.topMargin = dp(8);
        root.addView(headline, hp);
        TextView subtitle = text("Organize suas músicas, acompanhe as letras e leve o player com você.", 13, MUTED, false);
        subtitle.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams sp = wrap();
        sp.topMargin = dp(9);
        root.addView(subtitle, sp);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(19), dp(18), dp(19), dp(18));
        hero.setBackground(gradient(new int[]{0xFF302717, 0xFF171511}, 22, 0xFF816B3B));
        LinearLayout.LayoutParams heroLp = wrap();
        heroLp.topMargin = dp(24);
        root.addView(hero, heroLp);

        LinearLayout heroTop = new LinearLayout(this);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView tag = text("SOUNDIFY PLAYER", 10, CHAMPAGNE, true);
        heroTop.addView(tag, new LinearLayout.LayoutParams(0, -2, 1));
        TextView live = text("●  READY", 9, 0xFFD6B15C, true);
        heroTop.addView(live);
        hero.addView(heroTop);
        TextView heroTitle = text("Sua música sempre por perto.", 21, Color.WHITE, true);
        LinearLayout.LayoutParams htp = wrap();
        htp.topMargin = dp(13);
        hero.addView(heroTitle, htp);
        TextView heroDesc = text("Um painel compacto para controlar a reprodução enquanto usa outros aplicativos.", 12, 0xFFC7C0B1, false);
        heroDesc.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams hdp = wrap();
        hdp.topMargin = dp(6);
        hero.addView(heroDesc, hdp);
        activateButton = text("ABRIR PLAYER FLUTUANTE     ↗", 11, 0xFF17130B, true);
        activateButton.setGravity(Gravity.CENTER);
        activateButton.setBackground(shape(CHAMPAGNE, CHAMPAGNE, 13, 0));
        LinearLayout.LayoutParams abp = new LinearLayout.LayoutParams(-1, dp(49));
        abp.topMargin = dp(17);
        hero.addView(activateButton, abp);
        activateButton.setOnClickListener(v -> activatePlayer());

        LinearLayout sectionHeader = new LinearLayout(this);
        sectionHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView section = text("EXPLORE", 11, CHAMPAGNE, true);
        sectionHeader.addView(section, new LinearLayout.LayoutParams(0, -2, 1));
        sectionHeader.addView(text("SEUS RECURSOS", 9, MUTED, true));
        LinearLayout.LayoutParams sh = wrap();
        sh.topMargin = dp(27);
        root.addView(sectionHeader, sh);

        addFeatureRow(root,
                new String[]{"♫", "▤"},
                new String[]{"Biblioteca", "DONO"},
                new String[]{"Arquivos e coleções locais", "Catálogo compartilhado"},
                new Runnable[]{
                    () -> startActivity(new Intent(this, LocalMediaActivity.class)),
                    () -> startActivity(new Intent(this, DonoActivity.class))
                });
        addFeatureRow(root,
                new String[]{"✧", "◷"},
                new String[]{"AI Language", "Cronômetro"},
                new String[]{"Letras e recursos de idioma", "Temporizador e controle de tempo"},
                new Runnable[]{
                    () -> startActivity(new Intent(this, AiLanguageActivity.class)),
                    this::activatePlayer
                });

        LinearLayout footerCard = new LinearLayout(this);
        footerCard.setOrientation(LinearLayout.VERTICAL);
        footerCard.setPadding(dp(15), dp(13), dp(15), dp(13));
        footerCard.setBackground(shape(SURFACE, 0xFF30302D, 15, 1));
        LinearLayout.LayoutParams fp = wrap();
        fp.topMargin = dp(18);
        root.addView(footerCard, fp);
        TextView permissionTitle = text("PAINEL FLUTUANTE", 10, CHAMPAGNE, true);
        footerCard.addView(permissionTitle);
        permissionStatus = text("Verificando permissão...", 11, MUTED, false);
        LinearLayout.LayoutParams psp = wrap();
        psp.topMargin = dp(6);
        footerCard.addView(permissionStatus, psp);
        TextView terms = text("TERMOS DE USO  ·  SOUNDIFY", 9, 0xFF77766F, true);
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
            card.setBackground(shape(SURFACE, 0xFF30302D, 17, 1));
            card.setClickable(true);
            card.setFocusable(true);
            TextView icon = text(icons[i], 22, GOLD, true);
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