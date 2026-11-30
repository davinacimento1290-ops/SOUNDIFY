package com.soundify.app;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.mlkit.common.model.DownloadConditions;

import org.json.JSONObject;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Single-screen AI LANGUAGE workspace:
 * lyric translation, AI singing capability status, and controls for the active player.
 * Translation runs on-device after ML Kit downloads its language model.
 */
public final class AiLanguageActivity extends Activity {
    private static final Pattern LRC_TAG = Pattern.compile("^(\\s*(?:\\[[0-9]{1,3}:[0-9]{2}(?:[.:][0-9]{1,3})?\\])+\\s*)(.*)$");
    private static final Pattern LRC_METADATA = Pattern.compile("^\\s*\\[[a-zA-Z]+:.*\\]\\s*$");

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final LyricsRepository lyricsRepository = new LyricsRepository();

    private EditText titleInput;
    private EditText artistInput;
    private EditText manualLyrics;
    private TextView status;
    private TextView originalView;
    private TextView translatedView;
    private TextView singingStatus;
    private TextView playbackTitle;
    private TextView floatingTrackTitle;
    private TextView playbackArtist;
    private TextView playbackTime;
    private TextView synchronizedLyricsView;
    private SeekBar playbackSeek;
    private Button originalButton;
    private Button portugueseButton;
    private Button englishButton;

    private String selectedMode = "original";
    private String originalLyrics = "";
    private String translatedPortugueseLyrics = "";
    private String translatedEnglishLyrics = "";
    private String currentTrackUri = "";
    private String lookupPendingUri = "";
    private String sourceLanguage = "und";
    private boolean destroyed;
    private boolean userSeeking;
    private String lastRenderedMode = "";
    private int lastRenderedLine = Integer.MIN_VALUE;

    private final Runnable playbackRefresh = new Runnable() {
        @Override public void run() {
            if (destroyed) return;
            refreshPlaybackStudio();
            uiHandler.postDelayed(this, 500L);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        uiHandler.post(playbackRefresh);
    }

    private void buildUi() {
        FrameLayout screen = new FrameLayout(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(30));
        root.setBackgroundColor(0xFF070D19);
        scroll.addView(root);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, dp(104));

        root.addView(text("AI LANGUAGE", 28, 0xFF38BDF8, true));
        root.addView(text("Tradução, recursos vocais e reprodução sincronizada em um único espaço.", 14, 0xFFB8C7DA, false), params(0, 5, 0, 18));

        section(root, "01  ·  TRADUÇÃO DE LETRAS");
        titleInput = input("Nome da música");
        artistInput = input("Artista");
        root.addView(titleInput, params(0, 7, 0, 5));
        root.addView(artistInput, params(0, 5, 0, 7));

        Button search = button("BUSCAR LETRA NO LRCLIB");
        search.setOnClickListener(v -> findLyrics());
        root.addView(search, params(0, 3, 0, 12));

        root.addView(text("OU COLE UMA LETRA / ARQUIVO LRC QUE VOCÊ TENHA", 12, 0xFF38BDF8, true), params(0, 0, 0, 6));
        manualLyrics = new EditText(this);
        manualLyrics.setHint("Cole aqui a letra ou o conteúdo LRC com timestamps...");
        manualLyrics.setHintTextColor(0xFF718096);
        manualLyrics.setTextColor(Color.WHITE);
        manualLyrics.setTextSize(14);
        manualLyrics.setGravity(Gravity.TOP | Gravity.START);
        manualLyrics.setMinLines(4);
        manualLyrics.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        manualLyrics.setBackgroundColor(0xFF142238);
        root.addView(manualLyrics, params(0, 0, 0, 7));

        Button useText = button("CARREGAR LETRA COLADA");
        useText.setOnClickListener(v -> {
            String value = manualLyrics.getText().toString().trim();
            if (value.isEmpty()) {
                setStatus("Cole uma letra antes de continuar.");
                return;
            }
            originalLyrics = value;
            translatedPortugueseLyrics = "";
            translatedEnglishLyrics = "";
            sourceLanguage = "und";
            originalView.setText(originalLyrics);
            translatedView.setText("A tradução aparecerá aqui.");
            synchronizedLyricsView.setText("Letra carregada. Inicie uma música para acompanhar a sincronização.");
            setStatus("Letra carregada. Escolha Português ou English para traduzir.");
            lastRenderedMode = "";
        });
        root.addView(useText, params(0, 0, 0, 14));

        root.addView(text("IDIOMA DE EXIBIÇÃO", 12, 0xFF38BDF8, true));
        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        originalButton = modeButton("ORIGINAL");
        portugueseButton = modeButton("PORTUGUÊS");
        englishButton = modeButton("ENGLISH");
        modes.addView(originalButton, new LinearLayout.LayoutParams(0, dp(46), 1));
        modes.addView(portugueseButton, new LinearLayout.LayoutParams(0, dp(46), 1));
        modes.addView(englishButton, new LinearLayout.LayoutParams(0, dp(46), 1));
        root.addView(modes, params(0, 7, 0, 8));
        originalButton.setOnClickListener(v -> selectMode("original"));
        portugueseButton.setOnClickListener(v -> selectMode("pt"));
        englishButton.setOnClickListener(v -> selectMode("en"));
        updateModeButtons();

        Button translate = button("TRADUZIR LETRA PARA PORTUGUÊS");
        translate.setOnClickListener(v -> { selectedMode = "pt"; updateModeButtons(); translateLyrics(); });
        root.addView(translate, params(0, 0, 0, 9));
        status = text("Pronto. Na primeira tradução, o aparelho baixa o modelo do idioma. Depois, a tradução pode funcionar offline.", 13, 0xFFFBBF24, false);
        root.addView(status, params(0, 0, 0, 12));

        root.addView(text("LETRA ORIGINAL", 12, 0xFF38BDF8, true));
        originalView = text("Nenhuma letra carregada.", 14, Color.WHITE, false);
        root.addView(originalView, params(0, 6, 0, 12));
        root.addView(text("TRADUÇÃO", 12, 0xFF38BDF8, true));
        translatedView = text("A tradução aparecerá aqui.", 14, Color.WHITE, false);
        root.addView(translatedView, params(0, 6, 0, 12));

        section(root, "02  ·  AI SINGING");
        root.addView(text("Objetivo: gerar uma versão cantada em Português ou English a partir de uma gravação autorizada, mantendo uma opção para ouvir o áudio original.", 13, 0xFFB8C7DA, false), params(0, 0, 0, 8));
        Button soundverse = button("ABRIR INTEGRAÇÃO SOUNDVERSE");
        soundverse.setOnClickListener(v -> startActivity(new Intent(AiLanguageActivity.this, SoundverseActivity.class)));
        root.addView(soundverse, params(0, 0, 0, 8));

        EditText huggingFaceToken = new EditText(this);
        huggingFaceToken.setSingleLine(true);
        huggingFaceToken.setHint("Cole o token aqui");
        huggingFaceToken.setHintTextColor(0xFF718096);
        huggingFaceToken.setTextColor(Color.WHITE);
        huggingFaceToken.setTextSize(14);
        huggingFaceToken.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        huggingFaceToken.setBackgroundColor(0xFF142238);
        root.addView(huggingFaceToken, params(0, 8, 0, 5));

        Button saveToken = button("SALVAR");
        saveToken.setOnClickListener(v -> {
            String token = huggingFaceToken.getText().toString().trim();
            if (token.isEmpty()) {
                setStatus("Cole o token antes de salvar.");
                return;
            }
            try {
                HuggingFaceTokenStore.save(this, token);
                huggingFaceToken.setText("");
                setStatus("Token salvo com criptografia neste aparelho. Ele não foi enviado ao GitHub.");
            } catch (Exception error) {
                setStatus("Não foi possível proteger o token: " + safeMessage(error));
            }
        });
        root.addView(saveToken, params(0, 0, 0, 8));

        boolean hasSavedToken = getSharedPreferences("soundify_secure_credentials", MODE_PRIVATE)
                .contains("hf_token_ciphertext");
        singingStatus = text(hasSavedToken
                ? "TOKEN SALVO NESTE APARELHO · O motor de canto ainda precisa ser conectado e validado."
                : "PENDENTE — ainda não há um modelo de síntese/conversão vocal integrado ao SOUNDIFY.", 13, 0xFFFBBF24, false);
        root.addView(singingStatus, params(0, 0, 0, 8));
        root.addView(text("Quando o motor vocal estiver integrado, as versões Original, Português e English serão selecionadas aqui, dentro desta mesma aba.", 12, 0xFF8193AA, false));

        section(root, "03  ·  PLAYBACK STUDIO");
        playbackTitle = text("Nenhuma faixa ativa", 16, Color.WHITE, true);
        root.addView(playbackTitle, params(0, 0, 0, 3));
        playbackArtist = text("Abra a biblioteca e inicie uma música no SOUNDIFY.", 12, 0xFF94A3B8, false);
        root.addView(playbackArtist, params(0, 0, 0, 8));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        Button previous = button("ANTERIOR");
        previous.setOnClickListener(v -> sendPlayerCommand(FloatingPlayerService.ACTION_PREVIOUS_TRACK));
        Button playPause = button("PLAY / PAUSE");
        playPause.setOnClickListener(v -> sendPlayerCommand(FloatingPlayerService.ACTION_TOGGLE_PLAYBACK));
        Button next = button("PRÓXIMA");
        next.setOnClickListener(v -> sendPlayerCommand(FloatingPlayerService.ACTION_NEXT_TRACK));
        controls.addView(previous, new LinearLayout.LayoutParams(0, dp(48), 1));
        controls.addView(playPause, new LinearLayout.LayoutParams(0, dp(48), 1));
        controls.addView(next, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(controls, params(0, 0, 0, 5));

        playbackSeek = new SeekBar(this);
        playbackSeek.setMax(1000);
        playbackSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) { }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                userSeeking = false;
                SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
                int duration = prefs.getInt("session_duration", 0);
                long target = duration <= 0 ? 0L : (long) (duration * (seekBar.getProgress() / 1000.0d));
                Intent command = new Intent(AiLanguageActivity.this, FloatingPlayerService.class);
                command.setAction(FloatingPlayerService.ACTION_SEEK_TO);
                command.putExtra("position_ms", target);
                startPlayerService(command);
            }
        });
        root.addView(playbackSeek, params(0, 0, 0, 0));
        playbackTime = text("00:00 / 00:00", 11, 0xFF94A3B8, false);
        root.addView(playbackTime, params(0, 0, 0, 10));

        root.addView(text("LETRA SINCRONIZADA COM A FAIXA ATUAL", 12, 0xFF38BDF8, true));
        synchronizedLyricsView = text("Carregue uma letra LRC e inicie a reprodução para acompanhar a linha ativa.", 15, Color.WHITE, false);
        root.addView(synchronizedLyricsView, params(0, 7, 0, 10));
        root.addView(text("A seleção Original / Português / English controla a letra exibida. O áudio continua sendo a gravação original até que o motor AI Singing seja integrado.", 12, 0xFF8193AA, false));

        screen.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        screen.addView(buildFloatingDock(), new FrameLayout.LayoutParams(-1, dp(88), Gravity.BOTTOM));
        setContentView(screen);
    }

    private LinearLayout buildFloatingDock() {
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(dp(14), dp(8), dp(10), dp(8));
        dock.setBackgroundColor(0xF0142238);
        dock.setElevation(dp(14));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        floatingTrackTitle = text("Nenhuma música tocando", 12, Color.WHITE, true);
        floatingTrackTitle.setMaxLines(1);
        info.addView(floatingTrackTitle, new LinearLayout.LayoutParams(-1, -2));
        TextView caption = text("PLAYER FLUTUANTE · AI LANGUAGE", 9, 0xFF38BDF8, true);
        info.addView(caption, new LinearLayout.LayoutParams(-1, -2));
        dock.addView(info, new LinearLayout.LayoutParams(0, -1, 1));

        Button previous = button("‹");
        previous.setTextSize(22);
        previous.setOnClickListener(v -> sendPlayerCommand(FloatingPlayerService.ACTION_PREVIOUS_TRACK));
        Button toggle = button("▶ / Ⅱ");
        toggle.setOnClickListener(v -> sendPlayerCommand(FloatingPlayerService.ACTION_TOGGLE_PLAYBACK));
        Button next = button("›");
        next.setTextSize(22);
        next.setOnClickListener(v -> sendPlayerCommand(FloatingPlayerService.ACTION_NEXT_TRACK));
        dock.addView(previous, new LinearLayout.LayoutParams(dp(46), dp(54)));
        dock.addView(toggle, new LinearLayout.LayoutParams(dp(76), dp(54)));
        dock.addView(next, new LinearLayout.LayoutParams(dp(46), dp(54)));
        return dock;
    }

    private String getTranslatedLyrics(String mode) {
        if ("pt".equals(mode)) return translatedPortugueseLyrics;
        if ("en".equals(mode)) return translatedEnglishLyrics;
        return "";
    }

    private void cacheTranslation(String mode, String value) {
        if ("pt".equals(mode)) translatedPortugueseLyrics = value;
        else if ("en".equals(mode)) translatedEnglishLyrics = value;
    }

    private void maybeLoadLyricsForTrack(String uri, String title, String artist, int durationMs) {
        if (uri == null || uri.isEmpty() || uri.equals(currentTrackUri) || uri.equals(lookupPendingUri)) return;
        currentTrackUri = uri;
        lookupPendingUri = uri;
        originalLyrics = "";
        translatedPortugueseLyrics = "";
        translatedEnglishLyrics = "";
        sourceLanguage = "und";
        if (originalView != null) originalView.setText("Buscando a letra da faixa atual desde o início...");
        if (translatedView != null) translatedView.setText("Escolha Português para traduzir a letra.");
        if (synchronizedLyricsView != null) synchronizedLyricsView.setText("Consultando letras sincronizadas para a música atual...");
        String trackTitle = title == null || title.trim().isEmpty() ? fileNameFromUri(uri) : title.trim();
        String trackArtist = artist == null ? "" : artist.trim();
        worker.execute(() -> {
            try {
                LyricsRepository.LyricsResult result = lyricsRepository.find(
                    trackTitle, trackArtist, "", Math.max(0L, durationMs));
                runOnUiThread(() -> {
                    if (destroyed || !uri.equals(currentTrackUri)) return;
                    if (result == null) {
                        synchronizedLyricsView.setText("Não encontramos a letra automaticamente. Você ainda pode buscar pelo título ou colar uma letra LRC.");
                        setStatus("Nenhuma letra correspondente encontrada para " + trackTitle + ".");
                        return;
                    }
                    originalLyrics = result.text;
                    originalView.setText(originalLyrics);
                    translatedView.setText("Letra original carregada. Toque em TRADUZIR LETRA PARA PORTUGUÊS para criar a versão em português.");
                    synchronizedLyricsView.setText(result.synchronizedLyrics
                        ? "Letra sincronizada carregada desde o início. A linha ativa acompanhará a reprodução."
                        : "Letra encontrada, mas sem timestamps LRC; a tradução inteira funciona, porém a sincronização por verso não está disponível.");
                    setStatus("Letra carregada automaticamente · " + result.provider
                        + (result.synchronizedLyrics ? " · sincronizada." : " · sem sincronização."));
                    refreshSynchronizedLyrics();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!destroyed && uri.equals(currentTrackUri)) {
                        synchronizedLyricsView.setText("Falha ao consultar letras. Verifique a conexão e tente novamente.");
                        setStatus("Falha ao buscar letra automática: " + safeMessage(error));
                    }
                });
            }
        });
    }

    private void findLyrics() {
        String track = titleInput.getText().toString().trim();
        String artist = artistInput.getText().toString().trim();
        if (track.isEmpty() || artist.isEmpty()) {
            setStatus("Informe o nome da música e o artista para evitar resultados ambíguos.");
            return;
        }
        setStatus("Consultando o catálogo LRCLIB...");
        worker.execute(() -> {
            try {
                LyricsRepository.LyricsResult result = lyricsRepository.find(track, artist, "", 0L);
                if (result == null) {
                    runOnUiThread(() -> setStatus("Letra não encontrada. Você pode colar uma letra que tenha."));
                    return;
                }
                runOnUiThread(() -> {
                    originalLyrics = result.text;
                    translatedPortugueseLyrics = "";
                    translatedEnglishLyrics = "";
                    sourceLanguage = "und";
                    originalView.setText(originalLyrics);
                    translatedView.setText("A tradução aparecerá aqui.");
                    synchronizedLyricsView.setText(result.synchronizedLyrics
                        ? "Letra LRC carregada. A linha ativa acompanhará a posição da música."
                        : "Letra sem timestamps. Para sincronização por linha, use um arquivo LRC.");
                    setStatus("Letra encontrada em " + result.provider
                        + (result.synchronizedLyrics ? " · timestamps LRC preservados." : " · sem timestamps."));
                    lastRenderedMode = "";
                });
            } catch (Exception error) {
                runOnUiThread(() -> setStatus("Falha ao buscar letra: " + safeMessage(error)));
            }
        });
    }

    private void selectMode(String mode) {
        selectedMode = mode;
        updateModeButtons();
        lastRenderedMode = "";
        if ("original".equals(mode)) {
            translatedView.setText(originalLyrics.isEmpty() ? "Nenhuma letra carregada." : originalLyrics);
            setStatus("Modo original selecionado.");
            refreshSynchronizedLyrics();
        } else if (!originalLyrics.isEmpty()) {
            if (getTranslatedLyrics(mode).isEmpty()) translateLyrics();
            else {
                translatedView.setText(getTranslatedLyrics(mode));
                refreshSynchronizedLyrics();
            }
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
        if (originalLyrics.trim().isEmpty()) {
            setStatus("Busque ou cole uma letra primeiro.");
            return;
        }
        if ("original".equals(selectedMode)) {
            translatedView.setText(originalLyrics);
            refreshSynchronizedLyrics();
            setStatus("Modo original: nenhum processamento aplicado.");
            return;
        }

        final String source = originalLyrics;
        final String target = selectedMode;
        setStatus("Identificando idioma e preparando o modelo de tradução...");
        worker.execute(() -> {
            Translator translator = null;
            LanguageIdentifier identifier = null;
            try {
                String sample = source.replaceAll("\\[[0-9]{1,3}:[0-9]{2}(?:[.:][0-9]{1,3})?\\]", " ")
                    .replaceAll("\\s+", " ").trim();
                if (sample.length() > 4000) sample = sample.substring(0, 4000);
                if (sample.isEmpty()) throw new IllegalStateException("A letra não contém texto para traduzir.");

                identifier = LanguageIdentification.getClient();
                String detected = Tasks.await(identifier.identifyLanguage(sample));
                if (detected == null || "und".equals(detected)) {
                    throw new IllegalStateException("Não foi possível identificar o idioma da letra.");
                }
                String sourceCode = TranslateLanguage.fromLanguageTag(detected);
                String targetCode = "pt".equals(target) ? TranslateLanguage.PORTUGUESE : TranslateLanguage.ENGLISH;
                if (sourceCode == null || !TranslateLanguage.getAllLanguages().contains(sourceCode)) {
                    throw new IllegalStateException("O idioma identificado (" + detected + ") não é compatível com o tradutor local.");
                }
                if (sourceCode.equals(targetCode)) {
                    String same = source;
                    runOnUiThread(() -> {
                        sourceLanguage = detected;
                        cacheTranslation(target, same);
                        translatedView.setText(same);
                        refreshSynchronizedLyrics();
                        setStatus("A letra já está no idioma escolhido.");
                    });
                    return;
                }

                TranslatorOptions options = new TranslatorOptions.Builder()
                    .setSourceLanguage(sourceCode).setTargetLanguage(targetCode).build();
                translator = Translation.getClient(options);
                Tasks.await(translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()));
                String result = translatePreservingLrc(source, translator);
                cacheTranslation(target, result);
                sourceLanguage = detected;
                runOnUiThread(() -> {
                    if (target.equals(selectedMode)) translatedView.setText(result);
                    refreshSynchronizedLyrics();
                    setStatus("Tradução concluída no aparelho · " + sourceCode + " → " + targetCode + ". Os timestamps LRC foram mantidos.");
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
            } else if (LRC_METADATA.matcher(line).matches()) {
                if (output.length() > 0) output.append((char) 10);
                output.append(line);
                continue;
            }
            String translated = body.trim().isEmpty() ? body : Tasks.await(translator.translate(body));
            if (output.length() > 0) output.append((char) 10);
            output.append(prefix).append(translated);
        }
        return output.toString();
    }

    private void refreshPlaybackStudio() {
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        String uri = prefs.getString("session_uri", "");
        String title = prefs.getString("session_title", "");
        String artist = prefs.getString("session_artist", "Artista desconhecido");
        boolean playing = prefs.getBoolean("session_playing", false);
        long updatedAt = prefs.getLong("session_updated_at", 0L);
        int duration = Math.max(0, prefs.getInt("session_duration", 0));
        long position = Math.max(0, prefs.getInt("session_position", 0));
        if (playing && updatedAt > 0L) position += Math.max(0L, System.currentTimeMillis() - updatedAt);
        if (duration > 0) position = Math.min(position, duration);

        if (uri.isEmpty()) {
            playbackTitle.setText("Nenhuma faixa ativa");
            if (floatingTrackTitle != null) floatingTrackTitle.setText("Nenhuma música tocando");
            playbackArtist.setText("Abra a biblioteca e inicie uma música no SOUNDIFY.");
            playbackTime.setText("00:00 / 00:00");
            if (!userSeeking) playbackSeek.setProgress(0);
        } else {
            playbackTitle.setText(title.isEmpty() ? fileNameFromUri(uri) : title);
            if (floatingTrackTitle != null) floatingTrackTitle.setText((title.isEmpty() ? fileNameFromUri(uri) : title) + (playing ? "  •  TOCANDO" : "  •  PAUSADO"));
            maybeLoadLyricsForTrack(uri, title, artist, duration);
            playbackArtist.setText(artist + (playing ? "  ·  TOCANDO" : "  ·  PAUSADO"));
            playbackTime.setText(formatTime(position) + " / " + formatTime(duration));
            if (!userSeeking) {
                playbackSeek.setMax(1000);
                playbackSeek.setProgress(duration > 0 ? (int) Math.min(1000L, position * 1000L / duration) : 0);
            }
        }
        refreshSynchronizedLyrics(position);
    }

    private void refreshSynchronizedLyrics() {
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        long position = Math.max(0, prefs.getInt("session_position", 0));
        long updatedAt = prefs.getLong("session_updated_at", 0L);
        if (prefs.getBoolean("session_playing", false) && updatedAt > 0L) {
            position += Math.max(0L, System.currentTimeMillis() - updatedAt);
        }
        refreshSynchronizedLyrics(position);
    }

    private void refreshSynchronizedLyrics(long positionMs) {
        String display = "original".equals(selectedMode) ? originalLyrics : getTranslatedLyrics(selectedMode);
        if (display == null || display.isEmpty()) {
            synchronizedLyricsView.setText("Carregue uma letra para acompanhar a reprodução.");
            return;
        }
        SynchronizedLyricsManager.Timeline timeline = SynchronizedLyricsManager.parse(display);
        int activeLine = timeline.findActiveLine(positionMs);
        String[] lines = display.split("\\r?\\n", -1);
        SpannableStringBuilder styled = new SpannableStringBuilder();
        int activeStart = -1;
        int activeEnd = -1;
        for (int i = 0; i < lines.length; i++) {
            int start = styled.length();
            styled.append(lines[i]);
            if (i == activeLine) {
                activeStart = start;
                activeEnd = styled.length();
            }
            if (i < lines.length - 1) styled.append((char) 10);
        }
        if (activeStart >= 0 && activeEnd > activeStart) {
            styled.setSpan(new ForegroundColorSpan(0xFF38BDF8), activeStart, activeEnd, 0);
            styled.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), activeStart, activeEnd, 0);
        }
        if (!"original".equals(selectedMode) && getTranslatedLyrics(selectedMode).isEmpty()) {
            synchronizedLyricsView.setText("Tradução ainda não carregada. Selecione o idioma e aguarde o processamento.");
        } else {
            synchronizedLyricsView.setText(styled);
        }
    }

    private void sendPlayerCommand(String action) {
        Intent command = new Intent(this, FloatingPlayerService.class);
        command.setAction(action);
        startPlayerService(command);
    }

    private void startPlayerService(Intent command) {
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(command);
            else startService(command);
        } catch (Exception error) {
            setStatus("Não foi possível enviar o comando ao player: " + safeMessage(error));
        }
    }

    private String fileNameFromUri(String value) {
        try {
            String last = android.net.Uri.parse(value).getLastPathSegment();
            return last == null ? "Faixa atual" : last;
        } catch (Exception ignored) {
            return "Faixa atual";
        }
    }

    private String formatTime(long ms) {
        long seconds = Math.max(0L, ms / 1000L);
        return String.format(Locale.getDefault(), "%02d:%02d", seconds / 60L, seconds % 60L);
    }

    private void section(LinearLayout root, String label) {
        TextView heading = text(label, 15, 0xFF38BDF8, true);
        root.addView(heading, params(0, 18, 0, 9));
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
        button.setTextSize(11);
        button.setAllCaps(false);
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
        p.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return p;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        uiHandler.removeCallbacks(playbackRefresh);
        worker.shutdownNow();
        super.onDestroy();
    }
}
