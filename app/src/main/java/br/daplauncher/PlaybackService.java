package br.daplauncher;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.*;
import java.util.ArrayList;
import java.util.Random;

public final class PlaybackService extends Service implements AudioManager.OnAudioFocusChangeListener {
    private static final String CHANNEL = "playback";
    private static final int NOTIFICATION = 41;
    private final IBinder binder = new LocalBinder();
    private final ArrayList<Track> queue = new ArrayList<>();
    private final Random random = new Random();
    private MediaPlayer player;
    private MediaSession session;
    private AudioManager audio;
    private int index = -1;
    private boolean prepared, shuffle, repeat, foreground;
    private float speed = 1f;
    private float volume = 1f, rhythmGain = 1f;
    private boolean rhythmEnabled, rhythmRunning;
    private int rhythmBpm = 120;
    private float rhythmDepth = .35f;
    private long rhythmAnchor;
    private final Handler rhythmHandler = new Handler(Looper.getMainLooper());
    private final Runnable rhythmTick = new Runnable() {
        @Override public void run() {
            if (!rhythmRunning || player == null || !prepared) return;
            double phase = ((SystemClock.uptimeMillis() - rhythmAnchor) * rhythmBpm / 60000.0) * 2 * Math.PI;
            rhythmGain = (float) (1 - rhythmDepth * (1 + Math.cos(phase)) / 2);
            try { applyVolume(); }
            catch (IllegalStateException e) { stopRhythm(); return; }
            rhythmHandler.postDelayed(this, 50);
        }
    };
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction()) && isPlaying()) pause();
        }
    };

    public final class LocalBinder extends Binder {
        PlaybackService service() { return PlaybackService.this; }
    }

    @Override public IBinder onBind(Intent intent) { return binder; }

    @Override public void onCreate() {
        super.onCreate();
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        speed = getSharedPreferences("playback", MODE_PRIVATE).getFloat("speed", 1f);
        SharedPreferences preferences = getSharedPreferences("playback", MODE_PRIVATE);
        volume = Math.max(0f, Math.min(1f, preferences.getFloat("volume", 1f)));
        rhythmEnabled = preferences.getBoolean("rhythmEnabled", false);
        rhythmBpm = preferences.getInt("rhythmBpm", 120);
        rhythmDepth = preferences.getFloat("rhythmDepth", .35f);
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Reprodução", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        session = new MediaSession(this, "LaunchDAP");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { next(); }
            @Override public void onSkipToPrevious() { previous(); }
            @Override public void onSeekTo(long position) { seek(position); }
            @Override public void onSetPlaybackSpeed(float value) { setSpeed(value); }
            @Override public void onStop() { stopPlayback(); }
        });
        session.setSessionActivity(PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        updateSession();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            switch (intent.getAction()) {
                case "toggle": if (isPlaying()) pause(); else resume(); break;
                case "next": next(); break;
                case "previous": previous(); break;
            }
        }
        return START_NOT_STICKY;
    }

    Track current() { return index >= 0 && index < queue.size() ? queue.get(index) : null; }
    int queueIndex() { return index; }
    ArrayList<Track> queueCopy() { return new ArrayList<>(queue); }
    boolean isPlaying() {
        try { return prepared && player != null && player.isPlaying(); }
        catch (IllegalStateException e) { return false; }
    }
    boolean isShuffle() { return shuffle; }
    boolean isRepeat() { return repeat; }
    float speed() { return speed; }
    float volume() { return volume; }
    void setVolume(float value) {
        volume = Math.max(0f, Math.min(1f, value));
        getSharedPreferences("playback", MODE_PRIVATE).edit().putFloat("volume", volume).apply();
        applyVolume();
    }
    private void applyVolume() {
        if (player == null || !prepared) return;
        try { player.setVolume(volume * rhythmGain, volume * rhythmGain); }
        catch (IllegalStateException ignored) { }
    }
    boolean rhythmEnabled() { return rhythmEnabled; }
    int rhythmBpm() { return rhythmBpm; }
    float rhythmDepth() { return rhythmDepth; }
    void setRhythm(boolean enabled, int bpm, float depth) {
        rhythmEnabled = enabled;
        rhythmBpm = Math.max(40, Math.min(240, bpm));
        rhythmDepth = Math.max(.1f, Math.min(.8f, depth));
        getSharedPreferences("playback", MODE_PRIVATE).edit().putBoolean("rhythmEnabled", rhythmEnabled)
                .putInt("rhythmBpm", rhythmBpm).putFloat("rhythmDepth", rhythmDepth).apply();
        stopRhythm();
        if (isPlaying()) startRhythm();
    }
    private void startRhythm() {
        if (!rhythmEnabled || player == null || !prepared) return;
        rhythmHandler.removeCallbacks(rhythmTick);
        rhythmRunning = true; rhythmAnchor = SystemClock.uptimeMillis();
        rhythmHandler.post(rhythmTick);
    }
    private void stopRhythm() {
        rhythmRunning = false; rhythmHandler.removeCallbacks(rhythmTick);
        rhythmGain = 1f;
        applyVolume();
    }
    boolean setSpeed(float value) {
        if (Float.isNaN(value) || value < 0.5f || value > 2f) return false;
        if (Math.abs(value - speed) < .0001f) return true;
        if (isPlaying() && !applySpeed(value)) return false;
        speed = value;
        getSharedPreferences("playback", MODE_PRIVATE).edit().putFloat("speed", speed).apply();
        updateSession();
        return true;
    }
    private boolean applySpeed(float value) {
        try {
            player.setPlaybackParams(new PlaybackParams().setSpeed(value).setPitch(1f)
                    .setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_FAIL));
            return true;
        } catch (RuntimeException e) { return false; }
    }
    void toggleShuffle() { shuffle = !shuffle; }
    void toggleRepeat() { repeat = !repeat; }
    long position() {
        try { return prepared && player != null ? player.getCurrentPosition() : 0; }
        catch (IllegalStateException e) { return 0; }
    }
    long duration() {
        try { return prepared && player != null ? player.getDuration() : current() == null ? 0 : current().duration; }
        catch (IllegalStateException e) { return 0; }
    }

    void playQueue(ArrayList<Track> tracks, int selected) {
        if (selected < 0 || selected >= tracks.size()) return;
        queue.clear();
        queue.addAll(tracks);
        index = selected;
        startService(new Intent(this, PlaybackService.class));
        load();
    }

    private void releasePlayer() {
        stopRhythm();
        prepared = false;
        if (player != null) { player.release(); player = null; }
    }

    private void load() {
        releasePlayer();
        Track track = current();
        if (track == null) return;
        try {
            player = new MediaPlayer();
            player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            player.setDataSource(this, track.uri);
            player.setOnPreparedListener(p -> {
                if (p != player) return;
                prepared = true;
                applyVolume();
                resume();
            });
            player.setOnCompletionListener(p -> {
                if (p != player) return;
                if (repeat) { p.seekTo(0); p.start(); startRhythm(); updateSession(); notifyPlayback(); }
                else if (index + 1 < queue.size() || shuffle) next();
                else { stopRhythm(); updateSession(); notifyPlayback(); }
            });
            player.setOnErrorListener((p, what, extra) -> {
                if (p == player) { releasePlayer(); updateSession(); removeForeground(); }
                return true;
            });
            player.prepareAsync();
            updateSession();
        } catch (Exception e) {
            releasePlayer();
            updateSession();
            removeForeground();
        }
    }

    void resume() {
        if (current() == null) return;
        if (player == null) { load(); return; }
        if (!prepared) return;
        if (audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        try {
            player.start();
            if (!applySpeed(speed)) {
                speed = 1f;
                getSharedPreferences("playback", MODE_PRIVATE).edit().putFloat("speed", speed).apply();
            }
            startRhythm();
            session.setActive(true);
            updateSession();
            notifyPlayback();
        } catch (IllegalStateException ignored) { }
    }
    void pause() {
        stopRhythm();
        if (isPlaying()) player.pause();
        updateSession();
        if (foreground) notifyPlayback();
    }
    void next() {
        if (queue.isEmpty()) return;
        if (shuffle && queue.size() > 1) {
            int next;
            do { next = random.nextInt(queue.size()); } while (next == index);
            index = next;
        } else index = (index + 1) % queue.size();
        load();
    }
    void previous() {
        if (queue.isEmpty()) return;
        if (position() > 3000) { seek(0); return; }
        index = (index - 1 + queue.size()) % queue.size();
        load();
    }
    void seek(long ms) {
        if (prepared && player != null) {
            player.seekTo((int) Math.max(0, Math.min(ms, duration())));
            if (rhythmRunning) startRhythm();
            updateSession();
        }
    }
    private void stopPlayback() {
        releasePlayer();
        audio.abandonAudioFocus(this);
        session.setActive(false);
        updateSession();
        removeForeground();
        stopSelf();
    }
    @Override public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) pause();
    }
    private void updateSession() {
        Track t = current();
        if (t != null) {
            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, duration()).build());
        }
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO;
        if (Build.VERSION.SDK_INT >= 31) actions |= PlaybackState.ACTION_SET_PLAYBACK_SPEED;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(isPlaying() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        position(), isPlaying() ? speed : 0f).build());
    }
    private PendingIntent action(String action, int id) {
        return PendingIntent.getService(this, id, new Intent(this, PlaybackService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private void notifyPlayback() {
        Track t = current();
        if (t == null) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_dap).setContentTitle(t.title).setContentText(t.artist)
                .setContentIntent(session.getController().getSessionActivity()).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous, "Anterior", action("previous", 1)).build())
                .addAction(new Notification.Action.Builder(isPlaying() ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        "Reproduzir ou pausar", action("toggle", 2)).build())
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next, "Próxima", action("next", 3)).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        startForeground(NOTIFICATION, b.build());
        foreground = true;
    }
    private void removeForeground() {
        if (foreground) { stopForeground(true); foreground = false; }
    }
    @Override public void onDestroy() {
        unregisterReceiver(noisy);
        releasePlayer();
        audio.abandonAudioFocus(this);
        session.release();
        removeForeground();
        super.onDestroy();
    }
}
