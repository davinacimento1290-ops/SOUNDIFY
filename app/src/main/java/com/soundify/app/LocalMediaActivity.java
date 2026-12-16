package com.soundify.app;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Native replacement for MEDIABOX /musica local SnapTube browser.
 * Reads selected SAF folders directly; media bytes are never uploaded.
 */
public final class LocalMediaActivity extends Activity {
    private static final int REQUEST_FOLDER = 7301;
    private static final int MAX_FILES = 5000;
    private static final int MAX_DEPTH = 8;

    private final ArrayList<Track> tracks = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private LinearLayout trackList;
    private TextView status;
    private TextView nowPlaying;
    private TextView playPause;
    private TextView timeLabel;
    private Button repeatButton;
    // 0 = off, 1 = repeat list, 2 = repeat current track.
    private int repeatMode = 0;
    private SeekBar seekBar;
    private SurfaceView videoSurface;
    private boolean userSeeking;
    private int currentIndex = -1;

    private final Runnable progressUpdater = new Runnable() {
        @Override public void run() {
            if (player != null && !userSeeking) {
                long duration = Math.max(0L, player.getDuration());
                long position = Math.max(0L, player.getCurrentPosition());
                if (duration > 0L) {
                    seekBar.setMax((int) Math.min(Integer.MAX_VALUE, duration));
                    seekBar.setProgress((int) Math.min(Integer.MAX_VALUE, position));
                }
                timeLabel.setText(formatTime(position) + " / " + formatTime(duration));
                playPause.setText(player.isPlaying() ? "PAUSAR" : "REPRODUZIR");
            }
            handler.postDelayed(this, 500L);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildInterface();
        player = new ExoPlayer.Builder(getApplicationContext()).build();
        player.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean isPlaying) {
                playPause.setText(isPlaying ? "PAUSAR" : "REPRODUZIR");
            }
            @Override public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_ENDED) {
                    if (repeatMode == 2 && player != null) {
                        player.seekTo(0L);
                        player.play();
                    } else if (repeatMode == 1) {
                        playNext();
                    } else if (currentIndex >= 0 && currentIndex + 1 < tracks.size()) {
                        playIndex(currentIndex + 1);
                    } else {
                        playPause.setText("REPRODUZIR");
                        status.setText("Fim da reprodução.");
                    }
                }
            }
        });
        handler.post(progressUpdater);
    }

    private void buildInterface() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(12));
        root.setBackgroundColor(Color.rgb(7, 13, 25));

        TextView title = text("BIBLIOTECA LOCAL", 22, 0xFF38BDF8, true);
        root.addView(title, matchWrap());
        TextView description = text("Reproduza arquivos MP3 e MP4 diretamente do armazenamento escolhido. Nenhum arquivo é enviado ao servidor.", 13, 0xFFB8C7DA, false);
        root.addView(description, matchWrapWithMargins(0, dp(6), 0, dp(12)));

        Button choose = new Button(this);
        choose.setText("SELECIONAR PASTA (SNAPTUBE)");
        choose.setOnClickListener(v -> chooseFolder());
        root.addView(choose, matchWrapWithMargins(0, 0, 0, dp(10)));

        status = text("Selecione a pasta que contém suas músicas e vídeos.", 13, 0xFFCBD5E1, false);
        root.addView(status, matchWrapWithMargins(0, 0, 0, dp(8)));

        videoSurface = new SurfaceView(this);
        videoSurface.setBackgroundColor(Color.BLACK);
        root.addView(videoSurface, new LinearLayout.LayoutParams(-1, dp(210)));

        nowPlaying = text("Nenhuma mídia selecionada.", 14, Color.WHITE, true);
        root.addView(nowPlaying, matchWrapWithMargins(0, dp(10), 0, dp(4)));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        Button previous = new Button(this);
        previous.setText("ANTERIOR");
        previous.setOnClickListener(v -> playIndex(Math.max(0, currentIndex - 1)));
        controls.addView(previous, new LinearLayout.LayoutParams(0, dp(48), 1));
        playPause = text("REPRODUZIR", 12, 0xFF38BDF8, true);
        playPause.setGravity(Gravity.CENTER);
        playPause.setOnClickListener(v -> togglePlayback());
        controls.addView(playPause, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button next = new Button(this);
        next.setText("PRÓXIMA");
        next.setOnClickListener(v -> playNext());
        controls.addView(next, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(controls);

        repeatButton = new Button(this);
        updateRepeatButton();
        repeatButton.setOnClickListener(v -> {
            repeatMode = (repeatMode + 1) % 3;
            updateRepeatButton();
        });
        root.addView(repeatButton, matchWrapWithMargins(0, dp(6), 0, dp(4)));

        seekBar = new SeekBar(this);
        seekBar.setMax(1000);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { }
            @Override public void onStartTrackingTouch(SeekBar bar) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                userSeeking = false;
                if (player != null && player.getDuration() > 0L) {
                    player.seekTo((long) (bar.getProgress() / 1000.0 * player.getDuration()));
                }
            }
        });
        root.addView(seekBar, matchWrap());
        timeLabel = text("00:00 / 00:00", 12, 0xFF94A3B8, false);
        root.addView(timeLabel, matchWrap());

        TextView listTitle = text("ARQUIVOS ENCONTRADOS", 14, 0xFF38BDF8, true);
        root.addView(listTitle, matchWrapWithMargins(0, dp(14), 0, dp(6)));
        ScrollView scroll = new ScrollView(this);
        trackList = new LinearLayout(this);
        trackList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(trackList);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private void chooseFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_FOLDER);
        } catch (Exception e) {
            Toast.makeText(this, "O seletor de pastas não está disponível neste dispositivo.", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_FOLDER || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri tree = data.getData();
        try {
            int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            getContentResolver().takePersistableUriPermission(tree, flags & Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }
        tracks.clear();
        trackList.removeAllViews();
        status.setText("Lendo a pasta selecionada...");
        new Thread(() -> {
            ArrayList<Track> found = new ArrayList<>();
            try {
                String rootId = DocumentsContract.getTreeDocumentId(tree);
                Uri rootDocument = DocumentsContract.buildDocumentUriUsingTree(tree, rootId);
                scanDirectory(tree, rootDocument, found, new HashSet<>(), 0);
                Collections.sort(found, Comparator.comparing(t -> t.name.toLowerCase(Locale.ROOT)));
                runOnUiThread(() -> showTracks(found));
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("Não foi possível ler esta pasta: " + safeMessage(e)));
            }
        }, "soundify-local-media-scan").start();
    }

    private void scanDirectory(Uri tree, Uri directory, ArrayList<Track> output, Set<String> visited, int depth) {
        if (depth > MAX_DEPTH || output.size() >= MAX_FILES) return;
        String documentId = DocumentsContract.getDocumentId(directory);
        if (!visited.add(documentId)) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId);
        String[] columns = { DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE };
        try (Cursor cursor = getContentResolver().query(children, columns, null, null, null)) {
            if (cursor == null) return;
            int idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE);
            while (cursor.moveToNext() && output.size() < MAX_FILES) {
                String id = cursor.getString(idColumn);
                String name = cursor.getString(nameColumn);
                String mime = cursor.getString(mimeColumn);
                Uri child = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    scanDirectory(tree, child, output, visited, depth + 1);
                } else if (isSupported(name)) {
                    output.add(new Track(name == null ? "Arquivo de mídia" : name, child,
                            name != null && name.toLowerCase(Locale.ROOT).endsWith(".mp4")));
                }
            }
        }
    }

    private boolean isSupported(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".mp3") || lower.endsWith(".mp4");
    }

    private void showTracks(ArrayList<Track> found) {
        tracks.clear();
        tracks.addAll(found);
        trackList.removeAllViews();
        int audio = 0, video = 0;
        for (int i = 0; i < tracks.size(); i++) {
            final int index = i;
            Track track = tracks.get(i);
            if (track.video) video++; else audio++;
            Button item = new Button(this);
            item.setText((track.video ? "▶  " : "♫  ") + track.name);
            item.setAllCaps(false);
            item.setOnClickListener(v -> playIndex(index));
            trackList.addView(item, matchWrapWithMargins(0, dp(2), 0, dp(2)));
        }
        status.setText(found.size() + " arquivo(s) encontrado(s): " + audio + " MP3 e " + video + " MP4."
                + (found.size() >= MAX_FILES ? " Limite de leitura atingido." : ""));
        if (found.isEmpty()) status.setText("Nenhum MP3 ou MP4 encontrado nesta pasta.");
    }

    private void updateRepeatButton() {
        if (repeatButton == null) return;
        repeatButton.setText(repeatMode == 0 ? "↻  REPETIR: DESLIGADO"
                : repeatMode == 1 ? "↻  REPETIR: LISTA" : "↻  REPETIR: MÚSICA ATUAL");
        repeatButton.setAllCaps(false);
    }

    private void playIndex(int index) {
        if (player == null || index < 0 || index >= tracks.size()) return;
        currentIndex = index;
        Track track = tracks.get(index);
        videoSurface.setVisibility(track.video ? View.VISIBLE : View.GONE);
        player.clearVideoSurface();
        if (track.video) player.setVideoSurfaceView(videoSurface);
        nowPlaying.setText((track.video ? "Reproduzindo vídeo: " : "Tocando áudio: ") + track.name);
        player.setMediaItem(MediaItem.fromUri(track.uri));
        player.prepare();
        player.play();
        playPause.setText("PAUSAR");
    }

    private void togglePlayback() {
        if (player == null) return;
        if (player.isPlaying()) player.pause();
        else if (currentIndex >= 0) player.play();
        else if (!tracks.isEmpty()) playIndex(0);
    }

    private void playNext() {
        if (tracks.isEmpty()) return;
        int next = currentIndex < 0 ? 0 : (currentIndex + 1) % tracks.size();
        playIndex(next);
    }

    private String formatTime(long ms) {
        long seconds = Math.max(0L, ms / 1000L);
        return String.format(Locale.getDefault(), "%02d:%02d", seconds / 60L, seconds % 60L);
    }

    private String safeMessage(Exception e) {
        return e.getMessage() == null ? "erro de leitura" : e.getMessage();
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    private LinearLayout.LayoutParams matchWrapWithMargins(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams p = matchWrap();
        p.setMargins(left, top, right, bottom);
        return p;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(progressUpdater);
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }

    private static final class Track {
        final String name;
        final Uri uri;
        final boolean video;
        Track(String name, Uri uri, boolean video) {
            this.name = name;
            this.uri = uri;
            this.video = video;
        }
    }
}
