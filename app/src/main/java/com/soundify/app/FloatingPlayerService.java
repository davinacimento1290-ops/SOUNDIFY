package com.soundify.app;

// SOUNDIFY music player: floating tab and background audio playback.

import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.MediaPlayer;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.media.MediaMetadataRetriever;
import android.media.audiofx.Equalizer;
import android.media.audiofx.Visualizer;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.CheckBox;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.BackgroundColorSpan;
import android.text.style.StyleSpan;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.content.ContentValues;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;
import org.json.JSONArray;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.UUID;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FloatingPlayerService extends Service {
    public static final String ACTION_STOP = "com.soundify.app.FLOATING_STOP";
    public static final String ACTION_ADD_TRACKS = "com.soundify.app.ADD_MUSIC_TRACKS";
    public static final String ACTION_TOGGLE_PLAYBACK = "com.soundify.app.TOGGLE_PLAYBACK";
    public static final String ACTION_NEXT_TRACK = "com.soundify.app.NEXT_TRACK";
    public static final String ACTION_PREVIOUS_TRACK = "com.soundify.app.PREVIOUS_TRACK";
    public static final String ACTION_SEEK_TO = "com.soundify.app.SEEK_TO";
    private static final String CHANNEL_ID = "soundify_music_playback";
    private static final int NOTIFICATION_ID = 4103;

    private WindowManager windowManager;
    private TextView bubble;
    private View panel;
    private WindowManager.LayoutParams bubbleParams;
    private boolean bubbleAttached = false;
    private ProgressBar progressBar;
    private LinearLayout playerContent;
    private LinearLayout playerHome;
    private LinearLayout playerLibraryScreen;
    private LinearLayout playerModuleScreen;
    private LinearLayout playlistContainer;
    private TextView musicStatus;
    private TextView homePlaybackTitle;
    private TextView homePlaybackSubtitle;
    private Button homePlaybackButton;
    private TextView nowPlayingTitle;
    private TextView nowPlayingSubtitle;
    private ImageView nowPlayingCover;
    private Button nowPlayingFavoriteButton;
    private String nowPlayingCoverKey = "";
    private View nowPlayingGestureSurface;
    private SeekBar musicSeekBar;
    private SeekBar musicVolumeBar;
    private TextView playbackTimeText;
    private boolean userSeeking = false;
    private EditText musicSearchInput;
    private String musicSearchQuery = "";
    private String musicSortMode = "added";
    private Button musicPlayButton;
    private Media3PlaybackEngine musicPlayer;
    private Media3PlaybackEngine crossfadePlayer;
    private final CrossfadeController crossfadeController = new CrossfadeController();
    private int crossfadeTargetIndex = -1;
    private boolean crossfadePrepared;
    private boolean crossfadeStarted;
    private long crossfadeDurationMs;
    private MediaSession mediaSession;
    private AudioFocusRequest musicAudioFocusRequest;
    private boolean pausedByAudioFocus = false;
    private boolean audioDucked = false;
    private final AudioManager.OnAudioFocusChangeListener musicAudioFocusListener = this::handleMusicAudioFocusChange;
    private Equalizer musicEqualizer;
    private TextView lyricsDisplay;
    private TextView lyricsTrackLabel;
    private TextView lyricsTimingLabel;
    private int lastLyricsSecond = -1;
    private ScrollView lyricsScroll;
    private final HashMap<String, String> trackLyrics = new HashMap<>();
    private final LyricsRepository lyricsRepository = new LyricsRepository();
    private final JSONObject lyricLookupChecked = new JSONObject();
    private boolean lyricsScanRunning = false;
    private String lastRenderedLyricsUri = null;
    private String lastRenderedLyricsText = null;
    private int lastRenderedLyricsLine = Integer.MIN_VALUE;
    private String cachedTimelineLyrics = null;
    private SynchronizedLyricsManager.Timeline cachedLyricsTimeline;
    private String currentLyricsUri = null;
    private final ArrayList<String> musicUris = new ArrayList<>();
    private final ArrayList<String> musicTrashUris = new ArrayList<>();
    private final HashMap<String, JSONObject> musicMetadata = new HashMap<>();
    private final HashMap<String, ArrayList<String>> musicPlaylists = new HashMap<>();
    private final LinkedHashSet<String> favoriteMusicUris = new LinkedHashSet<>();
    private final ArrayList<String> playbackQueue = new ArrayList<>();
    private boolean shuffleEnabled = false;
    private int repeatMode = 0; // 0=desligado, 1=fila, 2=faixa
    private int currentMusicIndex = -1;
    private final ArrayList<JSONObject> playbackHistory = new ArrayList<>();
    private long sleepTimerDeadline = 0L;
    private long chronometerElapsedMs = 0L;
    private long chronometerStartedAt = 0L;
    private boolean chronometerRunning = false;
    private TextView chronometerDisplay;
    private TextView chronometerStatus;
    private Button chronometerToggleButton;
    private final Runnable chronometerTicker = new Runnable() {
        @Override public void run() {
            if (!chronometerRunning) return;
            long elapsed = currentChronometerElapsed();
            if (chronometerDisplay != null) chronometerDisplay.setText(formatChronometerTime(elapsed));
            handler.postDelayed(this, 100L);
        }
    };
    private long pendingResumePosition = 0L;
    private boolean resumeAfterPrepare = true;
    private boolean visualizerPermissionGranted = false;
    private Visualizer musicVisualizer;
    private VisualizerBarsView visualizerBarsView;
    private BroadcastReceiver musicFeatureReceiver;
    private BroadcastReceiver audioBecomingNoisyReceiver;

    private boolean panelOpen;
    private PlayerGestureController playerGestureController;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService mediaImports = Executors.newSingleThreadExecutor();
    private final ExecutorService lyricsExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService journalExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean serviceDestroyed = false;
    /** In-memory rollback point for collection mutations that must survive persistence errors. */
    private final class MusicCollectionSnapshot {
        final ArrayList<String> library = new ArrayList<>(musicUris);
        final ArrayList<String> trash = new ArrayList<>(musicTrashUris);
        final ArrayList<String> queue = new ArrayList<>(playbackQueue);
        final LinkedHashSet<String> favorites = new LinkedHashSet<>(favoriteMusicUris);
        final HashMap<String, String> lyrics = new HashMap<>(trackLyrics);
        final HashMap<String, JSONObject> metadata = new HashMap<>();
        final HashMap<String, ArrayList<String>> playlists = new HashMap<>();
        final ArrayList<JSONObject> history = new ArrayList<>();
        final JSONObject lookupChecks;
        final int selectedIndex = currentMusicIndex;
        final boolean shuffle = shuffleEnabled;
        final int repeat = repeatMode;
        final String sortMode = musicSortMode;

        MusicCollectionSnapshot() {
            for (String key : musicMetadata.keySet()) {
                JSONObject value = musicMetadata.get(key);
                if (value != null) {
                    try { metadata.put(key, new JSONObject(value.toString())); }
                    catch (Exception ignored) { metadata.put(key, value); }
                }
            }
            for (String key : musicPlaylists.keySet()) {
                ArrayList<String> value = musicPlaylists.get(key);
                playlists.put(key, value == null ? new ArrayList<>() : new ArrayList<>(value));
            }
            for (JSONObject entry : playbackHistory) {
                try { history.add(new JSONObject(entry.toString())); }
                catch (Exception ignored) { history.add(entry); }
            }
            JSONObject checks;
            try { checks = new JSONObject(lyricLookupChecked.toString()); }
            catch (Exception ignored) { checks = new JSONObject(); }
            lookupChecks = checks;
        }

        void restore() {
            musicUris.clear(); musicUris.addAll(library);
            musicTrashUris.clear(); musicTrashUris.addAll(trash);
            playbackQueue.clear(); playbackQueue.addAll(queue);
            favoriteMusicUris.clear(); favoriteMusicUris.addAll(favorites);
            trackLyrics.clear(); trackLyrics.putAll(lyrics);
            musicMetadata.clear(); musicMetadata.putAll(metadata);
            musicPlaylists.clear();
            for (String key : playlists.keySet()) musicPlaylists.put(key, new ArrayList<>(playlists.get(key)));
            playbackHistory.clear(); playbackHistory.addAll(history);
            ArrayList<String> keys = new ArrayList<>();
            java.util.Iterator<String> iterator = lyricLookupChecked.keys();
            while (iterator.hasNext()) keys.add(iterator.next());
            for (String key : keys) lyricLookupChecked.remove(key);
            java.util.Iterator<String> saved = lookupChecks.keys();
            while (saved.hasNext()) {
                String key = saved.next();
                try { lyricLookupChecked.put(key, lookupChecks.opt(key)); } catch (Exception ignored) { }
            }
            currentMusicIndex = selectedIndex;
            shuffleEnabled = shuffle;
            repeatMode = repeat;
            musicSortMode = sortMode;
        }
    }

    private final Runnable crossfadeMonitor = new Runnable() {
        @Override public void run() {
            if (musicPlayer == null || !musicPlayer.isPlaying()) return;
            maybeStartCrossfade();
            if (musicPlayer != null && musicPlayer.isPlaying()) handler.postDelayed(this, 250L);
        }
    };
    private final Runnable playbackProgressTask = new Runnable() {
        @Override public void run() {
            if (musicPlayer == null || musicSeekBar == null || playbackTimeText == null) return;
            try {
                if (musicPlayer.isPlaying()) maybeStartCrossfade();
                int duration = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, musicPlayer.getDuration()));
                int position = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, musicPlayer.getCurrentPosition()));
                musicSeekBar.setMax(Math.max(1, duration));
                if (!userSeeking) musicSeekBar.setProgress(Math.min(position, duration));
                playbackTimeText.setText(formatPlaybackTime(position) + " / " + formatPlaybackTime(duration));
                if (musicPlayer.isPlaying()) handler.postDelayed(this, 500L);
            } catch (Exception ignored) { }
        }
    };
    private final Runnable playbackCheckpoint = new Runnable() {
        @Override public void run() {
            if (musicPlayer != null) {
                persistPlaybackSession();
                if (!serviceDestroyed) journalExecutor.execute(() -> {
                    try { MusicStateJournal.save(FloatingPlayerService.this,
                        getSharedPreferences("soundify_music", MODE_PRIVATE)); }
                    catch (Exception error) { android.util.Log.e("SOUNDIFY_RECOVERY", "Falha ao gravar checkpoint de reprodução", error); }
                });
                handler.postDelayed(this, 5000L);
            }
        }
    };
;

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
        initializeMediaSession();
        LocalMusicVault.recoverInterruptedImports(this);
        loadMusicPlaylist();
        registerMusicFeatureReceiver();
        registerAudioBecomingNoisyReceiver();
        restoreSleepTimer();
        startForeground(NOTIFICATION_ID, buildNotification());
        handler.postDelayed(this::restorePlaybackSession, 700L);
        showBubble();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopMusicPlayback();
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                .remove("session_uri").remove("session_position").remove("session_playing")
                .remove("session_queue").apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_ADD_TRACKS.equals(intent.getAction())) {
            ArrayList<String> incoming = intent.getStringArrayListExtra("music_uris");
            if (incoming != null && !incoming.isEmpty()) importMusicFiles(incoming);
        } else if (intent != null && ACTION_TOGGLE_PLAYBACK.equals(intent.getAction())) {
            toggleMusicPlayback();
        } else if (intent != null && ACTION_NEXT_TRACK.equals(intent.getAction())) {
            playNextMusic();
        } else if (intent != null && ACTION_PREVIOUS_TRACK.equals(intent.getAction())) {
            playPreviousMusic();
        } else if (intent != null && ACTION_SEEK_TO.equals(intent.getAction())) {
            long position = Math.max(0L, intent.getLongExtra("position_ms", 0L));
            if (musicPlayer != null) {
                try {
                    long duration = musicPlayer.getDuration();
                    musicPlayer.seekTo(duration > 0L ? Math.min(position, duration) : position);
                    lastRenderedLyricsUri = null;
                    renderLyricsAtCurrentPosition();
                    updatePlaybackProgressNow();
                    persistPlaybackSession();
                    updateForegroundMusicNotification();
                } catch (Exception error) {
                    android.util.Log.e("SOUNDIFY_PLAYBACK", "Falha ao buscar posição solicitada pelo AI LANGUAGE", error);
                }
            }
        }
        return START_STICKY;
    }

    private void initializeMediaSession() {
        if (Build.VERSION.SDK_INT < 21 || mediaSession != null) return;
        mediaSession = new MediaSession(this, "SOUNDIFY Player");
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
            | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() {
                if (musicPlayer == null) {
                    if (currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) playMusic(currentMusicIndex);
                    else if (!musicUris.isEmpty()) playMusic(0);
                } else {
                    try { if (!musicPlayer.isPlaying()) toggleMusicPlayback(); } catch (Exception ignored) { }
                }
            }
            @Override public void onPause() {
                try { if (musicPlayer != null && musicPlayer.isPlaying()) toggleMusicPlayback(); }
                catch (Exception ignored) { }
            }
            @Override public void onSkipToNext() { playNextMusic(); }
            @Override public void onSkipToPrevious() { playPreviousMusic(); }
            @Override public void onStop() {
                stopMusicPlayback();
                updateForegroundMusicNotification();
            }
            @Override public void onSeekTo(long position) {
                if (musicPlayer == null) return;
                try {
                    musicPlayer.seekTo(Math.max(0L, position));
                    lastRenderedLyricsUri = null;
                    renderLyricsAtCurrentPosition();
                    updatePlaybackProgressNow();
                    persistPlaybackSession();
                    updateForegroundMusicNotification();
                } catch (Exception ignored) { }
            }
        });
        mediaSession.setActive(false);
    }

    private void updateMediaSessionState() {
        if (mediaSession == null || Build.VERSION.SDK_INT < 21) return;
        try {
            boolean hasTrack = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size();
            if (!hasTrack) {
                mediaSession.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP)
                    .setState(PlaybackState.STATE_STOPPED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f)
                    .build());
                mediaSession.setMetadata(null);
                mediaSession.setActive(false);
                return;
            }

            String uri = musicUris.get(currentMusicIndex);
            JSONObject metadata = metadataFor(uri);
            String title = trackTitle(uri);
            String artist = metadata.optString("artist", "Artista desconhecido");
            String album = metadata.optString("album", "");
            long duration = 0L;
            long position = 0L;
            boolean playing = false;
            float speed = 1f;
            if (musicPlayer != null) {
                try { duration = Math.max(0L, musicPlayer.getDuration()); } catch (Exception ignored) { }
                try { position = Math.max(0L, musicPlayer.getCurrentPosition()); } catch (Exception ignored) { }
                try { playing = musicPlayer.isPlaying(); } catch (Exception ignored) { }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    try { speed = musicPlayer.getPlaybackSpeed(); } catch (Exception ignored) { }
                }
            }

            MediaMetadata.Builder mediaMetadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration);
            if (!album.isEmpty()) mediaMetadata.putString(MediaMetadata.METADATA_KEY_ALBUM, album);
            mediaSession.setMetadata(mediaMetadata.build());

            long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO
                | PlaybackState.ACTION_STOP;
            int state = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
            mediaSession.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(state, position, playing ? speed : 0f)
                .build());
            mediaSession.setActive(true);
        } catch (Exception error) {
            android.util.Log.e("SOUNDIFY_MEDIA_SESSION", "Falha ao atualizar sessão de mídia", error);
        }
    }

    private PendingIntent mediaAction(String action, int requestCode) {
        Intent command = new Intent(this, FloatingPlayerService.class);
        command.setAction(action);
        return PendingIntent.getService(this, requestCode, command,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification.Action mediaNotificationAction(int icon, String label, String action, int requestCode) {
        return new Notification.Action.Builder(icon, label, mediaAction(action, requestCode)).build();
    }

    private void applyMediaNotificationStyle(Notification.Builder builder) {
        boolean hasTrack = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size();
        boolean playing = false;
        if (musicPlayer != null) {
            try { playing = musicPlayer.isPlaying(); } catch (Exception ignored) { }
        }
        if (hasTrack && mediaSession != null && Build.VERSION.SDK_INT >= 21) {
            String uri = musicUris.get(currentMusicIndex);
            JSONObject metadata = metadataFor(uri);
            builder.setContentTitle(trackTitle(uri))
                .setContentText(metadata.optString("artist", "Artista desconhecido"))
                .setStyle(new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2));
            builder.addAction(mediaNotificationAction(android.R.drawable.ic_media_previous,
                "Anterior", ACTION_PREVIOUS_TRACK, 4101));
            builder.addAction(mediaNotificationAction(playing ? android.R.drawable.ic_media_pause
                    : android.R.drawable.ic_media_play,
                playing ? "Pausar" : "Reproduzir", ACTION_TOGGLE_PLAYBACK, 4102));
            builder.addAction(mediaNotificationAction(android.R.drawable.ic_media_next,
                "Próxima", ACTION_NEXT_TRACK, 4103));
        } else {
            builder.setContentTitle("SOUNDIFY ativo")
                .setContentText("Reprodutor flutuante em execução.");
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "SOUNDIFY — Reprodução de música", NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Mantém a bolinha do SOUNDIFY ativa quando o app está fechado.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent stop = new Intent(this, FloatingPlayerService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopPending = PendingIntent.getService(
            this, 4104, stop,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setOnlyAlertOnce(true);
        applyMediaNotificationStyle(builder);
        builder.addAction(new Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel, "Desativar", stopPending
        ).build());
        return builder.build();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable background(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Color.rgb(250, 238, 240));
        b.setMinHeight(dp(42));
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setBackground(background(Color.rgb(31, 22, 27), Color.rgb(91, 48, 60), 14));
        if (Build.VERSION.SDK_INT >= 21) b.setStateListAnimator(null);
        b.setIncludeFontPadding(false);
        return b;
    }

    private void showBubble() {
        if (bubble != null || !android.provider.Settings.canDrawOverlays(this)) return;
        bubble = new TextView(this);
        bubble.setText("♫");
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(21);
        bubble.setGravity(Gravity.CENTER);
        bubble.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        GradientDrawable bg = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[]{Color.rgb(66, 20, 33), Color.rgb(16, 10, 14)}
        );
        bg.setShape(GradientDrawable.OVAL);
        bg.setStroke(dp(2), Color.rgb(255, 77, 98));
        bubble.setBackground(bg);
        bubble.setElevation(dp(8));

        bubbleParams = new WindowManager.LayoutParams(
            dp(58), dp(58),
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        );
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        SharedPreferences overlayPrefs = getSharedPreferences("SOUNDIFY_ui", MODE_PRIVATE);
        int maxX = Math.max(dp(8), getResources().getDisplayMetrics().widthPixels - dp(66));
        int maxY = Math.max(dp(24), getResources().getDisplayMetrics().heightPixels - dp(90));
        bubbleParams.x = Math.max(dp(8), Math.min(maxX, overlayPrefs.getInt("bubble_x", dp(14))));
        bubbleParams.y = Math.max(dp(24), Math.min(maxY, overlayPrefs.getInt("bubble_y",
            getResources().getDisplayMetrics().heightPixels / 3)));
        bubble.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float downX, downY;
            private boolean moved;
            private boolean gestureActive;

            @Override public boolean onTouch(View view, MotionEvent event) {
                if (serviceDestroyed || !bubbleAttached || bubble == null || bubbleParams == null
                        || windowManager == null || event == null) return true;
                final int action = event.getActionMasked();
                try {
                    if (action == MotionEvent.ACTION_DOWN) {
                        startX = bubbleParams.x;
                        startY = bubbleParams.y;
                        downX = event.getRawX();
                        downY = event.getRawY();
                        moved = false;
                        gestureActive = true;
                        return true;
                    }
                    if (!gestureActive) return true;
                    if (action == MotionEvent.ACTION_MOVE) {
                        int dx = Math.round(event.getRawX() - downX);
                        int dy = Math.round(event.getRawY() - downY);
                        if (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4)) moved = true;
                        if (!moved) return true;
                        WindowManager.LayoutParams params = bubbleParams;
                        TextView target = bubble;
                        if (params == null || target == null || !bubbleAttached) return true;
                        params.x = startX + dx;
                        params.y = startY + dy;
                        windowManager.updateViewLayout(target, params);
                        return true;
                    }
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        boolean wasMoved = moved;
                        gestureActive = false;
                        if (wasMoved) snapBubbleToEdge();
                        else if (action == MotionEvent.ACTION_UP) openPanel();
                        return true;
                    }
                    return true;
                } catch (RuntimeException error) {
                    gestureActive = false;
                    android.util.Log.w("SOUNDIFY_OVERLAY",
                        "Falha isolada durante gesto da bolha flutuante", error);
                    return true;
                }
            }
        });
        try {
            windowManager.addView(bubble, bubbleParams);
            bubbleAttached = true;
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_OVERLAY", "Não foi possível anexar a bolha flutuante", error);
            bubbleAttached = false;
            bubble = null;
            bubbleParams = null;
            stopSelf();
        }
    }

    private void snapBubbleToEdge() {
        TextView target = bubble;
        WindowManager.LayoutParams params = bubbleParams;
        if (!bubbleAttached || target == null || params == null || windowManager == null) return;
        try {
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            int maxX = Math.max(dp(8), screenWidth - dp(66));
            int maxY = Math.max(dp(24), screenHeight - dp(90));
            int targetX = params.x + dp(29) < screenWidth / 2 ? dp(8) : maxX;
            int targetY = Math.max(dp(24), Math.min(maxY, params.y));
            params.x = targetX;
            params.y = targetY;
            windowManager.updateViewLayout(target, params);
            getSharedPreferences("SOUNDIFY_ui", MODE_PRIVATE).edit()
                .putInt("bubble_x", targetX).putInt("bubble_y", targetY).apply();
        } catch (RuntimeException error) {
            android.util.Log.w("SOUNDIFY_OVERLAY", "Falha ao ajustar a posição da bolha", error);
        }
    }

    private void openPanel() {
        if (panelOpen || !android.provider.Settings.canDrawOverlays(this)) return;
        panelOpen = true;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.setBackground(background(Color.rgb(8, 9, 11), Color.rgb(255, 77, 98), 20));
        card.setElevation(dp(16));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = text("SOUNDIFY", 17, Color.rgb(255, 77, 98), true);
        header.addView(brand, new LinearLayout.LayoutParams(0, dp(42), 1));

        Button minimize = button("—");
        minimize.setMinWidth(dp(42));
        minimize.setOnClickListener(v -> closePanel());
        header.addView(minimize, new LinearLayout.LayoutParams(dp(46), dp(42)));
        Button close = button("×");
        close.setMinWidth(dp(42));
        close.setOnClickListener(v -> closePanel());
        header.addView(close, new LinearLayout.LayoutParams(dp(46), dp(42)));
        card.addView(header);

        playerContent = new LinearLayout(this);
        playerContent.setOrientation(LinearLayout.VERTICAL);
        playerContent.setVisibility(View.VISIBLE);

        // Central de módulos: cada recurso abre sua própria tela dentro do Reprodutor.
        playerHome = new LinearLayout(this);
        playerHome.setOrientation(LinearLayout.VERTICAL);
        TextView playerHeading = text("SEU ESPAÇO MUSICAL", 16, Color.rgb(255, 111, 130), true);
        playerHome.addView(playerHeading, new LinearLayout.LayoutParams(-1, dp(34)));
        TextView playerHint = text("Reprodução, coleções e ferramentas em um só lugar.", 11,
            Color.rgb(166, 157, 140), false);
        playerHome.addView(playerHint, new LinearLayout.LayoutParams(-1, dp(30)));

        LinearLayout homeNowPlaying = new LinearLayout(this);
        homeNowPlaying.setGravity(Gravity.CENTER_VERTICAL);
        homeNowPlaying.setPadding(dp(11), dp(9), dp(10), dp(9));
        homeNowPlaying.setBackground(background(Color.rgb(39, 20, 29), Color.rgb(112, 48, 65), 17));
        LinearLayout.LayoutParams homeNowPlayingParams =
            new LinearLayout.LayoutParams(-1, dp(68));
        homeNowPlayingParams.topMargin = dp(7);
        homeNowPlayingParams.bottomMargin = dp(8);
        playerHome.addView(homeNowPlaying, homeNowPlayingParams);
        TextView homeMusicGlyph = text("♫", 24, Color.rgb(255, 224, 229), true);
        homeMusicGlyph.setGravity(Gravity.CENTER);
        homeMusicGlyph.setBackground(background(Color.rgb(48, 38, 21),
            Color.rgb(112, 43, 57), 12));
        homeNowPlaying.addView(homeMusicGlyph, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout homeNowPlayingText = new LinearLayout(this);
        homeNowPlayingText.setOrientation(LinearLayout.VERTICAL);
        homeNowPlayingText.setGravity(Gravity.CENTER_VERTICAL);
        homeNowPlayingText.setPadding(dp(10), 0, dp(5), 0);
        homePlaybackTitle = text("Nada tocando ainda", 12, Color.WHITE, true);
        homePlaybackTitle.setMaxLines(1);
        homePlaybackSubtitle = text("Sua próxima faixa aparece aqui", 10,
            Color.rgb(166, 157, 140), false);
        homePlaybackSubtitle.setMaxLines(1);
        homeNowPlayingText.addView(homePlaybackTitle, new LinearLayout.LayoutParams(-1, dp(22)));
        homeNowPlayingText.addView(homePlaybackSubtitle, new LinearLayout.LayoutParams(-1, dp(20)));
        homeNowPlaying.addView(homeNowPlayingText, new LinearLayout.LayoutParams(0, -1, 1));
        homePlaybackButton = button("▶");
        homePlaybackButton.setMinWidth(dp(42));
        homePlaybackButton.setOnClickListener(v -> toggleMusicPlayback());
        homeNowPlaying.addView(homePlaybackButton, new LinearLayout.LayoutParams(dp(46), dp(44)));

        // Atalho persistente de repetição na central do player flutuante.
        Button floatingRepeatButton = button(repeatMode == 2 ? "↻  Repetição da faixa · Ativa"
            : "↻  Repetição da faixa · Desativada");
        LinearLayout.LayoutParams floatingRepeatParams = new LinearLayout.LayoutParams(-1, dp(38));
        floatingRepeatParams.gravity = Gravity.CENTER_HORIZONTAL;
        floatingRepeatParams.setMargins(0, dp(1), 0, dp(8));
        playerHome.addView(floatingRepeatButton, floatingRepeatParams);
        floatingRepeatButton.setOnClickListener(v -> {
            int previousMode = repeatMode;
            repeatMode = repeatMode == 2 ? 0 : 2;
            if (!persistMusicCollections()) {
                repeatMode = previousMode;
                floatingRepeatButton.setText(repeatMode == 2
                    ? "↻  Repetição da faixa · Ativa" : "↻  Repetição da faixa · Desativada");
                setMusicStatus("Não foi possível salvar a repetição. A configuração anterior foi mantida.");
                return;
            }
            floatingRepeatButton.setText(repeatMode == 2
                ? "↻  Repetição da faixa · Ativa" : "↻  Repetição da faixa · Desativada");
            if (musicPlayer != null) {
                setMusicStatus(repeatMode == 2
                    ? "Repetição contínua ativada. A faixa recomeçará ao terminar."
                    : "Repetição contínua desativada.");
            }
        });

        addPlayerModuleRow(playerHome,
            new String[]{"♫", "▤", "♥"},
            new String[]{"Biblioteca", "Playlists", "Favoritos"},
            new String[]{"library", "playlists", "favorites"});
        addPlayerModuleRow(playerHome,
            new String[]{"〽", "≋", "▱"},
            new String[]{"Equalizador", "Letras sincronizadas", "Letra compacta"},
            new String[]{"equalizer", "lyrics", "compact_lyrics"});
        addPlayerModuleRow(playerHome,
            new String[]{"☷", "▣", "◷"},
            new String[]{"Fila de reprodução", "Lixeira", "Cronômetro"},
            new String[]{"queue", "trash", "timer"});
        addPlayerModuleRow(playerHome,
            new String[]{"◴", "▥", "⚙"},
            new String[]{"Histórico", "Visualizador", "Configurações"},
            new String[]{"history", "visualizer", "settings"});
        addPlayerModuleRow(playerHome,
            new String[]{"✎", "🛡", "🌐"},
            new String[]{"Anotações", "Proteção local", "GLOBAL"},
            new String[]{"notes", "storage", "global"});
        playerContent.addView(playerHome);

        // Tela da Biblioteca: mantém os controles de reprodução já existentes.
        playerLibraryScreen = new LinearLayout(this);
        playerLibraryScreen.setOrientation(LinearLayout.VERTICAL);
        playerLibraryScreen.setVisibility(View.GONE);
        Button libraryBack = button("‹  Voltar à central");
        playerLibraryScreen.addView(libraryBack, new LinearLayout.LayoutParams(-1, dp(42)));
        libraryBack.setOnClickListener(v -> showPlayerHome());

        TextView libraryHeading = text("MINHA BIBLIOTECA", 15, Color.rgb(255, 77, 98), true);
        LinearLayout.LayoutParams libraryHeadingParams = new LinearLayout.LayoutParams(-1, dp(32));
        libraryHeadingParams.topMargin = dp(6);
        playerLibraryScreen.addView(libraryHeading, libraryHeadingParams);

        LinearLayout libraryActions = new LinearLayout(this);
        libraryActions.setOrientation(LinearLayout.HORIZONTAL);
        Button addMusicButton = button("+  ADICIONAR");
        Button trashButton = button("▤  LIXEIRA");
        LinearLayout.LayoutParams libraryActionParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        libraryActionParams.setMargins(dp(2), dp(6), dp(3), dp(2));
        libraryActions.addView(addMusicButton, libraryActionParams);
        LinearLayout.LayoutParams trashActionParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        trashActionParams.setMargins(dp(3), dp(6), dp(2), dp(2));
        libraryActions.addView(trashButton, trashActionParams);
        playerLibraryScreen.addView(libraryActions);
        addMusicButton.setOnClickListener(v -> abrirSeletorDeMusicas());
        trashButton.setOnClickListener(v -> showMusicTrash());

        LinearLayout collectionActions = new LinearLayout(this);
        collectionActions.setOrientation(LinearLayout.HORIZONTAL);
        Button playlistsButton = button("♫  PLAYLISTS");
        Button favoritesButton = button("★  FAVORITOS");
        Button queueButton = button("☷  FILA");
        LinearLayout.LayoutParams collectionButtonParams = new LinearLayout.LayoutParams(0, dp(42), 1);
        collectionButtonParams.setMargins(dp(2), dp(3), dp(2), dp(3));
        collectionActions.addView(playlistsButton, collectionButtonParams);
        collectionActions.addView(favoritesButton, new LinearLayout.LayoutParams(0, dp(42), 1));
        collectionActions.addView(queueButton, new LinearLayout.LayoutParams(0, dp(42), 1));
        playerLibraryScreen.addView(collectionActions);
        playlistsButton.setOnClickListener(v -> showPlaylistsDialog());
        favoritesButton.setOnClickListener(v -> playFavorites());
        queueButton.setOnClickListener(v -> showPlaybackQueueDialog());

        LinearLayout nowPlayingCard = new LinearLayout(this);
        nowPlayingCard.setOrientation(LinearLayout.HORIZONTAL);
        nowPlayingCard.setGravity(Gravity.CENTER_VERTICAL);
        nowPlayingCard.setPadding(dp(11), dp(10), dp(10), dp(10));
        nowPlayingCard.setBackground(background(Color.rgb(34, 18, 25), Color.rgb(116, 47, 66), 18));
        nowPlayingCard.setElevation(dp(2));
        LinearLayout.LayoutParams nowPlayingParams = new LinearLayout.LayoutParams(-1, dp(132));
        nowPlayingParams.topMargin = dp(9);
        nowPlayingParams.bottomMargin = dp(5);
        playerLibraryScreen.addView(nowPlayingCard, nowPlayingParams);

        nowPlayingCover = new ImageView(this);
        nowPlayingCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        nowPlayingCover.setBackground(background(Color.rgb(55, 24, 36), Color.rgb(151, 57, 80), 14));
        if (Build.VERSION.SDK_INT >= 21) nowPlayingCover.setClipToOutline(true);
        nowPlayingCover.setContentDescription("Capa da música atual");
        LinearLayout.LayoutParams coverParams = new LinearLayout.LayoutParams(dp(108), dp(108));
        coverParams.rightMargin = dp(12);
        nowPlayingCard.addView(nowPlayingCover, coverParams);

        LinearLayout nowPlayingText = new LinearLayout(this);
        nowPlayingText.setOrientation(LinearLayout.VERTICAL);
        nowPlayingText.setGravity(Gravity.CENTER_VERTICAL);
        nowPlayingCard.addView(nowPlayingText, new LinearLayout.LayoutParams(0, -1, 1));
        TextView nowPlayingEyebrow = text("TOCANDO AGORA", 9, Color.rgb(255, 129, 148), true);
        nowPlayingText.addView(nowPlayingEyebrow, new LinearLayout.LayoutParams(-1, dp(18)));

        LinearLayout nowPlayingTitleRow = new LinearLayout(this);
        nowPlayingTitleRow.setGravity(Gravity.CENTER_VERTICAL);
        nowPlayingText.addView(nowPlayingTitleRow, new LinearLayout.LayoutParams(-1, dp(35)));
        nowPlayingTitle = text("Nenhuma faixa selecionada", 14, Color.WHITE, true);
        nowPlayingTitle.setMaxLines(2);
        nowPlayingTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nowPlayingTitleRow.addView(nowPlayingTitle, new LinearLayout.LayoutParams(0, -2, 1));
        nowPlayingFavoriteButton = button("♡");
        nowPlayingFavoriteButton.setMinWidth(dp(36));
        nowPlayingFavoriteButton.setPadding(0, 0, 0, 0);
        nowPlayingTitleRow.addView(nowPlayingFavoriteButton, new LinearLayout.LayoutParams(dp(36), dp(34)));
        nowPlayingFavoriteButton.setOnClickListener(v -> toggleCurrentTrackFavorite());

        nowPlayingSubtitle = text("Escolha uma música da biblioteca para começar", 10,
            Color.rgb(205, 170, 181), false);
        nowPlayingSubtitle.setMaxLines(2);
        nowPlayingSubtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nowPlayingText.addView(nowPlayingSubtitle, new LinearLayout.LayoutParams(-1, dp(38)));
        nowPlayingGestureSurface = nowPlayingCard;
        refreshNowPlayingArtwork();
        playerGestureController = new PlayerGestureController(this, new PlayerGestureController.Actions() {
            @Override public void previous() { playPreviousMusic(); }
            @Override public void next() { playNextMusic(); }
            @Override public void togglePlayback() { toggleMusicPlayback(); }
            @Override public void minimize() { closePanel(); }
        });
        nowPlayingCard.setClickable(true);
        nowPlayingCard.setOnTouchListener(playerGestureController);

        LinearLayout musicControls = new LinearLayout(this);
        musicControls.setGravity(Gravity.CENTER);
        musicControls.setOrientation(LinearLayout.HORIZONTAL);
        Button previousMusicButton = button("|◀");
        musicPlayButton = button("▶  Reproduzir");
        Button nextMusicButton = button("▶|");
        LinearLayout.LayoutParams controlSide = new LinearLayout.LayoutParams(0, dp(46), 1);
        controlSide.setMargins(dp(3), dp(8), dp(3), dp(4));
        musicControls.addView(previousMusicButton, controlSide);
        LinearLayout.LayoutParams controlMain = new LinearLayout.LayoutParams(0, dp(46), 1.6f);
        controlMain.setMargins(dp(3), dp(8), dp(3), dp(4));
        musicControls.addView(musicPlayButton, controlMain);
        LinearLayout.LayoutParams controlNext = new LinearLayout.LayoutParams(0, dp(46), 1);
        controlNext.setMargins(dp(3), dp(8), dp(3), dp(4));
        musicControls.addView(nextMusicButton, controlNext);
        playerLibraryScreen.addView(musicControls);
        playbackTimeText = text("0:00 / 0:00", 10, Color.rgb(166, 157, 140), false);
        playerLibraryScreen.addView(playbackTimeText, new LinearLayout.LayoutParams(-1, dp(22)));
        musicSeekBar = new SeekBar(this);
        musicSeekBar.setMax(1);
        playerLibraryScreen.addView(musicSeekBar, new LinearLayout.LayoutParams(-1, dp(30)));
        musicSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) { }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                userSeeking = false;
                if (musicPlayer != null) {
                    try {
                        musicPlayer.seekTo(seekBar.getProgress());
                        lastRenderedLyricsUri = null;
                        renderLyricsAtCurrentPosition();
                        updatePlaybackProgressNow();
                    } catch (Exception error) { setMusicStatus("Não foi possível avançar nesta faixa."); }
                }
            }
        });
        TextView volumeLabel = text("VOLUME DO REPRODUTOR", 10, Color.rgb(166, 157, 140), true);
        playerLibraryScreen.addView(volumeLabel, new LinearLayout.LayoutParams(-1, dp(20)));
        musicVolumeBar = new SeekBar(this);
        musicVolumeBar.setMax(100);
        int savedVolume = getSharedPreferences("soundify_music", MODE_PRIVATE).getInt("player_volume", 80);
        musicVolumeBar.setProgress(Math.max(0, Math.min(100, savedVolume)));
        playerLibraryScreen.addView(musicVolumeBar, new LinearLayout.LayoutParams(-1, dp(30)));
        musicVolumeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) applyMusicVolume(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        previousMusicButton.setOnClickListener(v -> playPreviousMusic());
        nextMusicButton.setOnClickListener(v -> playNextMusic());
        musicPlayButton.setOnClickListener(v -> toggleMusicPlayback());

        LinearLayout playbackModes = new LinearLayout(this);
        playbackModes.setOrientation(LinearLayout.HORIZONTAL);
        Button shuffleButton = button(shuffleEnabled ? "⇄  ALEATÓRIO: ON" : "⇄  ALEATÓRIO");
        Button repeatButton = button(repeatMode == 0 ? "↻  REPETIR: OFF"
            : repeatMode == 1 ? "↻  REPETIR: FILA" : "↻  REPETIR: FAIXA");
        LinearLayout.LayoutParams modeButtonParams = new LinearLayout.LayoutParams(0, dp(38), 1);
        modeButtonParams.setMargins(dp(2), dp(2), dp(2), dp(4));
        playbackModes.addView(shuffleButton, modeButtonParams);
        playbackModes.addView(repeatButton, new LinearLayout.LayoutParams(0, dp(38), 1));
        playerLibraryScreen.addView(playbackModes);
        shuffleButton.setOnClickListener(v -> {
            MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
            shuffleEnabled = !shuffleEnabled;
            if (shuffleEnabled && currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) {
                String currentUri = musicUris.get(currentMusicIndex);
                if (!playbackQueue.isEmpty() && playbackQueue.contains(currentUri)) {
                    ArrayList<String> remaining = new ArrayList<>(playbackQueue);
                    remaining.remove(currentUri);
                    Collections.shuffle(remaining);
                    playbackQueue.clear();
                    playbackQueue.add(currentUri);
                    playbackQueue.addAll(remaining);
                }
            }
            if (!persistMusicCollections()) {
                snapshot.restore();
                setMusicStatus("Não foi possível salvar o modo aleatório. A fila anterior foi mantida.");
            }
            shuffleButton.setText(shuffleEnabled ? "⇄  ALEATÓRIO: ON" : "⇄  ALEATÓRIO");
        });
        repeatButton.setOnClickListener(v -> {
            int previousMode = repeatMode;
            repeatMode = (repeatMode + 1) % 3;
            if (!persistMusicCollections()) {
                repeatMode = previousMode;
                setMusicStatus("Não foi possível salvar o modo de repetição.");
            }
            repeatButton.setText(repeatMode == 0 ? "↻  REPETIR: OFF"
                : repeatMode == 1 ? "↻  REPETIR: FILA" : "↻  REPETIR: FAIXA");
        });

        Button sortButton = button(musicSortLabel());
        playerLibraryScreen.addView(sortButton, new LinearLayout.LayoutParams(-1, dp(38)));
        sortButton.setOnClickListener(v -> {
            AlertDialog sortDialog = new AlertDialog.Builder(this)
                .setTitle("Ordenar biblioteca")
                .setItems(new String[]{"Adição recente", "Título", "Artista", "Álbum"}, (dialog, which) -> {
                    String previousSort = musicSortMode;
                    musicSortMode = new String[]{"added", "title", "artist", "album"}[which];
                    if (!persistMusicPlaylist()) {
                        musicSortMode = previousSort;
                        setMusicStatus("Não foi possível salvar a ordenação da biblioteca.");
                    }
                    sortButton.setText(musicSortLabel());
                    renderMusicPlaylist();
                }).create();
            showPlayerDialog(sortDialog);
        });
        musicSearchInput = new EditText(this);
        musicSearchInput.setSingleLine(true);
        musicSearchInput.setTextSize(12);
        musicSearchInput.setHint("Pesquisar por música, artista ou álbum");
        musicSearchInput.setTextColor(Color.WHITE);
        musicSearchInput.setHintTextColor(Color.rgb(166, 157, 140));
        musicSearchInput.setPadding(dp(12), 0, dp(12), 0);
        musicSearchInput.setBackground(background(Color.rgb(24, 23, 20), Color.rgb(63, 38, 46), 10));
        playerLibraryScreen.addView(musicSearchInput, new LinearLayout.LayoutParams(-1, dp(42)));
        musicSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                musicSearchQuery = value == null ? "" : value.toString().trim().toLowerCase(java.util.Locale.ROOT);
                renderMusicPlaylist();
            }
            @Override public void afterTextChanged(Editable value) { }
        });

        musicStatus = text("Nenhuma música selecionada.", 11, Color.rgb(166, 157, 140), false);
        LinearLayout.LayoutParams musicStatusParams = new LinearLayout.LayoutParams(-1, dp(38));
        musicStatusParams.topMargin = dp(4);
        playerLibraryScreen.addView(musicStatus, musicStatusParams);

        playlistContainer = new LinearLayout(this);
        playlistContainer.setOrientation(LinearLayout.VERTICAL);
        playlistContainer.setClipToPadding(false);
        playlistContainer.setPadding(0, 0, 0, dp(8));
        LinearLayout.LayoutParams playlistParams = new LinearLayout.LayoutParams(-1, -2);
        playlistParams.topMargin = dp(4);
        // A lista usa o ScrollView principal do painel flutuante. Evita ScrollViews
        // aninhados, que prendiam o gesto e impediam rolar todas as músicas.
        playerLibraryScreen.addView(playlistContainer, playlistParams);
        playerContent.addView(playerLibraryScreen);

        // Módulos ainda não ligados a uma função real ficam identificados como planejados.
        playerModuleScreen = new LinearLayout(this);
        playerModuleScreen.setOrientation(LinearLayout.VERTICAL);
        playerModuleScreen.setVisibility(View.GONE);
        playerContent.addView(playerModuleScreen);

        card.addView(playerContent);

        showPlayerHome();
        renderMusicPlaylist();
        updateMusicControls(null);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(true);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.addView(card, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        panel = scroll;
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int width = Math.min(Math.max(dp(180), screenWidth - dp(20)), dp(520));
        int availableHeight = Math.max(dp(180), screenHeight - dp(56));
        int height = Math.min(availableHeight, dp(680));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            width, height,
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.CENTER;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        try {
            windowManager.addView(panel, params);
            panel.setAlpha(1f);
            panel.setTranslationY(0f);
            startPlaybackProgressUpdates();
        } catch (Exception e) { panelOpen = false; panel = null; }
    }

    private void addPlayerModuleRow(LinearLayout parent, String[] icons, String[] labels, String[] modules) {
        for (int i = 0; i < labels.length; i++) {
            final String module = modules[i];
            final String label = labels[i];
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.HORIZONTAL);
            tile.setGravity(Gravity.CENTER_VERTICAL);
            tile.setPadding(dp(11), dp(8), dp(10), dp(8));
            GradientDrawable tileSurface = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(35, 22, 28), Color.rgb(17, 17, 20)});
            tileSurface.setCornerRadius(dp(15));
            tileSurface.setStroke(dp(1), Color.rgb(65, 39, 47));
            tile.setBackground(tileSurface);
            tile.setClickable(true);
            tile.setFocusable(true);
            if (Build.VERSION.SDK_INT >= 21) tile.setStateListAnimator(null);

            LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(-1, dp(64));
            tileParams.setMargins(dp(1), dp(4), dp(1), dp(4));
            parent.addView(tile, tileParams);

            LinearLayout iconHolder = new LinearLayout(this);
            iconHolder.setGravity(Gravity.CENTER);
            GradientDrawable iconSurface = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(91, 31, 48), Color.rgb(40, 20, 28)});
            iconSurface.setCornerRadius(dp(13));
            iconSurface.setStroke(dp(1), Color.rgb(112, 49, 65));
            iconHolder.setBackground(iconSurface);
            tile.addView(iconHolder, new LinearLayout.LayoutParams(dp(43), dp(43)));

            TextView icon = text(icons[i], 21, Color.rgb(255, 133, 151), true);
            icon.setGravity(Gravity.CENTER);
            iconHolder.addView(icon, new LinearLayout.LayoutParams(-1, -1));

            LinearLayout copy = new LinearLayout(this);
            copy.setOrientation(LinearLayout.VERTICAL);
            copy.setGravity(Gravity.CENTER_VERTICAL);
            copy.setPadding(dp(12), 0, dp(5), 0);
            tile.addView(copy, new LinearLayout.LayoutParams(0, -1, 1));

            TextView title = text(label, 12, Color.WHITE, true);
            title.setMaxLines(1);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(title, new LinearLayout.LayoutParams(-1, dp(21)));

            TextView hint = text(playerModuleHint(module), 9, Color.rgb(174, 151, 159), false);
            hint.setMaxLines(1);
            hint.setSingleLine(true);
            hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(hint, new LinearLayout.LayoutParams(-1, dp(17)));

            TextView arrow = text("›", 23, Color.rgb(183, 123, 136), false);
            arrow.setGravity(Gravity.CENTER);
            tile.addView(arrow, new LinearLayout.LayoutParams(dp(22), dp(42)));
            tile.setOnClickListener(v -> openPlayerModule(module, label));
        }
    }

    private String playerModuleHint(String module) {
        switch (module) {
            case "library": return "Suas faixas";
            case "playlists": return "Coleções";
            case "favorites": return "Salvas por você";
            case "equalizer": return "Som personalizado";
            case "lyrics": return "Acompanhar música";
            case "timer": return "Tempo de reprodução";
            case "history": return "Tocadas recentemente";
            case "visualizer": return "Sinal de áudio";
            case "settings": return "Ajustes do player";
            case "notes": return "Notas locais";
            case "storage": return "Privacidade e arquivos";
            case "global": return "Biblioteca compartilhada";
            default: return "Abrir recurso";
        }
    }

    private void buildGlobalModule() {
        Button back = button("‹  Voltar à central");
        playerModuleScreen.addView(back, new LinearLayout.LayoutParams(-1, dp(42)));
        back.setOnClickListener(v -> showPlayerHome());
        TextView heading = text("GLOBAL · BIBLIOTECA COMPARTILHADA", 14, Color.rgb(255, 77, 98), true);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, dp(36));
        hp.topMargin = dp(8);
        playerModuleScreen.addView(heading, hp);
        TextView status = text("Carregando catálogo...", 11, Color.rgb(166, 157, 140), false);
        playerModuleScreen.addView(status, new LinearLayout.LayoutParams(-1, dp(30)));
        Button refresh = button("ATUALIZAR GLOBAL  ↻");
        playerModuleScreen.addView(refresh, new LinearLayout.LayoutParams(-1, dp(40)));
        LinearLayout tracks = new LinearLayout(this);
        tracks.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(tracks);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0, 1);
        sp.topMargin = dp(7);
        playerModuleScreen.addView(scroll, sp);
        refresh.setOnClickListener(v -> loadGlobalCatalog(tracks, status));
        loadGlobalCatalog(tracks, status);
    }

    private String globalApiBase() {
        String base = BuildConfig.SOUNDIFY_API_BASE_URL == null ? "" : BuildConfig.SOUNDIFY_API_BASE_URL.trim();
        if (base.isEmpty()) base = "https://soundify-api-production.up.railway.app";
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base;
    }

    private void loadGlobalCatalog(LinearLayout tracks, TextView status) {
        String userToken = SessionStore.getToken(this);
        String ownerToken = SessionStore.getDonoToken(this);
        ArrayList<String> tokens = new ArrayList<>();
        if (userToken != null && !userToken.trim().isEmpty()) tokens.add(userToken);
        if (ownerToken != null && !ownerToken.trim().isEmpty() && !tokens.contains(ownerToken)) {
            tokens.add(ownerToken);
        }
        if (tokens.isEmpty()) {
            tracks.removeAllViews();
            status.setText("Entre na sua conta Soundify ou DONO para acessar o catálogo GLOBAL.");
            return;
        }
        status.setText("Sincronizando biblioteca compartilhada...");
        journalExecutor.execute(() -> {
            Exception lastError = null;
            for (String token : tokens) {
                HttpURLConnection connection = null;
                try {
                    URL url = new URL(globalApiBase() + "/dono/files");
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(20000);
                    connection.setRequestProperty("Authorization", "Bearer " + token);
                    connection.setRequestProperty("Accept", "application/json");
                    int code = connection.getResponseCode();
                    if (code == 401 || code == 403) {
                        lastError = new IllegalStateException("Sessão recusada pelo catálogo (HTTP " + code + ").");
                        continue;
                    }
                    InputStream input = code >= 200 && code < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                    StringBuilder body = new StringBuilder();
                    if (input != null) try (java.io.BufferedReader reader = new java.io.BufferedReader(
                            new java.io.InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    if (code < 200 || code >= 300) {
                        throw new IllegalStateException("Catálogo GLOBAL indisponível (HTTP " + code + ").");
                    }
                    JSONObject response = new JSONObject(body.toString());
                    JSONArray items = response.optJSONArray("items");
                    JSONArray result = items == null ? new JSONArray() : items;
                    handler.post(() -> renderGlobalCatalog(tracks, status, result));
                    return;
                } catch (Exception error) {
                    lastError = error;
                } finally {
                    if (connection != null) connection.disconnect();
                }
            }
            Exception failure = lastError;
            handler.post(() -> status.setText("Falha ao carregar GLOBAL: "
                + (failure == null ? "nenhuma sessão disponível." : failure.getMessage())));
        });
    }

    private void renderGlobalCatalog(LinearLayout tracks, TextView status, JSONArray items) {
        tracks.removeAllViews();
        status.setText(items.length() + (items.length() == 1 ? " música publicada" : " músicas publicadas"));
        if (items.length() == 0) {
            TextView empty = text("Ainda não há músicas no GLOBAL. As faixas publicadas pelo DONO aparecerão aqui.",
                    12, Color.rgb(166, 157, 140), false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(24), dp(12), dp(24));
            tracks.addView(empty);
            return;
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String id = item.optString("id");
            String name = item.optString("name", "Faixa GLOBAL");
            String type = item.optString("type", "MP3").toUpperCase(java.util.Locale.ROOT);
            long bytes = item.optLong("size_bytes", 0L);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(10), dp(8), dp(10), dp(8));
            card.setBackground(background(Color.rgb(24, 23, 20), Color.rgb(99, 37, 52), 13));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, dp(62));
            cp.bottomMargin = dp(7);
            tracks.addView(card, cp);
            TextView cover = text("♫", 22, Color.rgb(255, 77, 98), true);
            cover.setGravity(Gravity.CENTER);
            card.addView(cover, new LinearLayout.LayoutParams(dp(42), -1));
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(dp(9), 0, dp(5), 0);
            info.addView(text(name, 12, Color.WHITE, true));
            String size = bytes > 0 ? String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0) : "Tamanho indisponível";
            info.addView(text(type + "  •  " + size, 10, Color.rgb(166, 157, 140), false));
            card.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
            Button play = button("▶");
            card.addView(play, new LinearLayout.LayoutParams(dp(48), dp(42)));
            play.setOnClickListener(v -> downloadAndPlayGlobal(item));
            View.OnLongClickListener globalLongPress = v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                showGlobalTrackActions(item);
                return true;
            };
            card.setOnLongClickListener(globalLongPress);
            info.setOnLongClickListener(globalLongPress);
            cover.setOnLongClickListener(globalLongPress);
        }
    }

    private void showGlobalTrackActions(JSONObject item) {
        if (item == null) return;
        String name = item.optString("name", "Faixa GLOBAL");
        String type = item.optString("type", "MP3").toUpperCase(java.util.Locale.ROOT);
        long bytes = item.optLong("size_bytes", 0L);
        String details = name + "\n" + type + (bytes > 0
            ? " • " + String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)
            : " • tamanho indisponível");
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(new String[]{"Reproduzir agora", "Ver detalhes"}, (d, choice) -> {
                if (choice == 0) downloadAndPlayGlobal(item);
                else {
                    AlertDialog detailsDialog = new AlertDialog.Builder(this)
                        .setTitle("Detalhes da faixa").setMessage(details)
                        .setPositiveButton("Fechar", null).create();
                    showPlayerDialog(detailsDialog);
                }
            }).setNegativeButton("Cancelar", null).create();
        showPlayerDialog(dialog);
    }

    private void downloadAndPlayGlobal(JSONObject item) {
        String id = item == null ? "" : item.optString("id", "").trim();
        if (id.isEmpty()) {
            setMusicStatus("Esta faixa GLOBAL não possui um identificador válido.");
            return;
        }
        String type = item.optString("type", "mp3").toLowerCase(java.util.Locale.ROOT);
        String extension = "mp4".equals(type) ? "mp4" : "mp3";
        String streamPath = "/dono/files/" + Uri.encode(id) + "/stream";

        ArrayList<String> tokens = new ArrayList<>();
        String userToken = SessionStore.getToken(this);
        String ownerToken = SessionStore.getDonoToken(this);
        if (userToken != null && !userToken.trim().isEmpty()) tokens.add(userToken);
        if (ownerToken != null && !ownerToken.trim().isEmpty() && !tokens.contains(ownerToken)) {
            tokens.add(ownerToken);
        }
        if (tokens.isEmpty()) {
            setMusicStatus("Entre na sua conta Soundify ou DONO para reproduzir GLOBAL.");
            return;
        }

        setMusicStatus("Preparando: " + item.optString("name", "faixa GLOBAL") + "...");
        mediaImports.execute(() -> {
            HttpURLConnection connection = null;
            File temporary = null;
            try {
                File directory = new File(getFilesDir(), "global-library");
                if (!directory.exists() && !directory.mkdirs()) {
                    throw new java.io.IOException("Não foi possível criar o armazenamento GLOBAL.");
                }
                String safeId = id.replaceAll("[^A-Za-z0-9_-]", "_");
                File target = new File(directory, safeId + "." + extension);
                temporary = new File(directory, safeId + "." + extension + ".part");
                Exception lastError = null;
                boolean downloaded = false;

                for (String token : tokens) {
                    connection = (HttpURLConnection) new URL(globalApiBase() + streamPath).openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(120000);
                    connection.setRequestProperty("Authorization", "Bearer " + token);
                    connection.setRequestProperty("Accept", "audio/mpeg, video/mp4, application/octet-stream");
                    int code = connection.getResponseCode();
                    if (code == 401 || code == 403) {
                        lastError = new java.io.IOException("A sessão não tem acesso a esta faixa (HTTP " + code + ").");
                        connection.disconnect();
                        connection = null;
                        continue;
                    }
                    if (code < 200 || code >= 300) {
                        throw new java.io.IOException("Download GLOBAL falhou (HTTP " + code + ").");
                    }
                    long total = 0L;
                    try (InputStream input = connection.getInputStream();
                         java.io.OutputStream output = new java.io.BufferedOutputStream(
                             new java.io.FileOutputStream(temporary, false))) {
                        byte[] buffer = new byte[64 * 1024];
                        int read;
                        while ((read = input.read(buffer)) != -1) {
                            total += read;
                            if (total > 160L * 1024L * 1024L) {
                                throw new java.io.IOException("A faixa excede o limite de download do player.");
                            }
                            output.write(buffer, 0, read);
                        }
                    }
                    if (total == 0L) throw new java.io.IOException("O servidor retornou um arquivo vazio.");
                    downloaded = true;
                    break;
                }
                if (!downloaded) {
                    throw lastError == null
                        ? new java.io.IOException("Nenhuma sessão válida para reproduzir GLOBAL.")
                        : lastError;
                }
                if (target.exists() && !target.delete()) {
                    throw new java.io.IOException("Não foi possível atualizar o cache GLOBAL.");
                }
                if (!temporary.renameTo(target)) {
                    throw new java.io.IOException("Não foi possível finalizar o download GLOBAL.");
                }

                File ready = target;
                handler.post(() -> {
                    try {
                        MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
                        String uri = Uri.fromFile(ready).toString();
                        int index = musicUris.indexOf(uri);
                        if (index < 0) {
                            musicUris.add(uri);
                            index = musicUris.size() - 1;
                        }
                        JSONObject metadata = new JSONObject();
                        metadata.put("title", item.optString("name", "Faixa GLOBAL"));
                        metadata.put("artist", "Biblioteca compartilhada");
                        metadata.put("album", "GLOBAL");
                        metadata.put("hasAudio", "yes");
                        musicMetadata.put(uri, metadata);
                        playbackQueue.clear();
                        playbackQueue.add(uri);
                        if (!persistMusicPlaylist()) {
                            snapshot.restore();
                            setMusicStatus("A faixa GLOBAL foi baixada, mas não foi possível registrá-la na biblioteca.");
                            return;
                        }
                        setMusicStatus("GLOBAL · " + item.optString("name", "Faixa"));
                        playMusic(index);
                    } catch (Exception error) {
                        setMusicStatus("A faixa foi baixada, mas não pôde iniciar: " + error.getMessage());
                    }
                });
            } catch (Exception error) {
                if (temporary != null && temporary.exists()) temporary.delete();
                String message = error.getMessage() == null ? "erro desconhecido" : error.getMessage();
                handler.post(() -> setMusicStatus("Erro ao reproduzir GLOBAL: " + message));
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void showPlayerHome() {
        releaseMusicVisualizer();
        visualizerBarsView = null;
        if (playerHome != null) playerHome.setVisibility(View.VISIBLE);
        if (playerLibraryScreen != null) playerLibraryScreen.setVisibility(View.GONE);
        if (playerModuleScreen != null) playerModuleScreen.setVisibility(View.GONE);
        animateScreenIn(playerHome);
        renderMusicPlaylist();
        applyPlayerTheme();
    }

    private void openPlayerModule(String module, String label) {
        applyPlayerTheme();
        if ("library".equals(module)) {
            releaseMusicVisualizer();
            visualizerBarsView = null;
            if (playerHome != null) playerHome.setVisibility(View.GONE);
            if (playerModuleScreen != null) playerModuleScreen.setVisibility(View.GONE);
            if (playerLibraryScreen != null) {
                playerLibraryScreen.setVisibility(View.VISIBLE);
                animateScreenIn(playerLibraryScreen);
            }
            renderMusicPlaylist();
            updateMusicControls(null);
            updatePlaybackProgressNow();
            startPlaybackProgressUpdates();
            return;
        }
        if (playerHome != null) playerHome.setVisibility(View.GONE);
        if (playerLibraryScreen != null) playerLibraryScreen.setVisibility(View.GONE);
        if (playerModuleScreen == null) return;
        if (!"visualizer".equals(module)) {
            releaseMusicVisualizer();
            visualizerBarsView = null;
        }
        playerModuleScreen.removeAllViews();
        if ("equalizer".equals(module)) {
            buildEqualizerModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("playlists".equals(module)) {
            buildPlaylistsModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("queue".equals(module)) {
            buildQueueModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("trash".equals(module)) {
            buildTrashModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("compact_lyrics".equals(module)) {
            buildCompactLyricsModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("favorites".equals(module)) {
            buildFavoritesModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("lyrics".equals(module)) {
            buildLyricsModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("visualizer".equals(module)) {
            buildVisualizerModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("history".equals(module)) {
            buildHistoryModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("timer".equals(module)) {
            buildSleepTimerModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("notes".equals(module)) {
            buildNotesModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("settings".equals(module)) {
            buildPlayerSettingsModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("storage".equals(module)) {
            buildLocalStorageModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        if ("global".equals(module)) {
            buildGlobalModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
            return;
        }
        Button back = button("‹  Voltar à central");
        playerModuleScreen.addView(back, new LinearLayout.LayoutParams(-1, dp(42)));
        back.setOnClickListener(v -> showPlayerHome());
        TextView heading = text(label.toUpperCase(), 16, Color.rgb(255, 77, 98), true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, dp(42));
        headingParams.topMargin = dp(12);
        playerModuleScreen.addView(heading, headingParams);
        TextView status = text("Módulo não reconhecido. Volte à central e selecione uma função disponível.",
            12, Color.rgb(166, 157, 140), false);
        status.setPadding(dp(10), dp(12), dp(10), dp(12));
        status.setBackground(background(Color.rgb(24, 23, 20), Color.rgb(63, 38, 46), 12));
        playerModuleScreen.addView(status, new LinearLayout.LayoutParams(-1, -2));
        playerModuleScreen.setVisibility(View.VISIBLE);
    }

    private void abrirSeletorDeMusicas() {
        try {
            Intent picker = new Intent(this, MusicPickerActivity.class);
            picker.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(picker);
        } catch (Exception e) {
            setMusicStatus("Não foi possível abrir os arquivos: " + e.getMessage());
        }
    }

    private void importMusicFiles(ArrayList<String> incoming) {
        final ArrayList<String> librarySnapshot = new ArrayList<>(musicUris);
        final ArrayList<String> importSnapshot = incoming == null
            ? new ArrayList<>() : new ArrayList<>(incoming);
        mediaImports.execute(() -> {
            int imported = 0;
            int importedLrc = 0;
            String failure = null;
            ArrayList<String> importedUris = new ArrayList<>();
            HashMap<String, JSONObject> importedMetadata = new HashMap<>();
            HashMap<String, String> importedLyrics = new HashMap<>();
            for (String raw : importSnapshot) {
                if (raw == null || !raw.startsWith("content://")) continue;
                Uri source = Uri.parse(raw);
                File temporary = null;
                try {
                    String originalName = musicDisplayName(raw);
                    if (originalName.toLowerCase(java.util.Locale.ROOT).endsWith(".lrc")) {
                        String lrcText;
                        try (InputStream input = getContentResolver().openInputStream(source);
                             java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
                            if (input == null) throw new java.io.IOException("Não foi possível abrir o arquivo LRC.");
                            byte[] buffer = new byte[8192];
                            int count;
                            int total = 0;
                            while ((count = input.read(buffer)) != -1 && total < 524288) {
                                int accepted = Math.min(count, 524288 - total);
                                output.write(buffer, 0, accepted);
                                total += accepted;
                                if (accepted < count) break;
                            }
                            lrcText = output.toString("UTF-8").trim();
                        }
                        if (lrcText.isEmpty()) throw new java.io.IOException("O arquivo LRC está vazio.");
                        String target = originalName.substring(0, originalName.length() - 4).trim()
                            .toLowerCase(java.util.Locale.ROOT).replace('_', ' ').replace('-', ' ').trim();
                        String matchedUri = null;
                        for (String candidateUri : librarySnapshot) {
                            File candidate = fileFromMusicUri(candidateUri);
                            if (candidate == null || !candidate.isFile()) continue;
                            String candidateName = candidate.getName();
                            if (candidateName.matches("^[0-9a-fA-F]{8}_.*")) candidateName = candidateName.substring(9);
                            int dot = candidateName.lastIndexOf('.');
                            if (dot > 0) candidateName = candidateName.substring(0, dot);
                            candidateName = candidateName.toLowerCase(java.util.Locale.ROOT)
                                .replace('_', ' ').replace('-', ' ').trim();
                            if (candidateName.equals(target)) { matchedUri = candidateUri; break; }
                        }
                        if (matchedUri == null) throw new java.io.IOException(
                            "Nenhuma música com o mesmo nome foi encontrada. O LRC precisa ter o mesmo nome da faixa.");
                        importedLyrics.put(matchedUri, lrcText);
                        importedLrc++;
                        continue;
                    }
                    LocalMusicVault.ImportResult stored =
                        LocalMusicVault.importFromUri(this, source, originalName);
                    File destination = stored.file;
                    try {
                        String storedUri = Uri.fromFile(destination).toString();
                        JSONObject metadata = readTrackMetadata(destination);
                        if ("no".equalsIgnoreCase(metadata.optString("hasAudio"))) {
                            throw new java.io.IOException("O MP4 selecionado não contém faixa de áudio.");
                        }
                        metadata.put("sha256", stored.sha256);
                        metadata.put("storedBytes", stored.bytes);
                        importedUris.add(storedUri);
                        importedMetadata.put(storedUri, metadata);
                        String embeddedLyrics = extractEmbeddedLyrics(destination);
                        if (!embeddedLyrics.isEmpty()) importedLyrics.put(storedUri, embeddedLyrics);
                        imported++;
                    } catch (Exception validationError) {
                        if (destination.exists()) destination.delete();
                        throw validationError;
                    }
                } catch (Exception e) {
                    failure = e.getMessage() == null ? "Falha ao importar um arquivo." : e.getMessage();
                } finally {
                    if (temporary != null && temporary.exists()) temporary.delete();
                }
            }
            final int count = imported;
            final int lrcCount = importedLrc;
            final String error = failure;
            if (serviceDestroyed) return; // completed files are recovered as orphans on next service start
            handler.post(() -> {
                if (serviceDestroyed) return;
                MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
                for (String importedUri : importedUris) {
                    if (!musicUris.contains(importedUri)) {
                        musicUris.add(importedUri);
                        musicMetadata.put(importedUri, importedMetadata.get(importedUri));
                    }
                    String embeddedLyrics = importedLyrics.get(importedUri);
                    if (embeddedLyrics != null && !embeddedLyrics.trim().isEmpty()
                            && !trackLyrics.containsKey(importedUri)) {
                        trackLyrics.put(importedUri, embeddedLyrics);
                    }
                }
                for (String lyricUri : importedLyrics.keySet()) {
                    String importedText = importedLyrics.get(lyricUri);
                    if (importedText != null && !importedText.trim().isEmpty()) trackLyrics.put(lyricUri, importedText);
                }
                boolean saved = persistMusicPlaylist();
                if (!saved) {
                    snapshot.restore();
                    android.util.Log.e("SOUNDIFY_IMPORT", "Os arquivos foram copiados, mas o índice da biblioteca não pôde ser salvo.");
                }
                if (panelOpen) renderMusicPlaylist();
                String message;
                if (!saved) {
                    message = "Não foi possível atualizar a biblioteca. Os arquivos copiados serão recuperados automaticamente ao reabrir o SOUNDIFY.";
                } else {
                    message = count > 0
                        ? count + " música(s) copiadas para a biblioteca privada do SOUNDIFY."
                        : "Nenhuma música foi importada.";
                    if (lrcCount > 0) message += " " + lrcCount + " arquivo(s) LRC associado(s) automaticamente.";
                }
                if (error != null) message += " Erro: " + error;
                updateMusicControls(message);
                if (saved && (count > 0 || lrcCount > 0)) Toast.makeText(this,
                    count + " música(s) e " + lrcCount + " letra(s) LRC importadas.", Toast.LENGTH_LONG).show();
                if (saved && count > 0) scanExistingTracksForEmbeddedLyrics();
            });
        });
    }

    private void loadMusicPlaylist() {
        musicUris.clear();
        musicTrashUris.clear();
        musicMetadata.clear();
        musicPlaylists.clear();
        favoriteMusicUris.clear();
        playbackQueue.clear();
        playbackHistory.clear();
        trackLyrics.clear();
        ArrayList<String> oldLookupKeys = new ArrayList<>();
        java.util.Iterator<String> lookupIterator = lyricLookupChecked.keys();
        while (lookupIterator.hasNext()) oldLookupKeys.add(lookupIterator.next());
        for (String key : oldLookupKeys) lyricLookupChecked.remove(key);
        currentMusicIndex = -1;
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        MusicStateJournal.restoreIfPreferencesDamaged(this, prefs);
        try {
            JSONObject savedLyrics = new JSONObject(prefs.getString("lyrics", "{}"));
            java.util.Iterator<String> lyricKeys = savedLyrics.keys();
            while (lyricKeys.hasNext()) {
                String uri = lyricKeys.next();
                trackLyrics.put(uri, savedLyrics.optString(uri, ""));
            }
        } catch (Exception ignored) { }
        try {
            JSONObject savedLookupChecks = new JSONObject(prefs.getString("lyrics_lookup", "{}"));
            java.util.Iterator<String> checkedKeys = savedLookupChecks.keys();
            while (checkedKeys.hasNext()) {
                String key = checkedKeys.next();
                lyricLookupChecked.put(key, savedLookupChecks.optLong(key, 0L));
            }
        } catch (Exception ignored) { }
        try {
            JSONObject savedPlaylists = new JSONObject(prefs.getString("playlists", "{}"));
            java.util.Iterator<String> playlistNames = savedPlaylists.keys();
            while (playlistNames.hasNext()) {
                String name = playlistNames.next();
                JSONArray tracks = savedPlaylists.optJSONArray(name);
                ArrayList<String> items = new ArrayList<>();
                if (tracks != null) {
                    for (int i = 0; i < tracks.length(); i++) {
                        String uri = tracks.optString(i, "");
                        if (uri.startsWith("file://")) items.add(uri);
                    }
                }
                musicPlaylists.put(name, items);
            }
            JSONArray savedFavorites = new JSONArray(prefs.getString("favorites", "[]"));
            for (int i = 0; i < savedFavorites.length(); i++) {
                String uri = savedFavorites.optString(i, "");
                if (uri.startsWith("file://")) favoriteMusicUris.add(uri);
            }
            shuffleEnabled = prefs.getBoolean("shuffle", false);
            repeatMode = Math.max(0, Math.min(2, prefs.getInt("repeat_mode", 0)));
            musicSortMode = prefs.getString("music_sort_mode", "added");
            if (!"title".equals(musicSortMode) && !"artist".equals(musicSortMode)
                    && !"album".equals(musicSortMode) && !"added".equals(musicSortMode)) musicSortMode = "added";
            JSONArray savedHistory = new JSONArray(prefs.getString("history", "[]"));
            for (int i = 0; i < savedHistory.length(); i++) {
                JSONObject entry = savedHistory.optJSONObject(i);
                if (entry != null && entry.optString("uri", "").startsWith("file://")) playbackHistory.add(entry);
            }
            while (playbackHistory.size() > 100) playbackHistory.remove(0);
        } catch (Exception ignored) { }
        try {
            JSONArray savedTrash = new JSONArray(prefs.getString("trash", "[]"));
            for (int i = 0; i < savedTrash.length(); i++) {
                String uri = savedTrash.optString(i, "");
                if (uri.startsWith("file://")) {
                    File stored = new File(Uri.parse(uri).getPath());
                    if (stored.isFile()) musicTrashUris.add(uri);
                }
            }
        } catch (Exception ignored) { }
        try {
            JSONObject savedMetadata = new JSONObject(prefs.getString("metadata", "{}"));
            java.util.Iterator<String> keys = savedMetadata.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject value = savedMetadata.optJSONObject(key);
                if (value != null) musicMetadata.put(key, value);
            }
        } catch (Exception ignored) { }
        ArrayList<String> legacyUris = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs.getString("playlist", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                String uri = saved.optString(i, "");
                if (uri.startsWith("file://")) {
                    File stored = new File(Uri.parse(uri).getPath());
                    if (stored.isFile()) musicUris.add(uri);
                } else if (uri.startsWith("content://")) {
                    legacyUris.add(uri);
                }
            }
        } catch (Exception ignored) { }
        try {
            JSONArray savedQueue = new JSONArray(prefs.getString("playback_queue", "[]"));
            for (int i = 0; i < savedQueue.length(); i++) {
                String uri = savedQueue.optString(i, "");
                if (musicUris.contains(uri) && !playbackQueue.contains(uri)) playbackQueue.add(uri);
            }
        } catch (Exception ignored) { }
        // Migra referências antigas, recupera arquivos finalizados antes de uma falha
        // e depois procura letras incorporadas ou disponíveis no catálogo.
        if (!legacyUris.isEmpty()) importMusicFiles(legacyUris);
        recoverOrphanedMusicFiles();
        recoverOrphanedTrashFiles();
        scanExistingTracksForEmbeddedLyrics();
    }

    private boolean persistMusicPlaylist() {
        JSONArray saved = new JSONArray();
        for (String uri : musicUris) saved.put(uri);
        JSONObject metadata = new JSONObject();
        ArrayList<String> allMetadataUris = new ArrayList<>(musicUris);
        allMetadataUris.addAll(musicTrashUris);
        for (String uri : allMetadataUris) {
            JSONObject item = musicMetadata.get(uri);
            if (item != null) {
                try { metadata.put(uri, item); } catch (Exception ignored) { }
            }
        }
        JSONArray trash = new JSONArray();
        for (String uri : musicTrashUris) trash.put(uri);
        JSONObject playlists = new JSONObject();
        for (String name : musicPlaylists.keySet()) {
            JSONArray tracks = new JSONArray();
            for (String uri : musicPlaylists.get(name)) tracks.put(uri);
            try { playlists.put(name, tracks); } catch (Exception ignored) { }
        }
        JSONArray favorites = new JSONArray();
        for (String uri : favoriteMusicUris) favorites.put(uri);
        JSONObject lyrics = new JSONObject();
        for (String uri : trackLyrics.keySet()) {
            try { lyrics.put(uri, trackLyrics.get(uri)); } catch (Exception ignored) { }
        }
        SharedPreferences statePreferences = getSharedPreferences("soundify_music", MODE_PRIVATE);
        boolean committedState = statePreferences.edit()
            .putString("playlist", saved.toString())
            .putString("trash", trash.toString())
            .putString("metadata", metadata.toString())
            .putString("playlists", playlists.toString())
            .putString("favorites", favorites.toString())
            .putString("lyrics", lyrics.toString())
            .putString("lyrics_lookup", lyricLookupChecked.toString())
            .putBoolean("shuffle", shuffleEnabled)
            .putInt("repeat_mode", repeatMode)
            .putString("music_sort_mode", musicSortMode)
            .putString("history", new JSONArray(playbackHistory).toString())
            .putString("playback_queue", new JSONArray(playbackQueue).toString()).commit();
        if (committedState && !serviceDestroyed) {
            try {
                journalExecutor.execute(() -> {
                    try { MusicStateJournal.save(this, statePreferences); }
                    catch (Exception error) { android.util.Log.e("SOUNDIFY_VAULT", "Falha ao atualizar diário local", error); }
                });
            } catch (java.util.concurrent.RejectedExecutionException shutdownRace) {
                android.util.Log.w("SOUNDIFY_VAULT", "Diário local não agendado porque o serviço está encerrando.", shutdownRace);
            }
        }
        return committedState;
    }

    private boolean persistMusicCollections() {
        return persistMusicPlaylist();
    }


    private void recoverOrphanedMusicFiles() {
        File library = LocalMusicVault.libraryDirectory(this);
        File[] files = library.listFiles();
        if (files == null || files.length == 0) return;
        LinkedHashSet<String> known = new LinkedHashSet<>(musicUris);
        ArrayList<File> candidates = new ArrayList<>();
        for (File file : files) {
            if (!LocalMusicVault.isAudioFile(file)) continue;
            String uri = Uri.fromFile(file).toString();
            if (!known.contains(uri)) candidates.add(file);
        }
        if (candidates.isEmpty()) return;

        mediaImports.execute(() -> {
            HashMap<String, JSONObject> recovered = new HashMap<>();
            for (File file : candidates) {
                try {
                    JSONObject metadata;
                    try { metadata = readTrackMetadata(file); }
                    catch (Exception metadataError) {
                        metadata = new JSONObject();
                        String title = file.getName();
                        int dot = title.lastIndexOf('.');
                        if (dot > 0) title = title.substring(0, dot);
                        metadata.put("title", title);
                        metadata.put("artist", "Desconhecido");
                        metadata.put("album", "");
                        metadata.put("duration", "0");
                        metadata.put("hasAudio", "yes");
                    }
                    if ("no".equalsIgnoreCase(metadata.optString("hasAudio"))) continue;
                    metadata.put("sha256", LocalMusicVault.sha256(file));
                    metadata.put("storedBytes", file.length());
                    recovered.put(Uri.fromFile(file).toString(), metadata);
                } catch (Exception error) {
                    android.util.Log.e("SOUNDIFY_VAULT", "Falha ao recuperar arquivo local", error);
                }
            }
            if (serviceDestroyed) return;
            handler.post(() -> {
                if (serviceDestroyed) return;
                MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
                int restored = 0;
                for (String uri : recovered.keySet()) {
                    if (musicUris.contains(uri)) continue;

                    // A restore may have completed its file rename but not its index commit.
                    String recoveredHash = recovered.get(uri).optString("sha256", "");
                    String previousTrashUri = null;
                    if (!recoveredHash.isEmpty()) {
                        for (String candidate : musicTrashUris) {
                            File candidateFile = fileFromMusicUri(candidate);
                            if (candidateFile != null && candidateFile.isFile()) continue;
                            JSONObject previousMetadata = musicMetadata.get(candidate);
                            if (previousMetadata != null
                                    && recoveredHash.equals(previousMetadata.optString("sha256", ""))) {
                                previousTrashUri = candidate;
                                break;
                            }
                        }
                    }

                    musicUris.add(uri);
                    if (previousTrashUri != null) {
                        musicTrashUris.remove(previousTrashUri);
                        if (favoriteMusicUris.remove(previousTrashUri)) favoriteMusicUris.add(uri);
                        for (ArrayList<String> tracks : musicPlaylists.values()) {
                            for (int i = 0; i < tracks.size(); i++) {
                                if (previousTrashUri.equals(tracks.get(i))) tracks.set(i, uri);
                            }
                        }
                        for (int i = 0; i < playbackQueue.size(); i++) {
                            if (previousTrashUri.equals(playbackQueue.get(i))) playbackQueue.set(i, uri);
                        }
                        String previousLyrics = trackLyrics.remove(previousTrashUri);
                        if (previousLyrics != null) trackLyrics.put(uri, previousLyrics);
                        long previousLookup = lyricLookupChecked.optLong(previousTrashUri, 0L);
                        lyricLookupChecked.remove(previousTrashUri);
                        if (previousLookup > 0L) {
                            try { lyricLookupChecked.put(uri, previousLookup); } catch (Exception ignored) { }
                        }
                        JSONObject previousMetadata = musicMetadata.remove(previousTrashUri);
                        musicMetadata.put(uri, previousMetadata == null ? recovered.get(uri) : previousMetadata);
                        for (JSONObject historyEntry : playbackHistory) {
                            if (previousTrashUri.equals(historyEntry.optString("uri", ""))) {
                                try { historyEntry.put("uri", uri); } catch (Exception ignored) { }
                            }
                        }
                    } else {
                        musicMetadata.put(uri, recovered.get(uri));
                    }
                    restored++;
                }
                if (restored > 0) {
                    if (!persistMusicPlaylist()) {
                        snapshot.restore();
                        setMusicStatus("Arquivos recuperados encontrados, mas o índice não pôde ser salvo. Eles serão verificados novamente.");
                        return;
                    }
                    setMusicStatus(restored + " música(s) recuperada(s) após uma interrupção.");
                    if (panelOpen) renderMusicPlaylist();
                    scanExistingTracksForEmbeddedLyrics();
                }
            });
        });
    }

    /**
     * Recovers audio files moved to the trash directory if the process stopped
     * between the physical move and the SharedPreferences commit.
     */
    private void recoverOrphanedTrashFiles() {
        File trashDirectory = new File(getFilesDir(), "music-trash");
        File[] files = trashDirectory.listFiles();
        if (files == null || files.length == 0) return;

        LinkedHashSet<String> known = new LinkedHashSet<>(musicTrashUris);
        ArrayList<File> candidates = new ArrayList<>();
        for (File file : files) {
            if (!LocalMusicVault.isAudioFile(file)) continue;
            String uri = Uri.fromFile(file).toString();
            if (!known.contains(uri)) candidates.add(file);
        }
        if (candidates.isEmpty()) return;

        mediaImports.execute(() -> {
            HashMap<String, JSONObject> recovered = new HashMap<>();
            for (File file : candidates) {
                try {
                    JSONObject metadata;
                    try { metadata = readTrackMetadata(file); }
                    catch (Exception metadataError) {
                        metadata = new JSONObject();
                        String title = file.getName();
                        int dot = title.lastIndexOf('.');
                        if (dot > 0) title = title.substring(0, dot);
                        metadata.put("title", title);
                        metadata.put("artist", "Desconhecido");
                        metadata.put("album", "");
                        metadata.put("duration", "0");
                        metadata.put("hasAudio", "yes");
                    }
                    if ("no".equalsIgnoreCase(metadata.optString("hasAudio"))) continue;
                    metadata.put("sha256", LocalMusicVault.sha256(file));
                    metadata.put("storedBytes", file.length());
                    recovered.put(Uri.fromFile(file).toString(), metadata);
                } catch (Exception error) {
                    android.util.Log.e("SOUNDIFY_TRASH", "Falha ao recuperar arquivo da lixeira", error);
                }
            }
            if (serviceDestroyed || recovered.isEmpty()) return;
            handler.post(() -> {
                if (serviceDestroyed) return;
                MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
                String activeUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
                    ? musicUris.get(currentMusicIndex) : null;
                boolean activeTrackMovedToTrash = false;
                int restored = 0;
                for (String uri : recovered.keySet()) {
                    if (musicTrashUris.contains(uri) || musicUris.contains(uri)) continue;

                    // If the process died after renameTo() but before saving the index,
                    // reconnect the trashed file to its previous library references by SHA-256.
                    String recoveredHash = recovered.get(uri).optString("sha256", "");
                    String previousUri = null;
                    if (!recoveredHash.isEmpty()) {
                        for (String candidate : musicUris) {
                            File candidateFile = fileFromMusicUri(candidate);
                            if (candidateFile != null && candidateFile.isFile()) continue;
                            JSONObject previousMetadata = musicMetadata.get(candidate);
                            if (previousMetadata != null
                                    && recoveredHash.equals(previousMetadata.optString("sha256", ""))) {
                                previousUri = candidate;
                                break;
                            }
                        }
                    }

                    if (previousUri != null) {
                        int previousIndex = musicUris.indexOf(previousUri);
                        musicUris.remove(previousUri);
                        musicTrashUris.add(uri);
                        if (previousUri.equals(activeUri)) activeTrackMovedToTrash = true;
                        if (previousIndex >= 0) {
                            if (currentMusicIndex == previousIndex) currentMusicIndex = -1;
                            else if (currentMusicIndex > previousIndex) currentMusicIndex--;
                        }
                        if (favoriteMusicUris.remove(previousUri)) favoriteMusicUris.add(uri);
                        for (ArrayList<String> tracks : musicPlaylists.values()) {
                            for (int i = 0; i < tracks.size(); i++) {
                                if (previousUri.equals(tracks.get(i))) tracks.set(i, uri);
                            }
                        }
                        for (int i = 0; i < playbackQueue.size(); i++) {
                            if (previousUri.equals(playbackQueue.get(i))) playbackQueue.set(i, uri);
                        }
                        String previousLyrics = trackLyrics.remove(previousUri);
                        if (previousLyrics != null) trackLyrics.put(uri, previousLyrics);
                        long previousLookup = lyricLookupChecked.optLong(previousUri, 0L);
                        lyricLookupChecked.remove(previousUri);
                        if (previousLookup > 0L) {
                            try { lyricLookupChecked.put(uri, previousLookup); } catch (Exception ignored) { }
                        }
                        JSONObject previousMetadata = musicMetadata.remove(previousUri);
                        musicMetadata.put(uri, previousMetadata == null ? recovered.get(uri) : previousMetadata);
                        for (JSONObject historyEntry : playbackHistory) {
                            if (previousUri.equals(historyEntry.optString("uri", ""))) {
                                try { historyEntry.put("uri", uri); } catch (Exception ignored) { }
                            }
                        }
                    } else {
                        musicTrashUris.add(uri);
                        musicMetadata.put(uri, recovered.get(uri));
                    }
                    restored++;
                }
                if (restored == 0) return;
                if (!persistMusicPlaylist()) {
                    snapshot.restore();
                    setMusicStatus("Um arquivo da lixeira foi recuperado, mas o índice não pôde ser salvo. Ele será verificado novamente.");
                    return;
                }
                if (activeTrackMovedToTrash) {
                    stopMusicPlayerOnly();
                    getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                        .remove("session_uri").remove("session_position").remove("session_playing")
                        .remove("session_queue").apply();
                }
                setMusicStatus(restored + " arquivo(s) recuperado(s) na lixeira após uma interrupção.");
                if (panelOpen) renderMusicPlaylist();
            });
        });
    }

    private void scanExistingTracksForEmbeddedLyrics() {
        if (lyricsScanRunning) return;
        ArrayList<String> candidates = new ArrayList<>();
        HashMap<String, JSONObject> metadataSnapshot = new HashMap<>();
        long now = System.currentTimeMillis();
        for (String uri : new ArrayList<>(musicUris)) {
            String existing = trackLyrics.get(uri);
            if (existing != null && !existing.trim().isEmpty()) continue;
            long lastCheck = lyricLookupChecked.optLong(uri, 0L);
            if (lastCheck > 0L && now - lastCheck < 7L * 24L * 60L * 60L * 1000L) continue;
            candidates.add(uri);
            try { metadataSnapshot.put(uri, new JSONObject(metadataFor(uri).toString())); }
            catch (Exception ignored) { metadataSnapshot.put(uri, new JSONObject()); }
        }
        if (candidates.isEmpty()) return;
        lyricsScanRunning = true;
        lyricsExecutor.execute(() -> {
            HashMap<String, String> found = new HashMap<>();
            JSONObject checkedUpdates = new JSONObject();
            int embeddedCount = 0;
            int onlineCount = 0;
            for (String uri : candidates) {
                try {
                    File file = fileFromMusicUri(uri);
                    String embedded = file != null && file.isFile() ? extractEmbeddedLyrics(file) : "";
                    if (!embedded.isEmpty()) {
                        found.put(uri, embedded);
                        embeddedCount++;
                        continue;
                    }
                    JSONObject metadata = metadataSnapshot.get(uri);
                    String title = metadata == null ? "" : metadata.optString("title", "");
                    String artist = metadata == null ? "" : metadata.optString("artist", "");
                    String album = metadata == null ? "" : metadata.optString("album", "");
                    if (title.trim().isEmpty()) {
                        title = musicDisplayName(uri);
                        int extension = title.lastIndexOf('.');
                        if (extension > 0) title = title.substring(0, extension);
                    }
                    long durationMs = 0L;
                    try { durationMs = Long.parseLong(metadata == null ? "" : metadata.optString("duration", "0")); }
                    catch (Exception ignored) { }
                    if (title.trim().isEmpty()) continue;
                    LyricsRepository.LyricsResult result = lyricsRepository.find(title, artist, album, durationMs);
                    checkedUpdates.put(uri, System.currentTimeMillis());
                    if (result != null && result.text != null && !result.text.trim().isEmpty()) {
                        found.put(uri, result.text);
                        onlineCount++;
                    }
                    Thread.sleep(350L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception error) {
                    String message = error.getMessage();
                    if (message != null && (message.startsWith("Limite de consultas LRCLIB")
                            || message.contains("LRCLIB HTTP 503"))) break;
                }
            }
            final int embeddedFound = embeddedCount;
            final int onlineFound = onlineCount;
            if (serviceDestroyed) return;
            handler.post(() -> {
                lyricsScanRunning = false;
                MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
                java.util.Iterator<String> checkedKeys = checkedUpdates.keys();
                while (checkedKeys.hasNext()) {
                    String key = checkedKeys.next();
                    try { lyricLookupChecked.put(key, checkedUpdates.optLong(key)); }
                    catch (Exception ignored) { }
                }
                for (String uri : found.keySet()) {
                    String existing = trackLyrics.get(uri);
                    if (existing == null || existing.trim().isEmpty()) trackLyrics.put(uri, found.get(uri));
                }
                if (!persistMusicPlaylist()) {
                    snapshot.restore();
                    lyricsScanRunning = false;
                    setMusicStatus("Não foi possível salvar as letras encontradas. A biblioteca anterior foi preservada.");
                    return;
                }
                if (currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) {
                    String current = musicUris.get(currentMusicIndex);
                    if (found.containsKey(current)) {
                        lastRenderedLyricsUri = null;
                        renderLyricsAtCurrentPosition();
                    }
                }
                if (embeddedFound + onlineFound > 0) {
                    setMusicStatus(embeddedFound + onlineFound + " letra(s) encontrada(s) automaticamente.");
                }
                if (panelOpen) renderMusicPlaylist();
            });
        });
    }

    private String extractEmbeddedLyrics(File file) {
        if (file == null || !file.isFile()) return "";
        String name = file.getName().toLowerCase(java.util.Locale.ROOT);
        try {
            if (name.endsWith(".mp3") || name.endsWith(".wav") || name.endsWith(".aiff")
                    || name.endsWith(".aif")) {
                String id3 = extractId3Lyrics(file);
                if (!id3.isEmpty()) return id3;
            }
            if (name.endsWith(".flac")) {
                String flac = extractFlacLyrics(file);
                if (!flac.isEmpty()) return flac;
            }
            if (name.endsWith(".ogg") || name.endsWith(".oga") || name.endsWith(".opus")) {
                String ogg = extractOggLyrics(file);
                if (!ogg.isEmpty()) return ogg;
            }
            if (name.endsWith(".m4a") || name.endsWith(".mp4") || name.endsWith(".m4b")
                    || name.endsWith(".m4p")) {
                String mp4 = extractMp4Lyrics(file);
                if (!mp4.isEmpty()) return mp4;
            }
        } catch (Exception ignored) { }
        return "";
    }


    private String extractFlacLyrics(File file) {
        try (java.io.RandomAccessFile input = new java.io.RandomAccessFile(file, "r")) {
            if (input.length() < 8) return "";
            byte[] signature = new byte[4];
            input.readFully(signature);
            if (signature[0] != 'f' || signature[1] != 'L'
                    || signature[2] != 'a' || signature[3] != 'C') return "";
            boolean last = false;
            while (!last && input.getFilePointer() + 4 <= input.length()) {
                int blockHeader = input.readUnsignedByte();
                last = (blockHeader & 0x80) != 0;
                int blockType = blockHeader & 0x7f;
                int blockLength = (input.readUnsignedByte() << 16)
                    | (input.readUnsignedByte() << 8) | input.readUnsignedByte();
                if (blockLength < 0 || blockLength > 16 * 1024 * 1024
                        || input.getFilePointer() + blockLength > input.length()) return "";
                if (blockType == 4) {
                    byte[] comments = new byte[blockLength];
                    input.readFully(comments);
                    return parseVorbisComments(comments, 0, comments.length);
                }
                input.seek(input.getFilePointer() + blockLength);
            }
        } catch (Exception ignored) { }
        return "";
    }

    private String extractOggLyrics(File file) {
        byte[] vorbis = new byte[]{3, 'v', 'o', 'r', 'b', 'i', 's'};
        byte[] opus = "OpusTags".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        try (java.io.RandomAccessFile input = new java.io.RandomAccessFile(file, "r")) {
            byte[] buffer = new byte[64 * 1024];
            long position = 0;
            int carry = 0;
            while (position < input.length()) {
                int read = (int) Math.min(buffer.length - carry, input.length() - position);
                input.seek(position);
                input.readFully(buffer, carry, read);
                int available = carry + read;
                for (int i = 0; i < available - 8; i++) {
                    int signatureLength = 0;
                    if (matchesBytes(buffer, i, available, vorbis)) signatureLength = vorbis.length;
                    else if (matchesBytes(buffer, i, available, opus)) signatureLength = opus.length;
                    if (signatureLength == 0) continue;
                    long absolute = position - carry + i;
                    long packetStart = absolute + signatureLength;
                    long remaining = Math.min(16L * 1000L * 1000L,
                        input.length() - packetStart);
                    if (remaining < 8) continue;
                    byte[] packet = new byte[(int) remaining];
                    input.seek(packetStart);
                    input.readFully(packet);
                    String lyrics = parseVorbisComments(packet, 0, packet.length);
                    if (!lyrics.isEmpty()) return lyrics;
                }
                position += read;
                carry = Math.min(16, available);
                System.arraycopy(buffer, available - carry, buffer, 0, carry);
            }
        } catch (Exception ignored) { }
        return "";
    }

    private boolean matchesBytes(byte[] source, int offset, int available, byte[] expected) {
        if (offset < 0 || offset + expected.length > available) return false;
        for (int i = 0; i < expected.length; i++) {
            if (source[offset + i] != expected[i]) return false;
        }
        return true;
    }

    private String parseVorbisComments(byte[] data, int offset, int length) {
        try {
            int end = offset + length;
            int cursor = offset;
            if (cursor + 4 > end) return "";
            long vendorLength = readLittleEndianInt(data, cursor);
            cursor += 4;
            if (vendorLength > end - cursor) return "";
            cursor += (int) vendorLength;
            if (cursor + 4 > end) return "";
            long commentCount = readLittleEndianInt(data, cursor);
            cursor += 4;
            if (commentCount > 10000) return "";
            String synced = "";
            for (int i = 0; i < commentCount; i++) {
                if (cursor + 4 > end) break;
                long commentLength = readLittleEndianInt(data, cursor);
                cursor += 4;
                if (commentLength <= 0 || commentLength > end - cursor) break;
                String comment = new String(data, cursor, (int) commentLength,
                    java.nio.charset.StandardCharsets.UTF_8);
                cursor += (int) commentLength;
                int separator = comment.indexOf('=');
                if (separator <= 0) continue;
                String key = comment.substring(0, separator).trim().toUpperCase(java.util.Locale.ROOT);
                if ("LYRICS".equals(key) || "UNSYNCEDLYRICS".equals(key)
                        || "UNSYNCED_LYRICS".equals(key)) return comment.substring(separator + 1).trim();
                if ("SYNCEDLYRICS".equals(key) || "SYNCED_LYRICS".equals(key)) {
                    synced = comment.substring(separator + 1).trim();
                }
            }
            return synced;
        } catch (Exception ignored) { return ""; }
    }

    private long readLittleEndianInt(byte[] data, int offset) {
        return ((long) data[offset] & 0xff)
            | (((long) data[offset + 1] & 0xff) << 8)
            | (((long) data[offset + 2] & 0xff) << 16)
            | (((long) data[offset + 3] & 0xff) << 24);
    }

    private String extractId3Lyrics(File file) {
        try (java.io.RandomAccessFile input = new java.io.RandomAccessFile(file, "r")) {
            if (input.length() < 10) return "";
            byte[] header = new byte[10];
            input.readFully(header);
            if (header[0] != 'I' || header[1] != 'D' || header[2] != '3') return "";
            int major = header[3] & 0xff;
            if (major < 3 || major > 4) return "";
            int tagSize = ((header[6] & 0x7f) << 21) | ((header[7] & 0x7f) << 14)
                | ((header[8] & 0x7f) << 7) | (header[9] & 0x7f);
            if (tagSize <= 0 || tagSize > 16 * 1024 * 1024 || tagSize > input.length() - 10) return "";
            byte[] tag = new byte[tagSize];
            input.readFully(tag);
            int offset = 0;
            while (offset + 10 <= tag.length) {
                String frameId = new String(tag, offset, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
                if (frameId.trim().isEmpty()) break;
                int frameSize;
                if (major == 4) {
                    frameSize = ((tag[offset + 4] & 0x7f) << 21)
                        | ((tag[offset + 5] & 0x7f) << 14)
                        | ((tag[offset + 6] & 0x7f) << 7) | (tag[offset + 7] & 0x7f);
                } else {
                    frameSize = ((tag[offset + 4] & 0xff) << 24)
                        | ((tag[offset + 5] & 0xff) << 16)
                        | ((tag[offset + 6] & 0xff) << 8) | (tag[offset + 7] & 0xff);
                }
                if (frameSize <= 0 || frameSize > tag.length - offset - 10) break;
                int payloadStart = offset + 10;
                if ("USLT".equals(frameId)) {
                    String lyrics = decodeUnsynchronizedLyrics(tag, payloadStart, frameSize);
                    if (!lyrics.isEmpty()) return lyrics;
                } else if ("SYLT".equals(frameId)) {
                    String lyrics = decodeSynchronizedLyrics(tag, payloadStart, frameSize);
                    if (!lyrics.isEmpty()) return lyrics;
                }
                offset = payloadStart + frameSize;
            }
        } catch (Exception ignored) { }
        return "";
    }

    private String decodeUnsynchronizedLyrics(byte[] data, int offset, int length) {
        if (length < 5) return "";
        int encoding = data[offset] & 0xff;
        int textStart = offset + 4;
        int end = offset + length;
        int terminator = findEncodedTerminator(data, textStart, end, encoding);
        if (terminator < 0) return "";
        int lyricsStart = terminator + ((encoding == 1 || encoding == 2) ? 2 : 1);
        return decodeId3Text(data, lyricsStart, end - lyricsStart, encoding).trim();
    }

    private String decodeSynchronizedLyrics(byte[] data, int offset, int length) {
        if (length < 7) return "";
        int encoding = data[offset] & 0xff;
        int timestampFormat = data[offset + 4] & 0xff;
        int cursor = offset + 6;
        int end = offset + length;
        int descriptorEnd = findEncodedTerminator(data, cursor, end, encoding);
        if (descriptorEnd < 0) return "";
        cursor = descriptorEnd + ((encoding == 1 || encoding == 2) ? 2 : 1);
        StringBuilder result = new StringBuilder();
        while (cursor < end) {
            int textEnd = findEncodedTerminator(data, cursor, end, encoding);
            if (textEnd < 0 || textEnd + ((encoding == 1 || encoding == 2) ? 2 : 1) + 4 > end) break;
            String line = decodeId3Text(data, cursor, textEnd - cursor, encoding).trim();
            int terminatorSize = (encoding == 1 || encoding == 2) ? 2 : 1;
            cursor = textEnd + terminatorSize;
            long timestamp = ((long) (data[cursor] & 0xff) << 24)
                | ((long) (data[cursor + 1] & 0xff) << 16)
                | ((long) (data[cursor + 2] & 0xff) << 8) | (data[cursor + 3] & 0xff);
            cursor += 4;
            if (line.isEmpty()) continue;
            long millis = timestampFormat == 2 ? timestamp : (timestamp * 1000L) / 75L;
            long minutes = millis / 60000L;
            long seconds = (millis / 1000L) % 60L;
            long centiseconds = (millis % 1000L) / 10L;
            result.append(String.format(java.util.Locale.US, "[%02d:%02d.%02d] %s\n",
                minutes, seconds, centiseconds, line));
        }
        return result.toString().trim();
    }

    private int findEncodedTerminator(byte[] data, int start, int end, int encoding) {
        int step = (encoding == 1 || encoding == 2) ? 2 : 1;
        for (int i = start; i + step <= end; i += step) {
            if (data[i] == 0 && (step == 1 || data[i + 1] == 0)) return i;
        }
        return -1;
    }

    private String decodeId3Text(byte[] data, int offset, int length, int encoding) {
        if (length <= 0) return "";
        try {
            int charset = encoding == 1 ? 1 : encoding == 2 ? 2
                : encoding == 3 ? 3 : 0;
            java.nio.charset.Charset decoder = charset == 1
                ? java.nio.charset.Charset.forName("UTF-16")
                : charset == 2 ? java.nio.charset.Charset.forName("UTF-16BE")
                : charset == 3 ? java.nio.charset.StandardCharsets.UTF_8
                : java.nio.charset.StandardCharsets.ISO_8859_1;
            return new String(data, offset, length, decoder);
        } catch (Exception ignored) { return ""; }
    }

    private String extractMp4Lyrics(File file) {
        try (java.io.RandomAccessFile input = new java.io.RandomAccessFile(file, "r")) {
            long length = input.length();
            if (length < 16) return "";
            byte[] buffer = new byte[64 * 1024];
            byte[] marker = new byte[]{(byte) 0xa9, 'l', 'y', 'r'};
            long position = 0;
            int carry = 0;
            while (position < length) {
                int read = (int) Math.min(buffer.length - carry, length - position);
                input.seek(position);
                input.readFully(buffer, carry, read);
                int available = carry + read;
                for (int i = 0; i <= available - 12; i++) {
                    if (buffer[i] != marker[0] || buffer[i + 1] != marker[1]
                            || buffer[i + 2] != marker[2] || buffer[i + 3] != marker[3]) continue;
                    int limit = Math.min(available, i + 64 * 1024);
                    for (int j = i + 4; j <= limit - 8; j++) {
                        if (buffer[j + 4] == 'd' && buffer[j + 5] == 'a'
                                && buffer[j + 6] == 't' && buffer[j + 7] == 'a') {
                            int atomSize = ((buffer[j] & 0xff) << 24)
                                | ((buffer[j + 1] & 0xff) << 16)
                                | ((buffer[j + 2] & 0xff) << 8) | (buffer[j + 3] & 0xff);
                            int dataStart = j + 16;
                            int dataLength = atomSize - 16;
                            if (atomSize >= 16 && dataLength > 0 && dataLength <= limit - dataStart) {
                                String lyrics = new String(buffer, dataStart, dataLength,
                                    java.nio.charset.StandardCharsets.UTF_8).trim();
                                if (!lyrics.isEmpty()) return lyrics;
                            }
                        }
                    }
                }
                position += read;
                carry = Math.min(12, available);
                System.arraycopy(buffer, available - carry, buffer, 0, carry);
            }
        } catch (Exception ignored) { }
        return "";
    }

    private JSONObject readTrackMetadata(File file) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        JSONObject result = new JSONObject();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
            result.put("hasAudio", hasAudio == null ? "unknown" : hasAudio);
            result.put("title", valueOrEmpty(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)));
            result.put("artist", valueOrEmpty(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)));
            result.put("album", valueOrEmpty(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)));
            result.put("duration", valueOrEmpty(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)));
            byte[] embeddedCover = retriever.getEmbeddedPicture();
            if (embeddedCover != null && embeddedCover.length > 0 && embeddedCover.length <= 4 * 1024 * 1024) {
                File coverDirectory = new File(getFilesDir(), "music-library/covers");
                if (coverDirectory.exists() || coverDirectory.mkdirs()) {
                    File coverFile = new File(coverDirectory, UUID.randomUUID().toString() + ".img");
                    try (FileOutputStream coverOutput = new FileOutputStream(coverFile)) {
                        coverOutput.write(embeddedCover);
                        coverOutput.getFD().sync();
                        result.put("coverPath", coverFile.getAbsolutePath());
                    } catch (Exception coverError) {
                        coverFile.delete();
                    }
                }
            }
        } catch (Exception ignored) {
            try { result.put("hasAudio", "unknown"); } catch (Exception ignoredJson) { }
        } finally {
            try { retriever.release(); } catch (Exception ignored) { }
        }
        return result;
    }

    private String valueOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private JSONObject metadataFor(String uri) {
        JSONObject item = musicMetadata.get(uri);
        return item == null ? new JSONObject() : item;
    }

    private String trackTitle(String uri) {
        String title = metadataFor(uri).optString("title", "");
        return title.isEmpty() ? musicDisplayName(uri) : title;
    }

    private String formatTrackDuration(String raw) {
        try {
            long totalSeconds = Long.parseLong(raw) / 1000L;
            return String.format(java.util.Locale.getDefault(), "%d:%02d", totalSeconds / 60L, totalSeconds % 60L);
        } catch (Exception ignored) { return ""; }
    }

    private void showEditMusicMetadata(int index) {
        if (index < 0 || index >= musicUris.size()) return;
        String uri = musicUris.get(index);
        JSONObject current = metadataFor(uri);
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(8), dp(20), dp(4));
        EditText title = new EditText(this);
        title.setSingleLine(true);
        title.setHint("Título");
        title.setText(trackTitle(uri));
        EditText artist = new EditText(this);
        artist.setSingleLine(true);
        artist.setHint("Artista");
        artist.setText(current.optString("artist", ""));
        EditText album = new EditText(this);
        album.setSingleLine(true);
        album.setHint("Álbum");
        album.setText(current.optString("album", ""));
        fields.addView(title);
        fields.addView(artist);
        fields.addView(album);
        AlertDialog metadataDialog = new AlertDialog.Builder(this)
            .setTitle("Editar informações da música")
            .setView(fields)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar", (dialog, which) -> {
                MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
                try {
                    current.put("title", title.getText().toString().trim());
                    current.put("artist", artist.getText().toString().trim());
                    current.put("album", album.getText().toString().trim());
                    musicMetadata.put(uri, current);
                    lyricLookupChecked.remove(uri);
                    if (!persistMusicPlaylist()) {
                        snapshot.restore();
                        setMusicStatus("Não foi possível salvar os metadados. Os dados anteriores foram preservados.");
                        return;
                    }
                    renderMusicPlaylist();
                    scanExistingTracksForEmbeddedLyrics();
                } catch (Exception error) {
                    snapshot.restore();
                    setMusicStatus("Não foi possível salvar os metadados.");
                    android.util.Log.e("SOUNDIFY_METADATA", "Falha ao salvar metadados", error);
                }
            }).create();
        showPlayerDialog(metadataDialog);
    }

    private String musicDisplayName(String uriString) {
        Uri uri = Uri.parse(uriString);
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        String last = uri.getLastPathSegment();
        if (last == null) return "Arquivo de áudio";
        return last.matches("^[0-9a-fA-F]{8}_.*") ? last.substring(9) : last;
    }

    private String musicSortLabel() {
        if ("title".equals(musicSortMode)) return "Ordenar: título A–Z";
        if ("artist".equals(musicSortMode)) return "Ordenar: artista A–Z";
        if ("album".equals(musicSortMode)) return "Ordenar: álbum A–Z";
        return "Ordenar: adição recente";
    }

    private void renderMusicPlaylist() {
        if (playlistContainer == null) return;
        playlistContainer.removeAllViews();
        if (musicUris.isEmpty()) {
            TextView empty = text("Sua lista está vazia. Toque em Adicionar músicas.", 11, Color.rgb(166, 157, 140), false);
            empty.setPadding(dp(8), dp(14), dp(8), dp(14));
            playlistContainer.addView(empty);
            return;
        }
        int visibleTracks = 0;
        ArrayList<Integer> orderedIndices = new ArrayList<>();
        final ArrayList<String> sortKeys = new ArrayList<>(musicUris.size());
        final ArrayList<Long> addedTimes = new ArrayList<>(musicUris.size());
        for (int i = 0; i < musicUris.size(); i++) {
            orderedIndices.add(i);
            String uri = musicUris.get(i);
            JSONObject meta = metadataFor(uri);
            String key = "";
            long addedAt = 0L;
            try {
                if ("title".equals(musicSortMode)) {
                    key = trackTitle(uri);
                } else if ("artist".equals(musicSortMode)) {
                    key = meta.optString("artist", "");
                } else if ("album".equals(musicSortMode)) {
                    key = meta.optString("album", "");
                } else {
                    File stored = fileFromMusicUri(uri);
                    addedAt = stored != null && stored.isFile() ? stored.lastModified() : 0L;
                }
            } catch (RuntimeException ignored) {
                // Metadados danificados ou inacessíveis não podem derrubar o painel.
            }
            sortKeys.add(key == null ? "" : key);
            addedTimes.add(addedAt);
        }
        // O comparador trabalha somente com chaves em memória. Não consulta ContentResolver
        // nem arquivos repetidamente durante o sort (O(n log n)), evitando travamentos.
        Collections.sort(orderedIndices, (left, right) -> {
            if ("title".equals(musicSortMode) || "artist".equals(musicSortMode)
                    || "album".equals(musicSortMode)) {
                int comparison = sortKeys.get(left).compareToIgnoreCase(sortKeys.get(right));
                if (comparison != 0) return comparison;
            } else {
                int comparison = Long.compare(addedTimes.get(right), addedTimes.get(left));
                if (comparison != 0) return comparison;
            }
            return Integer.compare(left, right);
        });
        for (int position = 0; position < orderedIndices.size(); position++) {
            final int index = orderedIndices.get(position);
            String uri = musicUris.get(index);
            JSONObject metadata = metadataFor(uri);
            String searchable = (trackTitle(uri) + " " + metadata.optString("artist", "") + " "
                + metadata.optString("album", "") + " " + musicDisplayName(uri)).toLowerCase(java.util.Locale.ROOT);
            if (!musicSearchQuery.isEmpty() && !searchable.contains(musicSearchQuery)) continue;
            visibleTracks++;
            String artist = metadata.optString("artist", "").trim();
            String album = metadata.optString("album", "").trim();
            String duration = formatTrackDuration(metadata.optString("duration", ""));
            StringBuilder subtitleBuilder = new StringBuilder();
            if (!artist.isEmpty()) subtitleBuilder.append(artist);
            if (!album.isEmpty() && !album.equalsIgnoreCase(artist)) {
                if (subtitleBuilder.length() > 0) subtitleBuilder.append("  •  ");
                subtitleBuilder.append(album);
            }
            if (!duration.isEmpty()) {
                if (subtitleBuilder.length() > 0) subtitleBuilder.append("  •  ");
                subtitleBuilder.append(duration);
            }
            String subtitle = subtitleBuilder.toString();
            String label = trackTitle(uri);
            if (!subtitle.isEmpty()) label += "\n" + subtitle;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(7), dp(4), dp(8), dp(4));
            item.setBackground(background(Color.rgb(24, 23, 20), Color.rgb(63, 38, 46), 10));
            ImageView cover = new ImageView(this);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            LinearLayout.LayoutParams coverParams = new LinearLayout.LayoutParams(dp(54), dp(54));
            coverParams.rightMargin = dp(9);
            String coverPath = metadata.optString("coverPath", "");
            if (!coverPath.isEmpty()) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 2;
                android.graphics.Bitmap bitmap = BitmapFactory.decodeFile(coverPath, options);
                if (bitmap != null) cover.setImageBitmap(bitmap);
            }
            if (cover.getDrawable() == null) {
                cover.setImageResource(android.R.drawable.ic_media_play);
                cover.setBackgroundColor(Color.rgb(31, 28, 21));
            }
            item.addView(cover, coverParams);
            TextView itemText = text(label + (subtitle.isEmpty() ? "" : "\n" + subtitle), 12, index == currentMusicIndex ? Color.rgb(255, 111, 130) : Color.WHITE, index == currentMusicIndex);
            itemText.setGravity(Gravity.CENTER_VERTICAL);
            itemText.setMaxLines(2);
            itemText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.addView(itemText, new LinearLayout.LayoutParams(0, -1, 1));
            LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(-1, dp(70));
            itemParams.bottomMargin = dp(7);
            playlistContainer.addView(item, itemParams);
            item.setOnClickListener(v -> {
                playbackQueue.clear();
                playbackQueue.addAll(musicUris);
                playMusic(index);
            });
            item.setOnLongClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                showTrackOptionsForUri(uri);
                return true;
            });
        }
        if (visibleTracks == 0) {
            TextView empty = text(musicSearchQuery.isEmpty()
                ? "Sua biblioteca está vazia. Adicione uma música para começar."
                : "Nenhum resultado para essa pesquisa.", 11, Color.rgb(166, 157, 140), false);
            empty.setPadding(dp(8), dp(14), dp(8), dp(14));
            playlistContainer.addView(empty);
        }
    }

    private void showTrackOptionsForUri(String uri) {
        if (uri == null || !musicUris.contains(uri)) return;
        try {
            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(trackTitle(uri))
                .setItems(new String[]{"Editar informações", "Selecionar capa pela galeria",
                    "Adicionar/remover dos favoritos", "Adicionar a uma playlist", "Mover para a lixeira"},
                    (d, choice) -> {
                        int currentIndex = musicUris.indexOf(uri);
                        if (currentIndex < 0) {
                            setMusicStatus("Essa música não está mais na biblioteca.");
                            return;
                        }
                        try {
                            if (choice == 0) showEditMusicMetadata(currentIndex);
                            else if (choice == 1) requestMusicCover(uri);
                            else if (choice == 2) toggleFavorite(uri);
                            else if (choice == 3) showAddTrackToPlaylist(uri);
                            else if (choice == 4) moveTrackToTrash(currentIndex);
                        } catch (RuntimeException error) {
                            setMusicStatus("Não foi possível executar essa opção. A biblioteca foi preservada.");
                            android.util.Log.e("SOUNDIFY_LIBRARY", "Falha nas opções da faixa", error);
                        }
                    })
                .setNegativeButton("Cancelar", null).create();
            showPlayerDialog(dialog);
        } catch (RuntimeException error) {
            setMusicStatus("Não foi possível abrir as opções da música. Tente novamente.");
            android.util.Log.e("SOUNDIFY_LIBRARY", "Falha ao abrir opções da faixa", error);
        }
    }

    private File fileFromMusicUri(String uri) {
        try { return new File(Uri.parse(uri).getPath()); }
        catch (Exception ignored) { return null; }
    }

    private File uniqueMusicDestination(File directory, String originalName) {
        if (directory == null || originalName == null || originalName.trim().isEmpty()) return null;
        if (!directory.exists() && !directory.mkdirs()) return null;
        if (!directory.isDirectory()) return null;
        File destination = new File(directory, originalName);
        if (!destination.exists()) return destination;
        String extension = "";
        String base = originalName;
        int dot = originalName.lastIndexOf('.');
        if (dot > 0) {
            base = originalName.substring(0, dot);
            extension = originalName.substring(dot);
        }
        return new File(directory, base + "_" + UUID.randomUUID().toString() + extension);
    }

    private boolean moveFileSafely(File source, File destination) {
        if (source == null || destination == null || !source.isFile() || !source.canRead()) return false;
        File parent = destination.getParentFile();
        if (parent == null || (!parent.exists() && !parent.mkdirs()) || !parent.isDirectory()) return false;
        if (destination.exists()) return false;
        return source.renameTo(destination);
    }

    private void moveTrackToTrash(int index) {
        if (index < 0 || index >= musicUris.size()) return;
        String oldUri = musicUris.get(index);
        File source = fileFromMusicUri(oldUri);
        File trashDirectory = new File(getFilesDir(), "music-trash");
        File destination = source == null ? null : uniqueMusicDestination(trashDirectory, source.getName());
        if (!moveFileSafely(source, destination)) {
            setMusicStatus("Não foi possível mover a música para a lixeira. O arquivo foi mantido na biblioteca.");
            return;
        }
        MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
        String newUri = Uri.fromFile(destination).toString();
        boolean removedCurrentTrack = currentMusicIndex == index;
        musicUris.remove(index);
        musicTrashUris.add(newUri);
        for (JSONObject historyEntry : playbackHistory) {
            if (oldUri.equals(historyEntry.optString("uri", ""))) {
                try { historyEntry.put("uri", newUri); } catch (Exception ignored) { }
            }
        }
        // Keep favorite membership linked to the trashed URI so restoring the file
        // restores its favorite state instead of silently losing the user's choice.
        if (favoriteMusicUris.remove(oldUri)) favoriteMusicUris.add(newUri);
        for (ArrayList<String> tracks : musicPlaylists.values()) {
            for (int i = 0; i < tracks.size(); i++) if (oldUri.equals(tracks.get(i))) tracks.set(i, newUri);
        }
        for (int i = 0; i < playbackQueue.size(); i++) {
            if (oldUri.equals(playbackQueue.get(i))) playbackQueue.set(i, newUri);
        }
        String savedLyrics = trackLyrics.remove(oldUri);
        if (savedLyrics != null) trackLyrics.put(newUri, savedLyrics);
        JSONObject metadata = musicMetadata.remove(oldUri);
        if (metadata != null) musicMetadata.put(newUri, metadata);
        if (currentMusicIndex > index) currentMusicIndex--;
        else if (removedCurrentTrack) currentMusicIndex = -1;
        if (!persistMusicPlaylist()) {
            snapshot.restore();
            if (!moveFileSafely(destination, source)) {
                android.util.Log.e("SOUNDIFY_TRASH", "Falha ao reverter movimentação após erro de persistência: " + oldUri);
            }
            setMusicStatus("Não foi possível salvar a alteração. A música continua na biblioteca.");
            return;
        }
        if (removedCurrentTrack) {
            stopMusicPlayerOnly();
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                .remove("session_uri").remove("session_position").remove("session_playing")
                .remove("session_queue").apply();
        }
        renderMusicPlaylist();
        updateMusicControls("Música movida para a lixeira. Você pode restaurá-la depois.");
        updateForegroundMusicNotification();
    }

    private void showMusicTrash() {
        try {
            ArrayList<String> snapshot = new ArrayList<>(musicTrashUris);
            if (snapshot.isEmpty()) {
                AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("Lixeira")
                    .setMessage("A lixeira está vazia.")
                    .setPositiveButton("Fechar", null)
                    .create();
                showPlayerDialog(dialog);
                return;
            }
            ArrayList<String> visibleUris = new ArrayList<>();
            ArrayList<String> visibleLabels = new ArrayList<>();
            for (String uri : snapshot) {
                if (uri == null || !musicTrashUris.contains(uri)) continue;
                String title = metadataFor(uri).optString("title", "");
                if (title == null || title.trim().isEmpty()) title = musicDisplayName(uri);
                visibleUris.add(uri);
                visibleLabels.add(title + "  •  Restaurar ou excluir");
            }
            if (visibleUris.isEmpty()) {
                setMusicStatus("A lixeira está vazia.");
                return;
            }
            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Lixeira do SOUNDIFY")
                .setItems(visibleLabels.toArray(new String[0]), (d, index) -> {
                    if (index >= 0 && index < visibleUris.size()) {
                        showTrashItemActions(visibleUris.get(index));
                    }
                })
                .setNegativeButton("Fechar", null)
                .create();
            showPlayerDialog(dialog);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_TRASH", "Falha ao abrir a lixeira", error);
            setMusicStatus("Não foi possível abrir a lixeira. Tente novamente.");
        }
    }

    private void showTrashItemActions(String uri) {
        if (uri == null || !musicTrashUris.contains(uri)) return;
        try {
            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Item da lixeira")
                .setItems(new String[]{"Restaurar para a biblioteca", "Excluir permanentemente"}, (d, choice) -> {
                    if (!musicTrashUris.contains(uri)) return;
                    if (choice == 0) restoreTrashItem(uri);
                    else if (choice == 1) confirmPermanentDelete(uri);
                })
                .setNegativeButton("Cancelar", null)
                .create();
            showPlayerDialog(dialog);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_TRASH", "Falha ao abrir ações da lixeira", error);
            setMusicStatus("Não foi possível abrir as ações deste item.");
        }
    }

    private String restoreTrashItem(String uri) {
        if (uri == null || !musicTrashUris.contains(uri)) return null;
        File source = fileFromMusicUri(uri);
        File library = new File(getFilesDir(), "music-library");
        File destination = source == null ? null : uniqueMusicDestination(library, source.getName());
        if (!moveFileSafely(source, destination)) {
            setMusicStatus("Não foi possível restaurar o arquivo. Ele continua na lixeira.");
            return null;
        }
        MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
        String newUri = Uri.fromFile(destination).toString();
        musicTrashUris.remove(uri);
        musicUris.add(newUri);
        for (ArrayList<String> tracks : musicPlaylists.values()) {
            for (int i = 0; i < tracks.size(); i++) if (uri.equals(tracks.get(i))) tracks.set(i, newUri);
        }
        if (favoriteMusicUris.remove(uri)) favoriteMusicUris.add(newUri);
        for (int i = 0; i < playbackQueue.size(); i++) {
            if (uri.equals(playbackQueue.get(i))) playbackQueue.set(i, newUri);
        }
        String savedLyrics = trackLyrics.remove(uri);
        if (savedLyrics != null) trackLyrics.put(newUri, savedLyrics);
        JSONObject metadata = musicMetadata.remove(uri);
        if (metadata != null) musicMetadata.put(newUri, metadata);
        for (JSONObject historyEntry : playbackHistory) {
            if (uri.equals(historyEntry.optString("uri", ""))) {
                try { historyEntry.put("uri", newUri); } catch (Exception ignored) { }
            }
        }
        if (!persistMusicPlaylist()) {
            snapshot.restore();
            if (!moveFileSafely(destination, source)) {
                android.util.Log.e("SOUNDIFY_TRASH", "Falha ao reverter restauração após erro de persistência: " + uri);
            }
            setMusicStatus("Não foi possível salvar a restauração. O arquivo continua na lixeira.");
            return null;
        }
        renderMusicPlaylist();
        setMusicStatus("Música restaurada para a biblioteca.");
        return newUri;
    }

    private void confirmPermanentDelete(String uri) {
        if (uri == null || !musicTrashUris.contains(uri)) return;
        try {
            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Excluir permanentemente?")
                .setMessage("O arquivo será apagado do armazenamento privado do SOUNDIFY e não poderá ser restaurado.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir", (d, which) -> deleteTrashItem(uri))
                .create();
            showPlayerDialog(dialog);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_TRASH", "Falha ao confirmar exclusão", error);
            setMusicStatus("Não foi possível confirmar a exclusão.");
        }
    }

    private void deleteTrashItem(String uri) {
        if (uri == null || !musicTrashUris.contains(uri)) return;
        File file = fileFromMusicUri(uri);
        if (file == null || !file.isFile()) {
            setMusicStatus("O arquivo não está disponível para exclusão. O item permanece na lixeira.");
            return;
        }
        MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
        JSONObject metadata = musicMetadata.get(uri);
        String coverPath = metadata == null ? "" : metadata.optString("coverPath", "");
        musicTrashUris.remove(uri);
        musicMetadata.remove(uri);
        favoriteMusicUris.remove(uri);
        trackLyrics.remove(uri);
        playbackQueue.remove(uri);
        for (ArrayList<String> tracks : musicPlaylists.values()) tracks.remove(uri);
        for (int i = playbackHistory.size() - 1; i >= 0; i--) {
            if (uri.equals(playbackHistory.get(i).optString("uri", ""))) playbackHistory.remove(i);
        }
        if (!persistMusicPlaylist()) {
            snapshot.restore();
            setMusicStatus("Não foi possível registrar a exclusão. O arquivo continua na lixeira.");
            return;
        }
        if (!file.delete()) {
            snapshot.restore();
            if (!persistMusicPlaylist()) {
                android.util.Log.e("SOUNDIFY_TRASH", "Falha ao restaurar índice após erro de exclusão: " + uri);
            }
            setMusicStatus("O Android não permitiu excluir o arquivo. O item foi restaurado à lixeira.");
            return;
        }
        if (!coverPath.isEmpty()) {
            File cover = new File(coverPath);
            if (cover.isFile()) cover.delete();
        }
        setMusicStatus("Arquivo excluído permanentemente.");
        if (panelOpen) renderMusicPlaylist();
    }

    private void showPlaylistsDialog() {
        try {
            ArrayList<String> names = new ArrayList<>(musicPlaylists.keySet());
            ArrayList<String> options = new ArrayList<>(names);
            options.add("＋ Criar playlist");
            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(names.isEmpty() ? "Playlists" : "Suas playlists")
                .setItems(options.toArray(new String[0]), (d, which) -> {
                    if (which == names.size()) createMusicPlaylist();
                    else if (which >= 0 && which < names.size()) showPlaylistActions(names.get(which));
                }).setNegativeButton("Fechar", null).create();
            showPlayerDialog(dialog);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_PLAYLIST", "Falha ao abrir playlists", error);
            setMusicStatus("Não foi possível abrir suas playlists.");
        }
    }

    private void createMusicPlaylist() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Nome da playlist");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setFilters(new android.text.InputFilter[]{
            new android.text.InputFilter.LengthFilter(48)
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Nova playlist")
            .setMessage("Dê um nome para sua coleção.")
            .setView(input)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Criar playlist", null)
            .create();

        dialog.setOnShowListener(ignored -> {
            Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            confirm.setOnClickListener(view -> {
                String name = input.getText() == null ? "" : input.getText().toString().trim();
                if (name.isEmpty()) {
                    input.setError("Digite um nome.");
                    return;
                }
                if (name.length() > 48) {
                    input.setError("Use até 48 caracteres.");
                    return;
                }
                for (String existing : musicPlaylists.keySet()) {
                    if (existing.equalsIgnoreCase(name)) {
                        input.setError("Já existe uma playlist com esse nome.");
                        return;
                    }
                }
                try {
                    musicPlaylists.put(name, new ArrayList<>());
                    if (!persistMusicCollections()) {
                        musicPlaylists.remove(name);
                        input.setError("Não foi possível gravar a playlist. Seus dados anteriores foram mantidos.");
                        return;
                    }
                    setMusicStatus("Playlist criada: " + name);
                    dialog.dismiss();
                    if (playerModuleScreen != null
                            && playerModuleScreen.getVisibility() == View.VISIBLE) {
                        buildPlaylistsModule();
                    } else if (playerLibraryScreen != null
                            && playerLibraryScreen.getVisibility() == View.VISIBLE) {
                        renderMusicPlaylist();
                    }
                    Toast.makeText(this, "Playlist criada com sucesso.", Toast.LENGTH_SHORT).show();
                } catch (Exception error) {
                    android.util.Log.e("SOUNDIFY_PLAYLIST", "Falha ao criar playlist", error);
                    input.setError("Não foi possível salvar. Tente novamente.");
                    setMusicStatus("Falha ao criar playlist: " + error.getMessage());
                }
            });
        });
        showPlayerDialog(dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        input.requestFocus();
    }

    private void showPlaylistActions(String name) {
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(name)
            .setItems(new String[]{"Abrir/reproduzir", "Adicionar músicas da biblioteca",
                "Renomear", "Excluir playlist"}, (d, which) -> {
                if (which == 0) playMusicPlaylist(name);
                else if (which == 1) showPlaylistTrackPicker(name);
                else if (which == 2) renameMusicPlaylist(name);
                else if (which == 3) confirmDeleteMusicPlaylist(name);
            }).setNegativeButton("Fechar", null).create();
        showPlayerDialog(dialog);
    }

    private void playMusicPlaylist(String name) {
        ArrayList<String> tracks = musicPlaylists.get(name);
        if (tracks == null) return;
        playbackQueue.clear();
        for (String uri : tracks) if (musicUris.contains(uri)) playbackQueue.add(uri);
        if (shuffleEnabled) Collections.shuffle(playbackQueue);
        if (playbackQueue.isEmpty()) {
            setMusicStatus("Esta playlist ainda não tem músicas disponíveis.");
            return;
        }
        int index = musicUris.indexOf(playbackQueue.get(0));
        setMusicStatus("Playlist: " + name);
        playMusic(index);
    }

    private void showPlaylistTrackPicker(String name) {
        try {
            ArrayList<String> tracks = musicPlaylists.get(name);
            if (tracks == null) {
                setMusicStatus("Esta playlist não está mais disponível. Atualize a lista e tente novamente.");
                return;
            }
            final ArrayList<String> librarySnapshot = new ArrayList<>(musicUris);
            if (librarySnapshot.isEmpty()) {
                setMusicStatus("Adicione músicas à biblioteca primeiro.");
                return;
            }

            final ArrayList<String> labels = new ArrayList<>();
            final boolean[] selected = new boolean[librarySnapshot.size()];
            for (int i = 0; i < librarySnapshot.size(); i++) {
                String uri = librarySnapshot.get(i);
                labels.add(trackTitle(uri) + (tracks.contains(uri) ? "  ✓" : ""));
                selected[i] = tracks.contains(uri);
            }

            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Músicas de " + name)
                .setMultiChoiceItems(labels.toArray(new String[0]), selected, (d, which, checked) -> {
                    if (which >= 0 && which < selected.length) selected[which] = checked;
                })
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", (d, which) -> {
                    ArrayList<String> currentTracks = musicPlaylists.get(name);
                    if (currentTracks == null) {
                        setMusicStatus("A playlist foi removida antes de salvar.");
                        return;
                    }
                    ArrayList<String> previous = new ArrayList<>(currentTracks);
                    ArrayList<String> updated = new ArrayList<>();
                    for (int i = 0; i < librarySnapshot.size(); i++) {
                        String uri = librarySnapshot.get(i);
                        if (selected[i] && musicUris.contains(uri) && !updated.contains(uri)) updated.add(uri);
                    }
                    currentTracks.clear();
                    currentTracks.addAll(updated);
                    if (!persistMusicCollections()) {
                        currentTracks.clear();
                        currentTracks.addAll(previous);
                        setMusicStatus("Falha ao salvar. A playlist anterior foi preservada.");
                        return;
                    }
                    setMusicStatus("Playlist atualizada: " + name);
                    if (panelOpen) renderMusicPlaylist();
                    if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE) {
                        buildPlaylistsModule();
                    }
                })
                .create();
            showPlayerDialog(dialog);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_PLAYLIST", "Falha ao abrir seletor de músicas", error);
            setMusicStatus("Não foi possível abrir as músicas da biblioteca.");
        }
    }

    private void showAddTrackToPlaylist(String uri) {
        if (uri == null || !musicUris.contains(uri)) {
            setMusicStatus("Esta música não está mais disponível na biblioteca.");
            return;
        }
        if (musicPlaylists.isEmpty()) {
            createMusicPlaylist();
            return;
        }
        ArrayList<String> names = new ArrayList<>(musicPlaylists.keySet());
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Adicionar a uma playlist")
            .setItems(names.toArray(new String[0]), (d, which) -> {
                if (which < 0 || which >= names.size()) return;
                ArrayList<String> tracks = musicPlaylists.get(names.get(which));
                if (tracks == null) return;
                boolean added = !tracks.contains(uri);
                if (added) tracks.add(uri);
                if (!persistMusicCollections()) {
                    if (added) tracks.remove(uri);
                    setMusicStatus("Falha ao salvar. A playlist anterior foi preservada.");
                    return;
                }
                setMusicStatus("Adicionada a " + names.get(which));
            }).setNegativeButton("Cancelar", null).create();
        showPlayerDialog(dialog);
    }

    private void renameMusicPlaylist(String oldName) {
        if (oldName == null || !musicPlaylists.containsKey(oldName)
                || musicPlaylists.get(oldName) == null) {
            setMusicStatus("Esta playlist não está mais disponível.");
            return;
        }
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setFilters(new android.text.InputFilter[]{
            new android.text.InputFilter.LengthFilter(48)
        });
        input.setText(oldName);
        input.setSelection(input.getText().length());
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Renomear playlist").setView(input)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar", null)
            .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String newName = input.getText() == null ? "" : input.getText().toString().trim();
            boolean duplicate = false;
            for (String existing : musicPlaylists.keySet()) {
                if (!existing.equals(oldName) && existing.equalsIgnoreCase(newName)) {
                    duplicate = true;
                    break;
                }
            }
            if (newName.isEmpty() || duplicate) {
                input.setError("Digite um nome válido e ainda não utilizado.");
                return;
            }
            ArrayList<String> tracks = musicPlaylists.get(oldName);
            if (tracks == null) {
                setMusicStatus("Esta playlist não está mais disponível.");
                dialog.dismiss();
                return;
            }
            if (newName.equals(oldName)) {
                dialog.dismiss();
                return;
            }
            musicPlaylists.remove(oldName);
            musicPlaylists.put(newName, tracks);
            if (!persistMusicCollections()) {
                musicPlaylists.remove(newName);
                musicPlaylists.put(oldName, tracks);
                setMusicStatus("Falha ao salvar o novo nome. A playlist foi restaurada.");
                return;
            }
            dialog.dismiss();
            setMusicStatus("Playlist renomeada para " + newName + ".");
            showPlaylistsDialog();
            if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE) {
                buildPlaylistsModule();
            }
        }));
        showPlayerDialog(dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        input.requestFocus();
    }

    private void confirmDeleteMusicPlaylist(String name) {
        if (name == null || !musicPlaylists.containsKey(name)) {
            setMusicStatus("Esta playlist não está mais disponível.");
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Excluir playlist?")
            .setMessage("As músicas originais continuarão na biblioteca.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Excluir", (d, which) -> {
                ArrayList<String> removed = musicPlaylists.remove(name);
                if (!persistMusicCollections()) {
                    if (removed != null) musicPlaylists.put(name, removed);
                    setMusicStatus("Falha ao excluir. A playlist foi restaurada.");
                    return;
                }
                setMusicStatus("Playlist excluída.");
                if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE) buildPlaylistsModule();
            }).create();
        showPlayerDialog(dialog);
    }

    private void toggleFavorite(String uri) {
        if (uri == null || !musicUris.contains(uri)) {
            setMusicStatus("Esta música não está mais disponível na biblioteca.");
            return;
        }
        MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
        boolean removing = favoriteMusicUris.contains(uri);
        if (removing) favoriteMusicUris.remove(uri);
        else favoriteMusicUris.add(uri);
        if (!persistMusicCollections()) {
            snapshot.restore();
            setMusicStatus("Não foi possível atualizar os favoritos. A lista anterior foi preservada.");
            return;
        }
        setMusicStatus(removing ? "Removida dos favoritos." : "Adicionada aos favoritos.");
        renderMusicPlaylist();
    }

    private void playFavorites() {
        playbackQueue.clear();
        for (String uri : favoriteMusicUris) if (musicUris.contains(uri)) playbackQueue.add(uri);
        if (shuffleEnabled) Collections.shuffle(playbackQueue);
        if (playbackQueue.isEmpty()) {
            setMusicStatus("Você ainda não adicionou favoritos.");
            return;
        }
        playMusic(musicUris.indexOf(playbackQueue.get(0)));
    }

    private void applyMusicVolume(int percent) {
        int safePercent = Math.max(0, Math.min(100, percent));
        getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
            .putInt("player_volume", safePercent).apply();
        if (musicPlayer != null) {
            try {
                float volume = safePercent / 100f;
                musicPlayer.setVolume(volume);
            } catch (Exception error) {
                setMusicStatus("Não foi possível alterar o volume desta faixa.");
            }
        }
    }

    private void applyPlaybackSpeed(float requestedSpeed) {
        float safeSpeed = Math.max(0.5f, Math.min(2.0f, requestedSpeed));
        getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
            .putFloat("playback_speed", safeSpeed).apply();
        if (musicPlayer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                musicPlayer.setPlaybackSpeed(safeSpeed);
            } catch (Exception error) {
                setMusicStatus("A velocidade não pôde ser alterada neste momento.");
            }
        }
    }

    private void attachMusicEqualizer(int audioSessionId) {
        if (musicEqualizer != null) {
            try { musicEqualizer.release(); } catch (Exception ignored) { }
            musicEqualizer = null;
        }
        try {
            musicEqualizer = new Equalizer(0, audioSessionId);
            musicEqualizer.setEnabled(true);
            SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
            String saved = prefs.getString("equalizer_levels", "{}");
            JSONObject levels = new JSONObject(saved);
            short[] range = musicEqualizer.getBandLevelRange();
            short count = musicEqualizer.getNumberOfBands();
            for (short band = 0; band < count; band++) {
                String key = String.valueOf(band);
                if (levels.has(key)) {
                    int requested = levels.optInt(key, 0);
                    short safeLevel = (short) Math.max(range[0], Math.min(range[1], requested));
                    musicEqualizer.setBandLevel(band, safeLevel);
                }
            }
            // Se o usuário escolheu um perfil sem uma sessão de áudio ativa,
            // aplica o perfil automaticamente quando a próxima faixa iniciar.
            if (levels.length() == 0) {
                String preset = prefs.getString("equalizer_preset", "Flat");
                if (!"Flat".equals(preset)) applyEqualizerPreset(preset);
            }
        } catch (Exception e) {
            if (musicEqualizer != null) {
                try { musicEqualizer.release(); } catch (Exception ignored) { }
                musicEqualizer = null;
            }
        }
    }

    private boolean saveEqualizerBand(short band, short level) {
        if (musicEqualizer == null) return false;
        short previous;
        try {
            previous = musicEqualizer.getBandLevel(band);
            musicEqualizer.setBandLevel(band, level);
            SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
            JSONObject levels = new JSONObject(prefs.getString("equalizer_levels", "{}"));
            levels.put(String.valueOf(band), level);
            // SeekBar emits many progress callbacks; persist asynchronously to keep audio/UI smooth.
            prefs.edit().putString("equalizer_levels", levels.toString()).apply();
            return true;
        } catch (Exception error) {
            android.util.Log.w("SOUNDIFY_EQ", "Falha ao salvar banda " + band, error);
            return false;
        }
    }

    private void applyEqualizerPreset(String preset) {
        if (preset == null || !("Flat".equals(preset) || "Graves".equals(preset)
                || "Vocal".equals(preset) || "Agudos".equals(preset) || "Clássico".equals(preset))) {
            setMusicStatus("Perfil de equalização inválido.");
            return;
        }
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        if (musicEqualizer == null) {
            prefs.edit().putString("equalizer_preset", preset)
                .putString("equalizer_levels", "{}").apply();
            setMusicStatus("Perfil " + preset + " salvo. Será aplicado quando uma música iniciar.");
            return;
        }

        short[] range;
        short count = 0;
        short[] previous = new short[0];
        try {
            range = musicEqualizer.getBandLevelRange();
            count = musicEqualizer.getNumberOfBands();
            if (range == null || range.length < 2 || count <= 0 || range[1] < range[0]) {
                throw new IllegalStateException("Equalizador incompatível com este dispositivo.");
            }
            previous = new short[count];
            for (short band = 0; band < count; band++) {
                previous[band] = musicEqualizer.getBandLevel(band);
            }

            JSONObject saved = new JSONObject();
            for (short band = 0; band < count; band++) {
                int hz = Math.max(0, musicEqualizer.getCenterFreq(band) / 1000);
                float db = 0f;
                if ("Graves".equals(preset)) {
                    db = hz <= 250 ? 5f : hz <= 1000 ? 2.5f : hz >= 8000 ? 1f : 0f;
                } else if ("Vocal".equals(preset)) {
                    db = hz < 180 ? -2f : hz <= 1000 ? 1.5f : hz <= 4000 ? 3f : 0f;
                } else if ("Agudos".equals(preset)) {
                    db = hz < 250 ? -1.5f : hz >= 4000 ? 4f : hz >= 2000 ? 2f : 0f;
                } else if ("Clássico".equals(preset)) {
                    db = hz < 100 ? 2f : hz <= 500 ? 1f : hz >= 8000 ? 2f : 0f;
                }
                short level = (short) Math.max(range[0],
                    Math.min(range[1], Math.round(db * 100f)));
                musicEqualizer.setBandLevel(band, level);
                saved.put(String.valueOf(band), level);
            }
            // Commit only after every hardware band accepted the new preset.
            if (!prefs.edit().putString("equalizer_levels", saved.toString())
                    .putString("equalizer_preset", preset).commit()) {
                throw new IllegalStateException("Não foi possível salvar o perfil.");
            }
            setMusicStatus("Equalização aplicada: " + preset + ".");
            if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE) {
                buildEqualizerModule();
            }
        } catch (Exception error) {
            // Some Android audio-effect implementations fail on individual bands.
            for (short band = 0; band < previous.length; band++) {
                try { musicEqualizer.setBandLevel(band, previous[band]); }
                catch (Exception rollbackError) {
                    android.util.Log.w("SOUNDIFY_EQ", "Falha ao reverter banda " + band, rollbackError);
                }
            }
            setMusicStatus("O dispositivo não conseguiu aplicar esse perfil. As configurações anteriores foram mantidas.");
            android.util.Log.w("SOUNDIFY_EQ", "Falha ao aplicar perfil " + preset, error);
        }
    }

    private void buildEqualizerModule() {
        playerModuleScreen.removeAllViews();
        Button back = button("‹  Voltar à central");
        playerModuleScreen.addView(back, new LinearLayout.LayoutParams(-1, dp(42)));
        back.setOnClickListener(v -> showPlayerHome());
        TextView heading = text("EQUALIZADOR DE ÁUDIO", 15, Color.rgb(255, 77, 98), true);
        playerModuleScreen.addView(heading, new LinearLayout.LayoutParams(-1, dp(42)));
        if (musicEqualizer == null) {
            TextView unavailable = text("Inicie uma música para ativar o equalizador real do Android. A quantidade de bandas depende do aparelho.", 12,
                Color.rgb(166, 157, 140), false);
            unavailable.setPadding(dp(8), dp(10), dp(8), dp(10));
            playerModuleScreen.addView(unavailable);
            return;
        }
        final short[] range;
        final short bandCount;
        try {
            range = musicEqualizer.getBandLevelRange();
            bandCount = musicEqualizer.getNumberOfBands();
            if (range == null || range.length < 2 || bandCount <= 0 || range[1] < range[0]) {
                throw new IllegalStateException("Equalizador sem bandas válidas.");
            }
        } catch (Exception unavailable) {
            TextView error = text("O equalizador deste aparelho não está disponível nesta sessão. Tente iniciar outra música.",
                12, Color.rgb(166, 157, 140), false);
            playerModuleScreen.addView(error);
            return;
        }
        TextView info = text("Processamento aplicado à sessão de áudio atual • " + bandCount + " bandas disponíveis no dispositivo",
            10, Color.rgb(166, 157, 140), false);
        playerModuleScreen.addView(info);
        Button presets = button("Escolher perfil de equalização");
        LinearLayout.LayoutParams presetParams = new LinearLayout.LayoutParams(-1, dp(42));
        presetParams.topMargin = dp(8);
        playerModuleScreen.addView(presets, presetParams);
        presets.setOnClickListener(v -> {
            AlertDialog presetDialog = new AlertDialog.Builder(this)
                .setTitle("Perfis de equalização")
                .setItems(new String[]{"Flat", "Graves", "Vocal", "Agudos", "Clássico"},
                    (dialog, which) -> applyEqualizerPreset(new String[]{"Flat", "Graves", "Vocal", "Agudos", "Clássico"}[which]))
                .create();
            showPlayerDialog(presetDialog);
        });
        for (short band = 0; band < bandCount; band++) {
            final short bandIndex = band;
            int frequencyHz = 0;
            short currentLevel = 0;
            try {
                frequencyHz = Math.max(0, musicEqualizer.getCenterFreq(band) / 1000);
                currentLevel = musicEqualizer.getBandLevel(band);
            } catch (Exception bandError) {
                android.util.Log.w("SOUNDIFY_EQ", "Banda " + band + " indisponível; usando leitura neutra.", bandError);
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView frequency = text(frequencyHz >= 1000 ? (frequencyHz / 1000) + " kHz" : frequencyHz + " Hz",
                11, Color.WHITE, true);
            row.addView(frequency, new LinearLayout.LayoutParams(dp(58), dp(42)));
            SeekBar slider = new SeekBar(this);
            slider.setMax(range[1] - range[0]);
            slider.setProgress(Math.max(0, Math.min(slider.getMax(), currentLevel - range[0])));
            row.addView(slider, new LinearLayout.LayoutParams(0, dp(42), 1));
            TextView value = text(String.format(java.util.Locale.US, "%.1f dB",
                currentLevel / 100.0), 10, Color.rgb(255, 77, 98), true);
            row.addView(value, new LinearLayout.LayoutParams(dp(52), dp(42)));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!fromUser || musicEqualizer == null) return;
                    short level = (short) (progress + range[0]);
                    if (saveEqualizerBand(bandIndex, level)) {
                        value.setText(String.format(java.util.Locale.US, "%.1f dB", level / 100.0));
                    } else {
                        setMusicStatus("Não foi possível alterar esta banda do equalizador.");
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) { }
                @Override public void onStopTrackingTouch(SeekBar seekBar) { }
            });
            playerModuleScreen.addView(row);
        }
    }

    private void buildLyricsModule() {
        playerModuleScreen.removeAllViews();
        Button back = button("‹  Voltar à central");
        playerModuleScreen.addView(back, new LinearLayout.LayoutParams(-1, dp(42)));
        back.setOnClickListener(v -> showPlayerHome());

        TextView heading = text("LETRAS SINCRONIZADAS", 15, Color.rgb(255, 77, 98), true);
        playerModuleScreen.addView(heading, new LinearLayout.LayoutParams(-1, dp(36)));

        currentLyricsUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        lastRenderedLyricsUri = null;
        lastRenderedLyricsText = null;
        lastRenderedLyricsLine = Integer.MIN_VALUE;
        lastLyricsSecond = -1;

        lyricsTrackLabel = text(currentLyricsUri == null ? "Nenhuma música selecionada"
            : trackTitle(currentLyricsUri), 13, Color.WHITE, true);
        lyricsTrackLabel.setMaxLines(1);
        lyricsTrackLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        playerModuleScreen.addView(lyricsTrackLabel, new LinearLayout.LayoutParams(-1, dp(30)));

        lyricsTimingLabel = text("00:00 / 00:00  ·  AGUARDANDO REPRODUÇÃO", 10,
            Color.rgb(255, 150, 164), true);
        playerModuleScreen.addView(lyricsTimingLabel, new LinearLayout.LayoutParams(-1, dp(24)));

        TextView captionLabel = text("LETRA ORIGINAL · DESTAQUE E ROLAGEM EM TEMPO REAL", 10,
            Color.rgb(255, 150, 164), true);
        captionLabel.setPadding(dp(2), dp(6), dp(2), dp(5));
        playerModuleScreen.addView(captionLabel);

        lyricsScroll = new ScrollView(this);
        lyricsScroll.setVerticalScrollBarEnabled(false);
        lyricsDisplay = text("A letra sincronizada aparecerá aqui durante a reprodução.", 16,
            Color.WHITE, true);
        lyricsDisplay.setPadding(dp(13), dp(14), dp(13), dp(14));
        lyricsDisplay.setBackground(background(Color.rgb(12, 18, 30), Color.rgb(18, 29, 47), 12));
        lyricsDisplay.setLineSpacing(dp(7), 1.0f);
        lyricsDisplay.setIncludeFontPadding(false);
        lyricsScroll.addView(lyricsDisplay);
        LinearLayout.LayoutParams lyricsParams = new LinearLayout.LayoutParams(-1, dp(220));
        lyricsParams.topMargin = dp(3);
        lyricsParams.bottomMargin = dp(8);
        playerModuleScreen.addView(lyricsScroll, lyricsParams);

        EditText editor = new EditText(this);
        editor.setTextSize(12);
        editor.setTextColor(Color.WHITE);
        editor.setHintTextColor(Color.rgb(145, 157, 178));
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setMinLines(3);
        editor.setMaxLines(7);
        editor.setHint("[00:12.00] Primeira linha\n[00:17.50] Segunda linha\nCole uma letra LRC ou texto");
        editor.setText(currentLyricsUri == null || !trackLyrics.containsKey(currentLyricsUri)
            ? "" : trackLyrics.get(currentLyricsUri));
        playerModuleScreen.addView(editor, new LinearLayout.LayoutParams(-1, dp(112)));

        Button save = button("SALVAR / ATUALIZAR LETRA");
        playerModuleScreen.addView(save, new LinearLayout.LayoutParams(-1, dp(42)));
        save.setOnClickListener(v -> {
            if (currentLyricsUri == null) {
                setMusicStatus("Selecione ou reproduza uma música antes de salvar a letra.");
                return;
            }
            String value = editor.getText().toString().trim();
            if (value.isEmpty()) {
                setMusicStatus("A letra está vazia. Nada foi alterado.");
                return;
            }
            String previous = trackLyrics.put(currentLyricsUri, value);
            if (!persistMusicCollections()) {
                if (previous == null) trackLyrics.remove(currentLyricsUri);
                else trackLyrics.put(currentLyricsUri, previous);
                setMusicStatus("Não foi possível salvar a letra. A versão anterior foi preservada.");
                return;
            }
            cachedTimelineLyrics = null;
            cachedLyricsTimeline = null;
            lastRenderedLyricsUri = null;
            lastRenderedLyricsText = null;
            lastRenderedLyricsLine = Integer.MIN_VALUE;
            renderLyricsAtCurrentPosition();
            setMusicStatus("Letra salva e sincronização atualizada.");
        });

        Button refreshLyrics = button("BUSCAR LETRAS AUTOMATICAMENTE");
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(-1, dp(42));
        refreshParams.topMargin = dp(9);
        playerModuleScreen.addView(refreshLyrics, refreshParams);
        refreshLyrics.setOnClickListener(v -> {
            if (lyricsScanRunning) {
                setMusicStatus("A busca automática já está em andamento.");
                return;
            }
            MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
            for (String uri : new ArrayList<>(musicUris)) lyricLookupChecked.remove(uri);
            if (!persistMusicPlaylist()) {
                snapshot.restore();
                setMusicStatus("Não foi possível preparar a busca. As configurações anteriores foram mantidas.");
                return;
            }
            scanExistingTracksForEmbeddedLyrics();
            setMusicStatus("Busca automática iniciada. O catálogo pode não ter todas as músicas.");
        });

        if (currentLyricsUri != null && !trackLyrics.containsKey(currentLyricsUri)) {
            scanExistingTracksForEmbeddedLyrics();
        }
        renderLyricsAtCurrentPosition();
    }

    private int findActiveLyricLine(String lyrics, String[] lines, long positionMs) {
        if (!lyrics.equals(cachedTimelineLyrics) || cachedLyricsTimeline == null) {
            cachedTimelineLyrics = lyrics;
            cachedLyricsTimeline = SynchronizedLyricsManager.parse(lyrics);
        }
        int line = cachedLyricsTimeline.findActiveLine(positionMs);
        return line >= 0 && line < lines.length ? line : -1;
    }

    private String formatLyricsTime(long millis) {
        long totalSeconds = Math.max(0L, millis) / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds / 60L) % 60L;
        long seconds = totalSeconds % 60L;
        return hours > 0L
            ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
            : String.format(java.util.Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    private void updateLyricsTiming(long positionMs) {
        if (lyricsTimingLabel == null) return;
        int second = (int) Math.max(0L, positionMs / 1000L);
        if (second == lastLyricsSecond) return;
        lastLyricsSecond = second;
        long duration = 0L;
        try { if (musicPlayer != null) duration = Math.max(0L, musicPlayer.getDuration()); }
        catch (Exception ignored) { }
        boolean playing = false;
        try { playing = musicPlayer != null && musicPlayer.isPlaying(); }
        catch (Exception ignored) { }
        lyricsTimingLabel.setText(formatLyricsTime(positionMs) + " / "
            + formatLyricsTime(duration) + (playing ? "  ·  SINCRONIZANDO" : "  ·  PAUSADO"));
    }

    private void renderLyricsAtCurrentPosition() {
        if (lyricsDisplay == null) return;
        String uri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : currentLyricsUri;
        if (lyricsTrackLabel != null) {
            String title = uri == null ? "Nenhuma música selecionada" : trackTitle(uri);
            if (!title.contentEquals(lyricsTrackLabel.getText())) lyricsTrackLabel.setText(title);
        }

        long position = 0L;
        try { if (musicPlayer != null) position = Math.max(0L, musicPlayer.getCurrentPosition()); }
        catch (Exception ignored) { }
        updateLyricsTiming(position);

        String lyrics = uri == null ? "" : trackLyrics.get(uri);
        if (lyrics == null || lyrics.trim().isEmpty()) {
            String emptyMessage = "Nenhuma letra encontrada ainda. A busca automática continuará quando houver metadados.";
            if (!emptyMessage.contentEquals(lyricsDisplay.getText())) lyricsDisplay.setText(emptyMessage);
            lastRenderedLyricsUri = uri;
            lastRenderedLyricsText = "";
            lastRenderedLyricsLine = -1;
            return;
        }

        String[] lines = lyrics.split("\\r?\\n", -1);
        int activeLine = findActiveLyricLine(lyrics, lines, position);
        boolean trackChanged = !java.util.Objects.equals(uri, lastRenderedLyricsUri);
        boolean contentChanged = !lyrics.equals(lastRenderedLyricsText);
        boolean lineChanged = activeLine != lastRenderedLyricsLine;
        if (!trackChanged && !contentChanged && !lineChanged) return;

        SpannableStringBuilder styled = new SpannableStringBuilder();
        for (int i = 0; i < lines.length; i++) {
            int start = styled.length();
            String visible = lines[i].replaceFirst("^\\s*(?:\\[[0-9]{1,3}:[0-9]{2}(?:[.,:][0-9]{1,3})?\\])+\\s*", "");
            if (visible.matches("^\\s*\\[[a-zA-Z]+:.*\\]\\s*$")) visible = "";
            styled.append(visible);
            if (i < lines.length - 1) styled.append('\n');
            if (i == activeLine) {
                styled.setSpan(new ForegroundColorSpan(Color.rgb(255, 92, 112)),
                    start, styled.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                styled.setSpan(new BackgroundColorSpan(Color.rgb(72, 24, 36)),
                    start, styled.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                styled.setSpan(new StyleSpan(Typeface.BOLD),
                    start, styled.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (!visible.trim().isEmpty()) {
                styled.setSpan(new ForegroundColorSpan(Color.rgb(190, 201, 218)),
                    start, styled.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        lyricsDisplay.setText(styled);
        lastRenderedLyricsUri = uri;
        lastRenderedLyricsText = lyrics;
        lastRenderedLyricsLine = activeLine;

        if ((trackChanged || lineChanged) && activeLine >= 0 && lyricsScroll != null) {
            final int lineToScroll = activeLine;
            lyricsScroll.post(() -> {
                if (lyricsDisplay == null || lyricsScroll == null) return;
                android.text.Layout layout = lyricsDisplay.getLayout();
                if (layout == null || lineToScroll < 0 || lineToScroll >= layout.getLineCount()) return;
                int lineCenter = (layout.getLineTop(lineToScroll) + layout.getLineBottom(lineToScroll)) / 2;
                int target = Math.max(0, lineCenter - lyricsScroll.getHeight() / 2);
                lyricsScroll.scrollTo(0, Math.min(target,
                    Math.max(0, lyricsDisplay.getHeight() - lyricsScroll.getHeight())));
            });
        }
    }

    private final Runnable lyricsSyncTask = new Runnable() {
        @Override public void run() {
            if (musicPlayer != null && musicPlayer.isPlaying()) {
                renderLyricsAtCurrentPosition();
                handler.postDelayed(this, 60L);
            }
        }
    };

    private void startLyricsSynchronization() {
        handler.removeCallbacks(lyricsSyncTask);
        handler.post(lyricsSyncTask);
    }

    private void stopLyricsSynchronization() {
        handler.removeCallbacks(lyricsSyncTask);
    }

    private void setMusicStatus(String message) {
        if (musicStatus != null) musicStatus.setText(message);
    }

    // Os diálogos pertencem ao painel flutuante, que é hospedado por um Service.
    // Define o tipo de janela de sobreposição antes de exibir para evitar BadTokenException.
    private void showPlayerDialog(AlertDialog dialog) {
        if (dialog == null || serviceDestroyed) return;
        try {
            android.view.Window dialogWindow = dialog.getWindow();
            if (dialogWindow != null) {
                dialogWindow.setType(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE);
                dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            }
            dialog.show();
            android.view.Window shownWindow = dialog.getWindow();
            if (shownWindow != null) {
                shownWindow.setBackgroundDrawable(background(Color.rgb(20, 17, 20),
                    Color.rgb(91, 45, 59), 18));
                int availableWidth = getResources().getDisplayMetrics().widthPixels - dp(36);
                shownWindow.setLayout(Math.min(availableWidth, dp(460)),
                    WindowManager.LayoutParams.WRAP_CONTENT);
            }
            int accent = Color.rgb(255, 111, 130);
            if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null)
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(accent);
            if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null)
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(accent);
            if (dialog.getButton(AlertDialog.BUTTON_NEUTRAL) != null)
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(accent);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_DIALOG", "Falha ao exibir diálogo do player flutuante", error);
            setMusicStatus("Não foi possível abrir esta opção. Feche e abra o painel novamente.");
        }
    }

    private void updateMusicControls(String message) {
        if (message != null) setMusicStatus(message);
        if (musicPlayButton != null) {
            musicPlayButton.setText(musicPlayer != null && musicPlayer.isPlaying() ? "Ⅱ  Pausar" : "▶  Reproduzir");
        }
        if (homePlaybackTitle != null) {
            if (currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) {
                String homeUri = musicUris.get(currentMusicIndex);
                JSONObject homeMetadata = metadataFor(homeUri);
                homePlaybackTitle.setText(trackTitle(homeUri));
                String homeArtist = homeMetadata.optString("artist", "").trim();
                homePlaybackSubtitle.setText((homeArtist.isEmpty() ? "Biblioteca Soundify" : homeArtist)
                    + (musicPlayer != null && musicPlayer.isPlaying() ? "  ·  Tocando" : "  ·  Pausado"));
                if (homePlaybackButton != null) {
                    homePlaybackButton.setText(musicPlayer != null && musicPlayer.isPlaying() ? "Ⅱ" : "▶");
                }
            } else {
                homePlaybackTitle.setText("Nada tocando ainda");
                homePlaybackSubtitle.setText("Sua próxima faixa aparece aqui");
                if (homePlaybackButton != null) homePlaybackButton.setText("▶");
            }
        }
        if (nowPlayingTitle != null) {
            if (currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) {
                String uri = musicUris.get(currentMusicIndex);
                JSONObject metadata = metadataFor(uri);
                nowPlayingTitle.setText(trackTitle(uri));
                String artist = metadata.optString("artist", "").trim();
                String album = metadata.optString("album", "").trim();
                String state = musicPlayer != null && musicPlayer.isPlaying() ? "Tocando" : "Pausado";
                nowPlayingSubtitle.setText((artist.isEmpty() ? "Artista desconhecido" : artist)
                    + (album.isEmpty() ? "" : "  ·  " + album) + "  ·  " + state);
                if (nowPlayingFavoriteButton != null) {
                    nowPlayingFavoriteButton.setText(favoriteMusicUris.contains(uri) ? "♥" : "♡");
                    nowPlayingFavoriteButton.setTextColor(favoriteMusicUris.contains(uri)
                        ? Color.rgb(255, 105, 130) : Color.WHITE);
                }
            } else {
                nowPlayingTitle.setText("Nenhuma faixa selecionada");
                nowPlayingSubtitle.setText("Escolha uma música da biblioteca para começar");
                if (nowPlayingFavoriteButton != null) nowPlayingFavoriteButton.setText("♡");
            }
            refreshNowPlayingArtwork();
        }
        if (panelOpen && playerContent != null && playerContent.getVisibility() == View.VISIBLE) renderMusicPlaylist();
    }

    private void refreshNowPlayingArtwork() {
        if (nowPlayingCover == null) return;
        String uri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : "";
        String path = uri.isEmpty() ? "" : metadataFor(uri).optString("coverPath", "");
        String key = uri + "|" + path;
        if (key.equals(nowPlayingCoverKey)) return;
        nowPlayingCoverKey = key;
        nowPlayingCover.setImageDrawable(null);
        if (uri.isEmpty()) {
            nowPlayingCover.setImageResource(android.R.drawable.ic_media_play);
            nowPlayingCover.setBackground(background(Color.rgb(55, 24, 36),
                Color.rgb(151, 57, 80), 14));
            return;
        }
        if (path.isEmpty()) {
            nowPlayingCover.setImageResource(android.R.drawable.ic_media_play);
            nowPlayingCover.setBackground(background(Color.rgb(55, 24, 36),
                Color.rgb(151, 57, 80), 14));
            return;
        }
        File coverFile = new File(path);
        if (!coverFile.isFile()) {
            nowPlayingCover.setImageResource(android.R.drawable.ic_media_play);
            return;
        }
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                nowPlayingCover.setImageResource(android.R.drawable.ic_media_play);
                return;
            }
            int target = Math.max(1, dp(216));
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= target
                    && bounds.outHeight / (sample * 2) >= target) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
            android.graphics.Bitmap bitmap = BitmapFactory.decodeFile(path, options);
            if (bitmap != null) nowPlayingCover.setImageBitmap(bitmap);
            else nowPlayingCover.setImageResource(android.R.drawable.ic_media_play);
        } catch (RuntimeException error) {
            android.util.Log.w("SOUNDIFY_PLAYER", "Não foi possível carregar a capa da faixa atual", error);
            nowPlayingCover.setImageResource(android.R.drawable.ic_media_play);
        }
    }

    private void toggleCurrentTrackFavorite() {
        if (currentMusicIndex < 0 || currentMusicIndex >= musicUris.size()) {
            setMusicStatus("Reproduza ou selecione uma música antes de favoritar.");
            return;
        }
        String uri = musicUris.get(currentMusicIndex);
        MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
        if (favoriteMusicUris.contains(uri)) favoriteMusicUris.remove(uri);
        else favoriteMusicUris.add(uri);
        if (!persistMusicCollections()) {
            snapshot.restore();
            setMusicStatus("Não foi possível salvar o favorito. A lista anterior foi mantida.");
            updateMusicControls(null);
            return;
        }
        updateMusicControls(null);
        setMusicStatus(favoriteMusicUris.contains(uri)
            ? "Música adicionada aos favoritos." : "Música removida dos favoritos.");
    }

    private void playMusic(int index) {
        if (index < 0 || index >= musicUris.size()) return;
        String selectedUri = musicUris.get(index);
        pendingResumePosition = 0L;
        resumeAfterPrepare = true;
        if (playbackQueue.isEmpty()) {
            playbackQueue.addAll(musicUris);
            if (shuffleEnabled) {
                playbackQueue.remove(selectedUri);
                Collections.shuffle(playbackQueue);
                playbackQueue.add(0, selectedUri);
            }
        }
        if (!playbackQueue.contains(selectedUri)) {
            playbackQueue.clear();
            playbackQueue.addAll(musicUris);
            if (shuffleEnabled) {
                playbackQueue.remove(selectedUri);
                Collections.shuffle(playbackQueue);
                playbackQueue.add(0, selectedUri);
            }
        }
        stopMusicPlayerOnly();
        currentMusicIndex = index;
        try {
            final Media3PlaybackEngine engine = new Media3PlaybackEngine(this);
            musicPlayer = engine;
            final String selectedTrackUri = selectedUri;
            engine.prepare(Uri.parse(selectedTrackUri), new Media3PlaybackEngine.Listener() {
                @Override public void onReady(int audioSessionId) {
                    if (musicPlayer != engine || currentMusicIndex != index) return;
                    attachMusicEqualizer(audioSessionId);
                    int savedVolume = getSharedPreferences("soundify_music", MODE_PRIVATE).getInt("player_volume", 80);
                    float targetVolume = Math.max(0, Math.min(100, savedVolume)) / 100f;
                    float savedSpeed = getSharedPreferences("soundify_music", MODE_PRIVATE).getFloat("playback_speed", 1.0f);
                    musicPlayer.setPlaybackSpeed(savedSpeed);
                    if (pendingResumePosition > 0L) {
                        musicPlayer.seekTo(pendingResumePosition);
                        pendingResumePosition = 0L;
                    }
                    if (resumeAfterPrepare) {
                        if (requestMusicAudioFocus()) musicPlayer.fadeIn(targetVolume,
                            getSharedPreferences("soundify_music", MODE_PRIVATE).getInt("fade_in_ms", 500));
                        else {
                            musicPlayer.setVolume(targetVolume);
                            resumeAfterPrepare = false;
                            setMusicStatus("Aguardando foco de áudio de outro aplicativo.");
                        }
                    }
                    currentLyricsUri = selectedTrackUri;
                    recordTrackHistory(currentLyricsUri);
                    persistPlaybackSession();
                    handler.removeCallbacks(playbackCheckpoint);
                    handler.postDelayed(playbackCheckpoint, 5000L);
                    updateMusicControls(resumeAfterPrepare ? "Tocando: " + trackTitle(currentLyricsUri)
                        : "Pausado: " + trackTitle(currentLyricsUri));
                    startPlaybackProgressUpdates();
                    updateForegroundMusicNotification();
                    if (resumeAfterPrepare) {
                        startLyricsSynchronization();
                        handler.removeCallbacks(crossfadeMonitor);
                        handler.postDelayed(crossfadeMonitor, 250L);
                    }
                    lastRenderedLyricsUri = null;
                    renderLyricsAtCurrentPosition();
                    if (visualizerBarsView != null && visualizerPermissionGranted) attachMusicVisualizer();
                }
                @Override public void onEnded() {
                    if (musicPlayer != engine || currentMusicIndex != index || crossfadePlayer != null) return;
                    if (repeatMode == 2) playMusic(currentMusicIndex);
                    else playNextMusic();
                }
                @Override public void onError(String message) {
                    if (musicPlayer != engine || currentMusicIndex != index) return;
                    setMusicStatus("Não foi possível reproduzir este arquivo: " + message);
                    stopMusicPlayerOnly();
                    updateForegroundMusicNotification();
                }
            });
            setMusicStatus("Carregando: " + musicDisplayName(selectedTrackUri));
            renderMusicPlaylist();
        } catch (Exception e) {
            stopMusicPlayerOnly();
            setMusicStatus("Falha ao abrir áudio: " + e.getMessage());
        }
    }

    private void toggleMusicPlayback() {
        if (musicPlayer != null) {
            try {
                SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
                int volume = Math.max(0, Math.min(100, prefs.getInt("player_volume", 80)));
                float targetVolume = volume / 100f;
                if (musicPlayer.isPlaying()) {
                    cancelCrossfade();
                    musicPlayer.fadeOutAndPause(targetVolume, prefs.getInt("fade_out_ms", 500), () -> {
                        pausedByAudioFocus = false;
                        abandonMusicAudioFocus();
                        handler.removeCallbacks(playbackProgressTask);
                        handler.removeCallbacks(crossfadeMonitor);
                        stopLyricsSynchronization();
                        renderLyricsAtCurrentPosition();
                        persistPlaybackSession();
                        updateMusicControls("Pausado: " + musicDisplayName(musicUris.get(currentMusicIndex)));
                        updateForegroundMusicNotification();
                    });
                } else {
                    if (!requestMusicAudioFocus()) {
                        setMusicStatus("Outro aplicativo está usando o áudio. Tente novamente em instantes.");
                        return;
                    }
                    pausedByAudioFocus = false;
                    musicPlayer.fadeIn(targetVolume, prefs.getInt("fade_in_ms", 500));
                    startPlaybackProgressUpdates();
                    handler.removeCallbacks(crossfadeMonitor);
                    handler.postDelayed(crossfadeMonitor, 250L);
                    startLyricsSynchronization();
                    renderLyricsAtCurrentPosition();
                    updateMusicControls("Tocando: " + musicDisplayName(musicUris.get(currentMusicIndex)));
                    persistPlaybackSession();
                    updateForegroundMusicNotification();
                }
                return;
            } catch (Exception ignored) { }
        }
        if (currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) playMusic(currentMusicIndex);
        else if (!musicUris.isEmpty()) playMusic(0);
        else setMusicStatus("Adicione músicas para começar.");
    }

    private int nextQueueTrackIndex() {
        if (playbackQueue.isEmpty()) playbackQueue.addAll(musicUris);
        String currentUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        return PlaybackQueueManager.nextLibraryIndex(playbackQueue, musicUris,
            currentUri, repeatMode == 1);
    }

    private void maybeStartCrossfade() {
        if (musicPlayer == null || audioDucked) return;
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        long configuredDuration = Math.max(0, Math.min(10000,
            prefs.getInt("crossfade_duration_ms", 3000)));
        if (configuredDuration <= 0L) return;

        long trackDuration = musicPlayer.getDuration();
        long position = musicPlayer.getCurrentPosition();
        long remaining = trackDuration > 0L ? Math.max(0L, trackDuration - position) : Long.MAX_VALUE;

        if (crossfadePlayer != null) {
            startCrossfadeIfReady(remaining);
            return;
        }
        if (!musicPlayer.isPlaying() || trackDuration <= 0L
                || remaining > configuredDuration + 5000L) return;

        int nextIndex = nextQueueTrackIndex();
        if (nextIndex < 0 || nextIndex == currentMusicIndex) return;
        Media3PlaybackEngine incoming = new Media3PlaybackEngine(this);
        crossfadePlayer = incoming;
        crossfadeTargetIndex = nextIndex;
        crossfadeDurationMs = configuredDuration;
        crossfadePrepared = false;
        crossfadeStarted = false;
        final String nextUri = musicUris.get(nextIndex);
        incoming.prepare(Uri.parse(nextUri), new Media3PlaybackEngine.Listener() {
            @Override public void onReady(int audioSessionId) {
                if (crossfadePlayer != incoming || musicPlayer == null) return;
                incoming.setPlaybackSpeed(prefs.getFloat("playback_speed", 1.0f));
                incoming.setVolume(0f);
                crossfadePrepared = true;
                long left = musicPlayer.isPlaying()
                    ? Math.max(0L, musicPlayer.getDuration() - musicPlayer.getCurrentPosition()) : 0L;
                startCrossfadeIfReady(left);
            }
            @Override public void onEnded() {
                if (musicPlayer == incoming && currentMusicIndex == nextIndex) playNextMusic();
            }
            @Override public void onError(String message) {
                if (crossfadePlayer != incoming) return;
                cancelCrossfade();
                if (musicPlayer != null && !musicPlayer.isPlaying()) playNextMusic();
                else setMusicStatus("Crossfade indisponível para a próxima faixa; mantendo a atual.");
            }
        });
    }

    private void startCrossfadeIfReady(long remainingMs) {
        if (!crossfadePrepared || crossfadeStarted || crossfadePlayer == null || musicPlayer == null) return;
        if (musicPlayer.isPlaying() && remainingMs > crossfadeDurationMs + 120L) return;
        crossfadeStarted = true;
        final Media3PlaybackEngine incoming = crossfadePlayer;
        final int nextIndex = crossfadeTargetIndex;
        if (nextIndex < 0 || nextIndex >= musicUris.size()) { cancelCrossfade(); return; }
        final String nextUri = musicUris.get(nextIndex);
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        float targetVolume = Math.max(0, Math.min(100,
            prefs.getInt("player_volume", 80))) / 100f;
        crossfadeController.start(musicPlayer, incoming, targetVolume, crossfadeDurationMs,
            () -> completeCrossfade(incoming, nextIndex, nextUri));
    }

    private void completeCrossfade(Media3PlaybackEngine incoming, int nextIndex, String nextUri) {
        if (crossfadePlayer != incoming || musicPlayer == null) return;
        Media3PlaybackEngine previous = musicPlayer;
        musicPlayer = incoming;
        crossfadePlayer = null;
        crossfadeTargetIndex = -1;
        crossfadePrepared = false;
        crossfadeStarted = false;
        crossfadeDurationMs = 0L;
        crossfadeController.cancel();
        try { previous.release(); } catch (Exception ignored) { }
        currentMusicIndex = nextIndex;
        currentLyricsUri = nextUri;
        attachMusicEqualizer(musicPlayer.getAudioSessionId());
        recordTrackHistory(nextUri);
        lastRenderedLyricsUri = null;
        startLyricsSynchronization();
        renderLyricsAtCurrentPosition();
        updateMusicControls("Tocando: " + trackTitle(nextUri));
        updatePlaybackProgressNow();
        persistPlaybackSession();
        updateMediaSessionState();
        updateForegroundMusicNotification();
        handler.removeCallbacks(crossfadeMonitor);
        handler.postDelayed(crossfadeMonitor, 250L);
        if (visualizerBarsView != null && visualizerPermissionGranted) attachMusicVisualizer();
    }

    private void cancelCrossfade() {
        crossfadeController.cancel();
        if (crossfadePlayer != null) {
            try { crossfadePlayer.release(); } catch (Exception ignored) { }
            crossfadePlayer = null;
        }
        crossfadeTargetIndex = -1;
        crossfadePrepared = false;
        crossfadeStarted = false;
        crossfadeDurationMs = 0L;
        if (musicPlayer != null) {
            int volume = getSharedPreferences("soundify_music", MODE_PRIVATE).getInt("player_volume", 80);
            try { musicPlayer.setVolume(Math.max(0, Math.min(100, volume)) / 100f); }
            catch (Exception ignored) { }
        }
    }

    private void playNextMusic() {
        if (playbackQueue.isEmpty()) playbackQueue.addAll(musicUris);
        if (playbackQueue.isEmpty()) {
            setMusicStatus("Sua biblioteca está vazia.");
            return;
        }
        String currentUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        int nextIndex = currentUri == null
            ? PlaybackQueueManager.firstAvailableLibraryIndex(playbackQueue, musicUris)
            : PlaybackQueueManager.nextLibraryIndex(playbackQueue, musicUris, currentUri, repeatMode == 1);
        if (nextIndex >= 0) {
            playMusic(nextIndex);
            return;
        }
        if (currentUri != null) {
            stopMusicPlayerOnly();
            currentMusicIndex = -1;
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                .remove("session_uri").remove("session_position").remove("session_playing")
                .remove("session_queue").apply();
            updateMusicControls("Fim da fila de reprodução.");
            updateForegroundMusicNotification();
        } else {
            setMusicStatus("A fila não contém músicas disponíveis na biblioteca.");
        }
    }

    private void playPreviousMusic() {
        if (playbackQueue.isEmpty()) playbackQueue.addAll(musicUris);
        if (playbackQueue.isEmpty()) {
            setMusicStatus("Sua biblioteca está vazia.");
            return;
        }
        String currentUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        int previousIndex = PlaybackQueueManager.previousLibraryIndex(
            playbackQueue, musicUris, currentUri, true);
        if (previousIndex >= 0) playMusic(previousIndex);
        else setMusicStatus("Não há outra faixa disponível antes desta na fila.");
    }

    private void stopMusicPlayerOnly() {
        handler.removeCallbacks(crossfadeMonitor);
        cancelCrossfade();
        stopLyricsSynchronization();
        handler.removeCallbacks(playbackProgressTask);
        handler.removeCallbacks(playbackCheckpoint);
        releaseMusicVisualizer();
        if (musicEqualizer != null) {
            try { musicEqualizer.setEnabled(false); musicEqualizer.release(); } catch (Exception ignored) { }
            musicEqualizer = null;
        }
        if (musicPlayer != null) {
            try { musicPlayer.stop(); } catch (Exception ignored) { }
            try { musicPlayer.release(); } catch (Exception ignored) { }
            musicPlayer = null;
        }
        abandonMusicAudioFocus();
        pausedByAudioFocus = false;
        audioDucked = false;
    }

    private boolean requestMusicAudioFocus() {
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        if (prefs.getBoolean("mix_with_other_apps", true)) return true;
        AudioManager manager = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (manager == null) return false;
        int result;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (musicAudioFocusRequest == null) {
                AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();
                musicAudioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attributes)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(musicAudioFocusListener, handler)
                    .build();
            }
            result = manager.requestAudioFocus(musicAudioFocusRequest);
        } else {
            result = manager.requestAudioFocus(musicAudioFocusListener,
                AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonMusicAudioFocus() {
        AudioManager manager = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (manager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && musicAudioFocusRequest != null)
                manager.abandonAudioFocusRequest(musicAudioFocusRequest);
            else manager.abandonAudioFocus(musicAudioFocusListener);
        } catch (Exception ignored) { }
    }

    private void handleMusicAudioFocusChange(int focusChange) {
        if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            if (audioDucked && musicPlayer != null) {
                int volume = getSharedPreferences("soundify_music", MODE_PRIVATE).getInt("player_volume", 80);
                float level = Math.max(0, Math.min(100, volume)) / 100f;
                try { musicPlayer.setVolume(level); } catch (Exception ignored) { }
                audioDucked = false;
            }
            if (pausedByAudioFocus && musicPlayer != null) {
                pausedByAudioFocus = false;
                try {
                    musicPlayer.fadeIn(
                        Math.max(0, Math.min(100, getSharedPreferences("soundify_music", MODE_PRIVATE)
                            .getInt("player_volume", 80))) / 100f,
                        getSharedPreferences("soundify_music", MODE_PRIVATE).getInt("fade_in_ms", 500));
                    startPlaybackProgressUpdates();
                    startLyricsSynchronization();
                    handler.removeCallbacks(crossfadeMonitor);
                    handler.postDelayed(crossfadeMonitor, 250L);
                    persistPlaybackSession();
                    updateMusicControls("Tocando: " + trackTitle(musicUris.get(currentMusicIndex)));
                    updateForegroundMusicNotification();
                } catch (Exception error) {
                    setMusicStatus("Não foi possível retomar após recuperar o áudio.");
                }
            }
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (musicPlayer != null) {
                cancelCrossfade();
                int volume = getSharedPreferences("soundify_music", MODE_PRIVATE).getInt("player_volume", 80);
                float level = Math.max(0, Math.min(100, volume)) / 100f * 0.2f;
                try { musicPlayer.setVolume(level); if (crossfadePlayer != null) crossfadePlayer.setVolume(level); audioDucked = true; } catch (Exception ignored) { }
            }
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                || focusChange == AudioManager.AUDIOFOCUS_LOSS) {
            if (musicPlayer != null) {
                handler.removeCallbacks(crossfadeMonitor);
                cancelCrossfade();
                try {
                    if (musicPlayer.isPlaying()) {
                        musicPlayer.pause();
                        pausedByAudioFocus = focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT;
                        handler.removeCallbacks(playbackProgressTask);
                        stopLyricsSynchronization();
                        persistPlaybackSession();
                        updateMusicControls("Pausado para liberar o áudio.");
                        updateForegroundMusicNotification();
                    }
                } catch (Exception ignored) { }
            }
            if (focusChange == AudioManager.AUDIOFOCUS_LOSS) abandonMusicAudioFocus();
        }
    }

    private void stopMusicPlayback() {
        persistPlaybackSession();
        if (currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) {
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                .putBoolean("session_playing", false).apply();
        }
        stopMusicPlayerOnly();
    }

    private void updateForegroundMusicNotification() {
        // Atualiza apenas a notificação obrigatória e genérica do serviço.
        // Título, capa e controles da música permanecem exclusivamente no painel flutuante.
        updateMediaSessionState();
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
    }


    private void registerAudioBecomingNoisyReceiver() {
        audioBecomingNoisyReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (!AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) return;
                if (musicPlayer != null) {
                    try {
                        if (musicPlayer.isPlaying()) {
                            musicPlayer.pause();
                            handler.removeCallbacks(playbackProgressTask);
                            stopLyricsSynchronization();
                            persistPlaybackSession();
                            updateMusicControls("Pausado porque o fone foi desconectado.");
                            updateForegroundMusicNotification();
                        }
                    } catch (Exception ignored) { }
                }
            }
        };
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(audioBecomingNoisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(audioBecomingNoisyReceiver, filter);
    }

    private PendingIntent musicServiceAction(String action, int requestCode) {
        Intent command = new Intent(this, FloatingPlayerService.class);
        command.setAction(action);
        return PendingIntent.getService(this, requestCode, command,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }


    private String formatPlaybackTime(int millis) {
        int totalSeconds = Math.max(0, millis) / 1000;
        return String.format(java.util.Locale.getDefault(), "%d:%02d",
            totalSeconds / 60, totalSeconds % 60);
    }

    private void startPlaybackProgressUpdates() {
        handler.removeCallbacks(playbackProgressTask);
        if (musicPlayer != null && musicSeekBar != null && playbackTimeText != null) {
            handler.post(playbackProgressTask);
        }
    }

    private void updatePlaybackProgressNow() {
        if (musicPlayer == null || musicSeekBar == null || playbackTimeText == null) return;
        try {
            int duration = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, musicPlayer.getDuration()));
            int position = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, musicPlayer.getCurrentPosition()));
            musicSeekBar.setMax(Math.max(1, duration));
            musicSeekBar.setProgress(Math.min(position, duration));
            playbackTimeText.setText(formatPlaybackTime(position) + " / " + formatPlaybackTime(duration));
        } catch (Exception ignored) { }
    }

    private void registerMusicFeatureReceiver() {
        musicFeatureReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (MusicBackupActivity.ACTION_RESTORED.equals(intent.getAction())) {
                    loadMusicPlaylist();
                    restorePlaybackSession();
                    if (panelOpen) {
                        renderMusicPlaylist();
                        if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE) {
                            buildLocalStorageModule();
                        }
                    }
                    setMusicStatus("Biblioteca restaurada a partir do backup verificado.");
                    return;
                }
                String mode = intent.getStringExtra(MusicFeaturePermissionActivity.EXTRA_MODE);
                boolean granted = intent.getBooleanExtra(MusicFeaturePermissionActivity.EXTRA_GRANTED, false);
                if ("visualizer".equals(mode)) {
                    visualizerPermissionGranted = granted;
                    if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE) {
                        buildVisualizerModule();
                    }
                } else if ("cover".equals(mode) && granted) {
                    applySelectedMusicCover(
                        intent.getStringExtra(MusicFeaturePermissionActivity.EXTRA_TRACK_URI),
                        intent.getStringExtra(MusicFeaturePermissionActivity.EXTRA_SELECTED_URI));
                }
            }
        };
        IntentFilter filter = new IntentFilter(MusicFeaturePermissionActivity.ACTION_RESULT);
        filter.addAction(MusicBackupActivity.ACTION_RESTORED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(musicFeatureReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(musicFeatureReceiver, filter);
    }

    private void launchMusicFeature(String mode, String trackUri) {
        Intent intent = new Intent(this, MusicFeaturePermissionActivity.class);
        intent.putExtra(MusicFeaturePermissionActivity.EXTRA_MODE, mode);
        intent.putExtra(MusicFeaturePermissionActivity.EXTRA_TRACK_URI, trackUri == null ? "" : trackUri);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(intent); }
        catch (Exception error) { setMusicStatus("Não foi possível abrir este recurso: " + error.getMessage()); }
    }

    private void requestMusicCover(String trackUri) {
        launchMusicFeature("cover", trackUri);
    }

    private void applySelectedMusicCover(String trackUri, String selectedUri) {
        if (trackUri == null || selectedUri == null || !musicUris.contains(trackUri)) return;
        mediaImports.execute(() -> {
            File target = null;
            try {
                File directory = new File(getFilesDir(), "music-library/covers");
                if (!directory.exists() && !directory.mkdirs()) throw new Exception("Não foi possível criar a pasta de capas.");
                target = new File(directory, UUID.randomUUID().toString() + ".img");
                File temporary = new File(directory, target.getName() + ".part");
                long total = 0L;
                try (InputStream in = getContentResolver().openInputStream(Uri.parse(selectedUri));
                     FileOutputStream out = new FileOutputStream(temporary)) {
                    if (in == null) throw new Exception("Imagem indisponível.");
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        total += count;
                        if (total > 8L * 1024L * 1024L) throw new Exception("A imagem ultrapassa o limite de 8 MB.");
                        out.write(buffer, 0, count);
                    }
                    out.getFD().sync();
                }
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(temporary.getAbsolutePath(), bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0
                        || bounds.outWidth > 12000 || bounds.outHeight > 12000) {
                    temporary.delete();
                    throw new Exception("O arquivo selecionado não é uma imagem válida.");
                }
                if (!temporary.renameTo(target)) {
                    temporary.delete();
                    throw new Exception("Não foi possível salvar a capa.");
                }
                final File savedTarget = target;
                if (serviceDestroyed) {
                    savedTarget.delete();
                    return;
                }
                handler.post(() -> {
                    if (serviceDestroyed || !musicUris.contains(trackUri)) {
                        savedTarget.delete();
                        return;
                    }
                    MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
                    JSONObject metadata = metadataFor(trackUri);
                    String oldPath = metadata.optString("coverPath", "");
                    try {
                        metadata.put("coverPath", savedTarget.getAbsolutePath());
                        musicMetadata.put(trackUri, metadata);
                        if (!persistMusicPlaylist()) {
                            snapshot.restore();
                            savedTarget.delete();
                            setMusicStatus("Não foi possível salvar a capa. A capa anterior foi mantida.");
                            return;
                        }
                        renderMusicPlaylist();
                        if (trackUri.equals(currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
                                ? musicUris.get(currentMusicIndex) : "")) {
                            refreshNowPlayingArtwork();
                        }
                        if (!oldPath.isEmpty() && !oldPath.equals(savedTarget.getAbsolutePath())) {
                            File old = new File(oldPath);
                            if (old.isFile()) old.delete();
                        }
                        setMusicStatus("Capa personalizada salva.");
                    } catch (Exception error) {
                        savedTarget.delete();
                        setMusicStatus("Não foi possível aplicar a capa.");
                    }
                });
            } catch (Exception error) {
                if (target != null && target.exists()) target.delete();
                handler.post(() -> setMusicStatus("Falha ao importar capa: " + error.getMessage()));
            }
        });
    }

    private void recordTrackHistory(String uri) {
        if (uri == null || uri.isEmpty()) return;
        MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
        if (!playbackHistory.isEmpty()
                && uri.equals(playbackHistory.get(playbackHistory.size() - 1).optString("uri", ""))) {
            JSONObject last = playbackHistory.get(playbackHistory.size() - 1);
            try { last.put("playedAt", System.currentTimeMillis()); } catch (Exception ignored) { }
        } else {
            JSONObject entry = new JSONObject();
            try {
                entry.put("uri", uri);
                entry.put("title", trackTitle(uri));
                entry.put("playedAt", System.currentTimeMillis());
                playbackHistory.add(entry);
            } catch (Exception ignored) { }
        }
        while (playbackHistory.size() > 100) playbackHistory.remove(0);
        if (!persistMusicPlaylist()) {
            snapshot.restore();
            android.util.Log.w("SOUNDIFY_HISTORY", "Histórico não persistido; estado anterior restaurado.");
        }
    }


    private void buildPlaylistsModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        TextView heading = text("SUAS COLEÇÕES", 15, Color.rgb(255, 111, 130), true);
        playerModuleScreen.addView(heading, new LinearLayout.LayoutParams(-1, dp(30)));
        TextView hint = text("Organize suas faixas em playlists.", 10,
            Color.rgb(174, 157, 164), false);
        playerModuleScreen.addView(hint, new LinearLayout.LayoutParams(-1, dp(24)));

        Button create = button("＋  CRIAR PLAYLIST");
        LinearLayout.LayoutParams createParams = new LinearLayout.LayoutParams(-1, dp(44));
        createParams.topMargin = dp(4);
        createParams.bottomMargin = dp(8);
        playerModuleScreen.addView(create, createParams);
        create.setOnClickListener(v -> createMusicPlaylist());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(2), 0, dp(8));
        scroll.addView(list);
        playerModuleScreen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (musicPlaylists.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(22), dp(16), dp(22));
            empty.setBackground(background(Color.rgb(25, 20, 23), Color.rgb(76, 42, 53), 15));
            TextView emptyTitle = text("Nenhuma playlist ainda", 13, Color.WHITE, true);
            emptyTitle.setGravity(Gravity.CENTER);
            empty.addView(emptyTitle);
            TextView emptyHint = text("Crie uma coleção para separar seus estilos e momentos.", 10,
                Color.rgb(174, 157, 164), false);
            emptyHint.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams eh = new LinearLayout.LayoutParams(-1, -2);
            eh.topMargin = dp(6);
            empty.addView(emptyHint, eh);
            list.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (String name : new ArrayList<>(musicPlaylists.keySet())) {
            ArrayList<String> tracks = musicPlaylists.get(name);
            int count = tracks == null ? 0 : tracks.size();
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(11), dp(8), dp(11), dp(8));
            item.setBackground(background(Color.rgb(25, 20, 23), Color.rgb(73, 40, 51), 14));
            item.setClickable(true);
            item.setFocusable(true);
            if (Build.VERSION.SDK_INT >= 21) item.setStateListAnimator(null);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(64));
            p.bottomMargin = dp(7);
            list.addView(item, p);

            TextView glyph = text("♫", 22, Color.rgb(255, 111, 130), true);
            glyph.setGravity(Gravity.CENTER);
            glyph.setBackground(background(Color.rgb(64, 25, 41), Color.rgb(121, 48, 68), 11));
            item.addView(glyph, new LinearLayout.LayoutParams(dp(42), dp(42)));

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setGravity(Gravity.CENTER_VERTICAL);
            info.setPadding(dp(10), 0, 0, 0);
            item.addView(info, new LinearLayout.LayoutParams(0, -1, 1));
            TextView title = text(name, 12, Color.WHITE, true);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(title, new LinearLayout.LayoutParams(-1, dp(22)));
            TextView detail = text(count + (count == 1 ? " faixa" : " faixas") + "  ·  Toque para abrir ações",
                9, Color.rgb(174, 157, 164), false);
            detail.setSingleLine(true);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(detail, new LinearLayout.LayoutParams(-1, dp(18)));
            TextView arrow = text("›", 22, Color.rgb(255, 121, 140), true);
            arrow.setGravity(Gravity.CENTER);
            item.addView(arrow, new LinearLayout.LayoutParams(dp(24), dp(38)));
            item.setOnClickListener(v -> showPlaylistActions(name));
        }
    }

    private void buildQueueModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("FILA DE REPRODUÇÃO", 15,
            Color.rgb(255, 111, 130), true), new LinearLayout.LayoutParams(-1, dp(32)));
        ArrayList<String> queue = new ArrayList<>();
        ArrayList<String> source = playbackQueue.isEmpty()
            ? new ArrayList<>(musicUris) : new ArrayList<>(playbackQueue);
        for (String uri : source) {
            if (uri != null && musicUris.contains(uri) && !queue.contains(uri)) queue.add(uri);
        }
        TextView count = text(queue.size() + (queue.size() == 1 ? " faixa na fila" : " faixas na fila"),
            10, Color.rgb(174, 157, 164), false);
        playerModuleScreen.addView(count, new LinearLayout.LayoutParams(-1, dp(24)));
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button add = button("+  ADICIONAR DA BIBLIOTECA");
        Button clear = button("LIMPAR");
        actions.addView(add, new LinearLayout.LayoutParams(0, dp(42), 1));
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(dp(82), dp(42));
        clearParams.leftMargin = dp(6);
        actions.addView(clear, clearParams);
        playerModuleScreen.addView(actions);
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(6), 0, dp(8));
        scroll.addView(list);
        playerModuleScreen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            list.removeAllViews();
            count.setText(queue.size() + (queue.size() == 1 ? " faixa na fila" : " faixas na fila"));
            if (queue.isEmpty()) {
                TextView empty = text("Sua fila está vazia. Adicione músicas da biblioteca para montar a próxima reprodução.",
                    12, Color.rgb(174, 157, 164), false);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(16), dp(28), dp(16), dp(28));
                empty.setBackground(background(Color.rgb(25, 20, 23), Color.rgb(76, 42, 53), 15));
                list.addView(empty, new LinearLayout.LayoutParams(-1, -2));
                return;
            }
            for (int i = 0; i < queue.size(); i++) {
                final String uri = queue.get(i);
                final int position = i;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(9), dp(5), dp(6), dp(5));
                row.setBackground(background(Color.rgb(25, 20, 23), Color.rgb(73, 40, 51), 12));
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, dp(58));
                rowParams.bottomMargin = dp(6);
                list.addView(row, rowParams);
                TextView number = text(String.valueOf(i + 1), 11, Color.rgb(255, 111, 130), true);
                number.setGravity(Gravity.CENTER);
                row.addView(number, new LinearLayout.LayoutParams(dp(26), -1));
                TextView title = text(trackTitle(uri), 11, Color.WHITE, true);
                title.setSingleLine(true);
                title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
                Button up = button("↑");
                Button play = button("▶");
                Button remove = button("×");
                row.addView(up, new LinearLayout.LayoutParams(dp(34), dp(38)));
                row.addView(play, new LinearLayout.LayoutParams(dp(38), dp(38)));
                row.addView(remove, new LinearLayout.LayoutParams(dp(34), dp(38)));
                up.setEnabled(position > 0);
                up.setOnClickListener(v -> {
                    ArrayList<String> previous = new ArrayList<>(playbackQueue);
                    queue.remove(uri);
                    queue.add(Math.max(0, position - 1), uri);
                    playbackQueue.clear(); playbackQueue.addAll(queue);
                    if (!persistMusicPlaylist()) {
                        playbackQueue.clear(); playbackQueue.addAll(previous);
                        queue.clear(); queue.addAll(previous.isEmpty() ? musicUris : previous);
                        setMusicStatus("Não foi possível salvar a nova ordem da fila.");
                    } else persistPlaybackSession();
                    render[0].run();
                });
                play.setOnClickListener(v -> {
                    int index = musicUris.indexOf(uri);
                    if (index >= 0) {
                        playbackQueue.clear(); playbackQueue.addAll(queue);
                        persistMusicPlaylist();
                        playMusic(index);
                    }
                });
                remove.setOnClickListener(v -> {
                    ArrayList<String> previous = new ArrayList<>(playbackQueue);
                    queue.remove(uri);
                    playbackQueue.clear(); playbackQueue.addAll(queue);
                    if (!persistMusicPlaylist()) {
                        playbackQueue.clear(); playbackQueue.addAll(previous);
                        queue.clear(); queue.addAll(previous.isEmpty() ? musicUris : previous);
                        setMusicStatus("Não foi possível remover a faixa da fila.");
                    } else persistPlaybackSession();
                    render[0].run();
                });
                title.setOnClickListener(v -> play.performClick());
            }
        };
        add.setOnClickListener(v -> {
            ArrayList<String> available = new ArrayList<>();
            ArrayList<String> labels = new ArrayList<>();
            for (String uri : musicUris) if (!queue.contains(uri)) {
                available.add(uri); labels.add(trackTitle(uri));
            }
            if (available.isEmpty()) {
                setMusicStatus("Todas as músicas da biblioteca já estão na fila.");
                return;
            }
            boolean[] checked = new boolean[available.size()];
            new AlertDialog.Builder(this).setTitle("Adicionar músicas à fila")
                .setMultiChoiceItems(labels.toArray(new String[0]), checked,
                    (dialog, which, selected) -> checked[which] = selected)
                .setPositiveButton("Adicionar", (dialog, which) -> {
                    ArrayList<String> previous = new ArrayList<>(playbackQueue);
                    for (int i = 0; i < available.size(); i++) if (checked[i]) queue.add(available.get(i));
                    playbackQueue.clear(); playbackQueue.addAll(queue);
                    if (!persistMusicPlaylist()) {
                        playbackQueue.clear(); playbackQueue.addAll(previous);
                        queue.clear(); queue.addAll(previous.isEmpty() ? musicUris : previous);
                        setMusicStatus("Não foi possível salvar as faixas adicionadas.");
                    } else {
                        persistPlaybackSession();
                        setMusicStatus("Fila atualizada.");
                    }
                    render[0].run();
                }).setNegativeButton("Cancelar", null).show();
        });
        clear.setOnClickListener(v -> {
            if (queue.isEmpty()) return;
            new AlertDialog.Builder(this).setTitle("Limpar fila?")
                .setMessage("As músicas continuam na biblioteca. Apenas a fila será esvaziada.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Limpar", (dialog, which) -> {
                    ArrayList<String> previous = new ArrayList<>(playbackQueue);
                    queue.clear(); playbackQueue.clear();
                    if (!persistMusicPlaylist()) {
                        playbackQueue.clear(); playbackQueue.addAll(previous);
                        queue.addAll(previous);
                        setMusicStatus("Não foi possível limpar a fila.");
                    } else {
                        persistPlaybackSession();
                        setMusicStatus("Fila limpa. Sua biblioteca foi preservada.");
                    }
                    render[0].run();
                }).show();
        });
        render[0].run();
    }

    private void buildTrashModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("LIXEIRA DE MÚSICAS", 15,
            Color.rgb(255, 111, 130), true), new LinearLayout.LayoutParams(-1, dp(32)));
        TextView hint = text("Restaure faixas para a biblioteca ou exclua somente quando confirmar.",
            10, Color.rgb(174, 157, 164), false);
        playerModuleScreen.addView(hint, new LinearLayout.LayoutParams(-1, dp(32)));
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(5), 0, dp(8));
        scroll.addView(list);
        playerModuleScreen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        ArrayList<String> items = new ArrayList<>(musicTrashUris);
        if (items.isEmpty()) {
            TextView empty = text("A lixeira está vazia. As músicas removidas da biblioteca aparecerão aqui.",
                12, Color.rgb(174, 157, 164), false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(28), dp(16), dp(28));
            empty.setBackground(background(Color.rgb(25, 20, 23), Color.rgb(76, 42, 53), 15));
            list.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (String uri : items) {
            if (uri == null || !musicTrashUris.contains(uri)) continue;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(11), dp(9), dp(11), dp(9));
            card.setBackground(background(Color.rgb(25, 20, 23), Color.rgb(73, 40, 51), 13));
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
            cardParams.bottomMargin = dp(7);
            list.addView(card, cardParams);
            TextView title = text(trackTitle(uri), 12, Color.WHITE, true);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(title, new LinearLayout.LayoutParams(-1, -2));
            TextView detail = text("Arquivo armazenado na lixeira", 9,
                Color.rgb(174, 157, 164), false);
            card.addView(detail, new LinearLayout.LayoutParams(-1, dp(22)));
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            Button restore = button("RESTAURAR");
            Button delete = button("EXCLUIR");
            actions.addView(restore, new LinearLayout.LayoutParams(0, dp(38), 1));
            LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0, dp(38), 1);
            deleteParams.leftMargin = dp(7);
            actions.addView(delete, deleteParams);
            card.addView(actions);
            restore.setOnClickListener(v -> {
                String restored = restoreTrashItem(uri);
                if (restored != null) buildTrashModule();
            });
            delete.setOnClickListener(v -> {
                confirmPermanentDelete(uri);
                handler.postDelayed(() -> {
                    if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE) buildTrashModule();
                }, 250);
            });
        }
    }

    private void buildCompactLyricsModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("LETRA COMPACTA", 15,
            Color.rgb(255, 111, 130), true), new LinearLayout.LayoutParams(-1, dp(30)));
        currentLyricsUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        lastRenderedLyricsUri = null;
        lastRenderedLyricsText = null;
        lastRenderedLyricsLine = Integer.MIN_VALUE;
        lastLyricsSecond = -1;
        lyricsTrackLabel = text(currentLyricsUri == null ? "Nenhuma música selecionada"
            : trackTitle(currentLyricsUri), 11, Color.WHITE, true);
        lyricsTrackLabel.setSingleLine(true);
        lyricsTrackLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        playerModuleScreen.addView(lyricsTrackLabel, new LinearLayout.LayoutParams(-1, dp(24)));
        lyricsTimingLabel = text("00:00 / 00:00", 9, Color.rgb(255, 150, 164), true);
        playerModuleScreen.addView(lyricsTimingLabel, new LinearLayout.LayoutParams(-1, dp(20)));
        lyricsScroll = new ScrollView(this);
        lyricsScroll.setVerticalScrollBarEnabled(false);
        lyricsDisplay = text("A letra sincronizada aparecerá aqui durante a reprodução.", 14,
            Color.WHITE, true);
        lyricsDisplay.setPadding(dp(12), dp(12), dp(12), dp(12));
        lyricsDisplay.setBackground(background(Color.rgb(25, 20, 23), Color.rgb(76, 42, 53), 13));
        lyricsDisplay.setLineSpacing(dp(5), 1.0f);
        lyricsScroll.addView(lyricsDisplay);
        LinearLayout.LayoutParams lyricsParams = new LinearLayout.LayoutParams(-1, dp(150));
        lyricsParams.topMargin = dp(5);
        lyricsParams.bottomMargin = dp(8);
        playerModuleScreen.addView(lyricsScroll, lyricsParams);
        Button full = button("ABRIR LETRA COMPLETA");
        playerModuleScreen.addView(full, new LinearLayout.LayoutParams(-1, dp(40)));
        full.setOnClickListener(v -> {
            buildLyricsModule();
            playerModuleScreen.setVisibility(View.VISIBLE);
            animateScreenIn(playerModuleScreen);
        });
        if (currentLyricsUri != null && !trackLyrics.containsKey(currentLyricsUri)) {
            scanExistingTracksForEmbeddedLyrics();
        }
        renderLyricsAtCurrentPosition();
    }

    private void buildFavoritesModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("MÚSICAS FAVORITAS", 15,
            Color.rgb(255, 77, 98), true), new LinearLayout.LayoutParams(-1, dp(38)));
        Button playAll = button("▶  Reproduzir favoritos");
        playerModuleScreen.addView(playAll, new LinearLayout.LayoutParams(-1, dp(42)));
        playAll.setOnClickListener(v -> playFavorites());
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        playerModuleScreen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        int count = 0;
        for (String uri : new ArrayList<>(favoriteMusicUris)) {
            if (!musicUris.contains(uri)) continue;
            count++;
            Button item = button("♥  " + trackTitle(uri));
            item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(44));
            p.bottomMargin = dp(5);
            list.addView(item, p);
            item.setOnClickListener(v -> {
                playbackQueue.clear();
                for (String favorite : favoriteMusicUris) {
                    if (musicUris.contains(favorite)) playbackQueue.add(favorite);
                }
                playMusic(musicUris.indexOf(uri));
            });
            item.setOnLongClickListener(v -> {
                AlertDialog favoriteDialog = new AlertDialog.Builder(this).setTitle(trackTitle(uri))
                    .setItems(new String[]{"Reproduzir", "Remover dos favoritos"}, (d, choice) -> {
                        if (choice == 0) {
                            playbackQueue.clear();
                            for (String favorite : favoriteMusicUris) {
                                if (musicUris.contains(favorite)) playbackQueue.add(favorite);
                            }
                            playMusic(musicUris.indexOf(uri));
                        } else {
                            toggleFavorite(uri);
                            buildFavoritesModule();
                        }
                    }).create();
                showPlayerDialog(favoriteDialog);
                return true;
            });
        }
        if (count == 0) {
            list.addView(text("Você ainda não adicionou músicas aos favoritos.",
                12, Color.rgb(166, 157, 140), false));
        }
    }

    private void buildHistoryModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("REPRODUÇÕES RECENTES", 15, Color.rgb(255, 77, 98), true),
            new LinearLayout.LayoutParams(-1, dp(38)));
        Button clear = button("Limpar histórico");
        playerModuleScreen.addView(clear, new LinearLayout.LayoutParams(-1, dp(40)));
        clear.setOnClickListener(v -> {
            AlertDialog historyDialog = new AlertDialog.Builder(this).setTitle("Limpar histórico?")
                .setMessage("Esta ação remove somente o histórico, não apaga músicas.")
                .setNegativeButton("Cancelar", null).setPositiveButton("Limpar", (d, w) -> {
                    MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
                    playbackHistory.clear();
                    if (!persistMusicPlaylist()) {
                        snapshot.restore();
                        setMusicStatus("Não foi possível limpar o histórico. Os dados anteriores foram preservados.");
                        return;
                    }
                    buildHistoryModule();
                }).create();
            showPlayerDialog(historyDialog);
        });
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        playerModuleScreen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (playbackHistory.isEmpty()) {
            list.addView(text("As músicas reproduzidas aparecerão aqui.", 12,
                Color.rgb(166, 157, 140), false));
            return;
        }
        ArrayList<String> historyQueue = new ArrayList<>();
        for (JSONObject entry : playbackHistory) {
            String historyUri = entry.optString("uri", "");
            File historyFile = fileFromMusicUri(historyUri);
            if (historyFile != null && historyFile.isFile() && !historyQueue.contains(historyUri)) {
                historyQueue.add(historyUri);
            }
        }
        for (int i = playbackHistory.size() - 1; i >= 0; i--) {
            JSONObject entry = playbackHistory.get(i);
            String uri = entry.optString("uri", "");
            File historyFile = fileFromMusicUri(uri);
            boolean available = historyFile != null && historyFile.isFile();
            Button item = button(entry.optString("title", musicDisplayName(uri))
                + (available ? "" : "  •  arquivo indisponível"));
            item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            item.setEnabled(available);
            list.addView(item, new LinearLayout.LayoutParams(-1, dp(44)));
            item.setOnClickListener(v -> {
                if (!available) {
                    setMusicStatus("O registro existe, mas o arquivo de áudio não está mais armazenado.");
                    return;
                }
                // Se a faixa estiver na lixeira, restaura antes de reproduzir.
                String playableUri = uri;
                if (musicTrashUris.contains(uri)) {
                    playableUri = restoreTrashItem(uri);
                    if (playableUri == null) return;
                    for (int q = 0; q < historyQueue.size(); q++) {
                        if (uri.equals(historyQueue.get(q))) historyQueue.set(q, playableUri);
                    }
                }
                int index = musicUris.indexOf(playableUri);
                if (index < 0) {
                    setMusicStatus("Não foi possível localizar o arquivo para reprodução.");
                    return;
                }
                playbackQueue.clear();
                for (String queuedUri : historyQueue) {
                    if (musicUris.contains(queuedUri) && !playbackQueue.contains(queuedUri)) {
                        playbackQueue.add(queuedUri);
                    }
                }
                if (!playbackQueue.contains(playableUri)) playbackQueue.add(0, playableUri);
                playMusic(index);
            });
        }
    }

    private void showPlaybackQueueDialog() {
        MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
        ArrayList<String> sourceQueue = playbackQueue.isEmpty()
            ? new ArrayList<>(musicUris) : new ArrayList<>(playbackQueue);
        ArrayList<String> queue = new ArrayList<>();
        for (String uri : sourceQueue) {
            if (uri != null && musicUris.contains(uri) && !queue.contains(uri)) queue.add(uri);
        }
        if (queue.isEmpty() && !musicUris.isEmpty()) queue.addAll(musicUris);
        if (!snapshot.queue.equals(queue)) {
            playbackQueue.clear();
            playbackQueue.addAll(queue);
            if (!persistMusicPlaylist()) {
                snapshot.restore();
                setMusicStatus("Não foi possível atualizar a fila. A ordem anterior foi preservada.");
                return;
            }
        }
        if (queue.isEmpty()) {
            AlertDialog emptyDialog = new AlertDialog.Builder(this)
                .setTitle("Fila de reprodução")
                .setMessage("Sua fila está vazia. Adicione músicas à biblioteca para começar.")
                .setPositiveButton("Adicionar músicas", (d, which) -> abrirSeletorDeMusicas())
                .setNegativeButton("Fechar", null).create();
            showPlayerDialog(emptyDialog);
            setMusicStatus("A fila está vazia.");
            return;
        }
        String[] labels = new String[queue.size()];
        for (int i = 0; i < queue.size(); i++) {
            String uri = queue.get(i);
            labels[i] = (i + 1) + ". " + (uri.equals(currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
                ? musicUris.get(currentMusicIndex) : "") ? "▶  " : "") + trackTitle(uri);
        }
        AlertDialog queueDialog = new AlertDialog.Builder(this)
            .setTitle("Fila de reprodução • " + queue.size() + " faixa(s)")
            .setItems(labels, (dialog, which) -> {
                if (which < 0 || which >= queue.size()) return;
                String selected = queue.get(which);
                String[] actions = new String[]{"Reproduzir agora", "Mover para a próxima", "Remover da fila"};
                AlertDialog actionDialog = new AlertDialog.Builder(this).setTitle(trackTitle(selected))
                    .setItems(actions, (d, action) -> {
                        ArrayList<String> previousQueue = new ArrayList<>(playbackQueue);
                        if (action == 0) {
                            int index = musicUris.indexOf(selected);
                            if (index >= 0) playMusic(index);
                        } else if (action == 1) {
                            playbackQueue.remove(selected);
                            String current = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
                                ? musicUris.get(currentMusicIndex) : null;
                            int insertion = current != null && !current.equals(selected) && playbackQueue.contains(current)
                                ? playbackQueue.indexOf(current) + 1 : 0;
                            playbackQueue.add(Math.min(insertion, playbackQueue.size()), selected);
                            if (!persistMusicPlaylist()) {
                                playbackQueue.clear(); playbackQueue.addAll(previousQueue);
                                setMusicStatus("Falha ao salvar a fila. A ordem anterior foi restaurada.");
                            } else {
                                persistPlaybackSession();
                                setMusicStatus("Faixa movida para a próxima.");
                            }
                        } else if (action == 2) {
                            playbackQueue.remove(selected);
                            if (!persistMusicPlaylist()) {
                                playbackQueue.clear(); playbackQueue.addAll(previousQueue);
                                setMusicStatus("Falha ao salvar a fila. A faixa foi mantida.");
                            } else {
                                persistPlaybackSession();
                                setMusicStatus("Faixa removida da fila.");
                            }
                        }
                    }).setNegativeButton("Cancelar", null).create();
                showPlayerDialog(actionDialog);
            }).setNegativeButton("Fechar", null).create();
        showPlayerDialog(queueDialog);
    }

    private void addModuleBackButton() {
        Button back = button("‹  Voltar à central");
        playerModuleScreen.addView(back, new LinearLayout.LayoutParams(-1, dp(42)));
        back.setOnClickListener(v -> showPlayerHome());
    }

    private void launchMusicBackup(String mode) {
        try {
            Intent intent = new Intent(this, MusicBackupActivity.class);
            intent.putExtra("mode", mode);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception error) {
            setMusicStatus("Não foi possível abrir o backup: " + error.getMessage());
        }
    }

    private String formatStorageBytes(long bytes) {
        if (bytes < 1000L) return bytes + " B";
        if (bytes < 1000L * 1000L) return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1000.0d);
        if (bytes < 1000L * 1000L * 1000L) return String.format(java.util.Locale.ROOT, "%.2f MB", bytes / 1000000.0d);
        return String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1000000000.0d);
    }

    private void buildLocalStorageModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("PROTEÇÃO E ARMAZENAMENTO LOCAL", 14,
            Color.rgb(255, 77, 98), true), new LinearLayout.LayoutParams(-1, dp(42)));

        LocalMusicVault.StorageStats stats = LocalMusicVault.getStats(this);
        TextView usage = text("Biblioteca + lixeira: " + formatStorageBytes(stats.usedBytes)
            + " de 10,00 GB", 13, Color.WHITE, true);
        playerModuleScreen.addView(usage, new LinearLayout.LayoutParams(-1, dp(30)));
        ProgressBar quota = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        quota.setMax(1000);
        quota.setProgress((int) Math.min(1000L, stats.usedBytes * 1000L / LocalMusicVault.MAX_BYTES));
        playerModuleScreen.addView(quota, new LinearLayout.LayoutParams(-1, dp(12)));
        TextView details = text(stats.tracks + " arquivo(s) na biblioteca e na lixeira. Espaço livre no dispositivo: "
            + formatStorageBytes(stats.freeBytes) + ".", 11, Color.rgb(210, 201, 181), false);
        details.setPadding(0, dp(8), 0, dp(10));
        playerModuleScreen.addView(details);

        TextView protection = text(
            "Proteção ativa: importação em arquivo temporário, gravação sincronizada, verificação SHA-256, "
            + "limite total de 10 GB e limpeza de cópias incompletas após reinicialização. "
            + "Os arquivos originais selecionados não são apagados.",
            11, Color.rgb(180, 210, 195), false);
        protection.setPadding(dp(10), dp(10), dp(10), dp(10));
        protection.setBackground(background(Color.rgb(13, 38, 34), Color.rgb(37, 92, 76), 12));
        playerModuleScreen.addView(protection, new LinearLayout.LayoutParams(-1, -2));

        Button audit = button("VERIFICAR INTEGRIDADE DA BIBLIOTECA");
        LinearLayout.LayoutParams auditParams = new LinearLayout.LayoutParams(-1, dp(44));
        auditParams.topMargin = dp(12);
        playerModuleScreen.addView(audit, auditParams);
        TextView auditStatus = text("A verificação não modifica nem exclui músicas.", 11,
            Color.rgb(166, 157, 140), false);
        playerModuleScreen.addView(auditStatus, new LinearLayout.LayoutParams(-1, dp(36)));
        audit.setOnClickListener(v -> {
            audit.setEnabled(false);
            auditStatus.setText("Verificando arquivos e referências...");
            ArrayList<String> activeSnapshot = new ArrayList<>(musicUris);
            ArrayList<String> trashSnapshot = new ArrayList<>(musicTrashUris);
            HashMap<String, String> checksumSnapshot = new HashMap<>();
            for (String uri : activeSnapshot) {
                JSONObject metadata = musicMetadata.get(uri);
                if (metadata != null) checksumSnapshot.put(uri, metadata.optString("sha256", ""));
            }
            for (String uri : trashSnapshot) {
                JSONObject metadata = musicMetadata.get(uri);
                if (metadata != null) checksumSnapshot.put(uri, metadata.optString("sha256", ""));
            }
            mediaImports.execute(() -> {
                int missing = 0;
                int valid = 0;
                int damaged = 0;
                for (String uri : activeSnapshot) {
                    File file = fileFromMusicUri(uri);
                    if (file == null || !file.isFile() || file.length() <= 0L) {
                        missing++;
                    } else {
                        String expected = checksumSnapshot.get(uri);
                        if (expected != null && !expected.isEmpty()) {
                            try {
                                if (!expected.equalsIgnoreCase(LocalMusicVault.sha256(file))) damaged++;
                                else valid++;
                            } catch (Exception error) { damaged++; }
                        } else valid++;
                    }
                }
                for (String uri : trashSnapshot) {
                    File file = fileFromMusicUri(uri);
                    if (file == null || !file.isFile() || file.length() <= 0L) {
                        missing++;
                    } else {
                        String expected = checksumSnapshot.get(uri);
                        if (expected != null && !expected.isEmpty()) {
                            try {
                                if (!expected.equalsIgnoreCase(LocalMusicVault.sha256(file))) damaged++;
                                else valid++;
                            } catch (Exception error) { damaged++; }
                        } else valid++;
                    }
                }
                final int validCount = valid;
                final int missingCount = missing;
                final int damagedCount = damaged;
                handler.post(() -> {
                    if (serviceDestroyed || playerModuleScreen == null) return;
                    audit.setEnabled(true);
                    auditStatus.setText(missingCount == 0 && damagedCount == 0
                        ? "Integridade verificada: " + validCount + " arquivo(s) acessíveis e sem divergência de checksum."
                        : "Atenção: " + missingCount + " arquivo(s) ausentes e " + damagedCount
                            + " com checksum divergente; " + validCount + " íntegro(s). Nenhum arquivo foi apagado.");
                    LocalMusicVault.StorageStats refreshed = LocalMusicVault.getStats(this);
                    usage.setText("Biblioteca + lixeira: " + formatStorageBytes(refreshed.usedBytes) + " de 10,00 GB");
                    quota.setProgress((int) Math.min(1000L,
                        refreshed.usedBytes * 1000L / LocalMusicVault.MAX_BYTES));
                    details.setText(refreshed.tracks + " arquivo(s) na biblioteca e na lixeira. Espaço livre no dispositivo: "
                        + formatStorageBytes(refreshed.freeBytes) + ".");
                });
            });
        });
        Button exportBackup = button("EXPORTAR BACKUP DA BIBLIOTECA");
        LinearLayout.LayoutParams backupParams = new LinearLayout.LayoutParams(-1, dp(44));
        backupParams.topMargin = dp(10);
        playerModuleScreen.addView(exportBackup, backupParams);
        exportBackup.setOnClickListener(v -> launchMusicBackup("export"));

        Button restoreBackup = button("RESTAURAR BACKUP");
        playerModuleScreen.addView(restoreBackup, new LinearLayout.LayoutParams(-1, dp(44)));
        restoreBackup.setOnClickListener(v -> {
            AlertDialog restoreDialog = new AlertDialog.Builder(this)
                .setTitle("Restaurar biblioteca")
                .setMessage("A restauração exige que a biblioteca local esteja vazia. Os arquivos do backup serão verificados por SHA-256 antes de serem registrados.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Escolher backup", (dialog, which) -> launchMusicBackup("import"))
                .create();
            showPlayerDialog(restoreDialog);
        });

        TextView uninstallWarning = text(
            "Importante: a biblioteca interna é protegida contra falhas do processo, mas o Android apaga dados privados ao desinstalar o app. Exporte um backup para Documentos, cartão SD ou outro local seguro.",
            11, Color.rgb(245, 205, 145), false);
        uninstallWarning.setPadding(0, dp(10), 0, dp(8));
        playerModuleScreen.addView(uninstallWarning);

        Button refresh = button("ATUALIZAR INFORMAÇÕES");
        playerModuleScreen.addView(refresh, new LinearLayout.LayoutParams(-1, dp(42)));
        refresh.setOnClickListener(v -> buildLocalStorageModule());
    }

    private void buildSleepTimerModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("CRONÔMETRO DE REPRODUÇÃO", 14,
            Color.rgb(255, 77, 98), true), new LinearLayout.LayoutParams(-1, dp(42)));
        TextView status = text("Sem temporizador ativo.", 12, Color.rgb(166, 157, 140), false);
        playerModuleScreen.addView(status, new LinearLayout.LayoutParams(-1, dp(38)));
        int[] minutes = new int[]{15, 30, 45, 60, 90};
        for (int value : minutes) {
            Button option = button("Parar reprodução em " + value + " minutos");
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(44));
            p.bottomMargin = dp(5);
            playerModuleScreen.addView(option, p);
            option.setOnClickListener(v -> {
                scheduleSleepTimer(value * 60L * 1000L);
                status.setText("Temporizador ativo: " + value + " minutos.");
            });
        }
        Button custom = button("Definir tempo personalizado");
        LinearLayout.LayoutParams customParams = new LinearLayout.LayoutParams(-1, dp(44));
        customParams.bottomMargin = dp(5);
        playerModuleScreen.addView(custom, customParams);
        custom.setOnClickListener(v -> {
            EditText minutesInput = new EditText(this);
            minutesInput.setSingleLine(true);
            minutesInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            minutesInput.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(3)
            });
            minutesInput.setSelectAllOnFocus(true);
            minutesInput.setHint("Minutos (1 a 720)");
            AlertDialog timerDialog = new AlertDialog.Builder(this)
                .setTitle("Temporizador personalizado")
                .setView(minutesInput)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Iniciar", null)
                .create();
            timerDialog.setOnShowListener(dialog -> {
                Button start = timerDialog.getButton(AlertDialog.BUTTON_POSITIVE);
                start.setOnClickListener(buttonView -> {
                    String raw = minutesInput.getText() == null
                        ? "" : minutesInput.getText().toString().trim();
                    if (raw.isEmpty()) {
                        minutesInput.setError("Digite os minutos.");
                        return;
                    }
                    final int value;
                    try {
                        value = Integer.parseInt(raw);
                    } catch (NumberFormatException invalidNumber) {
                        minutesInput.setError("Digite um número válido.");
                        return;
                    }
                    if (value < 1 || value > 720) {
                        minutesInput.setError("Use um valor entre 1 e 720 minutos.");
                        return;
                    }
                    scheduleSleepTimer(value * 60_000L);
                    if (status != null) status.setText("Temporizador ativo: " + value + " minutos.");
                    timerDialog.dismiss();
                });
            });
            showPlayerDialog(timerDialog);
        });
        Button cancel = button("Cancelar temporizador");
        playerModuleScreen.addView(cancel, new LinearLayout.LayoutParams(-1, dp(44)));
        cancel.setOnClickListener(v -> {
            sleepTimerDeadline = 0L;
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit().putLong("sleep_timer_deadline", 0L).apply();
            handler.removeCallbacks(sleepTimerTick);
            status.setText("Temporizador cancelado.");
            setMusicStatus("Temporizador cancelado.");
        });
        if (sleepTimerDeadline > System.currentTimeMillis()) {
            long remaining = (sleepTimerDeadline - System.currentTimeMillis()) / 60000L;
            status.setText("Temporizador ativo: aproximadamente " + remaining + " minuto(s).");
        }
    }


    private String formatChronometerTime(long millis) {
        long totalSeconds = Math.max(0L, millis) / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        long centiseconds = (Math.max(0L, millis) % 1000L) / 10L;
        return String.format(java.util.Locale.getDefault(), "%02d:%02d:%02d.%02d",
            hours, minutes, seconds, centiseconds);
    }
    private long currentChronometerElapsed() {
        return chronometerElapsedMs + (chronometerRunning
            ? Math.max(0L, System.currentTimeMillis() - chronometerStartedAt) : 0L);
    }
    private void loadChronometerState() {
        SharedPreferences p = getSharedPreferences("soundify_music", MODE_PRIVATE);
        chronometerElapsedMs = Math.max(0L, p.getLong("chronometer_elapsed", 0L));
        chronometerRunning = p.getBoolean("chronometer_running", false);
        chronometerStartedAt = p.getLong("chronometer_started_at", 0L);
        if (chronometerRunning && chronometerStartedAt > 0L) {
            handler.removeCallbacks(chronometerTicker); handler.post(chronometerTicker);
        } else { chronometerRunning = false; chronometerStartedAt = 0L; }
    }
    private void saveChronometerState() {
        getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
            .putLong("chronometer_elapsed", chronometerElapsedMs)
            .putBoolean("chronometer_running", chronometerRunning)
            .putLong("chronometer_started_at", chronometerStartedAt).apply();
    }
    private void toggleChronometer() {
        if (chronometerRunning) {
            chronometerElapsedMs = currentChronometerElapsed();
            chronometerRunning = false; chronometerStartedAt = 0L;
            handler.removeCallbacks(chronometerTicker);
            if (chronometerStatus != null) chronometerStatus.setText("Cronômetro pausado");
            if (chronometerToggleButton != null) chronometerToggleButton.setText("CONTINUAR");
        } else {
            chronometerRunning = true; chronometerStartedAt = System.currentTimeMillis();
            handler.removeCallbacks(chronometerTicker); handler.post(chronometerTicker);
            if (chronometerStatus != null) chronometerStatus.setText("Cronômetro em andamento");
            if (chronometerToggleButton != null) chronometerToggleButton.setText("PAUSAR");
        }
        saveChronometerState();
        if (chronometerDisplay != null) chronometerDisplay.setText(formatChronometerTime(currentChronometerElapsed()));
    }
    private void resetChronometer() {
        chronometerRunning = false; chronometerElapsedMs = 0L; chronometerStartedAt = 0L;
        handler.removeCallbacks(chronometerTicker); saveChronometerState();
        if (chronometerDisplay != null) chronometerDisplay.setText(formatChronometerTime(0L));
        if (chronometerStatus != null) chronometerStatus.setText("Pronto para começar");
        if (chronometerToggleButton != null) chronometerToggleButton.setText("INICIAR");
    }

    private void scheduleSleepTimer(long durationMillis) {
        sleepTimerDeadline = System.currentTimeMillis() + durationMillis;
        getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
            .putLong("sleep_timer_deadline", sleepTimerDeadline).apply();
        handler.removeCallbacks(sleepTimerTick);
        handler.post(sleepTimerTick);
        setMusicStatus("Temporizador programado.");
    }

    private final Runnable sleepTimerTick = new Runnable() {
        @Override public void run() {
            if (sleepTimerDeadline <= 0L) return;
            long remaining = sleepTimerDeadline - System.currentTimeMillis();
            if (remaining <= 0L) {
                sleepTimerDeadline = 0L;
                getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                    .putLong("sleep_timer_deadline", 0L).apply();
                persistPlaybackSession();
                getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                    .putBoolean("session_playing", false).apply();
                stopMusicPlayerOnly();
                updateForegroundMusicNotification();
                setMusicStatus("Temporizador concluído. Reprodução pausada.");
                Toast.makeText(FloatingPlayerService.this,
                    "SOUNDIFY: temporizador concluído.", Toast.LENGTH_LONG).show();
                return;
            }
            handler.postDelayed(this, Math.min(1000L, remaining));
        }
    };

    private void restoreSleepTimer() {
        handler.removeCallbacks(sleepTimerTick);
        sleepTimerDeadline = getSharedPreferences("soundify_music", MODE_PRIVATE)
            .getLong("sleep_timer_deadline", 0L);
        if (sleepTimerDeadline > System.currentTimeMillis()) {
            handler.post(sleepTimerTick);
        } else if (sleepTimerDeadline != 0L) {
            sleepTimerDeadline = 0L;
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                .putLong("sleep_timer_deadline", 0L).apply();
        }
    }

    private long calculateMusicStorageBytes() {
        LinkedHashSet<String> paths = new LinkedHashSet<>();
        ArrayList<String> storedUris = new ArrayList<>(musicUris);
        storedUris.addAll(musicTrashUris);
        for (String uri : storedUris) {
            File file = fileFromMusicUri(uri);
            if (file != null && file.isFile()) paths.add(file.getAbsolutePath());
        }
        for (JSONObject metadata : musicMetadata.values()) {
            String coverPath = metadata.optString("coverPath", "");
            if (!coverPath.isEmpty()) {
                File cover = new File(coverPath);
                if (cover.isFile()) paths.add(cover.getAbsolutePath());
            }
        }
        long total = 0L;
        for (String path : paths) {
            File file = new File(path);
            if (file.isFile()) total += Math.max(0L, file.length());
        }
        return total;
    }

    private String formatStorageSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024L * 1024L) return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    private int reconcileMusicLibrary() {
        MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
        String currentUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        ArrayList<String> validTracks = new ArrayList<>();
        ArrayList<String> validTrash = new ArrayList<>();
        int missing = 0;
        for (String uri : musicUris) {
            File file = fileFromMusicUri(uri);
            if (file != null && file.isFile() && file.canRead()) validTracks.add(uri);
            else missing++;
        }
        for (String uri : musicTrashUris) {
            File file = fileFromMusicUri(uri);
            if (file != null && file.isFile()) validTrash.add(uri);
        }
        musicUris.clear();
        musicUris.addAll(validTracks);
        musicTrashUris.clear();
        musicTrashUris.addAll(validTrash);
        favoriteMusicUris.retainAll(validTracks);
        for (ArrayList<String> tracks : musicPlaylists.values()) {
            for (String uri : new ArrayList<>(tracks)) if (!validTracks.contains(uri)) tracks.remove(uri);
        }
        trackLyrics.keySet().retainAll(validTracks);
        LinkedHashSet<String> validMetadata = new LinkedHashSet<>(validTracks);
        validMetadata.addAll(validTrash);
        musicMetadata.keySet().retainAll(validMetadata);
        // Histórico é independente da biblioteca: manter registros cujos arquivos ainda
        // existem, inclusive os que estão na lixeira.
        for (int i = playbackHistory.size() - 1; i >= 0; i--) {
            String historyUri = playbackHistory.get(i).optString("uri", "");
            File historyFile = fileFromMusicUri(historyUri);
            if (historyFile == null || !historyFile.isFile()) playbackHistory.remove(i);
        }
        for (String uri : new ArrayList<>(playbackQueue)) if (!validTracks.contains(uri)) playbackQueue.remove(uri);
        currentMusicIndex = currentUri == null ? -1 : musicUris.indexOf(currentUri);
        if (!persistMusicPlaylist()) {
            snapshot.restore();
            setMusicStatus("Não foi possível salvar a correção. Nenhuma referência foi removida.");
            renderMusicPlaylist();
            updateForegroundMusicNotification();
            return -1;
        }
        if (currentUri != null && currentMusicIndex < 0) {
            stopMusicPlayerOnly();
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                .remove("session_uri").remove("session_position").remove("session_playing")
                .remove("session_queue").apply();
            setMusicStatus("A faixa atual não está mais disponível na biblioteca.");
        }
        renderMusicPlaylist();
        updateForegroundMusicNotification();
        return missing;
    }

    private void buildPlayerSettingsModule() {
        addModuleBackButton();
        playerModuleScreen.addView(text("CONFIGURAÇÕES DO REPRODUTOR", 14,
            Color.rgb(255, 77, 98), true), new LinearLayout.LayoutParams(-1, dp(42)));
        android.content.SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        TextView themeHeading = text("APARÊNCIA ADAPTATIVA", 10, Color.rgb(166, 157, 140), true);
        playerModuleScreen.addView(themeHeading, new LinearLayout.LayoutParams(-1, dp(24)));
        addPlayerThemeControls(prefsForTheme());


        CheckBox resume = new CheckBox(this);
        resume.setText("Retomar a última faixa quando o serviço voltar");
        resume.setTextColor(Color.WHITE);
        resume.setTextSize(12);
        resume.setChecked(prefs.getBoolean("resume_last_track", true));
        playerModuleScreen.addView(resume, new LinearLayout.LayoutParams(-1, dp(52)));
        resume.setOnCheckedChangeListener((button, checked) ->
            prefs.edit().putBoolean("resume_last_track", checked).apply());
        TextView storageInfo = text("Armazenamento da biblioteca: " + formatStorageSize(calculateMusicStorageBytes()),
            11, Color.rgb(166, 157, 140), false);
        storageInfo.setPadding(dp(8), dp(8), dp(8), dp(8));
        playerModuleScreen.addView(storageInfo, new LinearLayout.LayoutParams(-1, dp(38)));
        Button verifyLibrary = button("Verificar e corrigir biblioteca");
        playerModuleScreen.addView(verifyLibrary, new LinearLayout.LayoutParams(-1, dp(42)));
        verifyLibrary.setOnClickListener(v -> {
            int missing = reconcileMusicLibrary();
            storageInfo.setText("Armazenamento da biblioteca: " + formatStorageSize(calculateMusicStorageBytes()));
            if (missing < 0) {
                setMusicStatus("A verificação não foi salva. Sua biblioteca original foi preservada.");
            } else {
                setMusicStatus(missing == 0 ? "Biblioteca verificada: nenhum arquivo ausente."
                    : "Verificação concluída: " + missing + " referência(s) ausente(s) removida(s). Os arquivos restantes não foram apagados.");
            }
        });
        CheckBox keepPosition = new CheckBox(this);
        keepPosition.setText("Salvar posição da reprodução automaticamente");
        keepPosition.setTextColor(Color.WHITE);
        keepPosition.setTextSize(12);
        keepPosition.setChecked(prefs.getBoolean("save_playback_position", true));
        playerModuleScreen.addView(keepPosition, new LinearLayout.LayoutParams(-1, dp(52)));
        keepPosition.setOnCheckedChangeListener((button, checked) ->
            prefs.edit().putBoolean("save_playback_position", checked).apply());
        TextView speedHeading = text("VELOCIDADE DE REPRODUÇÃO", 10, Color.rgb(166, 157, 140), true);
        playerModuleScreen.addView(speedHeading, new LinearLayout.LayoutParams(-1, dp(22)));
        SeekBar speedBar = new SeekBar(this);
        speedBar.setMax(150);
        float currentSpeed = prefs.getFloat("playback_speed", 1.0f);
        speedBar.setProgress(Math.max(0, Math.min(150, Math.round((currentSpeed - 0.5f) * 100f))));
        playerModuleScreen.addView(speedBar, new LinearLayout.LayoutParams(-1, dp(34)));
        TextView speedValue = text(String.format(java.util.Locale.US, "%.2fx", currentSpeed), 11,
            Color.rgb(255, 77, 98), true);
        playerModuleScreen.addView(speedValue, new LinearLayout.LayoutParams(-1, dp(24)));
        speedBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                float speed = 0.5f + progress / 100f;
                speedValue.setText(String.format(java.util.Locale.US, "%.2fx", speed));
                applyPlaybackSpeed(speed);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        TextView fadeHeading = text("TRANSIÇÕES DE ÁUDIO", 10, Color.rgb(166, 157, 140), true);
        playerModuleScreen.addView(fadeHeading, new LinearLayout.LayoutParams(-1, dp(24)));
        addFadeDurationControl(prefs, "fade_in_ms", "Fade-in ao iniciar ou retomar", 500);
        addFadeDurationControl(prefs, "fade_out_ms", "Fade-out ao pausar", 500);
        addCrossfadeDurationControl(prefs);
        TextView gestureHeading = text("GESTOS DO REPRODUTOR", 10, Color.rgb(166, 157, 140), true);
        playerModuleScreen.addView(gestureHeading, new LinearLayout.LayoutParams(-1, dp(24)));
        addGesturePreference(prefs, "gesture_swipe_tracks", "Deslizar para os lados troca a faixa", true);
        addGesturePreference(prefs, "gesture_double_tap_playback", "Dois toques alternam reproduzir/pausar", true);
        addGesturePreference(prefs, "gesture_swipe_down_minimize", "Deslizar para baixo minimiza o painel", true);
        addGesturePreference(prefs, "mix_with_other_apps", "Misturar áudio com jogos e outros aplicativos", true);
        TextView note = text("Quando a mistura estiver desativada, o SOUNDIFY solicitará foco de áudio e respeitará pausas e redução de volume do Android.", 11,
            Color.rgb(190, 180, 154), false);
        note.setPadding(dp(8), dp(10), dp(8), dp(10));
        playerModuleScreen.addView(note);
        Button clear = button("Apagar histórico de reprodução");
        playerModuleScreen.addView(clear, new LinearLayout.LayoutParams(-1, dp(44)));
        clear.setOnClickListener(v -> {
            AlertDialog historyDialog = new AlertDialog.Builder(this).setTitle("Apagar histórico?")
                .setNegativeButton("Cancelar", null).setPositiveButton("Apagar", (d, w) -> {
                    MusicCollectionSnapshot snapshot = new MusicCollectionSnapshot();
                    playbackHistory.clear();
                    if (!persistMusicPlaylist()) {
                        snapshot.restore();
                        setMusicStatus("Não foi possível apagar o histórico. Os dados anteriores foram preservados.");
                        return;
                    }
                    setMusicStatus("Histórico apagado.");
                }).create();
            showPlayerDialog(historyDialog);
        });
        applyPlayerTheme();
    }

    private SharedPreferences prefsForTheme() {
        return getSharedPreferences("soundify_music", MODE_PRIVATE);
    }

    private void applyPlayerTheme() {
        PlayerThemeManager.apply(this, prefsForTheme(),
            playerContent, playerHome, playerLibraryScreen, playerModuleScreen);
    }

    private void addPlayerThemeControls(SharedPreferences prefs) {
        String[] modes = {"system", "dark", "light"};
        String[] labels = {"Seguir sistema", "Escuro", "Claro"};
        SeekBar mode = new SeekBar(this);
        mode.setMax(2);
        String currentMode = prefs.getString("player_theme_mode", "system");
        int selectedMode = "dark".equals(currentMode) ? 1 : ("light".equals(currentMode) ? 2 : 0);
        mode.setProgress(selectedMode);
        playerModuleScreen.addView(mode, new LinearLayout.LayoutParams(-1, dp(30)));
        TextView modeLabel = text(labels[selectedMode], 10, Color.rgb(255, 77, 98), true);
        playerModuleScreen.addView(modeLabel, new LinearLayout.LayoutParams(-1, dp(20)));
        mode.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int safe = Math.max(0, Math.min(2, progress));
                prefs.edit().putString("player_theme_mode", modes[safe]).apply();
                modeLabel.setText(labels[safe]);
                applyPlayerTheme();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });

        String[] accentNames = {"Dourado", "Champagne", "Violeta", "Rosa", "Verde", "Âmbar"};
        SeekBar accent = new SeekBar(this);
        accent.setMax(accentNames.length - 1);
        int accentIndex = Math.max(0, Math.min(accentNames.length - 1,
            prefs.getInt("player_theme_accent", 0)));
        accent.setProgress(accentIndex);
        playerModuleScreen.addView(accent, new LinearLayout.LayoutParams(-1, dp(30)));
        TextView accentLabel = text("Cor de destaque: " + accentNames[accentIndex], 10,
            Color.rgb(255, 77, 98), true);
        playerModuleScreen.addView(accentLabel, new LinearLayout.LayoutParams(-1, dp(20)));
        accent.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int safe = Math.max(0, Math.min(accentNames.length - 1, progress));
                prefs.edit().putInt("player_theme_accent", safe).apply();
                accentLabel.setText("Cor de destaque: " + accentNames[safe]);
                applyPlayerTheme();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
    }

    private void addFadeDurationControl(SharedPreferences prefs, String key, String label, int defaultMs) {
        TextView heading = text(label, 11, Color.WHITE, false);
        playerModuleScreen.addView(heading, new LinearLayout.LayoutParams(-1, dp(22)));
        SeekBar control = new SeekBar(this);
        control.setMax(20);
        control.setProgress(Math.max(0, Math.min(20, prefs.getInt(key, defaultMs) / 100)));
        playerModuleScreen.addView(control, new LinearLayout.LayoutParams(-1, dp(32)));
        TextView value = text(control.getProgress() * 100 + " ms", 10,
            Color.rgb(255, 77, 98), true);
        playerModuleScreen.addView(value, new LinearLayout.LayoutParams(-1, dp(20)));
        control.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int duration = progress * 100;
                value.setText(duration == 0 ? "Desativado" : duration + " ms");
                prefs.edit().putInt(key, duration).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
    }

    private void addCrossfadeDurationControl(SharedPreferences prefs) {
        int[] values = {0, 2000, 3000, 5000, 8000, 10000};
        TextView heading = text("Crossfade entre faixas", 11, Color.WHITE, false);
        playerModuleScreen.addView(heading, new LinearLayout.LayoutParams(-1, dp(22)));
        SeekBar control = new SeekBar(this);
        control.setMax(values.length - 1);
        int saved = prefs.getInt("crossfade_duration_ms", 3000);
        int selected = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == saved) selected = i;
        control.setProgress(selected);
        playerModuleScreen.addView(control, new LinearLayout.LayoutParams(-1, dp(32)));
        TextView value = text(values[selected] == 0 ? "Desativado" : (values[selected] / 1000) + " s",
            10, Color.rgb(255, 77, 98), true);
        playerModuleScreen.addView(value, new LinearLayout.LayoutParams(-1, dp(20)));
        control.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int duration = values[Math.max(0, Math.min(values.length - 1, progress))];
                prefs.edit().putInt("crossfade_duration_ms", duration).apply();
                value.setText(duration == 0 ? "Desativado" : (duration / 1000) + " s");
                cancelCrossfade();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
    }

    private void addGesturePreference(SharedPreferences prefs, String key, String label, boolean defaultValue) {
        CheckBox option = new CheckBox(this);
        option.setText(label);
        option.setTextColor(Color.WHITE);
        option.setTextSize(12);
        option.setChecked(prefs.getBoolean(key, defaultValue));
        playerModuleScreen.addView(option, new LinearLayout.LayoutParams(-1, dp(44)));
        option.setOnCheckedChangeListener((button, checked) -> prefs.edit().putBoolean(key, checked).apply());
    }

    private void animateScreenIn(View view) {
        if (view == null) return;
        view.animate().cancel();
        view.setAlpha(0.94f);
        view.setTranslationY(dp(3));
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(110L)
            .start();
    }

    private void buildNotesModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("ANOTAÇÕES", 15,
            Color.rgb(255, 77, 98), true), new LinearLayout.LayoutParams(-1, dp(38)));
        playerModuleScreen.addView(text("Suas notas são salvas automaticamente neste aparelho.",
            11, Color.rgb(166, 157, 140), false),
            new LinearLayout.LayoutParams(-1, dp(34)));

        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        EditText notesInput = new EditText(this);
        notesInput.setTextColor(Color.WHITE);
        notesInput.setHintTextColor(Color.rgb(130, 150, 175));
        notesInput.setHint("Digite suas anotações aqui…");
        notesInput.setTextSize(14);
        notesInput.setGravity(Gravity.TOP | Gravity.START);
        notesInput.setMinLines(5);
        notesInput.setMaxLines(12);
        notesInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        notesInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        notesInput.setBackground(background(Color.rgb(18, 17, 15), Color.rgb(99, 37, 52), 12));
        notesInput.setText(prefs.getString("floating_notes_text", ""));
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(-1, dp(190));
        inputParams.topMargin = dp(8);
        playerModuleScreen.addView(notesInput, inputParams);
        notesInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                prefs.edit().putString("floating_notes_text", value == null ? "" : value.toString()).apply();
            }
            @Override public void afterTextChanged(Editable value) { }
        });
    }

    private void buildVisualizerModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("VISUALIZADOR DE ÁUDIO", 15,
            Color.rgb(255, 77, 98), true), new LinearLayout.LayoutParams(-1, dp(42)));
        if (musicPlayer == null) {
            playerModuleScreen.addView(text("Inicie uma música para visualizar o sinal de áudio.", 12,
                Color.rgb(166, 157, 140), false));
            return;
        }
        if (!visualizerPermissionGranted && Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            playerModuleScreen.addView(text("O Android exige a permissão de áudio para capturar a forma de onda da sessão do reprodutor. Ela será solicitada somente quando você abrir este módulo.", 11,
                Color.rgb(166, 157, 140), false));
            Button grant = button("Autorizar visualizador");
            playerModuleScreen.addView(grant, new LinearLayout.LayoutParams(-1, dp(44)));
            grant.setOnClickListener(v -> launchMusicFeature("visualizer", null));
            return;
        }
        visualizerPermissionGranted = true;
        visualizerBarsView = new VisualizerBarsView(this);
        LinearLayout.LayoutParams viewParams = new LinearLayout.LayoutParams(-1, dp(180));
        viewParams.topMargin = dp(14);
        playerModuleScreen.addView(visualizerBarsView, viewParams);
        TextView description = text("Visualização da forma de onda da sessão de áudio atual.", 11,
            Color.rgb(166, 157, 140), false);
        playerModuleScreen.addView(description);
        attachMusicVisualizer();
    }

    private void attachMusicVisualizer() {
        releaseMusicVisualizer();
        if (musicPlayer == null || visualizerBarsView == null || !visualizerPermissionGranted) return;
        try {
            musicVisualizer = new Visualizer(musicPlayer.getAudioSessionId());
            int[] range = Visualizer.getCaptureSizeRange();
            musicVisualizer.setCaptureSize(range[1]);
            musicVisualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer visualizer, byte[] waveform, int samplingRate) {
                    byte[] copy = waveform.clone();
                    handler.post(() -> {
                        if (visualizerBarsView != null) visualizerBarsView.setWaveform(copy);
                    });
                }
                @Override public void onFftDataCapture(Visualizer visualizer, byte[] fft, int samplingRate) { }
            }, Math.max(Visualizer.getMaxCaptureRate() / 2, 1000), true, false);
            musicVisualizer.setEnabled(true);
        } catch (Exception error) {
            releaseMusicVisualizer();
            setMusicStatus("Visualizador indisponível neste dispositivo: " + error.getMessage());
        }
    }

    private void releaseMusicVisualizer() {
        if (musicVisualizer != null) {
            try { musicVisualizer.setEnabled(false); } catch (Exception ignored) { }
            try { musicVisualizer.release(); } catch (Exception ignored) { }
            musicVisualizer = null;
        }
        if (visualizerBarsView != null) visualizerBarsView.setWaveform(new byte[0]);
    }

    private final class VisualizerBarsView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private byte[] waveform = new byte[0];
        VisualizerBarsView(Context context) {
            super(context);
            setBackground(background(Color.rgb(10, 10, 9), Color.rgb(83, 66, 37), 14));
        }
        void setWaveform(byte[] value) { waveform = value == null ? new byte[0] : value; invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (waveform.length == 0) return;
            int bars = Math.min(48, waveform.length / 2);
            float cell = getWidth() / (float) Math.max(1, bars);
            paint.setColor(Color.rgb(255, 77, 98));
            paint.setStrokeWidth(Math.max(dp(2), cell * 0.58f));
            for (int i = 0; i < bars; i++) {
                int sample = waveform[i * waveform.length / bars] & 0xff;
                float amplitude = Math.abs(sample - 128) / 128f;
                float height = Math.max(dp(3), amplitude * getHeight() * 0.88f);
                float x = cell * i + cell / 2f;
                canvas.drawLine(x, (getHeight() - height) / 2f,
                    x, (getHeight() + height) / 2f, paint);
            }
        }
    }

    private void persistPlaybackSession() {
        android.content.SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        if (musicPlayer == null || currentMusicIndex < 0 || currentMusicIndex >= musicUris.size()) return;
        String uri = musicUris.get(currentMusicIndex);
        int position = 0;
        boolean playing = false;
        try {
            if (musicPlayer != null) {
                position = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, musicPlayer.getCurrentPosition()));
                playing = musicPlayer.isPlaying();
            }
        } catch (Exception ignored) { }
        JSONArray queue = new JSONArray();
        for (String item : playbackQueue) queue.put(item);
        long duration = 0L;
        try { if (musicPlayer != null) duration = Math.max(0L, musicPlayer.getDuration()); } catch (Exception ignored) { }
        JSONObject currentMetadata = metadataFor(uri);
        android.content.SharedPreferences.Editor edit = prefs.edit()
            .putString("session_uri", uri)
            .putString("session_title", trackTitle(uri))
            .putString("session_artist", currentMetadata.optString("artist", "Artista desconhecido"))
            .putInt("session_position", position)
            .putInt("session_duration", (int) Math.min(Integer.MAX_VALUE, duration))
            .putBoolean("session_playing", playing)
            .putLong("session_updated_at", System.currentTimeMillis())
            .putString("session_queue", queue.toString())
            .putString("playback_queue", queue.toString());
        if (prefs.getBoolean("save_playback_position", true)) edit.apply();
        else edit.putInt("session_position", 0).apply();
    }

    private void restorePlaybackSession() {
        android.content.SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        if (!prefs.getBoolean("resume_last_track", true)) return;
        String uri = prefs.getString("session_uri", "");
        int index = musicUris.indexOf(uri);
        if (index < 0) return;
        playbackQueue.clear();
        try {
            JSONArray queue = new JSONArray(prefs.getString("session_queue", "[]"));
            for (int i = 0; i < queue.length(); i++) {
                String item = queue.optString(i, "");
                if (musicUris.contains(item) && !playbackQueue.contains(item)) playbackQueue.add(item);
            }
        } catch (Exception ignored) { }
        if (playbackQueue.isEmpty()) playbackQueue.addAll(musicUris);
        long savedPosition = Math.max(0L, prefs.getInt("session_position", 0));
        playMusic(index);
        pendingResumePosition = savedPosition;
        // A sessão recuperada após reinício do processo sempre permanece pausada.
        resumeAfterPrepare = false;
        setMusicStatus("Última faixa e posição recuperadas. Reprodução pausada.");
    }


    

    

    

    

    

    

    private void closePanel() {
        releaseMusicVisualizer();
        visualizerBarsView = null;
        if (panel != null) {
            try { windowManager.removeView(panel); } catch (Exception ignored) { }
            panel = null;
        }
        panelOpen = false;
        playerContent = null; playerHome = null; playerLibraryScreen = null; playerModuleScreen = null;
        playlistContainer = null; musicStatus = null; musicPlayButton = null; musicSearchInput = null;
        lyricsDisplay = null; lyricsScroll = null;
        musicSeekBar = null; musicVolumeBar = null; playbackTimeText = null; userSeeking = false;
        nowPlayingTitle = null; nowPlayingSubtitle = null; nowPlayingCover = null;
        nowPlayingFavoriteButton = null; nowPlayingCoverKey = ""; nowPlayingGestureSurface = null;
        playerGestureController = null;
        handler.removeCallbacks(playbackProgressTask);
    }

    @Override public void onDestroy() {
        serviceDestroyed = true;
        closePanel();
        if (bubble != null) {
            try {
                if (bubbleAttached && windowManager != null) windowManager.removeView(bubble);
            } catch (RuntimeException error) {
                android.util.Log.w("SOUNDIFY_OVERLAY", "Falha ao remover a bolha no encerramento", error);
            }
            bubbleAttached = false;
            bubble = null;
            bubbleParams = null;
        }
        persistPlaybackSession();
        try {
            journalExecutor.execute(() -> {
                try { MusicStateJournal.save(FloatingPlayerService.this,
                    getSharedPreferences("soundify_music", MODE_PRIVATE)); }
                catch (Exception error) { android.util.Log.e("SOUNDIFY_RECOVERY", "Falha ao salvar recuperação no encerramento", error); }
            });
        } catch (Exception ignored) { }
        handler.removeCallbacks(playbackCheckpoint);
        handler.removeCallbacks(sleepTimerTick);
        if (musicFeatureReceiver != null) {
            try { unregisterReceiver(musicFeatureReceiver); } catch (Exception ignored) { }
            musicFeatureReceiver = null;
        }
        if (audioBecomingNoisyReceiver != null) {
            try { unregisterReceiver(audioBecomingNoisyReceiver); } catch (Exception ignored) { }
            audioBecomingNoisyReceiver = null;
        }
        mediaImports.shutdown();
        lyricsExecutor.shutdownNow();
        journalExecutor.shutdown();
        stopMusicPlayback();
        if (mediaSession != null) {
            try { mediaSession.setActive(false); } catch (Exception ignored) { }
            try { mediaSession.release(); } catch (Exception ignored) { }
            mediaSession = null;
        }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
