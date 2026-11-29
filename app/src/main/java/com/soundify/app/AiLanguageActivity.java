package com.soundify.app;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.mlkit.common.model.DownloadConditions;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI LANGUAGE: on-device lyric translation. Lyrics catalog lookup is separate from
 * translation; the ML Kit language and translation models run on the device after download.
 */
public final class AiLanguageActivity extends Activity {
    private static final Pattern LRC_TAG = Pattern.compile("^(\\s*(?:\\[[0-9]{1,3}:[0-9]{2}(?:[.:][0-9]{1,3})?\\])+\\s*)(.*)$");
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final LyricsRepository lyricsRepository = new LyricsRepository();
    private EditText titleInput;
    private EditText artistInput;
    private EditText manualLyrics;
    private TextView status;
    private TextView originalView;
    private TextView translatedView;
    private Button portugueseButton;
    private Button englishButton;
    private Button originalButton;
    private String selectedMode = "pt";
    private String originalLyrics = "";
    private String translatedLyrics = "";
    private String sourceLanguage = "und";
    private boolean destroyed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(22), dp(20), dp(28));
        root.setBackgroundColor(0xFF070D19);
        scroll.addView(root);

        TextView title = text("AI LANGUAGE", 27, 0xFF38BDF8, true);
        root.addView(title);
        root.addView(text("Tradução de letras com modelos de IA executados no aparelho.", 14, 0xFFB8C7DA, false), params(0, 6, 0, 18));

        root.addView(text("ENCONTRAR LETRA", 13, 0xFF38BDF8, true));
        titleInput = input("Nome da música");
        artistInput = input("Artista");
        root.addView(titleInput, params(0, 8, 0, 4));
        root.addView(artistInput, params(0, 4, 0, 8));
        Button search = button("BUSCAR LETRA");
        search.setOnClickListener(v -> findLyrics());
        root.addView(search, params(0, 4, 0, 14));

        root.addView(text("OU COLE UMA LETRA QUE VOCÊ TENHA", 13, 0xFF38BDF8, true), params(0, 0, 0, 6));
        manualLyrics = new EditText(this);
        manualLyrics.setHint("Cole aqui a letra ou o texto LRC com timestamps...");
        manualLyrics.setHintTextColor(0xFF718096);
        manualLyrics.setTextColor(Color.WHITE);
        manualLyrics.setTextSize(14);
        manualLyrics.setGravity(Gravity.TOP | Gravity.START);
        manualLyrics.setMinLines(4);
        manualLyrics.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        manualLyrics.setBackgroundColor(0xFF142238);
        root.addView(manualLyrics, params(0, 0, 0, 8));
        Button useText = button("USAR LETRA COLADA");
        useText.setOnClickListener(v -> {
            String value = manualLyrics.getText().toString().trim();
            if (value.isEmpty()) { setStatus("Cole uma letra antes de continuar."); return; }
            originalLyrics = value;
            translatedLyrics = "";
            originalView.setText(originalLyrics);
            translatedView.setText("A tradução aparecerá aqui.");
            setStatus("Letra carregada. Escolha o idioma de saída.");
        });
        root.addView(useText, params(0, 0, 0, 18));

        root.addView(text("IDIOMA DA LETRA", 13, 0xFF38BDF8, true));
        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        originalButton = modeButton("ORIGINAL");
        portugueseButton = modeButton("PORTUGUÊS");
        englishButton = modeButton("ENGLISH");
        modes.addView(originalButton, new LinearLayout.LayoutParams(0, dp(48), 1));
        modes.addView(portugueseButton, new LinearLayout.LayoutParams(0, dp(48), 1));
        modes.addView(englishButton, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(modes, params(0, 8, 0, 8));
        originalButton.setOnClickListener(v -> selectMode("original"));
        portugueseButton.setOnClickListener(v -> selectMode("pt"));
        englishButton.setOnClickListener(v -> selectMode("en"));
        updateModeButtons();

        Button translate = button("TRADUZIR COM IA LOCAL");
        translate.setOnClickListener(v -> translateLyrics());
        root.addView(translate, params(0, 8, 0, 12));

        status = text("Pronto. A primeira tradução precisa baixar o modelo de idioma; depois ele funciona no aparelho.", 13, 0xFFFBBF24, false);
        root.addView(status, params(0, 0, 0, 16));
        root.addView(text("LETRA ORIGINAL", 13, 0xFF38BDF8, true));
        originalView = text("Nenhuma letra carregada.", 14, Color.WHITE, false);
        root.addView(originalView, params(0, 8, 0, 16));
        root.addView(text("RESULTADO", 13, 0xFF38BDF8, true));
        translatedView = text("A tradução aparecerá aqui.", 14, Color.WHITE, false);
        root.addView(translatedView, params(0, 8, 0, 12));

        root.addView(text("MODO VOCAL", 13, 0xFF38BDF8, true), params(0, 14, 0, 6));
        TextView vocalInfo = text("A conversão da gravação para uma voz cantando em outro idioma ainda não está disponível. Ela exige um modelo local de separação vocal e síntese cantada; esta tela não simula essa função.", 13, 0xFFB8C7DA, false);
        root.addView(vocalInfo);
        setContentView(scroll);
    }

    private void findLyrics() {
        String track = titleInput.getText().toString().trim();
        String artist = artistInput.getText().toString().trim();
        if (track.isEmpty()) { setStatus("Informe o nome da música."); return; }
        setStatus("Consultando o catálogo de letras...");
        worker.execute(() -> {
            try {
                LyricsRepository.LyricsResult result = lyricsRepository.find(track, artist, "", 0L);
                if (result == null) {
                    runOnUiThread(() -> setStatus("Letra não encontrada. Você pode colar uma letra no campo acima."));
                    return;
                }
                String lyrics = result.text;
                runOnUiThread(() -> {
                    originalLyrics = lyrics;
                    translatedLyrics = "";
                    originalView.setText(lyrics);
                    translatedView.setText("A tradução aparecerá aqui.");
                    setStatus("Letra encontrada em " + result.provider + (result.synchronizedLyrics ? " · sincronizada (LRC)." : " · sem timestamps."));
                });
            } catch (Exception error) {
                runOnUiThread(() -> setStatus("Falha ao buscar letra: " + safeMessage(error)));
            }
        });
    }

    private void selectMode(String mode) {
        selectedMode = mode;
        updateModeButtons();
        if ("original".equals(mode)) {
            translatedView.setText(originalLyrics.isEmpty() ? "Nenhuma letra carregada." : originalLyrics);
            setStatus("Modo original selecionado; nenhuma tradução será aplicada.");
        } else if (("pt".equals(mode) && "pt".equals(sourceLanguage)) || ("en".equals(mode) && "en".equals(sourceLanguage))) {
            translatedView.setText(originalLyrics);
            setStatus("A letra já está nesse idioma; exibindo o original.");
        } else if (!originalLyrics.isEmpty()) {
            translateLyrics();
        }
    }

    private void updateModeButtons() {
        styleMode(originalButton, "original".equals(selectedMode));
        styleMode(portugueseButton, "pt".equals(selectedMode));
        styleMode(englishButton, "en".equals(selectedMode));
    }

    private void styleMode(Button button, boolean selected) {
        button.setTextColor(selected ? Color.WHITE : 0xFFB8C7DA);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(selected ? 0xFF0369A1 : 0xFF142238));
    }

    private void translateLyrics() {
        if (originalLyrics.trim().isEmpty()) { setStatus("Busque ou cole uma letra primeiro."); return; }
        if ("original".equals(selectedMode)) {
            translatedView.setText(originalLyrics);
            setStatus("Modo original: letra sem tradução.");
            return;
        }
        final String source = originalLyrics;
        final String target = selectedMode;
        setStatus("Identificando idioma e preparando o modelo local...");
        worker.execute(() -> {
            Translator translator = null;
            LanguageIdentifier identifier = null;
            try {
                String sample = source.replaceAll("\\[[0-9]{1,3}:[0-9]{2}(?:[.:][0-9]{1,3})?\\]", " ")
                        .replaceAll("\\s+", " ").trim();
                if (sample.length() > 4000) sample = sample.substring(0, 4000);
                identifier = LanguageIdentification.getClient();
                String detected = Tasks.await(identifier.identifyLanguage(sample));
                if (detected == null || "und".equals(detected)) throw new IllegalStateException("Não foi possível identificar o idioma da letra.");
                sourceLanguage = detected;
                String targetCode = "pt".equals(target) ? TranslateLanguage.PORTUGUESE : TranslateLanguage.ENGLISH;
                if (detected.equals(targetCode)) {
                    String same = source;
                    runOnUiThread(() -> {
                        translatedLyrics = same;
                        translatedView.setText(same);
                        setStatus("A letra já está no idioma escolhido.");
                    });
                    return;
                }
                TranslatorOptions options = new TranslatorOptions.Builder()
                        .setSourceLanguage(detected).setTargetLanguage(targetCode).build();
                translator = Translation.getClient(options);
                Tasks.await(translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()));
                String result = translatePreservingLrc(source, translator);
                translatedLyrics = result;
                runOnUiThread(() -> {
                    translatedView.setText(result);
                    setStatus("Tradução concluída no aparelho · " + detected + " → " + targetCode + ". O modelo fica disponível offline após o download.");
                });
            } catch (Exception error) {
                runOnUiThread(() -> setStatus("Não foi possível traduzir: " + safeMessage(error)));
            } finally {
                if (translator != null) translator.close();
                if (identifier != null) identifier.close();
            }
        });
    }

    private String translatePreservingLrc(String lyrics, Translator translator) throws Exception {
        String[] lines = lyrics.split("\\r?\\n", -1);
        StringBuilder output = new StringBuilder();
        for (String line : lines) {
            Matcher matcher = LRC_TAG.matcher(line);
            String prefix = "";
            String body = line;
            if (matcher.matches()) {
                prefix = matcher.group(1);
                body = matcher.group(2);
            }
            String translated = body.trim().isEmpty() ? body : Tasks.await(translator.translate(body));
            if (output.length() > 0) output.append('\n');
            output.append(prefix).append(translated);
        }
        return output.toString();
    }

    private EditText input(String hint) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setHintTextColor(0xFF718096);
        field.setTextColor(Color.WHITE);
        field.setTextSize(15);
        field.setBackgroundColor(0xFF142238);
        return field;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF075985));
        return button;
    }

    private Button modeButton(String label) {
        Button button = button(label);
        button.setTextSize(10);
        return button;
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTextIsSelectable(true);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private void setStatus(String value) {
        if (!destroyed && status != null) status.setText(value);
    }

    private String safeMessage(Exception error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    private LinearLayout.LayoutParams params(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(left, dp(top), right, dp(bottom));
        return p;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        worker.shutdownNow();
        super.onDestroy();
    }
}
