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
    private static final int GOLD_LIGHT = 0xFFF2D68A;
    private static final int BG = 0xFF08090B;
    private static final int PANEL = 0xFF141619;
    private static final int MUTED = 0xFF9A9DA4;
    private TextView permissionStatus;
    private TextView activateButton;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!SessionStore.hasToken(this)) {
            startActivity(new Intent(this, AccountActivity.class));
            finish();
            return;
        }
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
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(22), dp(20), dp(26));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brandColumn = new LinearLayout(this);
        brandColumn.setOrientation(LinearLayout.VERTICAL);
        TextView brand = text("S O U N D I F Y", 21, GOLD_LIGHT, true);
        brandColumn.addView(brand);
        TextView edition = text("MUSIC EXPERIENCE  /  GOLD BLACK", 9, MUTED, true);
        LinearLayout.LayoutParams ep = wrap();
        ep.topMargin = dp(5);
        brandColumn.addView(edition, ep);
        header.addView(brandColumn, new LinearLayout.LayoutParams(0, -2, 1));
        TextView account = text("♙  CONTA", 11, GOLD_LIGHT, true);
        account.setGravity(Gravity.CENTER);
        account.setPadding(dp(13), 0, dp(13), 0);
        account.setBackground(shape(0xFF1A1B1D, 0xFF5C4A25, 100, 1));
        account.setOnClickListener(v -> {
            SessionStore.clear(this);
            startActivity(new Intent(this, AccountActivity.class));
            finish();
        });
        header.addView(account, new LinearLayout.LayoutParams(-2, dp(38)));
        root.addView(header);

        TextView headline = text("Sua música. Seu espaço.", 27, Color.WHITE, true);
        LinearLayout.LayoutParams hp = wrap();
        hp.topMargin = dp(30);
        root.addView(headline, hp);
        TextView sub = text("Tudo o que você precisa para ouvir, organizar e descobrir.", 13, MUTED, false);
        LinearLayout.LayoutParams sp = wrap();
        sp.topMargin = dp(7);
        root.addView(sub, sp);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(17), dp(18), dp(17));
        hero.setBackground(shape(0xFF211B10, 0xFF80652E, 20, 1));
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(-1, -2);
        heroParams.topMargin = dp(23);
        root.addView(hero, heroParams);
        TextView heroTag = text("PLAYER FLUTUANTE", 10, GOLD, true);
        hero.addView(heroTag);
        TextView heroTitle = text("Sua música sempre por perto", 19, Color.WHITE, true);
        LinearLayout.LayoutParams htp = wrap();
        htp.topMargin = dp(7);
        hero.addView(heroTitle, htp);
        TextView heroDescription = text("Ative os controles e continue usando outros aplicativos.", 12, 0xFFC6C0B2, false);
        LinearLayout.LayoutParams hdp = wrap();
        hdp.topMargin = dp(5);
        hero.addView(heroDescription, hdp);
        activateButton = text("ATIVAR REPRODUTOR  〉", 12, 0xFF17130B, true);
        activateButton.setGravity(Gravity.CENTER);
        activateButton.setBackground(shape(GOLD_LIGHT, GOLD_LIGHT, 12, 0));
        LinearLayout.LayoutParams abp = new LinearLayout.LayoutParams(-1, dp(48));
        abp.topMargin = dp(15);
        hero.addView(activateButton, abp);
        activateButton.setOnClickListener(v -> activatePlayer());

        TextView section = text("EXPLORE O SOUNDIFY", 10, GOLD, true);
        LinearLayout.LayoutParams sectionParams = wrap();
        sectionParams.topMargin = dp(28);
        root.addView(section, sectionParams);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, dp(144));
        rowParams.topMargin = dp(12);
        root.addView(row1, rowParams);
        row1.addView(featureCard("♫", "BIBLIOTECA", "MP3 e MP4 locais", () ->
                startActivity(new Intent(this, LocalMediaActivity.class))), new LinearLayout.LayoutParams(0, -1, 1));
        View gap1 = new View(this);
        row1.addView(gap1, new LinearLayout.LayoutParams(dp(11), 1));
        row1.addView(featureCard("♛", "DONO", "Biblioteca compartilhada", () ->
                startActivity(new Intent(this, DonoActivity.class))), new LinearLayout.LayoutParams(0, -1, 1));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams row2Params = new LinearLayout.LayoutParams(-1, dp(144));
        row2Params.topMargin = dp(11);
        root.addView(row2, row2Params);
        row2.addView(featureCard("✧", "AI LANGUAGE", "Letras e tradução", () ->
                startActivity(new Intent(this, AiLanguageActivity.class))), new LinearLayout.LayoutParams(0, -1, 1));
        View gap2 = new View(this);
        row2.addView(gap2, new LinearLayout.LayoutParams(dp(11), 1));
        row2.addView(featureCard("◇", "ARCADE", "Jogos e experiências", () ->
                startActivity(new Intent(this, ArcadeActivity.class))), new LinearLayout.LayoutParams(0, -1, 1));

        permissionStatus = text("Verificando permissão do painel...", 12, MUTED, false);
        permissionStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = wrap();
        statusParams.topMargin = dp(20);
        root.addView(permissionStatus, statusParams);

        TextView terms = text("TERMOS DE USO", 10, MUTED, true);
        terms.setGravity(Gravity.CENTER);
        terms.setPadding(0, dp(17), 0, dp(8));
        terms.setOnClickListener(v -> {
            Intent intent = new Intent(this, TermsOfUseActivity.class);
            intent.putExtra(TermsOfUseActivity.EXTRA_REQUIRED, false);
            startActivity(intent);
        });
        root.addView(terms);
        TextView footer = text("SOUNDIFY  •  OUÇA DO SEU JEITO", 9, 0xFF686B70, true);
        footer.setGravity(Gravity.CENTER);
        root.addView(footer);
        scroll.addView(root);
        setContentView(scroll);
    }

    private View featureCard(String glyph, String title, String description, Runnable action) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(15), dp(14), dp(12), dp(12));
        card.setBackground(shape(PANEL, 0xFF292A2C, 18, 1));
        TextView icon = text(glyph, 27, GOLD_LIGHT, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(shape(0xFF292318, 0xFF5E4A25, 13, 1));
        card.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(43)));
        TextView name = text(title, 12, Color.WHITE, true);
        LinearLayout.LayoutParams np = wrap();
        np.topMargin = dp(11);
        card.addView(name, np);
        TextView desc = text(description, 10, MUTED, false);
        LinearLayout.LayoutParams dp = wrap();
        dp.topMargin = dp(4);
        card.addView(desc, dp);
        card.setOnClickListener(v -> action.run());
        card.setFocusable(true);
        card.setClickable(true);
        return card;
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
            Toast.makeText(this, "SOUNDIFY está sendo ativado.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível iniciar: " + e.getMessage(), Toast.LENGTH_LONG).show();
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
        permissionStatus.setText(allowed ? "● Painel flutuante autorizado" : "○ Permissão do painel flutuante necessária");
        if (activateButton != null) activateButton.setText(allowed ? "INICIAR PLAYER FLUTUANTE  〉" : "AUTORIZAR E ATIVAR PLAYER  〉");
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

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
