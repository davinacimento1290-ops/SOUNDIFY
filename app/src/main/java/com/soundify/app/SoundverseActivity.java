package com.soundify.app;

import android.app.Activity;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Account, authorized audio upload, async generation tracking and in-app result playback. */
public final class SoundverseActivity extends Activity {
    private static final int REQUEST_AUDIO = 8301;
    private static final int REQUEST_REFERENCE_AUDIO = 8302;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private EditText emailInput;
    private EditText passwordInput;
    private TextView referenceAudioStatus;
    private TextView authStatus;
    private TextView audioStatus;
    private TextView jobStatus;
    private Button generateButton;
    private Button playButton;
    private String token = "";
    private String taskId = "";
    private File selectedAudio;
    private File selectedReferenceAudio;
    private String selectedReferenceAudioName = "reference.mp3";
    private String selectedAudioName = "audio.mp3";
    private File generatedAudio;
    private MediaPlayer player;
    private boolean destroyed;
    private boolean polling;

    private final Runnable pollJob = new Runnable() {
        @Override public void run() {
            if (destroyed || !polling || taskId.isEmpty()) return;
            worker.execute(() -> {
                try {
                    JSONObject job = SoundifyApiClient.getVoiceConversion(taskId, token);
                    String state = job.optString("status", "processing").toLowerCase(java.util.Locale.ROOT);
                    String url = job.optString("audio_url", "");
                    runOnUiThread(() -> handleJobState(state));
                } catch (Exception error) {
                    runOnUiThread(() -> {
                        if (!destroyed) {
                            jobStatus.setText("Não foi possível atualizar o processamento: " + safe(error) + " · nova tentativa em alguns segundos.");
                            handler.postDelayed(pollJob, 8000L);
                        }
                    });
                }
            });
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        try {
            token = SoundifySessionStore.load(this);
            authStatus.setText(token.isEmpty() ? "Entre na sua conta para enviar áudio." : "Sessão protegida encontrada neste aparelho.");
        } catch (Exception error) {
            SoundifySessionStore.clear(this);
            authStatus.setText("A sessão salva não pôde ser lida. Entre novamente.");
        }
        taskId = getPreferences(MODE_PRIVATE).getString("active_task_id", "");
        if (!taskId.isEmpty() && !taskId.startsWith("sx_")) {
            getPreferences(MODE_PRIVATE).edit().remove("active_task_id").apply();
            taskId = "";
        }
        if (!taskId.isEmpty() && !token.isEmpty() && SoundifyApiClient.isConfigured()) {
            polling = true;
            jobStatus.setText("Retomando acompanhamento da geração anterior...");
            handler.post(pollJob);
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(24));
        root.setBackgroundColor(0xFF070D19);
        scroll.addView(root);

        TextView title = text("SOUNDIFY · SOULX SINGER", 25, 0xFF38BDF8, true);
        root.addView(title);
        root.addView(text("Conversão de voz cantada com IA. A letra e a melodia da faixa original são preservadas.", 14, 0xFFB8C7DA, false), params(0, 5, 0, 16));

        root.addView(text("CONTA SOUNDIFY", 13, 0xFF38BDF8, true));
        emailInput = input("E-mail da conta");
        emailInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        passwordInput = input("Senha (mínimo 10 caracteres)");
        passwordInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(emailInput, params(0, 7, 0, 5));
        root.addView(passwordInput, params(0, 5, 0, 7));
        LinearLayout authButtons = new LinearLayout(this);
        authButtons.setOrientation(LinearLayout.HORIZONTAL);
        Button login = button("ENTRAR");
        login.setOnClickListener(v -> authenticate(false));
        Button register = button("CRIAR CONTA");
        register.setOnClickListener(v -> authenticate(true));
        authButtons.addView(login, new LinearLayout.LayoutParams(0, dp(48), 1));
        authButtons.addView(register, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(authButtons, params(0, 0, 0, 5));
        Button logout = button("SAIR DA CONTA NESTE APARELHO");
        logout.setOnClickListener(v -> {
            token = "";
            polling = false;
            handler.removeCallbacks(pollJob);
            SoundifySessionStore.clear(this);
            authStatus.setText("Sessão encerrada neste aparelho.");
            updateControls();
        });
        root.addView(logout, params(0, 0, 0, 6));
        authStatus = text("Verificando configuração...", 12, 0xFFFBBF24, false);
        root.addView(authStatus, params(0, 0, 0, 14));

        root.addView(text("VOZ DE REFERÊNCIA", 13, 0xFF38BDF8, true));
        Button chooseReference = button("SELECIONAR VOZ DE REFERÊNCIA");
        chooseReference.setOnClickListener(v -> chooseAudio(true));
        root.addView(chooseReference, params(0, 7, 0, 5));
        referenceAudioStatus = text("Selecione uma gravação vocal limpa e autorizada (máximo 60 MiB).", 12, 0xFFB8C7DA, false);
        root.addView(referenceAudioStatus, params(0, 0, 0, 14));

        root.addView(text("MÚSICA DE ORIGEM", 13, 0xFF38BDF8, true));
        Button choose = button("SELECIONAR MÚSICA");
        choose.setOnClickListener(v -> chooseAudio(false));
        root.addView(choose, params(0, 7, 0, 5));
        audioStatus = text("Nenhuma música selecionada. Máximo: 60 MiB.", 12, 0xFFB8C7DA, false);
        root.addView(audioStatus, params(0, 0, 0, 12));

        jobStatus = text("O processamento exige backend, worker CUDA e modelos SoulX instalados.", 13, 0xFFFBBF24, false);
        root.addView(jobStatus, params(0, 0, 0, 12));
        playButton = button("REPRODUZIR ÁUDIO GERADO");
        playButton.setEnabled(false);
        playButton.setOnClickListener(v -> playGenerated());
        root.addView(playButton, params(0, 0, 0, 10));

        TextView note = text("Privacidade e consentimento: use apenas uma voz de referência que você tenha autorização explícita para utilizar. O SoulX-SVC altera o timbre e preserva letra e melodia; não traduz a música. Cada arquivo pode ter até 60 MiB.", 11, 0xFF8193AA, false);
        root.addView(note);
        setContentView(scroll);
        updateControls();
    }

    private void authenticate(boolean create) {
        if (!SoundifyApiClient.isConfigured()) {
            authStatus.setText("Backend ainda não configurado nesta versão. A implantação e o domínio HTTPS vêm antes do login.");
            return;
        }
        String email = emailInput.getText().toString().trim();
        String password = passwordInput.getText().toString();
        if (email.isEmpty() || password.isEmpty()) {
            authStatus.setText("Informe e-mail e senha.");
            return;
        }
        authStatus.setText(create ? "Solicitando criação de conta..." : "Entrando...");
        worker.execute(() -> {
            try {
                JSONObject result = create ? SoundifyApiClient.register(email, password)
                        : SoundifyApiClient.login(email, password);
                String access = result.optString("access_token", "");
                if (access.isEmpty()) throw new IllegalStateException("O servidor não retornou uma sessão válida.");
                SoundifySessionStore.save(this, access);
                runOnUiThread(() -> {
                    token = access;
                    authStatus.setText("Conta conectada. Sessão protegida neste aparelho.");
                    updateControls();
                });
            } catch (Exception error) {
                runOnUiThread(() -> authStatus.setText("Não foi possível autenticar: " + safe(error)));
            }
        });
    }

    private void chooseAudio(boolean reference) {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("audio/*");
        picker.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/mp4"});
        picker.putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try {
            startActivityForResult(picker, reference ? REQUEST_REFERENCE_AUDIO : REQUEST_AUDIO);
        } catch (Exception error) {
            (reference ? referenceAudioStatus : audioStatus).setText("Não foi possível abrir o seletor de arquivos.");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        boolean referenceRequest = requestCode == REQUEST_REFERENCE_AUDIO;
        if ((!referenceRequest && requestCode != REQUEST_AUDIO)
                || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }
        TextView status = referenceRequest ? referenceAudioStatus : audioStatus;
        status.setText("Preparando arquivo e verificando o limite de 60 MiB...");
        worker.execute(() -> {
            File staged = null;
            try {
                staged = SoundifyApiClient.copySelectedAudio(this, uri);
                File ready = staged;
                String name = SoundifyApiClient.queryName(this, uri);
                runOnUiThread(() -> {
                    if (destroyed) {
                        ready.delete();
                        return;
                    }
                    if (referenceRequest) {
                        if (selectedReferenceAudio != null && selectedReferenceAudio.exists()) selectedReferenceAudio.delete();
                        selectedReferenceAudio = ready;
                        selectedReferenceAudioName = name;
                    } else {
                        if (selectedAudio != null && selectedAudio.exists()) selectedAudio.delete();
                        selectedAudio = ready;
                        selectedAudioName = name;
                    }
                    status.setText(name + " · " + ready.length() + " bytes · pronto para envio.");
                    updateControls();
                });
            } catch (Exception error) {
                if (staged != null) staged.delete();
                runOnUiThread(() -> status.setText("Arquivo recusado: " + safe(error)));
            }
        });
    }

    private void submitGeneration() {
        if (token.isEmpty()) {
            jobStatus.setText("Entre na conta SOUNDIFY antes de enviar.");
            return;
        }
        if (selectedReferenceAudio == null || !selectedReferenceAudio.isFile()) {
            jobStatus.setText("Selecione primeiro a voz de referência.");
            return;
        }
        if (selectedAudio == null || !selectedAudio.isFile()) {
            jobStatus.setText("Selecione a música de origem.");
            return;
        }
        if (!SoundverseUploadPolicy.isAllowed(selectedReferenceAudio.length())
                || !SoundverseUploadPolicy.isAllowed(selectedAudio.length())) {
            jobStatus.setText("Cada arquivo deve ter até 60 MiB.");
            return;
        }

        generateButton.setEnabled(false);
        jobStatus.setText("Enviando os dois arquivos ao backend seguro...");
        File reference = selectedReferenceAudio;
        String referenceName = selectedReferenceAudioName;
        File source = selectedAudio;
        String sourceName = selectedAudioName;
        String accessToken = token;
        worker.execute(() -> {
            try {
                JSONObject result = SoundifyApiClient.createVoiceConversion(
                        reference, referenceName, source, sourceName, accessToken);
                String id = result.optString("task_id", "");
                if (id.isEmpty()) throw new IllegalStateException("O servidor não retornou o identificador da tarefa.");
                runOnUiThread(() -> {
                    taskId = id;
                    getPreferences(MODE_PRIVATE).edit().putString("active_task_id", id).apply();
                    polling = true;
                    jobStatus.setText("Tarefa SoulX criada: " + id + " · aguardando worker CUDA.");
                    handler.removeCallbacks(pollJob);
                    handler.post(pollJob);
                    updateControls();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    jobStatus.setText("Não foi possível iniciar o processamento: " + safe(error));
                    updateControls();
                });
            }
        });
    }

    private void handleJobState(String state) {
        if (destroyed) return;
        if (state.equals("completed")) {
            polling = false;
            jobStatus.setText("Conversão concluída. Baixando o WAV...");
            String completedTaskId = taskId;
            String accessToken = token;
            worker.execute(() -> {
                try {
                    String safeTaskId = completedTaskId.replaceAll("[^A-Za-z0-9_-]", "_");
                    File output = new File(getCacheDir(), "soundify-soulx-" + safeTaskId + ".wav");
                    SoundifyApiClient.downloadVoiceConversion(completedTaskId, accessToken, output);
                    runOnUiThread(() -> {
                        generatedAudio = output;
                        getPreferences(MODE_PRIVATE).edit().remove("active_task_id").apply();
                        taskId = "";
                        jobStatus.setText("Áudio convertido recebido e pronto para reprodução.");
                        playButton.setEnabled(true);
                        updateControls();
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> {
                        jobStatus.setText("A conversão terminou, mas o download falhou: " + safe(error));
                        updateControls();
                    });
                }
            });
        } else if (state.equals("failed")) {
            polling = false;
            getPreferences(MODE_PRIVATE).edit().remove("active_task_id").apply();
            taskId = "";
            jobStatus.setText("O worker não conseguiu concluir a conversão. Verifique a configuração do SoulX.");
            updateControls();
        } else {
            jobStatus.setText("SoulX processando · estado: " + state + ".");
            handler.postDelayed(pollJob, 4000L);
        }
    }

    private void playGenerated() {
        if (generatedAudio == null || !generatedAudio.isFile()) {
            jobStatus.setText("Nenhum áudio gerado disponível.");
            return;
        }
        try {
            releasePlayer();
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setDataSource(generatedAudio.getAbsolutePath());
            player.setOnPreparedListener(MediaPlayer::start);
            player.setOnCompletionListener(mp -> playButton.setText("REPRODUZIR ÁUDIO GERADO"));
            player.setOnErrorListener((mp, what, extra) -> {
                jobStatus.setText("Não foi possível reproduzir o áudio recebido.");
                releasePlayer();
                return true;
            });
            playButton.setText("CARREGANDO ÁUDIO...");
            player.prepareAsync();
            jobStatus.setText("Preparando reprodução...");
        } catch (Exception error) {
            jobStatus.setText("Falha ao abrir o áudio gerado: " + safe(error));
            releasePlayer();
        }
    }

    private void updateControls() {
        if (generateButton != null) generateButton.setEnabled(token.length() > 0 && selectedReferenceAudio != null
                && selectedReferenceAudio.isFile() && selectedAudio != null && selectedAudio.isFile()
                && !polling && SoundifyApiClient.isConfigured());
        if (playButton != null && generatedAudio != null && generatedAudio.isFile()) playButton.setEnabled(true);
    }

    private void releasePlayer() {
        if (player != null) {
            try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) { }
            player.release();
            player = null;
        }
        if (playButton != null) playButton.setText("REPRODUZIR ÁUDIO GERADO");
    }

    private String safe(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private EditText input(String hint) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setHintTextColor(0xFF718096);
        field.setTextColor(0xFFFFFFFF);
        field.setTextSize(14);
        field.setBackgroundColor(0xFF142238);
        return field;
    }

    private Button button(String label) {
        Button value = new Button(this);
        value.setText(label);
        value.setTextSize(11);
        value.setAllCaps(false);
        value.setTextColor(0xFFFFFFFF);
        value.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF075985));
        return value;
    }

    private LinearLayout.LayoutParams params(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams value = new LinearLayout.LayoutParams(-1, -2);
        value.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return value;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        polling = false;
        handler.removeCallbacksAndMessages(null);
        releasePlayer();
        worker.shutdownNow();
        if (selectedAudio != null && selectedAudio.exists()) selectedAudio.delete();
        if (selectedReferenceAudio != null && selectedReferenceAudio.exists()) selectedReferenceAudio.delete();
        super.onDestroy();
    }
}
