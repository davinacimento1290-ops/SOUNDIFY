package com.soundify.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final int REQUEST_OVERLAY = 7101;
    private static final int REQUEST_TERMS = 7102;
    private TextView permissionStatus;
    private Button activateButton;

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
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(28), dp(32), dp(28), dp(32));
        root.setBackgroundColor(0xFF070D19);

        TextView brand = new TextView(this);
        brand.setText("SOUNDIFY");
        brand.setTextColor(0xFF38BDF8);
        brand.setTextSize(32);
        brand.setGravity(Gravity.CENTER);
        brand.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(brand, new LinearLayout.LayoutParams(-1, dp(58)));

        TextView subtitle = new TextView(this);
        subtitle.setText("Seu espaço de música. Biblioteca, playlists e controles flutuantes.");
        subtitle.setTextColor(0xFFB8C7DA);
        subtitle.setTextSize(14);
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle, new LinearLayout.LayoutParams(-1, dp(72)));

        Button arcade = new Button(this);
        arcade.setText("🎮  SOUNDIFY ARCADE");
        arcade.setOnClickListener(v -> startActivity(new Intent(this, ArcadeActivity.class)));
        arcade.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF7044C8));
        arcade.setTextColor(0xFFFFFFFF);
        root.addView(arcade, new LinearLayout.LayoutParams(-1, dp(56)));

        Button localLibrary = new Button(this);
        localLibrary.setText("ABRIR BIBLIOTECA LOCAL (MP3 / MP4)");
        localLibrary.setOnClickListener(v -> startActivity(new Intent(this, LocalMediaActivity.class)));
        LinearLayout.LayoutParams libraryParams = new LinearLayout.LayoutParams(-1, dp(56));
        libraryParams.topMargin = dp(10);
        root.addView(localLibrary, libraryParams);

        Button dono = new Button(this);
        dono.setText("♛  DONO · BIBLIOTECA GLOBAL");
        dono.setOnClickListener(v -> startActivity(new Intent(this, DonoActivity.class)));
        LinearLayout.LayoutParams donoParams = new LinearLayout.LayoutParams(-1, dp(56));
        donoParams.topMargin = dp(10);
        root.addView(dono, donoParams);

        Button account = new Button(this);
        account.setText("CONTA SOUNDIFY · ENTRAR");
        account.setOnClickListener(v -> startActivity(new Intent(this, AccountActivity.class)));
        LinearLayout.LayoutParams accountParams = new LinearLayout.LayoutParams(-1, dp(48));
        accountParams.topMargin = dp(8);
        root.addView(account, accountParams);

        Button aiLanguage = new Button(this);
        aiLanguage.setText("AI LANGUAGE  ·  LETRAS E TRADUÇÃO");
        aiLanguage.setOnClickListener(v -> startActivity(new Intent(this, AiLanguageActivity.class)));
        LinearLayout.LayoutParams aiParams = new LinearLayout.LayoutParams(-1, dp(56));
        aiParams.topMargin = dp(10);
        root.addView(aiLanguage, aiParams);

        Button termsButton = new Button(this);
        termsButton.setText("TERMOS DE USO");
        termsButton.setOnClickListener(v -> {
            Intent terms = new Intent(this, TermsOfUseActivity.class);
            terms.putExtra(TermsOfUseActivity.EXTRA_REQUIRED, false);
            startActivity(terms);
        });
        LinearLayout.LayoutParams termsParams = new LinearLayout.LayoutParams(-1, dp(44));
        termsParams.topMargin = dp(10);
        root.addView(termsButton, termsParams);

        permissionStatus = new TextView(this);
        permissionStatus.setTextColor(0xFFCBD5E1);
        permissionStatus.setTextSize(13);
        permissionStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, dp(54));
        statusParams.topMargin = dp(14);
        root.addView(permissionStatus, statusParams);

        activateButton = new Button(this);
        activateButton.setOnClickListener(v -> activatePlayer());
        root.addView(activateButton, new LinearLayout.LayoutParams(-1, dp(56)));

        TextView note = new TextView(this);
        note.setText("A autorização de sobreposição é controlada pelo Android. O painel só inicia após sua confirmação.");
        note.setTextColor(0xFF8193AA);
        note.setTextSize(12);
        note.setGravity(Gravity.CENTER);
        root.addView(note, new LinearLayout.LayoutParams(-1, dp(68)));
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        updatePermissionState();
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

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_TERMS) {
            int acceptedVersion = getSharedPreferences(TermsOfUseActivity.PREFS, MODE_PRIVATE)
                    .getInt(TermsOfUseActivity.KEY_ACCEPTED_VERSION, 0);
            if (resultCode == RESULT_OK
                    && acceptedVersion >= TermsOfUseActivity.TERMS_VERSION) {
                buildHome();
                updatePermissionState();
            } else {
                finish();
            }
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
        permissionStatus.setText(allowed ? "Permissão do painel flutuante: autorizada"
                : "Permissão do painel flutuante: necessária");
        if (activateButton != null) activateButton.setText(allowed
                ? "ATIVAR REPRODUTOR FLUTUANTE" : "AUTORIZAR PAINEL FLUTUANTE");
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
