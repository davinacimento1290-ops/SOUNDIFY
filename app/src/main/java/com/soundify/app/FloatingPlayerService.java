package com.soundify.app;

// SOUNDIFY music player: floating tab and background audio playback.

import android.app.AlertDialog;
import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;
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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.CheckBox;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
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
    private static final String CHANNEL_ID = "soundify_music_playback";
    private static final int NOTIFICATION_ID = 4103;

    private WindowManager windowManager;
    private TextView bubble;
    private View compactLyricsOverlay;
    private View miniPlayerOverlay;
    private TextView miniPlayerTrack;
    private TextView miniPlayerPlayback;
    private TextView miniPlayerTime;
    private WindowManager.LayoutParams miniPlayerParams;
    private TextView compactLyricsText;
    private ScrollView compactLyricsScroll;
    private TextView compactLyricsTitle;
    private boolean compactLyricsMode = false;
    private String lastDynamicThemeUri = null;
    private View panel;
    private WindowManager.LayoutParams bubbleParams;
    private ProgressBar progressBar;
    private LinearLayout playerContent;
    private LinearLayout playerHome;
    private LinearLayout playerLibraryScreen;
    private LinearLayout playerModuleScreen;
    private LinearLayout playlistContainer;
    private TextView musicStatus;
    private TextView nowPlayingTitle;
    private TextView nowPlayingSubtitle;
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
    private final ArrayList<String> playbackQueueOrder = new ArrayList<>();
    private boolean shuffleEnabled = false;
    private int repeatMode = 0; // 0=desligado, 1=fila, 2=faixa
    private int currentMusicIndex = -1;
    private final ArrayList<JSONObject> playbackHistory = new ArrayList<>();
    private long lastListeningCheckpointElapsedMs = 0L;
    private String statsCurrentTrackUri = null;
    private long sleepTimerDeadline = 0L;
    private long countdownDeadlineWallMs = 0L;
    private long countdownRemainingMs = 0L;
    private View countdownOverlay;
    private TextView countdownOverlayTime;
    private WindowManager.LayoutParams countdownOverlayParams;
    private boolean countdownOverlayVisible = false;
    private boolean countdownBubbleMode = false;
    private TextView timerBubble;
    private WindowManager.LayoutParams timerBubbleParams;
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
    private final ExecutorService artworkExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean serviceDestroyed = false;

    // Recupera a janela caso ela seja removida do WindowManager durante uma troca de app/orientação.
    // Não tenta contornar bloqueios explícitos de sobreposição aplicados pelo Android ou pelo jogo.
    private final Runnable overlayRecoveryTask = new Runnable() {
        @Override public void run() {
            if (serviceDestroyed) return;
            try {
                if (Build.VERSION.SDK_INT >= 23
                        && !android.provider.Settings.canDrawOverlays(FloatingPlayerService.this)) {
                    handler.postDelayed(this, 4000L);
                    return;
                }
                // Outros modos de overlay substituem intencionalmente a bolinha.
                if (panelOpen || miniPlayerOverlay != null || compactLyricsOverlay != null) {
                    handler.postDelayed(this, 2500L);
                    return;
                }
                if (bubble == null) showBubble();
                else if (bubble.getParent() == null && bubbleParams != null) {
                    try { windowManager.addView(bubble, bubbleParams); }
                    catch (Exception error) { android.util.Log.w("SOUNDIFY_OVERLAY", "Falha ao recuperar bolinha de música.", error); }
                }
                boolean countdownBubbleEnabled = getSharedPreferences("soundify_music", MODE_PRIVATE)
                    .getBoolean("countdown_bubble_enabled", false);
                if (countdownBubbleEnabled) {
                    if (timerBubble == null) showCountdownBubble();
                    else if (timerBubble.getParent() == null) {
                        timerBubble = null;
                        timerBubbleParams = null;
                        showCountdownBubble();
                    }
                } else if (timerBubble != null) {
                    removeCountdownBubble();
                }
                if (bubble != null && bubble.getParent() != null) keepBubbleInsideCurrentDisplay();
            } catch (Exception error) {
                android.util.Log.w("SOUNDIFY_OVERLAY", "Falha na verificação de recuperação da bolinha.", error);
            }
            handler.postDelayed(this, 2500L);
        }
    };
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
    private final Runnable countdownTick = new Runnable() {
        @Override public void run() {
            if (countdownDeadlineWallMs > 0L) {
                countdownRemainingMs = Math.max(0L, countdownDeadlineWallMs - System.currentTimeMillis());
                if (countdownRemainingMs == 0L) {
                    countdownDeadlineWallMs = 0L;
                    persistCountdownTimer();
                    Toast.makeText(FloatingPlayerService.this, "SOUNDIFY: cronômetro concluído.", Toast.LENGTH_LONG).show();
                }
                updateCountdownDisplay();
                if (countdownDeadlineWallMs > 0L && !serviceDestroyed) handler.postDelayed(this, 250L);
            } else updateCountdownDisplay();
        }
    };
    private final Runnable playbackCheckpoint = new Runnable() {
        @Override public void run() {
            if (musicPlayer != null) {
                accountListeningTime();
                updateMiniPlayerOverlay();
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
        restoreCountdownTimer();
        startForeground(NOTIFICATION_ID, buildNotification());
        handler.postDelayed(this::restorePlaybackSession, 700L);
        showBubble();
        handler.postDelayed(overlayRecoveryTask, 1200L);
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
        b.setTextSize(13);
        b.setTextColor(Color.WHITE);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.rgb(120, 94, 42)),
            background(Color.rgb(29, 27, 22), Color.rgb(104, 83, 45), 12), null));
        return b;
    }

    private void showBubble() {
        removeMiniPlayerOverlay();
        if (compactLyricsOverlay != null) {
            try { windowManager.removeView(compactLyricsOverlay); } catch (Exception ignored) { }
            compactLyricsOverlay = null;
            compactLyricsText = null;
            compactLyricsScroll = null;
            compactLyricsTitle = null;
        }
        compactLyricsMode = false;
        if (bubble != null || !android.provider.Settings.canDrawOverlays(this)) return;
        bubble = new TextView(this);
        countdownBubbleMode = getSharedPreferences("soundify_music", MODE_PRIVATE)
            .getBoolean("countdown_bubble_mode", false);
        bubble.setText(countdownBubbleMode ? formatCountdown(countdownDeadlineWallMs > 0L
            ? countdownDeadlineWallMs - System.currentTimeMillis() : countdownRemainingMs) : "M");
        bubble.setTextColor(Color.rgb(214, 177, 92));
        bubble.setTextSize(13);
        bubble.setGravity(Gravity.CENTER);
        bubble.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        GradientDrawable bg = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[]{Color.rgb(29, 27, 22), Color.rgb(25, 17, 55)}
        );
        bg.setShape(GradientDrawable.OVAL);
        bg.setStroke(dp(2), Color.rgb(214, 177, 92));
        bubble.setBackground(bg);
        bubble.setElevation(dp(8));

        bubbleParams = new WindowManager.LayoutParams(
            dp(58), dp(58),
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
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
            private long downAt;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = bubbleParams.x; startY = bubbleParams.y;
                        downX = e.getRawX(); downY = e.getRawY(); moved = false;
                        downAt = System.currentTimeMillis();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int)(e.getRawX() - downX), dy = (int)(e.getRawY() - downY);
                        if (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4)) moved = true;
                        bubbleParams.x = startX + dx; bubbleParams.y = startY + dy;
                        try { windowManager.updateViewLayout(bubble, bubbleParams); } catch (Exception ignored) { }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            openPanel();
                        } else snapBubbleToEdge();
                        return true;
                    default: return true;
                }
            }
        });
        try { windowManager.addView(bubble, bubbleParams); updateCountdownDisplay(); }
        catch (Exception e) {
            android.util.Log.e("SOUNDIFY_OVERLAY", "Não foi possível anexar a bolinha; o serviço de áudio continuará ativo e tentará recuperar a janela.", e);
            bubble = null;
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // A largura/altura podem levar alguns instantes para refletir a nova orientação.
        handler.postDelayed(this::keepBubbleInsideCurrentDisplay, 180L);
        handler.postDelayed(this::keepBubbleInsideCurrentDisplay, 650L);
    }

    private void keepBubbleInsideCurrentDisplay() {
        if (serviceDestroyed || bubble == null || bubbleParams == null || windowManager == null) return;
        android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.view.WindowMetrics windowMetrics = windowManager.getCurrentWindowMetrics();
                android.graphics.Rect bounds = windowMetrics.getBounds();
                metrics.widthPixels = bounds.width();
                metrics.heightPixels = bounds.height();
                metrics.density = getResources().getDisplayMetrics().density;
                metrics.scaledDensity = getResources().getDisplayMetrics().scaledDensity;
                metrics.xdpi = getResources().getDisplayMetrics().xdpi;
                metrics.ydpi = getResources().getDisplayMetrics().ydpi;
            } else {
                windowManager.getDefaultDisplay().getMetrics(metrics);
            }
            int maxX = Math.max(dp(8), metrics.widthPixels - dp(66));
            int maxY = Math.max(dp(24), metrics.heightPixels - dp(90));
            int safeX = Math.max(dp(8), Math.min(maxX, bubbleParams.x));
            int safeY = Math.max(dp(24), Math.min(maxY, bubbleParams.y));
            if (safeX != bubbleParams.x || safeY != bubbleParams.y) {
                bubbleParams.x = safeX;
                bubbleParams.y = safeY;
                windowManager.updateViewLayout(bubble, bubbleParams);
            }
            getSharedPreferences("SOUNDIFY_ui", MODE_PRIVATE).edit()
                .putInt("bubble_x", bubbleParams.x)
                .putInt("bubble_y", bubbleParams.y)
                .apply();
        } catch (Exception error) {
            android.util.Log.w("SOUNDIFY_OVERLAY", "Não foi possível reposicionar a bolinha após mudar a orientação", error);
        }
    }

    private void snapBubbleToEdge() {
        if (bubble == null || bubbleParams == null) return;
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int targetX = bubbleParams.x + dp(29) < screenWidth / 2 ? dp(8) : screenWidth - dp(66);
        int targetY = Math.max(dp(24), Math.min(screenHeight - dp(90), bubbleParams.y));
        int startX = bubbleParams.x;
        bubbleParams.y = targetY;
        ValueAnimator animator = ValueAnimator.ofInt(startX, targetX);
        animator.setDuration(190L);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(value -> {
            if (bubble == null || bubbleParams == null) return;
            bubbleParams.x = (Integer) value.getAnimatedValue();
            try { windowManager.updateViewLayout(bubble, bubbleParams); } catch (Exception ignored) { }
        });
        animator.start();
        getSharedPreferences("SOUNDIFY_ui", MODE_PRIVATE).edit()
            .putInt("bubble_x", targetX).putInt("bubble_y", targetY).apply();
        bubble.animate().scaleX(1.06f).scaleY(1.06f).setDuration(90L)
            .withEndAction(() -> {
                if (bubble != null) bubble.animate().scaleX(1f).scaleY(1f).setDuration(110L).start();
            }).start();
    }

    private void openPanel() {
        if (panelOpen || !android.provider.Settings.canDrawOverlays(this)) return;
        panelOpen = true;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.setBackground(background(Color.rgb(9, 9, 9), Color.rgb(250, 204, 21), 20));
        card.setElevation(dp(16));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = text("SOUNDIFY", 17, Color.rgb(214, 177, 92), true);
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
        TextView playerHeading = text("SOUNDIFY PLAYER", 17, Color.rgb(214, 177, 92), true);
        playerHome.addView(playerHeading, new LinearLayout.LayoutParams(-1, dp(34)));
        TextView playerHint = text("Sua central de música. Escolha um módulo para abrir.", 11,
            Color.rgb(166, 157, 140), false);
        playerHome.addView(playerHint, new LinearLayout.LayoutParams(-1, dp(34)));

        boolean countdownBubbleEnabled = getSharedPreferences("soundify_music", MODE_PRIVATE)
            .getBoolean("countdown_bubble_enabled", false);
        Button countdownBubbleToggle = button(countdownBubbleEnabled
            ? "✓  Cronômetro flutuante: ATIVO" : "⏱  Ativar cronômetro");
        LinearLayout.LayoutParams countdownToggleParams = new LinearLayout.LayoutParams(-1, dp(44));
        countdownToggleParams.topMargin = dp(4);
        countdownToggleParams.bottomMargin = dp(8);
        playerHome.addView(countdownBubbleToggle, countdownToggleParams);
        countdownBubbleToggle.setOnClickListener(v -> {
            SharedPreferences timerPrefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
            boolean enable = !timerPrefs.getBoolean("countdown_bubble_enabled", false);
            timerPrefs.edit().putBoolean("countdown_bubble_enabled", enable).apply();
            if (enable) {
                showCountdownBubble();
                countdownBubbleToggle.setText("✓  Cronômetro flutuante: ATIVO");
                Toast.makeText(FloatingPlayerService.this,
                    "Bolinha do cronômetro ativada.", Toast.LENGTH_SHORT).show();
            } else {
                removeCountdownBubble();
                countdownBubbleToggle.setText("⏱  Ativar cronômetro");
                Toast.makeText(FloatingPlayerService.this,
                    "Bolinha do cronômetro desativada.", Toast.LENGTH_SHORT).show();
            }
        });

        addPlayerModuleRow(playerHome,
            new String[]{"♫", "▤", "♥"},
            new String[]{"Biblioteca de Áudio", "Coleções", "Favoritas"},
            new String[]{"library", "playlists", "favorites"});
        addPlayerModuleRow(playerHome,
            new String[]{"〽", "≋", "▥"},
            new String[]{"Equalizador", "Letras", "Visual"},
            new String[]{"equalizer", "lyrics", "visualizer"});
        addPlayerModuleRow(playerHome,
            new String[]{"◷", "▥", "◴"},
            new String[]{"Histórico", "Estatísticas", "Próximas"},
            new String[]{"history", "statistics", "queue"});
        addPlayerModuleRow(playerHome,
            new String[]{"✎"},
            new String[]{"Anotações"},
            new String[]{"notes"});
        addPlayerModuleRow(playerHome,
            new String[]{"⚙"},
            new String[]{"Ajustes"},
            new String[]{"settings"});
        addPlayerModuleRow(playerHome,
            new String[]{"🛡"},
            new String[]{"Proteção local"},
            new String[]{"storage"});
        playerContent.addView(playerHome);

        // Tela da Biblioteca: mantém os controles de reprodução já existentes.
        playerLibraryScreen = new LinearLayout(this);
        playerLibraryScreen.setOrientation(LinearLayout.VERTICAL);
        playerLibraryScreen.setVisibility(View.GONE);
        Button libraryBack = button("‹  Voltar à central");
        playerLibraryScreen.addView(libraryBack, new LinearLayout.LayoutParams(-1, dp(42)));
        libraryBack.setOnClickListener(v -> showPlayerHome());

        TextView libraryHeading = text("BIBLIOTECA DE ÁUDIO", 15, Color.rgb(214, 177, 92), true);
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
        Button playlistsButton = button("♫  COLEÇÕES");
        Button favoritesButton = button("♥  FAVORITAS");
        Button queueButton = button("☷  PRÓXIMAS");
        LinearLayout.LayoutParams collectionButtonParams = new LinearLayout.LayoutParams(0, dp(42), 1);
        collectionButtonParams.setMargins(dp(2), dp(3), dp(2), dp(3));
        collectionActions.addView(playlistsButton, collectionButtonParams);
        collectionActions.addView(favoritesButton, new LinearLayout.LayoutParams(0, dp(42), 1));
        collectionActions.addView(queueButton, new LinearLayout.LayoutParams(0, dp(42), 1));
        playerLibraryScreen.addView(collectionActions);
        playlistsButton.setOnClickListener(v -> openPlayerModule("playlists", "Playlists"));
        favoritesButton.setOnClickListener(v -> openPlayerModule("favorites", "Favoritas"));
        queueButton.setOnClickListener(v -> showPlaybackQueueDialog());

        LinearLayout nowPlayingCard = new LinearLayout(this);
        nowPlayingCard.setOrientation(LinearLayout.HORIZONTAL);
        nowPlayingCard.setGravity(Gravity.CENTER_VERTICAL);
        nowPlayingCard.setPadding(dp(12), dp(8), dp(12), dp(8));
        nowPlayingCard.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.rgb(120, 94, 42)),
            background(Color.rgb(15, 17, 19), Color.rgb(102, 82, 44), 16), null));
        nowPlayingCard.setElevation(dp(3));
        LinearLayout.LayoutParams nowPlayingParams = new LinearLayout.LayoutParams(-1, dp(72));
        nowPlayingParams.topMargin = dp(8);
        nowPlayingParams.bottomMargin = dp(4);
        playerLibraryScreen.addView(nowPlayingCard, nowPlayingParams);
        TextView nowPlayingGlyph = text("♫", 27, Color.rgb(214, 177, 92), true);
        nowPlayingGlyph.setGravity(Gravity.CENTER);
        nowPlayingGlyph.setBackground(background(Color.rgb(41, 35, 24), Color.rgb(95, 75, 40), 12));
        nowPlayingCard.addView(nowPlayingGlyph, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout nowPlayingText = new LinearLayout(this);
        nowPlayingText.setOrientation(LinearLayout.VERTICAL);
        nowPlayingText.setGravity(Gravity.CENTER_VERTICAL);
        nowPlayingText.setPadding(dp(11), 0, 0, 0);
        nowPlayingTitle = text("Nenhuma faixa selecionada", 13, Color.WHITE, true);
        nowPlayingTitle.setMaxLines(1);
        nowPlayingSubtitle = text("Deslize para trocar • Toque duas vezes para reproduzir", 10,
            Color.rgb(166, 157, 140), false);
        nowPlayingSubtitle.setMaxLines(2);
        nowPlayingText.addView(nowPlayingTitle, new LinearLayout.LayoutParams(-1, dp(25)));
        nowPlayingText.addView(nowPlayingSubtitle, new LinearLayout.LayoutParams(-1, dp(30)));
        nowPlayingCard.addView(nowPlayingText, new LinearLayout.LayoutParams(0, -1, 1));
        nowPlayingGestureSurface = nowPlayingCard;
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
            shuffleEnabled = !shuffleEnabled;
            if (shuffleEnabled) {
                if (playbackQueue.isEmpty()) playbackQueue.addAll(musicUris);
                playbackQueueOrder.clear(); playbackQueueOrder.addAll(playbackQueue);
                if (currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) {
                    String currentUri = musicUris.get(currentMusicIndex);
                    if (playbackQueue.contains(currentUri)) {
                        ArrayList<String> remaining = new ArrayList<>(playbackQueue);
                        remaining.remove(currentUri); Collections.shuffle(remaining);
                        playbackQueue.clear(); playbackQueue.add(currentUri); playbackQueue.addAll(remaining);
                    }
                }
            } else restoreSequentialQueueOrder();
            shuffleButton.setText(shuffleEnabled ? "⇄  ALEATÓRIO: ON" : "⇄  ALEATÓRIO: OFF");
            persistMusicCollections(); persistPlaybackSession();
        });
        repeatButton.setOnClickListener(v -> {
            repeatMode = (repeatMode + 1) % 3;
            if (musicPlayer != null) musicPlayer.setRepeatOne(repeatMode == 2);
            if (repeatMode == 2) {
                handler.removeCallbacks(crossfadeMonitor);
                cancelCrossfade();
            } else if (musicPlayer != null && musicPlayer.isPlaying()) {
                handler.removeCallbacks(crossfadeMonitor);
                handler.postDelayed(crossfadeMonitor, 250L);
            }
            repeatButton.setText(repeatMode == 0 ? "↻  REPETIR: OFF"
                : repeatMode == 1 ? "↻  REPETIR: FILA" : "↻  REPETIR: FAIXA");
            persistMusicCollections();
            persistPlaybackSession();
        });

        Button sortButton = button(musicSortLabel());
        playerLibraryScreen.addView(sortButton, new LinearLayout.LayoutParams(-1, dp(38)));
        sortButton.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle("Ordenar biblioteca")
            .setItems(new String[]{"Adição recente", "Título", "Artista", "Álbum"}, (dialog, which) -> {
                musicSortMode = new String[]{"added", "title", "artist", "album"}[which];
                getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                    .putString("music_sort_mode", musicSortMode).apply();
                sortButton.setText(musicSortLabel());
                renderMusicPlaylist();
            }).show());
        musicSearchInput = new EditText(this);
        musicSearchInput.setSingleLine(true);
        musicSearchInput.setTextSize(12);
        musicSearchInput.setHint("Pesquisar por música, artista ou álbum");
        musicSearchInput.setTextColor(Color.WHITE);
        musicSearchInput.setHintTextColor(Color.rgb(166, 157, 140));
        musicSearchInput.setPadding(dp(12), 0, dp(12), 0);
        musicSearchInput.setBackground(background(Color.rgb(21, 23, 25), Color.rgb(102, 82, 44), 10));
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
        int width = Math.max(dp(280), Math.min(screenWidth - dp(24), dp(520)));
        int availableHeight = getResources().getDisplayMetrics().heightPixels - dp(100);
        int height = Math.min(Math.max(dp(300), availableHeight), dp(620));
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
            panel.setAlpha(0f);
            panel.setTranslationY(dp(12));
            panel.animate().alpha(1f).translationY(0f).setDuration(190L).start();
            startPlaybackProgressUpdates();
        } catch (Exception e) { panelOpen = false; panel = null; }
    }

    private void addPlayerModuleRow(LinearLayout parent, String[] icons, String[] labels, String[] modules) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, dp(94));
        rowParams.topMargin = dp(5);
        parent.addView(row, rowParams);
        for (int i = 0; i < labels.length; i++) {
            final String module = modules[i];
            final String label = labels[i];
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(dp(3), dp(5), dp(3), dp(5));
            tile.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.rgb(120, 94, 42)),
                background(Color.rgb(29, 27, 22), Color.rgb(104, 83, 45), 14), null));
            tile.setElevation(dp(2));
            tile.setClickable(true);
            tile.setFocusable(true);
            LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, -1, 1);
            tileParams.setMargins(dp(3), 0, dp(3), 0);
            row.addView(tile, tileParams);
            TextView icon = text(icons[i], 23, Color.rgb(214, 177, 92), true);
            icon.setGravity(Gravity.CENTER);
            tile.addView(icon, new LinearLayout.LayoutParams(-1, dp(38)));
            TextView title = text(label, 9, Color.WHITE, true);
            title.setMaxLines(2);
            title.setGravity(Gravity.CENTER);
            tile.addView(title, new LinearLayout.LayoutParams(-1, dp(28)));
            tile.setOnClickListener(v -> { if ("queue".equals(module)) showPlaybackQueueDialog(); else openPlayerModule(module, label); });
        }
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
        if ("statistics".equals(module)) {
            buildStatisticsModule();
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
        Button back = button("‹  Voltar à central");
        playerModuleScreen.addView(back, new LinearLayout.LayoutParams(-1, dp(42)));
        back.setOnClickListener(v -> showPlayerHome());
        TextView heading = text(label.toUpperCase(), 16, Color.rgb(214, 177, 92), true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, dp(42));
        headingParams.topMargin = dp(12);
        playerModuleScreen.addView(heading, headingParams);
        TextView status = text("Módulo não reconhecido. Volte à central e selecione uma função disponível.",
            12, Color.rgb(180, 171, 151), false);
        status.setPadding(dp(10), dp(12), dp(10), dp(12));
        status.setBackground(background(Color.rgb(21, 23, 25), Color.rgb(102, 82, 44), 12));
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
        mediaImports.execute(() -> {
            int imported = 0;
            int importedLrc = 0;
            String failure = null;
            ArrayList<String> importedUris = new ArrayList<>();
            HashMap<String, JSONObject> importedMetadata = new HashMap<>();
            HashMap<String, String> importedLyrics = new HashMap<>();
            for (String raw : incoming) {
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
                        for (String candidateUri : new ArrayList<>(musicUris)) {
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
            handler.post(() -> {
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
                persistMusicPlaylist();
                if (panelOpen) renderMusicPlaylist();
                String message = count > 0
                    ? count + " música(s) copiadas para a biblioteca privada do SOUNDIFY."
                    : "Nenhuma música foi importada.";
                if (lrcCount > 0) message += " " + lrcCount + " arquivo(s) LRC associado(s) automaticamente.";
                if (error != null) message += " Erro: " + error;
                updateMusicControls(message);
                if (count > 0 || lrcCount > 0) Toast.makeText(this,
                    count + " música(s) e " + lrcCount + " letra(s) LRC importadas.", Toast.LENGTH_LONG).show();
                if (count > 0) scanExistingTracksForEmbeddedLyrics();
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
            JSONArray savedQueueOrder = new JSONArray(prefs.getString("playback_queue_order", "[]"));
            for (int i = 0; i < savedQueueOrder.length(); i++) {
                String item = savedQueueOrder.optString(i, "");
                if (item.startsWith("file://") && !playbackQueueOrder.contains(item)) playbackQueueOrder.add(item);
            }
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
            .putString("playback_queue", new JSONArray(playbackQueue).toString())
            .putString("playback_queue_order", new JSONArray(playbackQueueOrder).toString()).commit();
        if (committedState && !serviceDestroyed) {
            try {
                journalExecutor.execute(() -> {
                    try { MusicStateJournal.save(this, statePreferences); }
                    catch (Exception error) { android.util.Log.e("SOUNDIFY_VAULT", "Falha ao atualizar diário local", error); }
                });
            } catch (RuntimeException error) {
                android.util.Log.e("SOUNDIFY_VAULT", "Diário local indisponível; preferências principais já foram gravadas.", error);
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
                int restored = 0;
                for (String uri : recovered.keySet()) {
                    if (!musicUris.contains(uri)) {
                        musicUris.add(uri);
                        musicMetadata.put(uri, recovered.get(uri));
                        restored++;
                    }
                }
                if (restored > 0) {
                    persistMusicPlaylist();
                    setMusicStatus(restored + " música(s) recuperada(s) após uma interrupção.");
                    if (panelOpen) renderMusicPlaylist();
                    scanExistingTracksForEmbeddedLyrics();
                }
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
                persistMusicPlaylist();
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
        AlertDialog serviceDialog1 = new AlertDialog.Builder(this)
            .setTitle("Editar informações da música")
            .setView(fields)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar", (dialog, which) -> {
                try {
                    current.put("title", title.getText().toString().trim());
                    current.put("artist", artist.getText().toString().trim());
                    current.put("album", album.getText().toString().trim());
                    musicMetadata.put(uri, current);
                    lyricLookupChecked.remove(uri);
                    persistMusicPlaylist();
                    renderMusicPlaylist();
                    scanExistingTracksForEmbeddedLyrics();
                } catch (Exception ignored) {
                    setMusicStatus("Não foi possível salvar os metadados.");
                }
            }).create();
            showServiceDialog(serviceDialog1);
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
            String artist = metadata.optString("artist", "");
            String duration = formatTrackDuration(metadata.optString("duration", ""));
            String subtitle = artist.isEmpty() ? duration : artist + (duration.isEmpty() ? "" : "  •  " + duration);
            String label = (index == currentMusicIndex ? "♫  " : "♪  ") + trackTitle(uri);
            if (!subtitle.isEmpty()) label += "\n" + subtitle;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(7), dp(4), dp(8), dp(4));
            item.setBackground(background(Color.rgb(21, 23, 25), Color.rgb(102, 82, 44), 10));
            ImageView cover = new ImageView(this);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            LinearLayout.LayoutParams coverParams = new LinearLayout.LayoutParams(dp(44), dp(44));
            coverParams.rightMargin = dp(9);
            String coverPath = metadata.optString("coverPath", "");
            if (!coverPath.isEmpty()) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 4;
                android.graphics.Bitmap bitmap = BitmapFactory.decodeFile(coverPath, options);
                if (bitmap != null) cover.setImageBitmap(bitmap);
            }
            if (cover.getDrawable() == null) {
                cover.setImageResource(android.R.drawable.ic_media_play);
                cover.setBackgroundColor(Color.rgb(29, 27, 22));
            }
            item.addView(cover, coverParams);
            TextView itemText = text(label, 12, index == currentMusicIndex ? Color.rgb(214, 177, 92) : Color.WHITE, index == currentMusicIndex);
            itemText.setGravity(Gravity.CENTER_VERTICAL);
            itemText.setMaxLines(2);
            item.addView(itemText, new LinearLayout.LayoutParams(0, -1, 1));
            LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(-1, dp(58));
            itemParams.bottomMargin = dp(6);
            playlistContainer.addView(item, itemParams);
            item.setOnClickListener(v -> {
                playbackQueue.clear();
                playbackQueue.addAll(musicUris);
                playMusic(index);
            });
            item.setOnLongClickListener(v -> {
                showTrackOptions(index);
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

    /** Shows dialogs owned by this overlay Service using a window type accepted by Android. */
    private void showServiceDialog(AlertDialog dialog) {
        if (dialog == null) return;
        try {
            android.view.Window window = dialog.getWindow();
            if (window == null) return;
            window.setType(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE);
            dialog.show();
        } catch (WindowManager.BadTokenException | IllegalStateException error) {
            setMusicStatus("Não foi possível abrir as opções desta música. Tente novamente.");
        } catch (RuntimeException error) {
            setMusicStatus("O menu não pôde ser aberto com segurança.");
        }
    }

    private void showTrackOptions(int index) {
        if (index < 0 || index >= musicUris.size()) return;
        try {
            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(trackTitle(musicUris.get(index)))
                .setItems(new String[]{"Editar informações", "Selecionar capa pela galeria",
                    "Adicionar/remover dos favoritos", "Adicionar a uma playlist", "Mover para a lixeira"}, (menu, choice) -> {
                    if (index < 0 || index >= musicUris.size()) return;
                    String uri = musicUris.get(index);
                    if (choice == 0) showEditMusicMetadata(index);
                    else if (choice == 1) requestMusicCover(uri);
                    else if (choice == 2) toggleFavorite(uri);
                    else if (choice == 3) showAddTrackToPlaylist(uri);
                    else if (choice == 4) moveTrackToTrash(index);
                }).create();
            showServiceDialog(dialog);
        } catch (RuntimeException error) {
            setMusicStatus("Não foi possível abrir as opções desta música.");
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
        try {
            String oldUri = musicUris.get(index);
            File source = fileFromMusicUri(oldUri);
            File trashDirectory = new File(getFilesDir(), "music-trash");
            File destination = source == null ? null : uniqueMusicDestination(trashDirectory, source.getName());
            if (!moveFileSafely(source, destination)) {
                setMusicStatus("Não foi possível mover a música para a lixeira. O arquivo foi mantido na biblioteca.");
                return;
            }
            boolean removedCurrentTrack = currentMusicIndex == index;
            if (removedCurrentTrack) {
                stopMusicPlayerOnly();
                getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                    .remove("session_uri").remove("session_position").remove("session_playing")
                    .remove("session_queue").apply();
            }
            String newUri = Uri.fromFile(destination).toString();
            musicUris.remove(index);
            musicTrashUris.add(newUri);
            // Mantém o histórico ligado ao arquivo mesmo enquanto ele está na lixeira.
            for (JSONObject historyEntry : playbackHistory) {
                if (oldUri.equals(historyEntry.optString("uri", ""))) {
                    try { historyEntry.put("uri", newUri); } catch (Exception ignored) { }
                }
            }
            favoriteMusicUris.remove(oldUri);
            for (ArrayList<String> tracks : musicPlaylists.values()) tracks.remove(oldUri);
            playbackQueue.remove(oldUri);
            String savedLyrics = trackLyrics.remove(oldUri);
            if (savedLyrics != null) trackLyrics.put(newUri, savedLyrics);
            JSONObject metadata = musicMetadata.remove(oldUri);
            if (metadata != null) musicMetadata.put(newUri, metadata);
            if (currentMusicIndex > index) currentMusicIndex--;
            else if (currentMusicIndex == index) currentMusicIndex = -1;
            persistMusicPlaylist();
            renderMusicPlaylist();
            updateMusicControls("Música movida para a lixeira. Você pode restaurá-la depois.");
            updateForegroundMusicNotification();
        } catch (RuntimeException error) {
            setMusicStatus("A lixeira não conseguiu mover essa música. A biblioteca foi preservada.");
        }
    }

    private void showMusicTrash() {
        try {
            ArrayList<String> snapshot = new ArrayList<>(musicTrashUris);
            if (snapshot.isEmpty()) {
                AlertDialog serviceDialog1 = new AlertDialog.Builder(this).setTitle("Lixeira").setMessage("A lixeira está vazia.")
                    .setPositiveButton("Fechar", null).create();
            showServiceDialog(serviceDialog1);
                return;
            }
            String[] labels = new String[snapshot.size()];
            for (int i = 0; i < snapshot.size(); i++) {
                String uri = snapshot.get(i);
                String title = metadataFor(uri).optString("title", "");
                if (title == null || title.trim().isEmpty()) title = musicDisplayName(uri);
                labels[i] = title + "  •  Restaurar ou excluir";
            }
            AlertDialog serviceDialog2 = new AlertDialog.Builder(this).setTitle("Lixeira do SOUNDIFY")
                .setItems(labels, (dialog, index) -> {
                    if (index >= 0 && index < snapshot.size()) showTrashItemActions(snapshot.get(index));
                }).setNegativeButton("Fechar", null).create();
            showServiceDialog(serviceDialog2);
        } catch (RuntimeException error) {
            setMusicStatus("Não foi possível abrir a lixeira. Tente novamente.");
        }
    }

    private void showTrashItemActions(String uri) {
        if (uri == null || !musicTrashUris.contains(uri)) return;
        try {
            AlertDialog serviceDialog1 = new AlertDialog.Builder(this)
                .setTitle("Item da lixeira")
                .setItems(new String[]{"Restaurar para a biblioteca", "Excluir permanentemente"}, (dialog, choice) -> {
                    if (!musicTrashUris.contains(uri)) return;
                    if (choice == 0) restoreTrashItem(uri);
                    else confirmPermanentDelete(uri);
                }).create();
            showServiceDialog(serviceDialog1);
        } catch (RuntimeException error) {
            setMusicStatus("Não foi possível abrir as ações deste item.");
        }
    }

    private String restoreTrashItem(String uri) {
        int index = musicTrashUris.indexOf(uri);
        if (index < 0) return null;
        try {
            File source = fileFromMusicUri(uri);
            File library = new File(getFilesDir(), "music-library");
            File destination = source == null ? null : uniqueMusicDestination(library, source.getName());
            if (!moveFileSafely(source, destination)) {
                setMusicStatus("Não foi possível restaurar o arquivo. Ele continua na lixeira.");
                return null;
            }
            String newUri = Uri.fromFile(destination).toString();
            musicTrashUris.remove(uri);
            musicUris.add(newUri);
            for (ArrayList<String> tracks : musicPlaylists.values()) {
                for (int i = 0; i < tracks.size(); i++) if (uri.equals(tracks.get(i))) tracks.set(i, newUri);
            }
            if (favoriteMusicUris.remove(uri)) favoriteMusicUris.add(newUri);
            String savedLyrics = trackLyrics.remove(uri);
            if (savedLyrics != null) trackLyrics.put(newUri, savedLyrics);
            JSONObject metadata = musicMetadata.remove(uri);
            if (metadata != null) musicMetadata.put(newUri, metadata);
            for (JSONObject historyEntry : playbackHistory) {
                if (uri.equals(historyEntry.optString("uri", ""))) {
                    try { historyEntry.put("uri", newUri); } catch (Exception ignored) { }
                }
            }
            persistMusicPlaylist();
            renderMusicPlaylist();
            setMusicStatus("Música restaurada para a biblioteca.");
            return newUri;
        } catch (RuntimeException error) {
            setMusicStatus("Não foi possível restaurar esse item. Ele continua na lixeira.");
            return null;
        }
    }

    private void confirmPermanentDelete(String uri) {
        if (uri == null || !musicTrashUris.contains(uri)) return;
        try {
            AlertDialog serviceDialog1 = new AlertDialog.Builder(this)
                .setTitle("Excluir permanentemente?")
                .setMessage("O arquivo será apagado do armazenamento privado do SOUNDIFY e não poderá ser restaurado.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir", (dialog, which) -> deleteTrashItem(uri)).create();
            showServiceDialog(serviceDialog1);
        } catch (RuntimeException error) {
            setMusicStatus("Não foi possível confirmar a exclusão.");
        }
    }

    private void deleteTrashItem(String uri) {
        if (uri == null || !musicTrashUris.contains(uri)) return;
        try {
            File file = fileFromMusicUri(uri);
            if (file == null || !file.isFile() || !file.delete()) {
                setMusicStatus("Não foi possível excluir o arquivo. Ele permanece na lixeira.");
                return;
            }
            JSONObject metadata = musicMetadata.remove(uri);
            if (metadata != null) {
                String coverPath = metadata.optString("coverPath", "");
                if (!coverPath.isEmpty()) {
                    File cover = new File(coverPath);
                    if (cover.isFile()) cover.delete();
                }
            }
            musicTrashUris.remove(uri);
            favoriteMusicUris.remove(uri);
            trackLyrics.remove(uri);
            for (ArrayList<String> tracks : musicPlaylists.values()) tracks.remove(uri);
            persistMusicPlaylist();
            setMusicStatus("Arquivo excluído permanentemente.");
        } catch (RuntimeException error) {
            setMusicStatus("Ocorreu um erro ao excluir. O item foi mantido na lixeira sempre que possível.");
        }
    }

    private void showPlaylistsDialog() {
        try {
            ArrayList<String> names = new ArrayList<>();
            for (String name : new ArrayList<>(musicPlaylists.keySet())) {
                if (name != null && !name.trim().isEmpty()) names.add(name);
            }
            Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
            ArrayList<String> options = new ArrayList<>(names);
            options.add("＋ Criar coleção");
            AlertDialog serviceDialog1 = new AlertDialog.Builder(this)
                .setTitle(names.isEmpty() ? "Coleções" : "Suas coleções")
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    if (which < 0 || which >= options.size()) return;
                    if (which == names.size()) {
                        createMusicPlaylist();
                    } else {
                        String selectedName = names.get(which);
                        if (musicPlaylists.containsKey(selectedName)) showPlaylistActions(selectedName);
                        else setMusicStatus("Essa playlist foi alterada. Atualize a lista e tente novamente.");
                    }
                }).setNegativeButton("Fechar", null).create();
            showServiceDialog(serviceDialog1);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_PLAYLIST", "Falha ao abrir playlists.", error);
            setMusicStatus("Não foi possível abrir as playlists. Suas músicas foram preservadas.");
        }
    }

    private void createMusicPlaylist() {
        if (musicPlaylists.size() >= 100) {
            setMusicStatus("Limite de 100 playlists atingido.");
            return;
        }
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setMaxLines(1);
        input.setHint("Nome da playlist");
        input.setFilters(new android.text.InputFilter[]{
            new android.text.InputFilter.LengthFilter(40)
        });
        try {
            AlertDialog serviceDialog1 = new AlertDialog.Builder(this).setTitle("Criar coleção").setView(input)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Criar", (dialog, which) -> {
                    try {
                        String name = input.getText() == null ? "" : input.getText().toString().trim();
                        if (name.isEmpty()) {
                            setMusicStatus("Digite um nome para a playlist.");
                            return;
                        }
                        for (String existing : musicPlaylists.keySet()) {
                            if (existing != null && existing.equalsIgnoreCase(name)) {
                                setMusicStatus("Já existe uma playlist com esse nome.");
                                return;
                            }
                        }
                        musicPlaylists.put(name, new ArrayList<>());
                        if (!persistMusicCollections()) {
                            musicPlaylists.remove(name);
                            setMusicStatus("Não foi possível salvar a playlist. Nenhuma alteração foi mantida.");
                            return;
                        }
                        setMusicStatus("Playlist criada: " + name);
                        if (playerModuleScreen != null
                                && playerModuleScreen.getVisibility() == View.VISIBLE) {
                            buildPlaylistsModule();
                        } else if (panelOpen && playerLibraryScreen != null
                                && playerLibraryScreen.getVisibility() == View.VISIBLE) {
                            // Não empilha um segundo diálogo sobre o seletor de criação.
                            renderMusicPlaylist();
                        }
                    } catch (RuntimeException error) {
                        android.util.Log.e("SOUNDIFY_PLAYLIST", "Falha ao criar playlist.", error);
                        setMusicStatus("Não foi possível criar a playlist. Seus dados anteriores foram preservados.");
                    }
                }).create();
            showServiceDialog(serviceDialog1);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_PLAYLIST", "Não foi possível abrir o formulário de playlist.", error);
            setMusicStatus("O formulário de playlist não pôde ser aberto nesta janela.");
        }
    }

    private void showPlaylistActions(String name) {
        if (name == null || !musicPlaylists.containsKey(name)) {
            setMusicStatus("Playlist não encontrada.");
            return;
        }
        try {
            AlertDialog serviceDialog1 = new AlertDialog.Builder(this).setTitle(name)
                .setItems(new String[]{"Reproduzir coleção", "Ver músicas", "Selecionar músicas",
                    "Renomear coleção", "Excluir coleção"}, (dialog, which) -> {
                    if (!musicPlaylists.containsKey(name)) {
                        setMusicStatus("Essa playlist não está mais disponível.");
                        return;
                    }
                    if (which == 0) playMusicPlaylist(name);
                    else if (which == 1) showPlaylistTracks(name);
                    else if (which == 2) showPlaylistTrackPicker(name);
                    else if (which == 3) renameMusicPlaylist(name);
                    else if (which == 4) confirmDeleteMusicPlaylist(name);
                }).create();
            showServiceDialog(serviceDialog1);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_PLAYLIST", "Falha ao abrir ações da playlist.", error);
            setMusicStatus("Não foi possível abrir esta playlist.");
        }
    }

    private void showPlaylistTracks(String name) {
        ArrayList<String> storedTracks = musicPlaylists.get(name);
        if (storedTracks == null) {
            setMusicStatus("Playlist não encontrada.");
            return;
        }
        ArrayList<String> tracks = new ArrayList<>();
        ArrayList<String> labels = new ArrayList<>();
        for (String uri : new ArrayList<>(storedTracks)) {
            if (uri == null || !musicUris.contains(uri)) continue;
            tracks.add(uri);
            labels.add(trackTitle(uri));
        }
        if (tracks.isEmpty()) {
            new AlertDialog.Builder(this).setTitle(name)
                .setMessage("Esta playlist ainda não tem músicas disponíveis.")
                .setPositiveButton("OK", null).show();
            return;
        }
        String[] items = new String[tracks.size()];
        for (int i = 0; i < tracks.size(); i++) items[i] = (i + 1) + ". " + labels.get(i);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(name + " • " + tracks.size() + " músicas")
            .setItems(items, (d, which) -> {
                if (which < 0 || which >= tracks.size()) return;
                playbackQueue.clear();
                playbackQueue.addAll(tracks);
                playbackQueueOrder.clear();
                playbackQueueOrder.addAll(tracks);
                String selectedUri = tracks.get(which);
                int libraryIndex = musicUris.indexOf(selectedUri);
                if (libraryIndex >= 0) {
                    setMusicStatus("Playlist: " + name);
                    playMusic(libraryIndex);
                }
            })
            .setNegativeButton("Fechar", null)
            .create();
        showServiceDialog(dialog);
    }

    private void playMusicPlaylist(String name) {
        ArrayList<String> tracks = musicPlaylists.get(name);
        if (tracks == null) return;
        playbackQueue.clear();
        for (String uri : tracks) if (musicUris.contains(uri)) playbackQueue.add(uri);
        playbackQueueOrder.clear(); playbackQueueOrder.addAll(playbackQueue);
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
        ArrayList<String> trackSnapshot = new ArrayList<>(musicUris);
        ArrayList<Integer> indices = new ArrayList<>();
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<String> existingTracks = musicPlaylists.get(name);
        if (existingTracks == null) {
            setMusicStatus("Playlist não encontrada.");
            return;
        }
        ArrayList<String> existingSnapshot = new ArrayList<>(existingTracks);
        for (int i = 0; i < trackSnapshot.size(); i++) {
            indices.add(i);
            String uri = trackSnapshot.get(i);
            labels.add(trackTitle(uri) + (existingSnapshot.contains(uri) ? "  ✓" : ""));
        }
        if (labels.isEmpty()) {
            setMusicStatus("Adicione músicas à biblioteca primeiro.");
            return;
        }
        boolean[] selected = new boolean[indices.size()];
        ArrayList<Integer> chosen = new ArrayList<>();
        for (int i = 0; i < indices.size(); i++) {
            if (existingSnapshot.contains(trackSnapshot.get(i))) {
                selected[i] = true;
                chosen.add(i);
            }
        }
        AlertDialog serviceDialog1 = new AlertDialog.Builder(this).setTitle("Faixas da coleção: " + name)
            .setMultiChoiceItems(labels.toArray(new String[0]), selected, (dialog, which, checked) -> {
                if (checked && !chosen.contains(which)) chosen.add(which);
                else if (!checked) chosen.remove(Integer.valueOf(which));
            }).setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar", (dialog, which) -> {
                ArrayList<String> tracks = musicPlaylists.get(name);
                if (tracks == null) {
                    setMusicStatus("A playlist foi removida antes de salvar.");
                    return;
                }
                ArrayList<String> previousTracks = new ArrayList<>(tracks);
                tracks.clear();
                for (int selectedIndex : chosen) {
                    if (selectedIndex >= 0 && selectedIndex < indices.size()) {
                        int trackIndex = indices.get(selectedIndex);
                        if (trackIndex >= 0 && trackIndex < trackSnapshot.size()) {
                            tracks.add(trackSnapshot.get(trackIndex));
                        }
                    }
                }
                if (!persistMusicCollections()) {
                    tracks.clear();
                    tracks.addAll(previousTracks);
                    setMusicStatus("Não foi possível salvar as músicas da coleção. A lista anterior foi restaurada.");
                    return;
                }
                setMusicStatus("Playlist atualizada: " + name);
            }).create();
            showServiceDialog(serviceDialog1);
    }

    private void showAddTrackToPlaylist(String uri) {
        if (uri == null || !musicUris.contains(uri)) { setMusicStatus("Esta música não está mais disponível."); return; }
        if (musicPlaylists.isEmpty()) {
            createMusicPlaylist();
            return;
        }
        ArrayList<String> names = new ArrayList<>(musicPlaylists.keySet());
        AlertDialog serviceDialog1 = new AlertDialog.Builder(this).setTitle("Adicionar a uma coleção")
            .setItems(names.toArray(new String[0]), (dialog, which) -> {
                ArrayList<String> tracks = musicPlaylists.get(names.get(which));
                if (tracks == null) { setMusicStatus("A coleção selecionada não existe mais."); return; }
                boolean alreadyPresent = tracks.contains(uri);
                if (!alreadyPresent) tracks.add(uri);
                if (!persistMusicCollections()) { if (!alreadyPresent) tracks.remove(uri); setMusicStatus("Não foi possível salvar a alteração."); return; }
                setMusicStatus("Adicionada a " + names.get(which));
            }).create();
            showServiceDialog(serviceDialog1);
    }

    private void renameMusicPlaylist(String oldName) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(oldName);
        AlertDialog serviceDialog1 = new AlertDialog.Builder(this).setTitle("Renomear coleção").setView(input)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar", (dialog, which) -> {
                String newName = input.getText().toString().trim();
                if (newName.isEmpty()) {
                    setMusicStatus("Digite um nome para a coleção.");
                    return;
                }
                for (String existing : musicPlaylists.keySet()) {
                    if (!existing.equals(oldName) && existing.equalsIgnoreCase(newName)) {
                        setMusicStatus("Já existe uma coleção com esse nome.");
                        return;
                    }
                }
                ArrayList<String> tracks = musicPlaylists.get(oldName);
                if (tracks == null) {
                    setMusicStatus("A coleção não está mais disponível.");
                    return;
                }
                musicPlaylists.remove(oldName);
                musicPlaylists.put(newName, tracks);
                if (!persistMusicCollections()) {
                    musicPlaylists.remove(newName);
                    musicPlaylists.put(oldName, tracks);
                    setMusicStatus("Não foi possível renomear. O nome anterior foi restaurado.");
                    return;
                }
                setMusicStatus("Coleção renomeada: " + newName);
                if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE)
                    buildPlaylistsModule();
            }).create();
            showServiceDialog(serviceDialog1);
    }

    private void confirmDeleteMusicPlaylist(String name) {
        AlertDialog serviceDialog1 = new AlertDialog.Builder(this).setTitle("Excluir coleção?")
            .setMessage("As músicas originais continuarão na biblioteca.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Excluir", (dialog, which) -> {
                ArrayList<String> removed = musicPlaylists.remove(name);
                if (removed == null) {
                    setMusicStatus("A coleção não está mais disponível.");
                    return;
                }
                if (!persistMusicCollections()) {
                    musicPlaylists.put(name, removed);
                    setMusicStatus("Não foi possível excluir. A coleção foi restaurada.");
                    return;
                }
                setMusicStatus("Coleção excluída.");
                if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE)
                    buildPlaylistsModule();
            }).create();
            showServiceDialog(serviceDialog1);
    }

    private void toggleFavorite(String uri) {
        boolean wasFavorite = favoriteMusicUris.contains(uri);
        if (wasFavorite) favoriteMusicUris.remove(uri);
        else favoriteMusicUris.add(uri);
        if (!persistMusicCollections()) {
            if (wasFavorite) favoriteMusicUris.add(uri);
            else favoriteMusicUris.remove(uri);
            setMusicStatus("Não foi possível salvar os favoritos. A lista anterior foi restaurada.");
            return;
        }
        setMusicStatus(wasFavorite ? "Removida das favoritas." : "Adicionada às favoritas.");
        renderMusicPlaylist();
    }

    private void playFavorites() {
        playbackQueue.clear();
        for (String uri : favoriteMusicUris) if (musicUris.contains(uri)) playbackQueue.add(uri);
        playbackQueueOrder.clear(); playbackQueueOrder.addAll(playbackQueue);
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
            applyEqualizerToneControls();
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

    private void saveEqualizerBand(short band, short level) {
        if (musicEqualizer == null) return;
        try {
            SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
            int bass = prefs.getInt("equalizer_bass", 0);
            int treble = prefs.getInt("equalizer_treble", 0);
            int hz = musicEqualizer.getCenterFreq(band) / 1000;
            int toneOffset = hz <= 250 ? Math.round(bass * 6f)
                : hz >= 4000 ? Math.round(treble * 6f) : 0;
            short baseline = (short)Math.max(musicEqualizer.getBandLevelRange()[0],
                Math.min(musicEqualizer.getBandLevelRange()[1], level - toneOffset));
            JSONObject levels = new JSONObject(prefs.getString("equalizer_levels", "{}"));
            levels.put(String.valueOf(band), baseline);
            prefs.edit().putString("equalizer_levels", levels.toString()).apply();
            applyEqualizerToneControls();
        } catch (Exception ignored) { }
    }

    private void applyEqualizerToneControls() {
        if (musicEqualizer == null) return;
        try {
            SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
            int bass = Math.max(-100, Math.min(100, prefs.getInt("equalizer_bass", 0)));
            int treble = Math.max(-100, Math.min(100, prefs.getInt("equalizer_treble", 0)));
            JSONObject base = new JSONObject(prefs.getString("equalizer_levels", "{}"));
            short[] range = musicEqualizer.getBandLevelRange();
            short count = musicEqualizer.getNumberOfBands();
            for (short band = 0; band < count; band++) {
                int hz = musicEqualizer.getCenterFreq(band) / 1000;
                int offset = hz <= 250 ? Math.round(bass * 6f)
                    : hz >= 4000 ? Math.round(treble * 6f) : 0;
                int baseline = base.optInt(String.valueOf(band), 0);
                short effective = (short)Math.max(range[0], Math.min(range[1], baseline + offset));
                musicEqualizer.setBandLevel(band, effective);
            }
        } catch (Exception error) {
            setMusicStatus("Não foi possível aplicar os ajustes de graves e agudos.");
        }
    }

    private void setEqualizerTone(String key, int value) {
        int safe = Math.max(-100, Math.min(100, value));
        getSharedPreferences("soundify_music", MODE_PRIVATE).edit().putInt(key, safe).apply();
        applyEqualizerToneControls();
        if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE)
            buildEqualizerModule();
    }

    private void showEqualizerPresetDialog() {
        final String[] profiles = {"Flat", "Graves", "Vocal", "Agudos", "Clássico"};
        try {
            AlertDialog serviceDialog1 = new AlertDialog.Builder(this)
                .setTitle("Perfis de equalização")
                .setItems(profiles, (dialog, which) -> {
                    if (which < 0 || which >= profiles.length) return;
                    // O diálogo precisa terminar de fechar antes de reconstruir a tela do módulo.
                    handler.post(() -> applyEqualizerPreset(profiles[which]));
                })
                .setNegativeButton("Cancelar", null)
                .create();
            showServiceDialog(serviceDialog1);
        } catch (RuntimeException error) {
            android.util.Log.e("SOUNDIFY_EQ", "Falha ao abrir perfis de equalização.", error);
            setMusicStatus("Não foi possível abrir os perfis de equalização.");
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
        try {
            short[] range = musicEqualizer.getBandLevelRange();
            short bandCount = musicEqualizer.getNumberOfBands();
            if (range == null || range.length < 2 || bandCount <= 0 || range[1] < range[0]) {
                throw new IllegalStateException("Equalizador incompatível com este dispositivo.");
            }
            JSONObject saved = new JSONObject();
            for (short band = 0; band < bandCount; band++) {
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
                int requested = Math.round(db * 100f);
                short level = (short) Math.max(range[0], Math.min(range[1], requested));
                musicEqualizer.setBandLevel(band, level);
                saved.put(String.valueOf(band), level);
            }
            prefs.edit().putString("equalizer_levels", saved.toString())
                .putString("equalizer_preset", preset).apply();
            applyEqualizerToneControls();
            setMusicStatus("Equalização aplicada: " + preset + ".");
            if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE) {
                handler.post(() -> {
                    if (playerModuleScreen != null && playerModuleScreen.getVisibility() == View.VISIBLE) {
                        try { buildEqualizerModule(); }
                        catch (RuntimeException uiError) {
                            android.util.Log.e("SOUNDIFY_EQ", "Falha ao atualizar tela do equalizador.", uiError);
                            setMusicStatus("Perfil aplicado, mas a tela do equalizador não pôde ser atualizada.");
                        }
                    }
                });
            }
        } catch (Exception error) {
            setMusicStatus("O dispositivo não conseguiu aplicar esse perfil. Tente outro perfil.");
        }
    }

    private void buildEqualizerModule() {
        playerModuleScreen.removeAllViews();
        Button back = button("‹  Voltar à central");
        playerModuleScreen.addView(back, new LinearLayout.LayoutParams(-1, dp(42)));
        back.setOnClickListener(v -> showPlayerHome());
        TextView heading = text("EQUALIZADOR DE ÁUDIO", 15, Color.rgb(214, 177, 92), true);
        playerModuleScreen.addView(heading, new LinearLayout.LayoutParams(-1, dp(42)));
        if (musicEqualizer == null) {
            TextView unavailable = text("Inicie uma música para ativar o equalizador real do Android. A quantidade de bandas depende do aparelho.", 12,
                Color.rgb(180, 171, 151), false);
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
                12, Color.rgb(180, 171, 151), false);
            playerModuleScreen.addView(error);
            return;
        }
        TextView info = text("Processamento aplicado à sessão de áudio atual • " + bandCount + " bandas disponíveis no dispositivo",
            10, Color.rgb(166, 157, 140), false);
        playerModuleScreen.addView(info);
        SharedPreferences equalizerPrefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        TextView toneHeading = text("AJUSTE DE GRAVES E AGUDOS", 12, Color.WHITE, true);
        playerModuleScreen.addView(toneHeading, new LinearLayout.LayoutParams(-1, dp(30)));
        addEqualizerToneSlider("Graves", "equalizer_bass",
            equalizerPrefs.getInt("equalizer_bass", 0));
        addEqualizerToneSlider("Agudos", "equalizer_treble",
            equalizerPrefs.getInt("equalizer_treble", 0));
        Button resetTones = button("Zerar graves e agudos");
        playerModuleScreen.addView(resetTones, new LinearLayout.LayoutParams(-1, dp(38)));
        resetTones.setOnClickListener(v -> {
            equalizerPrefs.edit().putInt("equalizer_bass", 0).putInt("equalizer_treble", 0).apply();
            applyEqualizerToneControls();
            buildEqualizerModule();
        });
        Button presets = button("Escolher perfil de equalização");
        LinearLayout.LayoutParams presetParams = new LinearLayout.LayoutParams(-1, dp(42));
        presetParams.topMargin = dp(8);
        playerModuleScreen.addView(presets, presetParams);
        presets.setOnClickListener(v -> showEqualizerPresetDialog());
        for (short band = 0; band < bandCount; band++) {
            final short bandIndex = band;
            int frequencyHz = musicEqualizer.getCenterFreq(band) / 1000;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView frequency = text(frequencyHz >= 1000 ? (frequencyHz / 1000) + " kHz" : frequencyHz + " Hz",
                11, Color.WHITE, true);
            row.addView(frequency, new LinearLayout.LayoutParams(dp(58), dp(42)));
            SeekBar slider = new SeekBar(this);
            slider.setMax(range[1] - range[0]);
            slider.setProgress(musicEqualizer.getBandLevel(band) - range[0]);
            row.addView(slider, new LinearLayout.LayoutParams(0, dp(42), 1));
            TextView value = text(String.format(java.util.Locale.US, "%.1f dB",
                musicEqualizer.getBandLevel(band) / 100.0), 10, Color.rgb(214, 177, 92), true);
            row.addView(value, new LinearLayout.LayoutParams(dp(52), dp(42)));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!fromUser || musicEqualizer == null) return;
                    short level = (short) (progress + range[0]);
                    saveEqualizerBand(bandIndex, level);
                    value.setText(String.format(java.util.Locale.US, "%.1f dB", level / 100.0));
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) { }
                @Override public void onStopTrackingTouch(SeekBar seekBar) { }
            });
            playerModuleScreen.addView(row);
        }
    }

    private void addEqualizerToneSlider(String label, String preferenceKey, int savedValue) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        TextView caption = text(label + ": " + (savedValue > 0 ? "+" : "") + savedValue + "%",
            11, Color.rgb(214, 177, 92), true);
        row.addView(caption, new LinearLayout.LayoutParams(-1, dp(22)));
        SeekBar control = new SeekBar(this);
        control.setMax(200);
        control.setProgress(Math.max(0, Math.min(200, savedValue + 100)));
        row.addView(control, new LinearLayout.LayoutParams(-1, dp(34)));
        control.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int value = progress - 100;
                caption.setText(label + ": " + (value > 0 ? "+" : "") + value + "%");
                getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                    .putInt(preferenceKey, value).apply();
                applyEqualizerToneControls();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        playerModuleScreen.addView(row);
    }

    private void buildLyricsModule() {
        Button back = button("‹  Voltar à central");
        playerModuleScreen.addView(back, new LinearLayout.LayoutParams(-1, dp(42)));
        back.setOnClickListener(v -> showPlayerHome());
        TextView heading = text("LETRAS DA MÚSICA", 15, Color.rgb(214, 177, 92), true);
        playerModuleScreen.addView(heading, new LinearLayout.LayoutParams(-1, dp(40)));
        currentLyricsUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        lastRenderedLyricsUri = null;
        lastRenderedLyricsText = null;
        lastRenderedLyricsLine = Integer.MIN_VALUE;
        EditText editor = new EditText(this);
        editor.setTextSize(12);
        editor.setTextColor(Color.WHITE);
        editor.setHintTextColor(Color.rgb(166, 157, 140));
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setMinLines(5);
        editor.setMaxLines(9);
        editor.setHint("[00:12.00] Primeira linha\n[00:17.50] Segunda linha\nOu letras sem marcação de tempo");
        editor.setText(currentLyricsUri == null || !trackLyrics.containsKey(currentLyricsUri) ? "" : trackLyrics.get(currentLyricsUri));
        playerModuleScreen.addView(editor, new LinearLayout.LayoutParams(-1, dp(150)));
        Button save = button("SALVAR LETRA");
        playerModuleScreen.addView(save, new LinearLayout.LayoutParams(-1, dp(42)));
        save.setOnClickListener(v -> {
            if (currentLyricsUri == null) {
                setMusicStatus("Selecione ou reproduza uma música antes de salvar a letra.");
                return;
            }
            trackLyrics.put(currentLyricsUri, editor.getText().toString());
            persistMusicCollections();
            renderLyricsAtCurrentPosition();
            setMusicStatus("Letra salva para esta música.");
        });
        lyricsScroll = new ScrollView(this);
        lyricsScroll.setVerticalScrollBarEnabled(false);
        lyricsDisplay = text("A letra sincronizada aparecerá aqui durante a reprodução.", 13,
            Color.WHITE, false);
        lyricsDisplay.setPadding(dp(10), dp(12), dp(10), dp(12));
        lyricsScroll.addView(lyricsDisplay);
        LinearLayout.LayoutParams lyricsParams = new LinearLayout.LayoutParams(-1, dp(150));
        lyricsParams.topMargin = dp(6);
        playerModuleScreen.addView(lyricsScroll, lyricsParams);
        renderLyricsAtCurrentPosition();
        startLyricsSynchronization();
        Button compactMode = button("♫  Usar letras compactas sobre o jogo");
        playerModuleScreen.addView(compactMode, new LinearLayout.LayoutParams(-1, dp(42)));
        compactMode.setOnClickListener(v -> showCompactLyricsOverlay());
        Button refreshLyrics = button("BUSCAR LETRAS AUTOMATICAMENTE");
        playerModuleScreen.addView(refreshLyrics, new LinearLayout.LayoutParams(-1, dp(42)));
        refreshLyrics.setOnClickListener(v -> {
            if (lyricsScanRunning) {
                setMusicStatus("A busca automática já está em andamento.");
                return;
            }
            for (String uri : new ArrayList<>(musicUris)) lyricLookupChecked.remove(uri);
            persistMusicPlaylist();
            scanExistingTracksForEmbeddedLyrics();
            setMusicStatus("Busca automática de letras iniciada para a biblioteca.");
        });
        playerModuleScreen.addView(text("O SOUNDIFY procura letras disponíveis para suas músicas e prioriza versões sincronizadas. A disponibilidade depende dos catálogos.", 11,
            Color.rgb(166, 157, 140), false));
    }

    private int findActiveLyricLine(String lyrics, String[] lines, long positionMs) {
        if (!lyrics.equals(cachedTimelineLyrics) || cachedLyricsTimeline == null) {
            cachedTimelineLyrics = lyrics;
            cachedLyricsTimeline = SynchronizedLyricsManager.parse(lyrics);
        }
        int line = cachedLyricsTimeline.findActiveLine(positionMs);
        return line >= 0 && line < lines.length ? line : -1;
    }

    private void renderLyricsAtCurrentPosition() {
        if (lyricsDisplay == null && compactLyricsText == null) return;
        String uri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : currentLyricsUri;
        String lyrics = uri == null ? "" : trackLyrics.containsKey(uri) ? trackLyrics.get(uri) : "";
        String[] lines = lyrics.split("\\r?\\n");
        if (lines.length == 0 || lyrics.trim().isEmpty()) {
            String emptyMessage = "Nenhuma letra encontrada ainda. A busca automática continuará quando houver metadados.";
            if (lyricsDisplay != null && !emptyMessage.contentEquals(lyricsDisplay.getText())) lyricsDisplay.setText(emptyMessage);
            if (compactLyricsText != null) compactLyricsText.setText(emptyMessage);
            if (compactLyricsScroll != null) compactLyricsScroll.post(() -> compactLyricsScroll.scrollTo(0, 0));
            lastRenderedLyricsUri = uri;
            lastRenderedLyricsText = "";
            lastRenderedLyricsLine = -1;
            return;
        }
        long position = 0L;
        try { if (musicPlayer != null) position = Math.max(0L, musicPlayer.getCurrentPosition()); }
        catch (Exception ignored) { }
        int activeLine = findActiveLyricLine(lyrics, lines, position);
        boolean trackChanged = !uri.equals(lastRenderedLyricsUri);
        boolean contentChanged = !lyrics.equals(lastRenderedLyricsText);
        boolean lineChanged = activeLine != lastRenderedLyricsLine;
        if (!trackChanged && !contentChanged && !lineChanged) return;

        SpannableStringBuilder styled = new SpannableStringBuilder();
        int activeLineStart = -1;
        boolean hasVisibleLine = false;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].matches("^\\s*\\[offset\\s*:\\s*[+-]?\\d+\\]\\s*$")) continue;
            int start = styled.length();
            String visible = lines[i].replaceFirst("^\\s*\\[\\d{1,3}:\\d{2}(?:[.,:]\\d{1,3})?\\]\\s*", "");
            if (i == activeLine) activeLineStart = start;
            if (hasVisibleLine) styled.append('\n');
            styled.append(visible);
            hasVisibleLine = true;
            if (i == activeLine) {
                // Mantém as linhas inativas neutras e destaca somente a linha
                // sincronizada atual em vermelho, sem alterar a timeline.
                styled.setSpan(new ForegroundColorSpan(Color.RED), start, styled.length(), 0);
            }
        }
        if (lyricsDisplay != null) lyricsDisplay.setText(styled);
        if (compactLyricsText != null) compactLyricsText.setText(styled);
        if (compactLyricsScroll != null && compactLyricsText != null
                && (trackChanged || contentChanged || lineChanged)) {
            final int targetOffset = activeLineStart;
            compactLyricsText.post(() -> {
                if (compactLyricsText == null || compactLyricsScroll == null) return;
                android.text.Layout textLayout = compactLyricsText.getLayout();
                if (textLayout == null) {
                    compactLyricsText.post(() -> scrollCompactLyricsToOffset(targetOffset));
                } else {
                    scrollCompactLyricsToOffset(targetOffset);
                }
            });
        }
        lastRenderedLyricsUri = uri;
        lastRenderedLyricsText = lyrics;
        lastRenderedLyricsLine = activeLine;
        if ((trackChanged || lineChanged) && activeLine >= 0 && lyricsScroll != null && lyricsDisplay != null) {
            final int lineToScroll = activeLine;
            lyricsScroll.post(() -> {
                if (lyricsDisplay != null && lyricsScroll != null) {
                    lyricsScroll.smoothScrollTo(0,
                        Math.max(0, lineToScroll * lyricsDisplay.getLineHeight()));
                }
            });
        }
    }

    private void scrollCompactLyricsToOffset(int textOffset) {
        if (compactLyricsText == null || compactLyricsScroll == null) return;
        if (textOffset < 0) {
            compactLyricsScroll.smoothScrollTo(0, 0);
            return;
        }
        android.text.Layout textLayout = compactLyricsText.getLayout();
        if (textLayout == null) return;
        int safeOffset = Math.min(textOffset, Math.max(0, compactLyricsText.length() - 1));
        int visualLine = textLayout.getLineForOffset(safeOffset);
        int targetY = textLayout.getLineTop(visualLine);
        compactLyricsScroll.smoothScrollTo(0, Math.max(0, targetY));
    }

    private boolean isLyricsSurfaceVisible() {
        if (compactLyricsOverlay != null && compactLyricsText != null) return true;
        return panelOpen && lyricsDisplay != null && lyricsDisplay.isShown();
    }

    private final Runnable lyricsSyncTask = new Runnable() {
        @Override public void run() {
            if (serviceDestroyed || musicPlayer == null || !musicPlayer.isPlaying()) return;
            if (!isLyricsSurfaceVisible()) return;
            renderLyricsAtCurrentPosition();
            // 4 atualizações por segundo são suficientes para acompanhar as letras.
            handler.postDelayed(this, 250L);
        }
    };

    private void startLyricsSynchronization() {
        handler.removeCallbacks(lyricsSyncTask);
        if (musicPlayer != null && musicPlayer.isPlaying() && isLyricsSurfaceVisible()) {
            handler.post(lyricsSyncTask);
        }
    }

    private void stopLyricsSynchronization() {
        handler.removeCallbacks(lyricsSyncTask);
    }

    private void setMusicStatus(String message) {
        if (musicStatus != null) musicStatus.setText(message);
    }

    private void updateMusicControls(String message) {
        updateMiniPlayerOverlay();
        if (message != null) setMusicStatus(message);
        if (musicPlayButton != null) {
            musicPlayButton.setText(musicPlayer != null && musicPlayer.isPlaying() ? "Ⅱ  Pausar" : "▶  Reproduzir");
        }
        if (currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) {
            updateCompactLyricsTitle(trackTitle(musicUris.get(currentMusicIndex)));
            updateDynamicThemeFromCurrentTrack(musicUris.get(currentMusicIndex));
        }
        if (nowPlayingTitle != null) {
            if (currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) {
                String uri = musicUris.get(currentMusicIndex);
                JSONObject metadata = metadataFor(uri);
                nowPlayingTitle.setText(trackTitle(uri));
                String artist = metadata.optString("artist", "").trim();
                String album = metadata.optString("album", "").trim();
                nowPlayingSubtitle.setText((artist.isEmpty() ? "Artista desconhecido" : artist)
                    + (album.isEmpty() ? "" : "  •  " + album)
                    + (musicPlayer != null && musicPlayer.isPlaying() ? "  •  Tocando" : "  •  Pausado"));
            } else {
                nowPlayingTitle.setText("Nenhuma faixa selecionada");
                nowPlayingSubtitle.setText("Deslize para trocar • Toque duas vezes para reproduzir");
            }
        }
        if (panelOpen && playerContent != null && playerContent.getVisibility() == View.VISIBLE) renderMusicPlaylist();
    }

    private void playMusic(int index) {
        if (index < 0 || index >= musicUris.size()) return;
        accountListeningTime();
        String selectedUri = musicUris.get(index);
        pendingResumePosition = 0L;
        resumeAfterPrepare = true;
        if (playbackQueue.isEmpty() || !playbackQueue.contains(selectedUri)) {
            playbackQueueOrder.clear(); playbackQueueOrder.addAll(musicUris);
            playbackQueue.clear(); playbackQueue.addAll(playbackQueueOrder);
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
            engine.setRepeatOne(repeatMode == 2);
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
                    if (repeatMode == 2) {
                        // Rewind the existing Media3 instance instead of destroying and
                        // recreating the player at STATE_ENDED. This keeps repeat-one
                        // reliable and preserves the active audio session/effects.
                        try {
                            musicPlayer.seekTo(0L);
                            musicPlayer.play();
                            startLyricsSynchronization();
                            updateMusicControls("Repetindo: " + trackTitle(selectedTrackUri));
                            updateForegroundMusicNotification();
                            persistPlaybackSession();
                        } catch (Exception error) {
                            setMusicStatus("Não foi possível repetir esta faixa: " + error.getMessage());
                        }
                    } else {
                        playNextMusic();
                    }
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
        accountListeningTime();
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

    private void restoreSequentialQueueOrder() {
        if (playbackQueue.isEmpty()) {
            playbackQueue.addAll(musicUris);
            playbackQueueOrder.clear(); playbackQueueOrder.addAll(playbackQueue);
            return;
        }
        if (!playbackQueueOrder.isEmpty()) {
            java.util.HashSet<String> active = new java.util.HashSet<>(playbackQueue);
            java.util.HashSet<String> saved = new java.util.HashSet<>(playbackQueueOrder);
            if (active.equals(saved)) {
                playbackQueue.clear(); playbackQueue.addAll(playbackQueueOrder);
                return;
            }
        }
        ArrayList<String> ordered = new ArrayList<>();
        for (String uri : musicUris) if (playbackQueue.contains(uri) && !ordered.contains(uri)) ordered.add(uri);
        for (String uri : playbackQueue) if (musicUris.contains(uri) && !ordered.contains(uri)) ordered.add(uri);
        playbackQueue.clear(); playbackQueue.addAll(ordered);
        playbackQueueOrder.clear(); playbackQueueOrder.addAll(ordered);
    }

    private int nextQueueTrackIndex() {
        if (playbackQueue.isEmpty()) playbackQueue.addAll(musicUris);
        if (!shuffleEnabled) restoreSequentialQueueOrder();
        String currentUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        return PlaybackQueueManager.nextLibraryIndex(playbackQueue, musicUris,
            currentUri, repeatMode == 1);
    }

    private void maybeStartCrossfade() {
        if (musicPlayer == null || audioDucked || repeatMode == 2) return;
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
        if (playbackQueue.isEmpty()) { setMusicStatus("Sua biblioteca está vazia."); return; }
        String currentUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        if (!shuffleEnabled) restoreSequentialQueueOrder();
        int nextIndex = PlaybackQueueManager.nextLibraryIndex(playbackQueue, musicUris,
            currentUri, repeatMode == 1);
        if (nextIndex >= 0) { playMusic(nextIndex); return; }
        if (repeatMode != 1) {
            stopMusicPlayerOnly();
            currentMusicIndex = -1;
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                .remove("session_uri").remove("session_position").remove("session_playing")
                .remove("session_queue").apply();
            updateMusicControls("Fim da fila de reprodução.");
            updateForegroundMusicNotification();
        }
    }

    private void playPreviousMusic() {
        if (playbackQueue.isEmpty()) playbackQueue.addAll(musicUris);
        if (playbackQueue.isEmpty()) { setMusicStatus("Sua biblioteca está vazia."); return; }
        String currentUri = currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
            ? musicUris.get(currentMusicIndex) : null;
        if (!shuffleEnabled) restoreSequentialQueueOrder();
        int previousIndex = PlaybackQueueManager.previousLibraryIndex(playbackQueue, musicUris,
            currentUri, repeatMode == 1);
        if (previousIndex >= 0) playMusic(previousIndex);
        else if (musicPlayer != null) {
            try { musicPlayer.seekTo(0L); updatePlaybackProgressNow(); }
            catch (Exception error) { setMusicStatus("Não foi possível voltar ao início da faixa."); }
        }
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
        updateMiniPlayerOverlay();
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
                handler.post(() -> {
                    JSONObject metadata = metadataFor(trackUri);
                    String oldPath = metadata.optString("coverPath", "");
                    try {
                        metadata.put("coverPath", savedTarget.getAbsolutePath());
                        musicMetadata.put(trackUri, metadata);
                        persistMusicPlaylist();
                        renderMusicPlaylist();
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
        SharedPreferences statsPrefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        try {
            JSONObject counts = new JSONObject(statsPrefs.getString("play_counts", "{}"));
            counts.put(uri, counts.optInt(uri, 0) + 1);
            statsPrefs.edit().putString("play_counts", counts.toString()).apply();
        } catch (Exception error) {
            android.util.Log.e("SOUNDIFY_STATS", "Não foi possível atualizar a contagem de reproduções.", error);
        }
        statsCurrentTrackUri = uri;
        lastListeningCheckpointElapsedMs = android.os.SystemClock.elapsedRealtime();
        persistMusicPlaylist();
    }

    private void accountListeningTime() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (lastListeningCheckpointElapsedMs <= 0L) {
            lastListeningCheckpointElapsedMs = now;
            return;
        }
        long elapsed = Math.max(0L, now - lastListeningCheckpointElapsedMs);
        lastListeningCheckpointElapsedMs = now;
        if (elapsed < 250L || statsCurrentTrackUri == null || musicPlayer == null) return;
        boolean playing;
        try { playing = musicPlayer.isPlaying(); }
        catch (Exception error) { playing = false; }
        if (!playing) return;
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        try {
            JSONObject byTrack = new JSONObject(prefs.getString("listening_by_track", "{}"));
            long trackTotal = Math.max(0L, byTrack.optLong(statsCurrentTrackUri, 0L));
            byTrack.put(statsCurrentTrackUri, trackTotal + elapsed);
            long total = Math.max(0L, prefs.getLong("listening_total_ms", 0L));
            prefs.edit().putLong("listening_total_ms", total + elapsed)
                .putString("listening_by_track", byTrack.toString()).apply();
        } catch (Exception error) {
            android.util.Log.e("SOUNDIFY_STATS", "Falha ao salvar tempo de reprodução.", error);
        }
    }

    private void showPlaylistCreatorInline() {
        if (playerModuleScreen == null) return;
        // O formulário fica dentro do painel flutuante: evita abrir AlertDialog
        // diretamente a partir do Service, que pode falhar em algumas versões do Android.
        final LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(10), dp(8), dp(10), dp(8));
        form.setBackground(background(Color.rgb(21, 23, 25), Color.rgb(102, 82, 44), 12));

        EditText nameInput = new EditText(this);
        nameInput.setSingleLine(true);
        nameInput.setMaxLines(1);
        nameInput.setTextColor(Color.WHITE);
        nameInput.setHintTextColor(Color.rgb(166, 157, 140));
        nameInput.setHint("Nome da playlist");
        nameInput.setFilters(new android.text.InputFilter[]{
            new android.text.InputFilter.LengthFilter(40)
        });
        form.addView(nameInput, new LinearLayout.LayoutParams(-1, dp(48)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button save = button("Salvar playlist");
        Button cancel = button("Cancelar");
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(0, dp(42), 1f);
        actionParams.setMargins(dp(3), dp(5), dp(3), 0);
        actions.addView(save, actionParams);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(0, dp(42), 1f);
        cancelParams.setMargins(dp(3), dp(5), dp(3), 0);
        actions.addView(cancel, cancelParams);
        form.addView(actions);

        int insertAt = Math.min(2, playerModuleScreen.getChildCount());
        playerModuleScreen.addView(form, insertAt,
            new LinearLayout.LayoutParams(-1, -2));
        // Não força o teclado/foco a partir do Service: em alguns aparelhos isso
        // derruba a janela overlay durante a abertura do formulário.
        cancel.setOnClickListener(v -> {
            try {
                if (form.getParent() == playerModuleScreen) playerModuleScreen.removeView(form);
            } catch (RuntimeException error) {
                android.util.Log.e("SOUNDIFY_PLAYLIST", "Falha ao fechar formulário.", error);
                setMusicStatus("Não foi possível fechar o formulário.");
            }
        });
        save.setOnClickListener(v -> {
            String name = nameInput.getText() == null ? "" : nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                nameInput.setError("Digite um nome");
                return;
            }
            if (musicPlaylists.size() >= 100) {
                setMusicStatus("Limite de 100 playlists atingido.");
                return;
            }
            for (String existing : musicPlaylists.keySet()) {
                if (existing != null && existing.equalsIgnoreCase(name)) {
                    nameInput.setError("Já existe uma playlist com esse nome");
                    return;
                }
            }
            musicPlaylists.put(name, new ArrayList<>());
            if (!persistMusicCollections()) {
                musicPlaylists.remove(name);
                setMusicStatus("Não foi possível salvar a playlist. Os dados anteriores foram preservados.");
                return;
            }
            setMusicStatus("Playlist criada: " + name);
            buildPlaylistsModule();
            showPlaylistTrackPicker(name);
        });
    }

    private void buildPlaylistsModule() {
        if (playerModuleScreen == null) return;
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("COLEÇÕES", 15,
            Color.rgb(214, 177, 92), true), new LinearLayout.LayoutParams(-1, dp(38)));
        Button create = button("＋ Criar coleção");
        playerModuleScreen.addView(create, new LinearLayout.LayoutParams(-1, dp(42)));
        create.setOnClickListener(v -> showPlaylistCreatorInline());
        // O painel já está dentro de um ScrollView. Não criar outro ScrollView
        // aninhado aqui: isso causava falhas de medição/toque em alguns overlays.
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(4), 0, dp(12));
        playerModuleScreen.addView(list, new LinearLayout.LayoutParams(-1, -2));
        if (musicPlaylists.isEmpty()) {
            list.addView(text("Nenhuma playlist criada. Crie uma para organizar suas músicas.",
                12, Color.rgb(180, 171, 151), false));
            return;
        }
        for (String name : new ArrayList<>(musicPlaylists.keySet())) {
            ArrayList<String> tracks = musicPlaylists.get(name);
            int count = tracks == null ? 0 : tracks.size();
            Button item = button(name + "  •  " + count + " faixa(s)");
            item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(46));
            p.bottomMargin = dp(5);
            list.addView(item, p);
            item.setOnClickListener(v -> showPlaylistActions(name));
        }
    }

    private void buildFavoritesModule() {
        if (playerModuleScreen == null) return;
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("FAVORITAS", 15,
            Color.rgb(214, 177, 92), true), new LinearLayout.LayoutParams(-1, dp(38)));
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
                try {
                    AlertDialog dialog = new AlertDialog.Builder(this).setTitle(trackTitle(uri))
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
                    showServiceDialog(dialog);
                } catch (RuntimeException error) {
                    setMusicStatus("Não foi possível abrir as opções do favorito.");
                }
                return true;
            });
        }
        if (count == 0) {
            list.addView(text("Você ainda não adicionou músicas aos favoritos.",
                12, Color.rgb(180, 171, 151), false));
        }
    }

    private void buildStatisticsModule() {
        if (playerModuleScreen == null) return;
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("ESTATÍSTICAS MUSICAIS", 15,
            Color.rgb(214, 177, 92), true), new LinearLayout.LayoutParams(-1, dp(38)));
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        long totalMs = Math.max(0L, prefs.getLong("listening_total_ms", 0L));
        JSONObject counts;
        JSONObject durations;
        try { counts = new JSONObject(prefs.getString("play_counts", "{}")); }
        catch (Exception ignored) { counts = new JSONObject(); }
        try { durations = new JSONObject(prefs.getString("listening_by_track", "{}")); }
        catch (Exception ignored) { durations = new JSONObject(); }

        int totalPlays = 0;
        java.util.Iterator<String> countKeys = counts.keys();
        while (countKeys.hasNext()) totalPlays += Math.max(0, counts.optInt(countKeys.next(), 0));
        addStatisticCard("TEMPO TOTAL OUVINDO", formatLongDuration(totalMs));
        addStatisticCard("REPRODUÇÕES REGISTRADAS", String.valueOf(totalPlays));
        addStatisticCard("MÚSICAS NA BIBLIOTECA", String.valueOf(musicUris.size()));
        addStatisticCard("FAVORITAS", String.valueOf(favoriteMusicUris.size()));

        TextView topHeading = text("MAIS REPRODUZIDAS", 13, Color.rgb(214, 177, 92), true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, dp(34));
        headingParams.topMargin = dp(10);
        playerModuleScreen.addView(topHeading, headingParams);
        ArrayList<String> ranked = new ArrayList<>();
        countKeys = counts.keys();
        while (countKeys.hasNext()) ranked.add(countKeys.next());
        final JSONObject playCountsForRanking = counts;
        Collections.sort(ranked, (left, right) ->
            Integer.compare(playCountsForRanking.optInt(right, 0),
                playCountsForRanking.optInt(left, 0)));
        int shown = 0;
        for (String uri : ranked) {
            if (!musicUris.contains(uri)) continue;
            int plays = Math.max(0, counts.optInt(uri, 0));
            TextView item = text((shown + 1) + ". " + trackTitle(uri) + "  •  " + plays
                + " reprodução(ões)  •  " + formatLongDuration(Math.max(0L, durations.optLong(uri, 0L))),
                11, Color.WHITE, false);
            item.setPadding(dp(8), dp(8), dp(8), dp(8));
            playerModuleScreen.addView(item, new LinearLayout.LayoutParams(-1, -2));
            shown++;
            if (shown >= 10) break;
        }
        if (shown == 0) {
            playerModuleScreen.addView(text("As estatísticas aparecerão conforme você ouvir suas músicas.",
                12, Color.rgb(180, 171, 151), false));
        }
        TextView artistHeading = text("ARTISTAS", 13, Color.rgb(214, 177, 92), true);
        LinearLayout.LayoutParams artistParams = new LinearLayout.LayoutParams(-1, dp(34));
        artistParams.topMargin = dp(10);
        playerModuleScreen.addView(artistHeading, artistParams);
        HashMap<String, Integer> artistCounts = new HashMap<>();
        for (String uri : musicUris) {
            JSONObject metadata = metadataFor(uri);
            String artist = metadata.optString("artist", "Artista desconhecido").trim();
            if (artist.isEmpty()) artist = "Artista desconhecido";
            artistCounts.put(artist, artistCounts.containsKey(artist) ? artistCounts.get(artist) + 1 : 1);
        }
        ArrayList<String> artists = new ArrayList<>(artistCounts.keySet());
        Collections.sort(artists, (a, b) -> Integer.compare(artistCounts.get(b), artistCounts.get(a)));
        int artistLimit = Math.min(8, artists.size());
        for (int i = 0; i < artistLimit; i++) {
            String artist = artists.get(i);
            playerModuleScreen.addView(text(artist + "  •  " + artistCounts.get(artist) + " faixa(s)",
                11, Color.WHITE, false), new LinearLayout.LayoutParams(-1, dp(28)));
        }
        if (artists.isEmpty()) playerModuleScreen.addView(text("Nenhum artista identificado nos metadados.",
            11, Color.rgb(180, 171, 151), false));
    }

    private void addStatisticCard(String label, String value) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(8), dp(12), dp(8));
        card.setBackground(background(Color.rgb(21, 23, 25), Color.rgb(102, 82, 44), 12));
        TextView caption = text(label, 9, Color.rgb(166, 157, 140), true);
        TextView amount = text(value, 17, Color.WHITE, true);
        card.addView(caption, new LinearLayout.LayoutParams(-1, dp(18)));
        card.addView(amount, new LinearLayout.LayoutParams(-1, dp(26)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        playerModuleScreen.addView(card, params);
    }

    private String formatLongDuration(long milliseconds) {
        long seconds = Math.max(0L, milliseconds / 1000L);
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long remainder = seconds % 60L;
        return hours > 0L
            ? String.format(java.util.Locale.getDefault(), "%dh %02dm", hours, minutes)
            : String.format(java.util.Locale.getDefault(), "%dm %02ds", minutes, remainder);
    }

    private void buildHistoryModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("REPRODUÇÕES RECENTES", 15, Color.rgb(214, 177, 92), true),
            new LinearLayout.LayoutParams(-1, dp(38)));
        Button clear = button("Limpar histórico");
        playerModuleScreen.addView(clear, new LinearLayout.LayoutParams(-1, dp(40)));
        clear.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Limpar histórico?")
            .setMessage("Esta ação remove somente o histórico, não apaga músicas.")
            .setNegativeButton("Cancelar", null).setPositiveButton("Limpar", (d, w) -> {
                playbackHistory.clear();
                persistMusicPlaylist();
                buildHistoryModule();
            }).show());
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        playerModuleScreen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (playbackHistory.isEmpty()) {
            list.addView(text("As músicas reproduzidas aparecerão aqui.", 12,
                Color.rgb(180, 171, 151), false));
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
        if (playbackQueue.isEmpty()) playbackQueue.addAll(musicUris);
        ArrayList<String> queue = new ArrayList<>();
        for (String uri : playbackQueue) if (musicUris.contains(uri) && !queue.contains(uri)) queue.add(uri);
        if (queue.isEmpty()) {
            setMusicStatus("Adicione músicas à biblioteca para montar a fila.");
            return;
        }
        String[] labels = new String[queue.size()];
        for (int i = 0; i < queue.size(); i++) {
            String uri = queue.get(i);
            labels[i] = (i + 1) + ". " + (uri.equals(currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()
                ? musicUris.get(currentMusicIndex) : "") ? "▶  " : "") + trackTitle(uri);
        }
        try {
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Próximas • " + queue.size() + " faixa(s)")
                .setItems(labels, (menu, which) -> {
                    if (which < 0 || which >= queue.size()) return;
                    String selected = queue.get(which);
                    String[] actions = new String[]{"Reproduzir agora", "Mover para o início da fila", "Remover da fila"};
                    AlertDialog actionDialog = new AlertDialog.Builder(this).setTitle(trackTitle(selected)).setItems(actions, (d, action) -> {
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
                            persistMusicPlaylist();
                            persistPlaybackSession();
                            setMusicStatus("Faixa movida para o início da fila.");
                        } else if (action == 2) {
                            playbackQueue.remove(selected);
                            persistMusicPlaylist();
                            persistPlaybackSession();
                            setMusicStatus("Faixa removida da fila.");
                        }
                    }).create();
                    showServiceDialog(actionDialog);
                }).setNegativeButton("Fechar", null).create();
            showServiceDialog(dialog);
        } catch (RuntimeException error) {
            setMusicStatus("Não foi possível abrir a fila de reprodução.");
        }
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
            Color.rgb(214, 177, 92), true), new LinearLayout.LayoutParams(-1, dp(42)));

        LocalMusicVault.StorageStats stats = LocalMusicVault.getStats(this);
        TextView usage = text("Biblioteca + lixeira: " + formatStorageBytes(stats.usedBytes)
            + " de 10,00 GB", 13, Color.WHITE, true);
        playerModuleScreen.addView(usage, new LinearLayout.LayoutParams(-1, dp(30)));
        ProgressBar quota = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        quota.setMax(1000);
        quota.setProgress((int) Math.min(1000L, stats.usedBytes * 1000L / LocalMusicVault.MAX_BYTES));
        playerModuleScreen.addView(quota, new LinearLayout.LayoutParams(-1, dp(12)));
        TextView details = text(stats.tracks + " arquivo(s) na biblioteca e na lixeira. Espaço livre no dispositivo: "
            + formatStorageBytes(stats.freeBytes) + ".", 11, Color.rgb(180, 171, 151), false);
        details.setPadding(0, dp(8), 0, dp(10));
        playerModuleScreen.addView(details);

        TextView protection = text(
            "Proteção ativa: importação em arquivo temporário, gravação sincronizada, verificação SHA-256, "
            + "limite total de 10 GB e limpeza de cópias incompletas após reinicialização. "
            + "Os arquivos originais selecionados não são apagados.",
            11, Color.rgb(166, 157, 140), false);
        protection.setPadding(dp(10), dp(10), dp(10), dp(10));
        protection.setBackground(background(Color.rgb(29, 27, 22), Color.rgb(104, 83, 45), 12));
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
            showServiceDialog(restoreDialog);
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
        playerModuleScreen.addView(text("TEMPORIZADOR DE DESLIGAMENTO", 14,
            Color.rgb(214, 177, 92), true), new LinearLayout.LayoutParams(-1, dp(42)));
        TextView status = text("Sem temporizador ativo.", 12, Color.rgb(180, 171, 151), false);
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
            showServiceDialog(timerDialog);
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
        if (currentUri != null && currentMusicIndex < 0) {
            stopMusicPlayerOnly();
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                .remove("session_uri").remove("session_position").remove("session_playing")
                .remove("session_queue").apply();
            setMusicStatus("A faixa atual não está mais disponível na biblioteca.");
        }
        persistMusicPlaylist();
        renderMusicPlaylist();
        updateForegroundMusicNotification();
        return missing;
    }

    private void buildPlayerSettingsModule() {
        addModuleBackButton();
        playerModuleScreen.addView(text("CONFIGURAÇÕES DO REPRODUTOR", 14,
            Color.rgb(214, 177, 92), true), new LinearLayout.LayoutParams(-1, dp(42)));
        android.content.SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        TextView themeHeading = text("APARÊNCIA ADAPTATIVA", 10, Color.rgb(166, 157, 140), true);
        playerModuleScreen.addView(themeHeading, new LinearLayout.LayoutParams(-1, dp(24)));
        addPlayerThemeControls(prefsForTheme());

        Button gamerMiniPlayer = button("Ativar mini-player gamer compacto");
        playerModuleScreen.addView(gamerMiniPlayer, new LinearLayout.LayoutParams(-1, dp(42)));
        gamerMiniPlayer.setOnClickListener(v -> showCompactMiniPlayerOverlay());
        Button compactLyrics = button("Mostrar letras sincronizadas compactas");
        playerModuleScreen.addView(compactLyrics, new LinearLayout.LayoutParams(-1, dp(42)));
        compactLyrics.setOnClickListener(v -> showCompactLyricsOverlay());

        CheckBox resume = new CheckBox(this);
        resume.setText("Retomar a última faixa quando o serviço voltar");
        resume.setTextColor(Color.WHITE);
        resume.setTextSize(12);
        resume.setChecked(prefs.getBoolean("resume_last_track", true));
        playerModuleScreen.addView(resume, new LinearLayout.LayoutParams(-1, dp(52)));
        resume.setOnCheckedChangeListener((button, checked) ->
            prefs.edit().putBoolean("resume_last_track", checked).apply());
        TextView storageInfo = text("Armazenamento da biblioteca: " + formatStorageSize(calculateMusicStorageBytes()),
            11, Color.rgb(180, 171, 151), false);
        storageInfo.setPadding(dp(8), dp(8), dp(8), dp(8));
        playerModuleScreen.addView(storageInfo, new LinearLayout.LayoutParams(-1, dp(38)));
        Button verifyLibrary = button("Verificar e corrigir biblioteca");
        playerModuleScreen.addView(verifyLibrary, new LinearLayout.LayoutParams(-1, dp(42)));
        verifyLibrary.setOnClickListener(v -> {
            int missing = reconcileMusicLibrary();
            storageInfo.setText("Armazenamento da biblioteca: " + formatStorageSize(calculateMusicStorageBytes()));
            setMusicStatus(missing == 0 ? "Biblioteca verificada: nenhum arquivo ausente."
                : "Verificação concluída: " + missing + " referência(s) ausente(s) removida(s). Os arquivos restantes não foram apagados.");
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
            Color.rgb(214, 177, 92), true);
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
            Color.rgb(166, 157, 140), false);
        note.setPadding(dp(8), dp(10), dp(8), dp(10));
        playerModuleScreen.addView(note);
        Button clear = button("Apagar histórico de reprodução");
        playerModuleScreen.addView(clear, new LinearLayout.LayoutParams(-1, dp(44)));
        clear.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Apagar histórico?")
            .setNegativeButton("Cancelar", null).setPositiveButton("Apagar", (d, w) -> {
                playbackHistory.clear();
                persistMusicPlaylist();
                setMusicStatus("Histórico apagado.");
            }).show());
        applyPlayerTheme();
    }

    private SharedPreferences prefsForTheme() {
        return getSharedPreferences("soundify_music", MODE_PRIVATE);
    }

    private void applyPlayerTheme() {
        PlayerThemeManager.apply(this, prefsForTheme(),
            playerContent, playerHome, playerLibraryScreen, playerModuleScreen);
    }

    private void updateDynamicThemeFromCurrentTrack(String uri) {
        SharedPreferences prefs = prefsForTheme();
        if (!prefs.getBoolean("player_theme_dynamic_color", false) || uri == null
                || uri.equals(lastDynamicThemeUri)) return;
        lastDynamicThemeUri = uri;
        JSONObject metadata = metadataFor(uri);
        String path = metadata.optString("coverPath", "");
        if (path.isEmpty() || !new File(path).isFile()) {
            prefs.edit().remove("player_theme_dynamic_accent_color").apply();
            applyPlayerTheme();
            return;
        }
        // Decodificação/amostragem da capa fora da UI thread para reduzir travamentos.
        artworkExecutor.execute(() -> {
            Bitmap bitmap = null;
            try {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 8;
                bitmap = BitmapFactory.decodeFile(path, options);
                if (bitmap == null) return;
                long red = 0L, green = 0L, blue = 0L, count = 0L;
                int stepX = Math.max(1, bitmap.getWidth() / 24);
                int stepY = Math.max(1, bitmap.getHeight() / 24);
                for (int y = 0; y < bitmap.getHeight(); y += stepY) {
                    for (int x = 0; x < bitmap.getWidth(); x += stepX) {
                        int color = bitmap.getPixel(x, y);
                        if (Color.alpha(color) < 128) continue;
                        red += Color.red(color); green += Color.green(color); blue += Color.blue(color); count++;
                    }
                }
                if (count == 0L) return;
                int average = Color.rgb((int)(red / count), (int)(green / count), (int)(blue / count));
                float[] hsv = new float[3];
                Color.colorToHSV(average, hsv);
                hsv[1] = Math.max(0.48f, Math.min(0.88f, hsv[1]));
                hsv[2] = Math.max(0.72f, Math.min(0.96f, hsv[2]));
                int accent = Color.HSVToColor(hsv);
                handler.post(() -> {
                    if (serviceDestroyed || !uri.equals(lastDynamicThemeUri)) return;
                    prefs.edit().putInt("player_theme_dynamic_accent_color", accent).apply();
                    applyPlayerTheme();
                });
            } catch (Exception error) {
                android.util.Log.w("SOUNDIFY_THEME", "Não foi possível extrair as cores da capa", error);
            } finally {
                if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
            }
        });
    }
    private void updateCompactLyricsTitle(String title) {
        if (compactLyricsTitle != null) compactLyricsTitle.setText("♫  " + title + "  ·  tocar para voltar");
        updateMiniPlayerOverlay();
    }

    private void removeMiniPlayerOverlay() {
        if (miniPlayerOverlay != null) {
            try { windowManager.removeView(miniPlayerOverlay); } catch (Exception ignored) { }
            miniPlayerOverlay = null;
        }
        miniPlayerTrack = null;
        miniPlayerPlayback = null;
        miniPlayerTime = null;
        miniPlayerParams = null;
    }

    private void showCompactMiniPlayerOverlay() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            setMusicStatus("Permita sobreposição para usar o mini-player sobre outros aplicativos.");
            return;
        }
        if (currentMusicIndex < 0 || currentMusicIndex >= musicUris.size()) {
            setMusicStatus("Reproduza uma música antes de ativar o mini-player gamer.");
            return;
        }
        if (miniPlayerOverlay != null) return;
        if (panelOpen) closePanel();
        if (bubble != null) {
            try { windowManager.removeView(bubble); } catch (Exception ignored) { }
            bubble = null;
        }
        if (compactLyricsOverlay != null) {
            try { windowManager.removeView(compactLyricsOverlay); } catch (Exception ignored) { }
            compactLyricsOverlay = null;
            compactLyricsText = null;
            compactLyricsScroll = null;
            compactLyricsTitle = null;
            compactLyricsMode = false;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(10), dp(7), dp(10), dp(7));
        root.setBackground(background(Color.argb(242, 9, 9, 9), Color.rgb(214, 177, 92), 15));
        root.setElevation(dp(12));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        miniPlayerTrack = text(trackTitle(musicUris.get(currentMusicIndex)), 11, Color.WHITE, true);
        miniPlayerTrack.setSingleLine(true);
        miniPlayerTrack.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(miniPlayerTrack, new LinearLayout.LayoutParams(0, dp(25), 1));
        Button close = button("×");
        close.setMinWidth(dp(34));
        close.setPadding(0, 0, 0, 0);
        top.addView(close, new LinearLayout.LayoutParams(dp(34), dp(30)));
        close.setOnClickListener(v -> {
            removeMiniPlayerOverlay();
            showBubble();
        });
        root.addView(top);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        Button previous = button("◀");
        previous.setMinWidth(dp(48));
        Button play = button("Ⅱ");
        play.setMinWidth(dp(58));
        Button next = button("▶|");
        next.setMinWidth(dp(48));
        Button lyrics = button("LETRAS");
        lyrics.setTextSize(10);
        controls.addView(previous, new LinearLayout.LayoutParams(0, dp(38), 1));
        controls.addView(play, new LinearLayout.LayoutParams(0, dp(38), 1.2f));
        controls.addView(next, new LinearLayout.LayoutParams(0, dp(38), 1));
        controls.addView(lyrics, new LinearLayout.LayoutParams(0, dp(38), 1.2f));
        previous.setOnClickListener(v -> playPreviousMusic());
        play.setOnClickListener(v -> toggleMusicPlayback());
        next.setOnClickListener(v -> playNextMusic());
        lyrics.setOnClickListener(v -> showCompactLyricsOverlay());
        root.addView(controls);

        miniPlayerPlayback = text("SOUNDIFY  •  MINI-PLAYER GAMER", 9,
            Color.rgb(214, 177, 92), true);
        miniPlayerPlayback.setGravity(Gravity.CENTER_VERTICAL);
        miniPlayerTime = text("00:00 / 00:00", 9, Color.rgb(180, 171, 151), false);
        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.addView(miniPlayerPlayback, new LinearLayout.LayoutParams(0, dp(18), 1));
        footer.addView(miniPlayerTime, new LinearLayout.LayoutParams(-2, dp(18)));
        root.addView(footer);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            Math.min(dp(310), getResources().getDisplayMetrics().widthPixels - dp(20)), dp(94),
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(42);
        miniPlayerParams = params;
        miniPlayerOverlay = root;
        View.OnTouchListener drag = new View.OnTouchListener() {
            private float downX, downY;
            private int originX, originY;
            private boolean moved;
            @Override public boolean onTouch(View view, MotionEvent event) {
                if (miniPlayerParams == null || miniPlayerOverlay == null) return false;
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = event.getRawX();
                    downY = event.getRawY();
                    originX = miniPlayerParams.x;
                    originY = miniPlayerParams.y;
                    moved = false;
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    int dx = (int) (event.getRawX() - downX);
                    int dy = (int) (event.getRawY() - downY);
                    if (Math.abs(dx) > dp(3) || Math.abs(dy) > dp(3)) moved = true;
                    miniPlayerParams.x = originX + dx;
                    miniPlayerParams.y = Math.max(dp(8), originY + dy);
                    try { windowManager.updateViewLayout(miniPlayerOverlay, miniPlayerParams); }
                    catch (Exception ignored) { }
                    return true;
                }
                return event.getAction() == MotionEvent.ACTION_UP;
            }
        };
        miniPlayerTrack.setOnTouchListener(drag);
        miniPlayerTrack.setOnClickListener(v -> {
            removeMiniPlayerOverlay();
            showBubble();
            openPanel();
        });
        try {
            windowManager.addView(root, params);
            updateMiniPlayerOverlay();
        } catch (Exception error) {
            removeMiniPlayerOverlay();
            setMusicStatus("Não foi possível abrir o mini-player: " + error.getMessage());
            showBubble();
        }
    }

    private void updateMiniPlayerOverlay() {
        if (miniPlayerOverlay == null) return;
        if (miniPlayerTrack != null && currentMusicIndex >= 0 && currentMusicIndex < musicUris.size()) {
            miniPlayerTrack.setText(trackTitle(musicUris.get(currentMusicIndex)));
        }
        boolean playing = false;
        long position = 0L;
        long duration = 0L;
        try {
            if (musicPlayer != null) {
                playing = musicPlayer.isPlaying();
                position = Math.max(0L, musicPlayer.getCurrentPosition());
                duration = Math.max(0L, musicPlayer.getDuration());
            }
        } catch (Exception ignored) { }
        if (miniPlayerPlayback != null) miniPlayerPlayback.setText(playing ? "TOCANDO AGORA" : "PAUSADO");
        if (miniPlayerTime != null) miniPlayerTime.setText(formatPlaybackTime(
            (int) Math.min(Integer.MAX_VALUE, position)) + " / " + formatPlaybackTime(
            (int) Math.min(Integer.MAX_VALUE, duration)));
    }

    private void persistCountdownTimer() {
        getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
            .putLong("countdown_deadline_wall_ms", countdownDeadlineWallMs)
            .putLong("countdown_remaining_ms", countdownRemainingMs)
            .putBoolean("countdown_overlay_visible", countdownOverlayVisible).apply();
    }

    private void restoreCountdownTimer() {
        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        countdownDeadlineWallMs = Math.max(0L, prefs.getLong("countdown_deadline_wall_ms", 0L));
        countdownRemainingMs = Math.max(0L, prefs.getLong("countdown_remaining_ms", 0L));
        if (countdownDeadlineWallMs > 0L) {
            countdownRemainingMs = Math.max(0L, countdownDeadlineWallMs - System.currentTimeMillis());
            if (countdownRemainingMs == 0L) countdownDeadlineWallMs = 0L;
        }
        // O cronômetro agora é exibido na própria bolinha, não em uma segunda janela.
        countdownOverlayVisible = false;
        persistCountdownTimer();
        if (countdownDeadlineWallMs > 0L) handler.post(countdownTick);
        updateCountdownDisplay();
    }

    private String formatCountdown(long millis) {
        long seconds = Math.max(0L, millis) / 1000L;
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long remainder = seconds % 60L;
        return hours > 0L
            ? String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, remainder)
            : String.format(java.util.Locale.US, "%02d:%02d", minutes, remainder);
    }

    private void updateCountdownDisplay() {
        long remaining = countdownDeadlineWallMs > 0L
            ? Math.max(0L, countdownDeadlineWallMs - System.currentTimeMillis())
            : countdownRemainingMs;
        String value = formatCountdown(remaining);
        if (countdownOverlayTime != null) countdownOverlayTime.setText(value);
        if (timerBubble != null) timerBubble.setText(value);
        if (bubble != null) bubble.setText("M");
    }

    private void showCountdownBubble() {
        if (timerBubble != null
                || !getSharedPreferences("soundify_music", MODE_PRIVATE)
                    .getBoolean("countdown_bubble_enabled", false)
                || !android.provider.Settings.canDrawOverlays(this)) return;
        timerBubble = new TextView(this);
        timerBubble.setText(formatCountdown(countdownDeadlineWallMs > 0L
            ? countdownDeadlineWallMs - System.currentTimeMillis() : countdownRemainingMs));
        timerBubble.setTextColor(Color.WHITE);
        timerBubble.setTextSize(11);
        timerBubble.setGravity(Gravity.CENTER);
        timerBubble.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        GradientDrawable bg = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[]{Color.rgb(41, 35, 24), Color.rgb(29, 27, 22)});
        bg.setShape(GradientDrawable.OVAL);
        bg.setStroke(dp(2), Color.rgb(214, 177, 92));
        timerBubble.setBackground(bg);
        timerBubble.setElevation(dp(8));
        timerBubbleParams = new WindowManager.LayoutParams(
            dp(64), dp(64),
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT);
        timerBubbleParams.gravity = Gravity.TOP | Gravity.END;
        SharedPreferences prefs = getSharedPreferences("SOUNDIFY_ui", MODE_PRIVATE);
        timerBubbleParams.x = Math.max(dp(8), prefs.getInt("countdown_bubble_x", dp(12)));
        timerBubbleParams.y = Math.max(dp(24), prefs.getInt("countdown_bubble_y", dp(180)));
        timerBubble.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;
            private boolean moved;
            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX(); downY = event.getRawY();
                        startX = timerBubbleParams.x; startY = timerBubbleParams.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int)(event.getRawX() - downX);
                        int dy = (int)(event.getRawY() - downY);
                        if (Math.abs(dx) > dp(5) || Math.abs(dy) > dp(5)) moved = true;
                        if (moved) {
                            timerBubbleParams.x = Math.max(0, startX - dx);
                            timerBubbleParams.y = Math.max(dp(12), startY + dy);
                            try { windowManager.updateViewLayout(timerBubble, timerBubbleParams); }
                            catch (Exception error) { android.util.Log.w("SOUNDIFY_TIMER", "Falha ao mover bolinha do cronômetro.", error); }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) getSharedPreferences("SOUNDIFY_ui", MODE_PRIVATE).edit()
                            .putInt("countdown_bubble_x", timerBubbleParams.x)
                            .putInt("countdown_bubble_y", timerBubbleParams.y).apply();
                        else showCountdownTimerControls();
                        return true;
                    default: return true;
                }
            }
        });
        try { windowManager.addView(timerBubble, timerBubbleParams); }
        catch (Exception error) {
            android.util.Log.e("SOUNDIFY_TIMER", "Não foi possível exibir a bolinha independente do cronômetro.", error);
            timerBubble = null;
            timerBubbleParams = null;
        }
    }

    private void removeCountdownBubble() {
        if (timerBubble != null) {
            try { if (timerBubble.getParent() != null) windowManager.removeView(timerBubble); }
            catch (Exception ignored) { }
            timerBubble = null;
        }
        timerBubbleParams = null;
    }

    private void setCountdownDuration(long durationMs) {
        countdownDeadlineWallMs = 0L;
        countdownRemainingMs = Math.max(0L, Math.min(43_200_000L, durationMs));
        handler.removeCallbacks(countdownTick);
        persistCountdownTimer();
        updateCountdownDisplay();
    }

    private void startCountdownTimer() {
        if (countdownRemainingMs <= 0L) return;
        countdownDeadlineWallMs = System.currentTimeMillis() + countdownRemainingMs;
        persistCountdownTimer();
        handler.removeCallbacks(countdownTick);
        handler.post(countdownTick);
        updateCountdownDisplay();
    }

    private void pauseCountdownTimer() {
        if (countdownDeadlineWallMs > 0L) {
            countdownRemainingMs = Math.max(0L, countdownDeadlineWallMs - System.currentTimeMillis());
            countdownDeadlineWallMs = 0L;
        }
        handler.removeCallbacks(countdownTick);
        persistCountdownTimer();
        updateCountdownDisplay();
    }

    private void resetCountdownTimer() {
        countdownDeadlineWallMs = 0L;
        countdownRemainingMs = 0L;
        handler.removeCallbacks(countdownTick);
        persistCountdownTimer();
        updateCountdownDisplay();
    }

    private void showCountdownDurationDialog() {
        EditText minutesInput = new EditText(this);
        minutesInput.setSingleLine(true);
        minutesInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        minutesInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(3)});
        minutesInput.setHint("Minutos (1 a 720)");
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Definir cronômetro")
            .setView(minutesInput).setNegativeButton("Cancelar", null)
            .setPositiveButton("Iniciar", null).create();
        if (dialog.getWindow() != null) dialog.getWindow().setType(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE);
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String raw = minutesInput.getText() == null ? "" : minutesInput.getText().toString().trim();
            try {
                int minutes = Integer.parseInt(raw);
                if (minutes < 1 || minutes > 720) throw new NumberFormatException();
                setCountdownDuration(minutes * 60_000L);
                startCountdownTimer();
                dialog.dismiss();
            } catch (NumberFormatException error) {
                minutesInput.setError("Informe um valor entre 1 e 720 minutos.");
            }
        }));
        showServiceDialog(dialog);
    }

    private void showCountdownTimerControls() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(10), dp(18), dp(4));
        TextView value = text(formatCountdown(countdownDeadlineWallMs > 0L
            ? countdownDeadlineWallMs - System.currentTimeMillis() : countdownRemainingMs), 30,
            Color.WHITE, true);
        value.setGravity(Gravity.CENTER);
        content.addView(value, new LinearLayout.LayoutParams(-1, dp(62)));
        TextView state = text(countdownDeadlineWallMs > 0L ? "EM CONTAGEM" : "PAUSADO", 11,
            Color.rgb(214, 177, 92), true);
        state.setGravity(Gravity.CENTER);
        content.addView(state, new LinearLayout.LayoutParams(-1, dp(24)));
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        Button startPause = button(countdownDeadlineWallMs > 0L ? "Pausar" : "Iniciar");
        Button reset = button("Zerar");
        actions.addView(startPause, new LinearLayout.LayoutParams(0, dp(44), 1));
        actions.addView(reset, new LinearLayout.LayoutParams(0, dp(44), 1));
        content.addView(actions);
        Button adjust = button("Alterar tempo");
        content.addView(adjust, new LinearLayout.LayoutParams(-1, dp(42)));
        Button normalMode = button("Voltar à bolinha normal");
        content.addView(normalMode, new LinearLayout.LayoutParams(-1, dp(42)));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Cronômetro SOUNDIFY")
            .setView(content).setNegativeButton("Fechar", null).create();
        if (dialog.getWindow() != null) dialog.getWindow().setType(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE);
        startPause.setOnClickListener(v -> {
            if (countdownDeadlineWallMs > 0L) pauseCountdownTimer(); else startCountdownTimer();
            value.setText(formatCountdown(countdownDeadlineWallMs > 0L
                ? countdownDeadlineWallMs - System.currentTimeMillis() : countdownRemainingMs));
            state.setText(countdownDeadlineWallMs > 0L ? "EM CONTAGEM" : "PAUSADO");
            startPause.setText(countdownDeadlineWallMs > 0L ? "Pausar" : "Iniciar");
        });
        reset.setOnClickListener(v -> { resetCountdownTimer(); dialog.dismiss(); showCountdownTimerControls(); });
        adjust.setOnClickListener(v -> { dialog.dismiss(); showCountdownDurationDialog(); });
        normalMode.setOnClickListener(v -> {
            countdownBubbleMode = false;
            getSharedPreferences("soundify_music", MODE_PRIVATE).edit()
                .putBoolean("countdown_bubble_mode", false).apply();
            updateCountdownDisplay();
            dialog.dismiss();
        });
        showServiceDialog(dialog);
    }

    private void removeCountdownTimerOverlayView() {
        if (countdownOverlay != null) {
            try { windowManager.removeView(countdownOverlay); } catch (Exception ignored) { }
            countdownOverlay = null;
        }
        countdownOverlayTime = null;
        countdownOverlayParams = null;
    }

    private void hideCountdownTimerOverlay() {
        countdownOverlayVisible = false;
        persistCountdownTimer();
        removeCountdownTimerOverlayView();
    }

    private void showCountdownTimerOverlay() {
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this)) {
            countdownOverlayVisible = false;
            persistCountdownTimer();
            setMusicStatus("Autorize a sobreposição para exibir o cronômetro sobre outros aplicativos.");
            return;
        }
        if (countdownOverlay != null) { updateCountdownDisplay(); return; }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(8), dp(12), dp(8));
        root.setBackground(background(Color.argb(245, 9, 9, 9), Color.rgb(214, 177, 92), 16));
        root.setElevation(dp(14));
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("⏱  CRONÔMETRO", 10, Color.rgb(214, 177, 92), true);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(24), 1));
        Button hide = button("×");
        hide.setMinWidth(dp(34));
        header.addView(hide, new LinearLayout.LayoutParams(dp(34), dp(28)));
        hide.setOnClickListener(v -> hideCountdownTimerOverlay());
        root.addView(header);
        countdownOverlayTime = text("00:00", 27, Color.WHITE, true);
        countdownOverlayTime.setGravity(Gravity.CENTER);
        countdownOverlayTime.setOnClickListener(v -> showCountdownTimerControls());
        root.addView(countdownOverlayTime, new LinearLayout.LayoutParams(-1, dp(46)));
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        Button startPause = button("▶ / Ⅱ");
        Button reset = button("↺");
        Button adjust = button("AJUSTAR");
        controls.addView(startPause, new LinearLayout.LayoutParams(0, dp(38), 1));
        controls.addView(reset, new LinearLayout.LayoutParams(0, dp(38), 1));
        controls.addView(adjust, new LinearLayout.LayoutParams(0, dp(38), 1.2f));
        root.addView(controls);
        startPause.setOnClickListener(v -> {
            if (countdownDeadlineWallMs > 0L) pauseCountdownTimer(); else startCountdownTimer();
        });
        reset.setOnClickListener(v -> resetCountdownTimer());
        adjust.setOnClickListener(v -> showCountdownDurationDialog());
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            Math.min(dp(270), getResources().getDisplayMetrics().widthPixels - dp(20)), dp(136),
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(154);
        countdownOverlayParams = params;
        countdownOverlay = root;
        header.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int originX, originY;
            @Override public boolean onTouch(View view, MotionEvent event) {
                if (countdownOverlayParams == null || countdownOverlay == null) return false;
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = event.getRawX(); downY = event.getRawY();
                    originX = countdownOverlayParams.x; originY = countdownOverlayParams.y;
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    countdownOverlayParams.x = originX + (int)(event.getRawX() - downX);
                    countdownOverlayParams.y = Math.max(dp(8), originY + (int)(event.getRawY() - downY));
                    try { windowManager.updateViewLayout(countdownOverlay, countdownOverlayParams); }
                    catch (Exception ignored) { }
                    return true;
                }
                return event.getAction() == MotionEvent.ACTION_UP;
            }
        });
        try {
            windowManager.addView(root, params);
            countdownOverlayVisible = true;
            persistCountdownTimer();
            updateCountdownDisplay();
        } catch (Exception error) {
            countdownOverlay = null; countdownOverlayTime = null; countdownOverlayParams = null;
            countdownOverlayVisible = false;
            persistCountdownTimer();
            android.util.Log.e("SOUNDIFY_TIMER", "Falha ao criar visor flutuante do cronômetro.", error);
            setMusicStatus("Não foi possível abrir o visor do cronômetro.");
        }
    }

    private void showCompactLyricsOverlay() {
        removeMiniPlayerOverlay();
        if (!android.provider.Settings.canDrawOverlays(this)) {
            setMusicStatus("Permita sobreposição para usar letras compactas sobre outros apps.");
            return;
        }
        if (currentMusicIndex < 0 || currentMusicIndex >= musicUris.size()) {
            setMusicStatus("Reproduza uma música antes de abrir as letras compactas.");
            return;
        }
        if (compactLyricsOverlay != null) return;
        if (panelOpen) closePanel();
        if (bubble != null) {
            try { windowManager.removeView(bubble); } catch (Exception ignored) { }
            bubble = null;
        }
        LinearLayout compact = new LinearLayout(this);
        compact.setOrientation(LinearLayout.VERTICAL);
        compact.setPadding(dp(12), dp(8), dp(12), dp(8));
        compact.setBackground(background(Color.argb(232, 10, 16, 29), Color.rgb(90, 76, 50), 14));
        compact.setElevation(dp(10));
        compactLyricsTitle = text("♫  " + trackTitle(musicUris.get(currentMusicIndex)) + "  ·  tocar para voltar",
            10, Color.WHITE, true);
        compactLyricsTitle.setMaxLines(1);
        compactLyricsTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        compact.addView(compactLyricsTitle, new LinearLayout.LayoutParams(-1, dp(24)));
        compactLyricsScroll = new ScrollView(this);
        compactLyricsScroll.setVerticalScrollBarEnabled(false);
        compactLyricsScroll.setFillViewport(false);
        compactLyricsText = text("Carregando letras…", 13, Color.WHITE, false);
        compactLyricsText.setGravity(Gravity.TOP | Gravity.START);
        compactLyricsText.setPadding(0, dp(2), 0, dp(2));
        compactLyricsScroll.addView(compactLyricsText, new ScrollView.LayoutParams(-1, -2));
        compact.addView(compactLyricsScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        compact.setOnClickListener(v -> {
            compactLyricsMode = false;
            if (compactLyricsOverlay != null) {
                try { windowManager.removeView(compactLyricsOverlay); } catch (Exception ignored) { }
            }
            compactLyricsOverlay = null; compactLyricsText = null; compactLyricsScroll = null; compactLyricsTitle = null;
            showBubble();
            lastRenderedLyricsUri = null;
            renderLyricsAtCurrentPosition();
        });
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            Math.min(dp(300), getResources().getDisplayMetrics().widthPixels - dp(24)), dp(112),
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(42);
        try {
            windowManager.addView(compact, params);
            compactLyricsOverlay = compact;
            compactLyricsMode = true;
            lastRenderedLyricsUri = null;
            renderLyricsAtCurrentPosition();
            startLyricsSynchronization();
        } catch (Exception error) {
            compactLyricsOverlay = null; compactLyricsText = null; compactLyricsScroll = null; compactLyricsTitle = null;
            compactLyricsMode = false;
            stopLyricsSynchronization();
            showBubble();
            setMusicStatus("Não foi possível abrir as letras compactas: " + error.getMessage());
        }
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
        TextView modeLabel = text(labels[selectedMode], 10, Color.rgb(214, 177, 92), true);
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

        CheckBox dynamicCoverColors = new CheckBox(this);
        dynamicCoverColors.setText("Usar cores extraídas da capa da música");
        dynamicCoverColors.setTextColor(Color.WHITE);
        dynamicCoverColors.setTextSize(12);
        dynamicCoverColors.setChecked(prefs.getBoolean("player_theme_dynamic_color", false));
        playerModuleScreen.addView(dynamicCoverColors, new LinearLayout.LayoutParams(-1, dp(42)));
        dynamicCoverColors.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean("player_theme_dynamic_color", checked).apply();
            lastDynamicThemeUri = null;
            if (checked && currentMusicIndex >= 0 && currentMusicIndex < musicUris.size())
                updateDynamicThemeFromCurrentTrack(musicUris.get(currentMusicIndex));
            else applyPlayerTheme();
        });

        String[] accentNames = {"Dourado", "Índigo", "Violeta", "Rosa", "Verde", "Laranja"};
        SeekBar accent = new SeekBar(this);
        accent.setMax(accentNames.length - 1);
        int accentIndex = Math.max(0, Math.min(accentNames.length - 1,
            prefs.getInt("player_theme_accent", 0)));
        accent.setProgress(accentIndex);
        playerModuleScreen.addView(accent, new LinearLayout.LayoutParams(-1, dp(30)));
        TextView accentLabel = text("Cor de destaque: " + accentNames[accentIndex], 10,
            Color.rgb(214, 177, 92), true);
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
            Color.rgb(214, 177, 92), true);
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
            10, Color.rgb(214, 177, 92), true);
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
        view.setAlpha(0f);
        view.setTranslationY(dp(8));
        view.animate().alpha(1f).translationY(0f).setDuration(170L).start();
    }

    private void buildNotesModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("ANOTAÇÕES", 15,
            Color.rgb(214, 177, 92), true), new LinearLayout.LayoutParams(-1, dp(38)));
        playerModuleScreen.addView(text("Escreva uma nota. Ela é salva automaticamente neste aparelho.",
            11, Color.rgb(180, 171, 151), false),
            new LinearLayout.LayoutParams(-1, dp(34)));

        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        EditText notesInput = new EditText(this);
        notesInput.setTextColor(Color.WHITE);
        notesInput.setHintTextColor(Color.rgb(166, 157, 140));
        notesInput.setHint("Digite suas anotações aqui…");
        notesInput.setTextSize(14);
        notesInput.setGravity(Gravity.TOP | Gravity.START);
        notesInput.setMinLines(5);
        notesInput.setMaxLines(9);
        notesInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        notesInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        notesInput.setBackground(background(Color.rgb(21, 23, 25), Color.rgb(104, 83, 45), 12));
        notesInput.setText(prefs.getString("floating_notes_text", ""));
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(-1, dp(170));
        inputParams.topMargin = dp(8);
        playerModuleScreen.addView(notesInput, inputParams);

        notesInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                prefs.edit().putString("floating_notes_text", s == null ? "" : s.toString()).apply();
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        Button showCompact = button("▤  Mostrar anotações compactas");
        LinearLayout.LayoutParams showParams = new LinearLayout.LayoutParams(-1, dp(46));
        showParams.topMargin = dp(10);
        playerModuleScreen.addView(showCompact, showParams);
        showCompact.setOnClickListener(v -> {
            prefs.edit().putString("floating_notes_text", notesInput.getText().toString()).apply();
            showCompactNotesOverlay();
        });
    }

    private void showCompactNotesOverlay() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Permita sobreposição para mostrar as anotações.", Toast.LENGTH_LONG).show();
            return;
        }
        if (compactLyricsOverlay != null) return;
        removeMiniPlayerOverlay();
        if (panelOpen) closePanel();
        stopLyricsSynchronization();
        if (bubble != null) {
            try { windowManager.removeView(bubble); } catch (Exception ignored) { }
            bubble = null;
        }

        SharedPreferences prefs = getSharedPreferences("soundify_music", MODE_PRIVATE);
        LinearLayout compact = new LinearLayout(this);
        compact.setOrientation(LinearLayout.VERTICAL);
        compact.setPadding(dp(12), dp(8), dp(12), dp(8));
        compact.setBackground(background(Color.argb(238, 10, 16, 29), Color.rgb(90, 76, 50), 14));
        compact.setElevation(dp(10));

        TextView title = text("✎  ANOTAÇÕES  ·  tocar para voltar", 10, Color.WHITE, true);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        compact.addView(title, new LinearLayout.LayoutParams(-1, dp(24)));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        TextView noteText = text("", 13, Color.WHITE, false);
        noteText.setGravity(Gravity.TOP | Gravity.START);
        noteText.setPadding(0, dp(2), 0, dp(2));
        String savedNote = prefs.getString("floating_notes_text", "");
        noteText.setText(savedNote.trim().isEmpty() ? "Nenhuma anotação escrita." : savedNote);
        scroll.addView(noteText, new ScrollView.LayoutParams(-1, -2));
        compact.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        compact.setOnClickListener(v -> {
            if (compactLyricsOverlay != null) {
                try { windowManager.removeView(compactLyricsOverlay); } catch (Exception ignored) { }
            }
            compactLyricsOverlay = null;
            compactLyricsText = null;
            compactLyricsScroll = null;
            compactLyricsTitle = null;
            compactLyricsMode = false;
            showBubble();
        });

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            Math.min(dp(300), getResources().getDisplayMetrics().widthPixels - dp(24)), dp(112),
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(42);
        try {
            windowManager.addView(compact, params);
            compactLyricsOverlay = compact;
            compactLyricsMode = false;
        } catch (Exception error) {
            compactLyricsOverlay = null;
            compactLyricsText = null;
            compactLyricsScroll = null;
            compactLyricsTitle = null;
            showBubble();
            android.util.Log.e("SOUNDIFY_NOTES", "Falha ao abrir anotações compactas.", error);
            Toast.makeText(this, "Não foi possível abrir as anotações compactas.", Toast.LENGTH_SHORT).show();
        }
    }

    private void buildVisualizerModule() {
        playerModuleScreen.removeAllViews();
        addModuleBackButton();
        playerModuleScreen.addView(text("VISUALIZADOR DE ÁUDIO", 15,
            Color.rgb(214, 177, 92), true), new LinearLayout.LayoutParams(-1, dp(42)));
        if (musicPlayer == null) {
            playerModuleScreen.addView(text("Inicie uma música para visualizar o sinal de áudio.", 12,
                Color.rgb(180, 171, 151), false));
            return;
        }
        if (!visualizerPermissionGranted && Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            playerModuleScreen.addView(text("O Android exige a permissão de áudio para capturar a forma de onda da sessão do reprodutor. Ela será solicitada somente quando você abrir este módulo.", 11,
                Color.rgb(180, 171, 151), false));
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
            setBackground(background(Color.rgb(8, 9, 11), Color.rgb(37, 83, 119), 14));
        }
        void setWaveform(byte[] value) { waveform = value == null ? new byte[0] : value; invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (waveform.length == 0) return;
            int bars = Math.min(48, waveform.length / 2);
            float cell = getWidth() / (float) Math.max(1, bars);
            paint.setColor(Color.rgb(214, 177, 92));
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
        JSONArray queueOrder = new JSONArray();
        for (String item : playbackQueueOrder) queueOrder.put(item);
        android.content.SharedPreferences.Editor edit = prefs.edit()
            .putString("session_uri", uri)
            .putInt("session_position", position)
            .putBoolean("session_playing", playing)
            .putString("session_queue", queue.toString())
            .putString("playback_queue", queue.toString())
            .putString("playback_queue_order", queueOrder.toString());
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
        if (playbackQueueOrder.isEmpty()) playbackQueueOrder.addAll(playbackQueue);
        if (!shuffleEnabled) restoreSequentialQueueOrder();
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
        nowPlayingTitle = null; nowPlayingSubtitle = null; nowPlayingGestureSurface = null;
        playerGestureController = null;
        handler.removeCallbacks(playbackProgressTask);
    }

    @Override public void onDestroy() {
        serviceDestroyed = true;
        handler.removeCallbacks(overlayRecoveryTask);
        closePanel();
        removeMiniPlayerOverlay();
        if (compactLyricsOverlay != null) {
            try { windowManager.removeView(compactLyricsOverlay); } catch (Exception ignored) { }
            compactLyricsOverlay = null;
            compactLyricsText = null;
            compactLyricsTitle = null;
            compactLyricsMode = false;
        }
        if (bubble != null) {
            try { windowManager.removeView(bubble); } catch (Exception ignored) { }
            bubble = null;
        }
        accountListeningTime();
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
        handler.removeCallbacks(countdownTick);
        removeCountdownTimerOverlayView();
        removeCountdownBubble();
        if (musicFeatureReceiver != null) {
            try { unregisterReceiver(musicFeatureReceiver); } catch (Exception ignored) { }
            musicFeatureReceiver = null;
        }
        if (audioBecomingNoisyReceiver != null) {
            try { unregisterReceiver(audioBecomingNoisyReceiver); } catch (Exception ignored) { }
            audioBecomingNoisyReceiver = null;
        }
        mediaImports.shutdown();
        artworkExecutor.shutdownNow();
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

