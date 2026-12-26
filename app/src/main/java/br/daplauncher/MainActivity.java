package br.daplauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.ContentObserver;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.Settings;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.widget.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.json.JSONArray;

public final class MainActivity extends Activity {
    private static final int WHITE=0xfff5f3fa, MUTED=0xffc4bdcf, ACCENT=0xffc8b8ff, PANEL=0x36ffffff;
    private static final int PERMISSION=10, IMPORT_AUDIO=11, IMPORT_LRC=12, IMPORT_APP_ICON=13, IMPORT_COVER=14,
            IMPORT_RETRO_WALLPAPER=15;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService lyricsWorker=Executors.newSingleThreadExecutor();
    private final ExecutorService translationWorker=Executors.newSingleThreadExecutor();
    private final ThreadPoolExecutor artWorker = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>());
    private final ArrayList<Future<?>> themeArtworkTasks=new ArrayList<>();
    private Future<?> artworkTask;
    private DeviceProfile profile;
    private AppIconLoader appIcons;
    private ArrayList<AppEntry> appEntries;
    private ComponentName editingAppIcon;
    private boolean packageObserverRegistered;
    private final BroadcastReceiver packageObserver=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            appEntries=null;
            if(appIcons!=null) appIcons.clear();
            if(page.equals("apps")) { if(started) render(); else pendingRender=true; }
        }
    };
    private final ArrayList<Track> tracks = new ArrayList<>();
    private PlaybackService service;
    private Track lastTrack;
    private boolean bound, dragging, volumeDragging, scanning, scanAgain, libraryLoaded, scanPermission, observing, started, pendingRender;
    private final HashMap<String,ImportedTrack> importedCache=new HashMap<>();
    private final Runnable scanDebounced=()->{ if(started) scan(); };
    private final ContentObserver mediaObserver=new ContentObserver(handler) {
        @Override public void onChange(boolean selfChange) {
            handler.removeCallbacks(scanDebounced);
            handler.postDelayed(scanDebounced,1200);
        }
    };
    private String page="player", drawnKey="", search="", appSearch="";
    private String pendingArtworkKey="";
    private long artId=Long.MIN_VALUE;
    private int artRevision, artLoadGeneration;
    private Bitmap artwork;
    private ArtworkBackground background;
    private FrameLayout root;
    private FrameLayout playerCard;
    private View immersiveScrim;
    private LinearLayout immersiveLyricsStrip;
    private final ArrayList<View> immersiveButtons=new ArrayList<>();
    private final ArrayList<TextView> immersiveTextViews=new ArrayList<>();
    private final ArrayList<PlayerIcon> immersiveIcons=new ArrayList<>();
    private boolean immersiveDarkUi;
    private boolean immersiveLyricsHidden;
    private TextView immersiveAppTitle;
    private LinearLayout body;
    private SeekBar seek;
    private SeekBar volumeSeek;
    private TextView elapsed, total;
    private TextView speedBadge;
    private LinearLayout lyricsCard;
    private TextView lyricHeading, lyricCurrent, lyricSecondary, romanizeButton;
    private PlayerIcon lyricsToggle;
    private TextView lyricsImportButton, lyricsTranslateButton;
    private android.animation.ValueAnimator lyricsSizeAnimator;
    private List<LrcLyrics.Line> lyricLines=Collections.emptyList();
    private final HashMap<String,String> lyricTranslations=new HashMap<>();
    private final HashMap<String,String> translationErrors=new HashMap<>();
    private final HashSet<String> pendingTranslations=new HashSet<>();
    private final HashSet<String> failedTranslations=new HashSet<>();
    private final HashSet<String> fullTranslationAttempts=new HashSet<>();
    private String lyricTrackKey="", lyricLoadIdentity="", lyricSourceLabel="", pendingLyricKey="";
    private String translationSource="en", translationTarget="pt";
    private String clockPosition="right", homeStyle="poster";
    private boolean rendering, renderAgain;
    private int lyricGeneration, displayedLyricIndex=Integer.MIN_VALUE;
    private boolean translationEnabled, lyricLoading, romanizationEnabled=true, lyricsExpanded=true;
    private AlertDialog activeDialog;
    private boolean homeRequested;
    private SystemBack systemBack;
    private ImageView cover;
    private LinearLayout results;
    private TrackAdapter trackAdapter;
    private MediaSources sources;
    private LinearLayout clockBadge;
    private TextView clockTime, clockDate;
    private PixelClockView pixelClock;
    private long clockMinute=Long.MIN_VALUE;
    private ArtworkScene artworkScene;
    private RetroDiscView retroDisc;
    private ImageView retroWallpaper;
    private WebView youtubeView;
    private String youtubeEmbed="", youtubeInput="";
    private String musicSearchQuery="", coverSearchTargetKey="";
    private final ArrayList<OnlineMusicResult> onlineMusicResults=new ArrayList<>();
    private boolean onlineMusicSearchPending;
    private int onlineMusicSearchGeneration;
    private static final String[] LYRIC_LANGUAGE_NAMES={"Português","English","Español","Français","Deutsch",
            "Italiano","日本語","한국어","中文","Русский","العربية","हिन्दी"};
    private static final String[] LYRIC_LANGUAGE_CODES={"pt","en","es","fr","de","it","ja","ko","zh","ru","ar","hi"};

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            service=((PlaybackService.LocalBinder)binder).service();
            if (started && (page.equals("queue") || (page.equals("player") && !playerKey().equals(drawnKey)))) render();
        }
        @Override public void onServiceDisconnected(ComponentName name) { service=null; }
    };
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            sources.refresh(false,service!=null && service.isPlaying());
            if(sources.current()!=null && MediaSources.playing(sources.current()) && service!=null && service.isPlaying()) service.pause();
            if (page.equals("player")) {
                updateClock();
                if(immersiveAppTitle!=null) immersiveAppTitle.setText(immersivePlayerName());
                String key=playerKey();
                if (!key.equals(drawnKey) && !dragging && !volumeDragging) render();
                updateProgress();
                if(isBetaBuild()) updateLyrics();
            }
            long delay=page.equals("player") ? (playingNow()?1000:2000) : 4000;
            handler.postDelayed(this, delay);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        profile=new DeviceProfile(this);
        appIcons=new AppIconLoader(this,profile);
        IntentFilter packages=new IntentFilter();
        packages.addAction(Intent.ACTION_PACKAGE_ADDED); packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packages.addAction(Intent.ACTION_PACKAGE_CHANGED); packages.addDataScheme("package");
        if(Build.VERSION.SDK_INT>=33) registerReceiver(packageObserver,packages,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(packageObserver,packages);
        packageObserverRegistered=true;
        sources=new MediaSources(this);
        sources.setChangeListener(()->{
            if(!started || !page.equals("player")) return;
            if(!playerKey().equals(drawnKey)) render();
        });
        android.content.SharedPreferences displayPrefs=getSharedPreferences("display_preferences",MODE_PRIVATE);
        clockPosition=displayPrefs.getString("clock_position","right");
        if(!displayPrefs.getBoolean("poster_theme_v1_seen",false)) {
            homeStyle="poster";
            displayPrefs.edit().putString("home_style","poster").putBoolean("poster_theme_v1_seen",true).apply();
        } else {
            homeStyle=displayPrefs.getString("home_style","poster");
            if("cards".equals(homeStyle)) {
                homeStyle="poster";
                displayPrefs.edit().putString("home_style",homeStyle).apply();
            }
        }
        if(!displayPrefs.getBoolean("night_theme_v1_seen",false)) {
            homeStyle="night";
            displayPrefs.edit().putString("home_style",homeStyle).putBoolean("night_theme_v1_seen",true).apply();
            getSharedPreferences("beta_lyrics",MODE_PRIVATE).edit().putBoolean("expanded",false).apply();
        }
        if(isBetaBuild()) {
            android.content.SharedPreferences prefs=getSharedPreferences("beta_lyrics",MODE_PRIVATE);
            if(!prefs.getBoolean("auto_source_default_v1",false)) {
                translationSource="auto";
                prefs.edit().putString("source","auto").putBoolean("auto_source_default_v1",true).apply();
            } else translationSource=prefs.getString("source","auto");
            translationTarget=prefs.getString("target","pt");
            translationEnabled=prefs.getBoolean("translate",false);
            romanizationEnabled=prefs.getBoolean("romanize",true);
            lyricsExpanded=prefs.getBoolean("expanded",true);
            immersiveLyricsHidden=getSharedPreferences("immersive",MODE_PRIVATE).getBoolean("lyrics_hidden",false);
        }
        if(Build.VERSION.SDK_INT>=33) systemBack=new SystemBack(this,()->{
            if(!page.equals("player")) navigate("player");
        });
        getWindow().setStatusBarColor(0xff1d1b26);
        getWindow().setNavigationBarColor(0xff17151e);
        if (state != null && !isHomeIntent(getIntent())) {
            page=state.getString("page", "player");
            if(page.equals("options")) page="player";
        }
        render();
    }
    private boolean isHomeIntent(Intent intent) {
        return intent!=null && Intent.ACTION_MAIN.equals(intent.getAction()) &&
                intent.hasCategory(Intent.CATEGORY_HOME);
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent);
        if(isHomeIntent(intent)) homeRequested=true;
    }
    private void returnToHome() {
        if(activeDialog!=null) { activeDialog.dismiss(); activeDialog=null; }
        if(!page.equals("player")) navigate("player");
    }
    private void trackDialog(AlertDialog dialog) {
        if(activeDialog!=null && activeDialog!=dialog) activeDialog.dismiss();
        activeDialog=dialog;
        dialog.setOnDismissListener(d->{ if(activeDialog==dialog) activeDialog=null; });
    }
    private void showDialog(AlertDialog.Builder builder) {
        AlertDialog dialog=builder.create();
        trackDialog(dialog); dialog.show();
    }
    private boolean isDefaultHome() {
        return HomeSetupActivity.isHome(this);
    }
    private void requestHomeRole() {
        if(isDefaultHome()) {
            Toast.makeText(this,"DAP já é a tela inicial.",Toast.LENGTH_SHORT).show(); return;
        }
        startActivity(new Intent(this,HomeSetupActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
    }
    @Override protected void onPostResume() {
        super.onPostResume();
        if(homeRequested) { homeRequested=false; returnToHome(); }
        if(!isFinishing() && !isDefaultHome() &&
                !getSharedPreferences("home",MODE_PRIVATE).getBoolean("offered",false)) {
            getSharedPreferences("home",MODE_PRIVATE).edit().putBoolean("offered",true).apply();
            showDialog(new AlertDialog.Builder(this).setTitle("Usar DAP como tela inicial?")
                    .setMessage("Escolha o LaunchDAP como aplicativo de início para voltar à tela de música ao usar o botão ou gesto Início.")
                    .setNegativeButton("Agora não",null)
                    .setPositiveButton("Escolher",(d,w)->requestHomeRole()));
        }
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out); out.putString("page", page);
    }
    @Override protected void onStart() {
        super.onStart();
        started=true;
        sources.start(service!=null && service.isPlaying());
        if(!bound) bound=bindService(new Intent(this, PlaybackService.class), connection, BIND_AUTO_CREATE);
        if(page.equals("youtube") || pendingRender) {
            pendingRender=false; render();
        }
        observeMedia();
        if(!libraryLoaded || scanPermission!=hasMusicPermission()) scan();
        loadArtwork(current());
        handler.post(tick);
    }
    @Override protected void onStop() {
        if(activeDialog!=null) { activeDialog.dismiss(); activeDialog=null; }
        handler.removeCallbacks(tick);
        handler.removeCallbacks(scanDebounced);
        started=false;
        if(observing) { getContentResolver().unregisterContentObserver(mediaObserver); observing=false; }
        disposeYouTube();
        youtubeEmbed="";
        // Keep the home view, artwork and media connection through system gestures.
        super.onStop();
    }
    @Override protected void onDestroy() {
        if(bound) { unbindService(connection); bound=false; service=null; }
        sources.stop(); clearArtwork();
        if(systemBack!=null) systemBack.update(false);
        if(packageObserverRegistered) unregisterReceiver(packageObserver);
        if(appIcons!=null) appIcons.close();
        disposeYouTube(); io.shutdownNow(); artWorker.shutdownNow(); lyricsWorker.shutdownNow(); translationWorker.shutdownNow();
        handler.removeCallbacksAndMessages(null); super.onDestroy();
    }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if(level>=TRIM_MEMORY_RUNNING_LOW && appIcons!=null) appIcons.clear();
        if(!started && level!=TRIM_MEMORY_UI_HIDDEN && level>=TRIM_MEMORY_RUNNING_LOW) clearArtwork();
    }
    @Override public void onLowMemory() {
        super.onLowMemory();
        if(appIcons!=null) appIcons.clear();
        if(!started) clearArtwork();
    }
    private void observeMedia() {
        if(!started || observing || !hasMusicPermission()) return;
        try {
            getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,true,mediaObserver);
            observing=true;
        } catch(RuntimeException ignored) { }
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if(started) render();
    }
    @Override public void onBackPressed() {
        if (!page.equals("player")) navigate("player");
    }

    private int dp(float n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private int androidThemeColor(String name,int fallback) {
        int id=getResources().getIdentifier(name,"color","android");
        if(id!=0) try { return getResources().getColor(id); } catch(RuntimeException ignored) { }
        return fallback;
    }
    private int systemThemeAccent() {
        int color=androidThemeColor("system_accent1_600",0);
        if(color!=0) return color|0xff000000;
        android.util.TypedValue value=new android.util.TypedValue();
        return getTheme().resolveAttribute(android.R.attr.colorAccent,value,true)?value.data|0xff000000:0xff7965a8;
    }
    private int systemThemeSurface() {
        int color=androidThemeColor("system_neutral1_900",0);
        if(color!=0) return color|0xff000000;
        android.util.TypedValue value=new android.util.TypedValue();
        if(getTheme().resolveAttribute(android.R.attr.colorBackground,value,true)) return value.data|0xff000000;
        return 0xff17171c;
    }
    private int systemThemeRaisedSurface() {
        int color=androidThemeColor("system_neutral2_800",0);
        if(color!=0) return color|0xff000000;
        int base=systemThemeSurface(), accent=systemThemeAccent();
        return Color.rgb((int)(Color.red(base)*.82f+Color.red(accent)*.18f),
                (int)(Color.green(base)*.82f+Color.green(accent)*.18f),
                (int)(Color.blue(base)*.82f+Color.blue(accent)*.18f));
    }
    private GradientDrawable themeDialogSurface(float radius) {
        GradientDrawable surface=shape(systemThemeSurface(),radius);
        surface.setStroke(dp(1),0x663c3c3c);
        return surface;
    }
    private GradientDrawable shape(int color, float radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private Typeface retroTypeface() {
        return Typeface.MONOSPACE;
    }
    private LinearLayout column() {
        LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private LinearLayout row() {
        LinearLayout l=new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private TextView label(String value, float size, int color, boolean bold) {
        TextView t=new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
    private void add(LinearLayout parent, View child, int w, int h) {
        parent.addView(child, w < 0 ? w : dp(w), h < 0 ? h : dp(h));
    }
    private void gap(LinearLayout parent, int size) {
        add(parent, new View(this), 1, size);
    }
    private void horizontalGap(LinearLayout parent, int size) {
        add(parent, new View(this), size, 1);
    }
    private PlayerIcon icon(String kind, int color, float size, String description, Runnable action) {
        PlayerIcon v=new PlayerIcon(this, kind, color, size);
        v.setContentDescription(description);
        v.setOnClickListener(w -> action.run());
        return v;
    }
    private void enableThemeSwitchLongPress(ArtworkScene scene) {
        scene.setOnLongClickListener(view->{ showHomeStyleSettings(); return true; });
    }
    private void attachTitleSearch(TextView title) {
        title.setLongClickable(true);
        title.setContentDescription("Segure para pesquisar músicas e capas");
        title.setOnLongClickListener(view->{ openMusicSearch(); return true; });
    }
    private void attachArtistLaunch(TextView artist) {
        artist.setLongClickable(true);
        artist.setContentDescription("Segure para abrir o aplicativo que está tocando");
        artist.setOnLongClickListener(view->{ openCurrentPlayerApp(); return true; });
    }
    private void openCurrentPlayerApp() {
        MediaController controller=sources==null?null:sources.current();
        String packageName=controller==null?null:controller.getPackageName();
        if(packageName==null || packageName.isEmpty()) {
            Toast.makeText(this,"Esta faixa está tocando pela biblioteca do LaunchDAP.",Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent launch=getPackageManager().getLaunchIntentForPackage(packageName);
            if(launch!=null) { launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(launch); }
            else startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:"+packageName)));
        } catch(ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this,"Não consegui abrir o aplicativo do player.",Toast.LENGTH_SHORT).show();
        }
    }
    private void openMusicSearch() {
        Track active=current();
        musicSearchQuery=active==null?"":(active.title+" "+active.artist).trim();
        coverSearchTargetKey=artworkKey(active);
        onlineMusicResults.clear(); onlineMusicSearchPending=false; onlineMusicSearchGeneration++;
        navigate("music_search");
        if(!musicSearchQuery.isEmpty()) startOnlineMusicSearch(musicSearchQuery);
    }
    private void navigate(String destination) {
        if(page.equals("youtube") && !destination.equals("youtube")) youtubeEmbed="";
        page=destination; search=""; dragging=false; render();
    }
    private void render() {
        if(rendering) { renderAgain=true; return; }
        rendering=true;
        try { renderContent(); }
        finally {
            rendering=false;
            if(renderAgain) { renderAgain=false; handler.post(this::render); }
        }
    }
    private void renderContent() {
        applyThemeOrientation();
        clearThemeArtworkTasks();
        disposeYouTube();
        if(systemBack!=null) systemBack.update(true);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if(page.equals("player")) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarDividerColor(Color.TRANSPARENT);
            if(Build.VERSION.SDK_INT>=29) {
                getWindow().setStatusBarContrastEnforced(false);
                getWindow().setNavigationBarContrastEnforced(false);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            getWindow().setStatusBarColor(0xff17151e);
            getWindow().setNavigationBarColor(0xff17151e);
        }
        drawnKey=playerKey();
        root=new FrameLayout(this);
        background=new ArtworkBackground(this);
        background.setHomeStyle(homeStyle,systemThemeAccent());
        background.setArtwork(artwork);
        background.setVisibility(View.VISIBLE);
        root.setBackgroundColor(0xff080809);
        root.addView(background, new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);
        root.setAlpha(.96f);
        root.animate().alpha(1f).setDuration(150).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        seek=null; volumeSeek=null; cover=null; elapsed=null; total=null; speedBadge=null; results=null; trackAdapter=null;
        artworkScene=null; retroDisc=null; retroWallpaper=null; playerCard=null; clockBadge=null; clockTime=null; clockDate=null; pixelClock=null; clockMinute=Long.MIN_VALUE;
        immersiveScrim=null; immersiveLyricsStrip=null; immersiveButtons.clear(); immersiveTextViews.clear(); immersiveIcons.clear();
        immersiveAppTitle=null; immersiveDarkUi=false;
        lyricsCard=null; lyricHeading=null; lyricCurrent=null; lyricSecondary=null; romanizeButton=null;
        lyricsToggle=null; lyricsImportButton=null; lyricsTranslateButton=null;
        displayedLyricIndex=Integer.MIN_VALUE;
        if (page.equals("player")) renderPlayer();
        else renderSubpage();
    }
    private Track current() {
        MediaController external=sources==null?null:sources.current();
        if(external!=null) {
            String key=MediaSources.key(external);
            long id=Long.MIN_VALUE | (key.hashCode() & 0x7fffffffL);
            lastTrack=new Track(id,0,MediaSources.duration(external),MediaSources.title(external),
                    MediaSources.artist(external),"",null);
            return lastTrack;
        }
        if (service != null && service.current()!=null) lastTrack=service.current();
        return lastTrack;
    }
    private String playerKey() {
        Track t=current();
        StringBuilder key=new StringBuilder(t==null?"empty":Long.toString(t.id));
        key.append(':').append(playingNow()).append(':').append(t!=null && isFavorite())
                .append(':').append(sources!=null && sources.hasAccess()).append(':').append(sources==null?0:sources.revision());
        if(sources!=null) for(MediaController c:sources.playingList()) key.append('|').append(MediaSources.key(c));
        return key.toString();
    }
    private void renderPlayer() {
        Track track=current();
        loadArtwork(track);
        if("retro".equals(homeStyle)) { renderRetroThemePlayer(track); return; }
        LinearLayout stage=column();
        int screenWidth=getResources().getDisplayMetrics().widthPixels;
        int screenHeight=getResources().getDisplayMetrics().heightPixels;
        boolean landscape=screenWidth>screenHeight;
        boolean posterTheme="poster".equals(homeStyle);
        if(posterTheme && !landscape) { renderIllustrationThemePlayer(track); return; }
        if("night".equals(homeStyle) && !landscape) { renderNightThemePlayer(track); return; }
        stage.setOrientation(landscape?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        int statusResource=getResources().getIdentifier("status_bar_height","dimen","android");
        int statusHeight=statusResource==0?0:getResources().getDimensionPixelSize(statusResource);
        root.addView(stage,new FrameLayout.LayoutParams(-1,-1));
        root.setOnApplyWindowInsetsListener((view,insets)->{
            int bottom=insets.getSystemWindowInsetBottom();
            if(stage.getPaddingBottom()!=bottom) stage.setPadding(0,0,0,bottom);
            return insets;
        });
        root.requestApplyInsets();

        boolean compact=getResources().getDisplayMetrics().heightPixels < dp(680);
        FrameLayout artStage=new FrameLayout(this);
        if(landscape) stage.addView(artStage,new LinearLayout.LayoutParams(0,-1,.47f));
        else stage.addView(artStage,new LinearLayout.LayoutParams(-1,0,posterTheme?1.08f:1f));
        artworkScene=new ArtworkScene(this);
        artworkScene.setArtwork(artwork);
        artworkScene.setSwipeListener(new ArtworkScene.SwipeListener() {
            @Override public void onPrevious() { skip(false); }
            @Override public void onNext() { skip(true); }
        });
        enableThemeSwitchLongPress(artworkScene);
        artStage.addView(artworkScene,new FrameLayout.LayoutParams(-1,-1));

        if(!posterTheme && !"hidden".equals(clockPosition)) {
            LinearLayout clock=row(); clockBadge=clock; clock.setGravity(Gravity.CENTER);
            clock.setPadding(dp(11),dp(3),dp(11),dp(3)); clock.setMinimumHeight(dp(42));
            clock.setBackground(translucentAlbumPill(22)); clock.setElevation(dp(2));
            clockTime=label("",16,0xffffffff,true); clockTime.setSingleLine(true);
            clockTime.setEllipsize(android.text.TextUtils.TruncateAt.END);
            clockTime.setMaxWidth(dp(82));
            clockDate=label("",14,0xffd4cbd0,false); clockDate.setSingleLine(true);
            clockDate.setEllipsize(android.text.TextUtils.TruncateAt.END);
            clockDate.setMaxWidth(Math.max(dp(90),screenWidth-dp(150)));
            clock.addView(clockTime); horizontalGap(clock,dp(8)); clock.addView(clockDate);
            int clockGravity="left".equals(clockPosition)?Gravity.TOP|Gravity.LEFT:
                    "center".equals(clockPosition)?Gravity.TOP|Gravity.CENTER_HORIZONTAL:Gravity.TOP|Gravity.RIGHT;
            FrameLayout.LayoutParams clockParams=new FrameLayout.LayoutParams(-2,dp(42),clockGravity);
            clockParams.topMargin=statusHeight+dp(8);
            if("left".equals(clockPosition)) clockParams.leftMargin=dp(18);
            else if("right".equals(clockPosition)) clockParams.rightMargin=dp(18);
            root.addView(clock,clockParams);
            updateClock();
        }
        if(isBetaBuild() && !posterTheme && !"night".equals(homeStyle)) {
            addLyricsCard(artStage);
            artStage.post(()->{
                if(lyricsCard!=null && lyricsCard.getParent()==artStage)
                    setLyricsExpanded(lyricsExpanded,false,false);
            });
        }

        LinearLayout bottom=column();
        bottom.setPadding(dp(landscape?13:23),0,dp(landscape?13:23),0);
        if(landscape) {
            bottom.setGravity(Gravity.CENTER_VERTICAL);
            stage.addView(bottom,new LinearLayout.LayoutParams(0,-1,.53f));
        } else add(stage,bottom,-1,-2);
        gap(bottom,compact?6:11);
        int widthDp=Math.round(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density);
        int contentWidth=landscape?Math.round(screenWidth*.53f):screenWidth-dp(46);

        LinearLayout info=row();
        LinearLayout names=column();
        names.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title=label(track==null?"Sua música":track.title,compact?21:25,0xffffffff,true);
        attachTitleSearch(title);
        title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        title.setMaxWidth(Math.max(dp(100),contentWidth-dp(76)));
        add(names,title,-1,-2);
        if(track!=null) {
            TextView artist=label(track.artist,16,0xffc9bdc0,false);
            attachArtistLaunch(artist);
            artist.setSingleLine(true); artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
            artist.setGravity(Gravity.CENTER);
            add(names,artist,-1,-2);
        }
        add(info,new View(this),32,1);
        info.addView(names,new LinearLayout.LayoutParams(0,-2,1));
        PlayerIcon favorite=icon("star",0xff18151a,15,"Favoritar faixa",()->{
            if(current()!=null) { toggleFavorite(); render(); }
        });
        favorite.setBackground(shape(isFavorite()?ACCENT:0xffffffff,28));
        LinearLayout actions=row(); actions.setGravity(Gravity.CENTER);
        add(actions,favorite,30,30);
        info.addView(actions,new LinearLayout.LayoutParams(dp(32),-2));
        add(bottom,info,-1,compact?58:64);

        gap(bottom,landscape?12:compact?10:16);
        seek=new SeekBar(this);
        seek.setMax(1000); seek.setThumb(null); seek.setSplitTrack(false);
        android.graphics.drawable.LayerDrawable layers=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{shape(0x66ffffff,8),
                        new android.graphics.drawable.ClipDrawable(shape(0xffffffff,8),Gravity.LEFT,android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        layers.setId(0,android.R.id.background); layers.setId(1,android.R.id.progress);
        layers.setLayerHeight(0,dp(5)); layers.setLayerHeight(1,dp(5));
        layers.setLayerGravity(0,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        layers.setLayerGravity(1,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        seek.setProgressDrawable(layers); seek.setPadding(0,0,0,0);
        seek.setContentDescription("Posição da música");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean user) { }
            public void onStartTrackingTouch(SeekBar bar) { dragging=true; }
            public void onStopTrackingTouch(SeekBar bar) {
                seekNow(durationNow()*bar.getProgress()/1000); dragging=false;
            }
        });
        add(bottom,seek,-1,26);
        gap(bottom,landscape?14:compact?10:16);
        LinearLayout controls=row(); controls.setGravity(Gravity.CENTER);
        int buttonWidth=widthDp<340?42:48, buttonGap=widthDp<340?9:14;
        int transportColor=0xcaffffff;
        add(controls,icon("rewind",transportColor,widthDp<340?23:25,"Faixa anterior",()->skip(false)),buttonWidth,48);
        horizontalGap(controls,buttonGap);
        add(controls,icon(playingNow()?"pause":"play",transportColor,widthDp<340?23:25,
                "Reproduzir ou pausar",this::togglePlayback),buttonWidth,48);
        horizontalGap(controls,buttonGap);
        add(controls,icon("forward",transportColor,widthDp<340?23:25,"Próxima faixa",()->skip(true)),buttonWidth,48);
        add(bottom,controls,-1,50);
        gap(bottom,landscape?14:compact?10:15);
        LinearLayout volumeRow=row();
        add(volumeRow,icon("volume",MUTED,17,"Volume da música",()->{}),26,24);
        volumeSeek=new SeekBar(this);
        volumeSeek.setMax(100); volumeSeek.setThumb(null); volumeSeek.setSplitTrack(false);
        android.graphics.drawable.LayerDrawable volumeLayers=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{shape(0x66ffffff,8),
                        new android.graphics.drawable.ClipDrawable(shape(0xffffffff,8),Gravity.LEFT,
                                android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        volumeLayers.setId(0,android.R.id.background); volumeLayers.setId(1,android.R.id.progress);
        volumeLayers.setLayerHeight(0,dp(5)); volumeLayers.setLayerHeight(1,dp(5));
        volumeLayers.setLayerGravity(0,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        volumeLayers.setLayerGravity(1,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        volumeSeek.setProgressDrawable(volumeLayers); volumeSeek.setPadding(0,0,0,0);
        volumeSeek.setContentDescription("Volume da música");
        volumeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean user) {
                if(user) setMusicVolume(value);
            }
            public void onStartTrackingTouch(SeekBar bar) { volumeDragging=true; }
            public void onStopTrackingTouch(SeekBar bar) { volumeDragging=false; updateVolumeBar(); }
        });
        volumeRow.addView(volumeSeek,new LinearLayout.LayoutParams(0,dp(24),1));
        add(bottom,volumeRow,-1,26);
        gap(bottom,compact?9:11);
        LinearLayout speedRow=row(); speedRow.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        speedBadge=label("",10,WHITE,true);
        speedBadge.setGravity(Gravity.CENTER); styleSpeedBadge();
        speedBadge.setOnClickListener(v->showPlaybackAdjustments());
        speedBadge.setContentDescription("Velocidade e ritmo");
        speedBadge.setTooltipText("Velocidade e ritmo");
        add(speedRow,speedBadge,widthDp<340?48:52,22);
        add(bottom,speedRow,-1,24);
        updateSpeedBadge();
        gap(bottom,compact?7:9);
        LinearLayout menu=row(); menu.setGravity(Gravity.CENTER);
        menu.addView(icon("star4",WHITE,21,"Abrir gaveta de aplicativos",this::openAppDrawer),
                new LinearLayout.LayoutParams(dp(70),-1));
        add(bottom,menu,-1,compact?36:44);
        if(isBetaBuild() && "night".equals(homeStyle)) {
            addNightLyricsLine(bottom,52);
        }
        if("night".equals(homeStyle)) updateImmersiveColors();
        updateProgress();
        updateVolumeBar();
        if(isBetaBuild()) updateLyrics();
    }
    private void applyThemeOrientation() {
        int target="album".equals(homeStyle)?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED:
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        if(getRequestedOrientation()!=target) setRequestedOrientation(target);
    }
    private void renderIllustrationThemePlayer(Track active) {
        int screenWidth=getResources().getDisplayMetrics().widthPixels;
        int screenHeight=getResources().getDisplayMetrics().heightPixels;
        boolean brightControls=isArtworkBright(artwork);
        int primaryControl=brightControls?0xff151515:WHITE;
        int secondaryControl=brightControls?0xff3d3d3d:0xfff2edf0;
        int mutedControl=brightControls?0xb3000000:0xcfffffff;
        int base=background==null?0xff5d7890:background.dominantColor();
        root.setBackground(shape(base,24));
        root.setClipToOutline(true);

        int artHeight=Math.round(screenHeight*.60f);
        FrameLayout artStage=new FrameLayout(this);
        root.addView(artStage,new FrameLayout.LayoutParams(-1,artHeight,Gravity.TOP));
        artworkScene=new ArtworkScene(this);
        artworkScene.setArtwork(artwork);
        artworkScene.setSwipeListener(new ArtworkScene.SwipeListener() {
            @Override public void onPrevious() { skip(false); }
            @Override public void onNext() { skip(true); }
        });
        enableThemeSwitchLongPress(artworkScene);
        artStage.addView(artworkScene,new FrameLayout.LayoutParams(-1,-1));

        int statusResource=getResources().getIdentifier("status_bar_height","dimen","android");
        int statusHeight=statusResource==0?0:getResources().getDimensionPixelSize(statusResource);
        PlayerIcon back=icon("back",primaryControl,13,"Voltar",this::onBackPressed);
        FrameLayout.LayoutParams backParams=new FrameLayout.LayoutParams(dp(35),dp(34),Gravity.TOP|Gravity.LEFT);
        backParams.leftMargin=dp(8); backParams.topMargin=statusHeight+dp(1);
        root.addView(back,backParams);
        TextView recentlyAdded=label("Tocando agora",9,primaryControl,true);
        recentlyAdded.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams headerParams=new FrameLayout.LayoutParams(-2,dp(30),Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        headerParams.topMargin=statusHeight+dp(3); root.addView(recentlyAdded,headerParams);

        LinearLayout details=column();
        int horizontal=screenWidth<dp(360)?dp(16):dp(23);
        details.setPadding(horizontal,dp(5),horizontal,dp(4));
        FrameLayout.LayoutParams detailParams=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        detailParams.bottomMargin=dp(18);
        root.addView(details,detailParams);

        TextView title=label(active==null?"Sua música":active.title,30,primaryControl,true);
        attachTitleSearch(title);
        title.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
        title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
        add(details,title,-1,37);
        TextView artist=label(active==null?"Escolha uma faixa":active.artist,17,secondaryControl,false);
        attachArtistLaunch(artist);
        artist.setSingleLine(true); artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(details,artist,-1,24);
        String metadata=active==null?"":active.format.isEmpty()?active.album:active.format+(active.album.isEmpty()?"":" · "+active.album);
        TextView meta=label(metadata,10,mutedControl,false);
        meta.setSingleLine(true); meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(details,meta,-1,20);
        gap(details,5);

        LinearLayout progressRow=row(); progressRow.setGravity(Gravity.CENTER_VERTICAL);
        seek=new SeekBar(this); seek.setMax(1000); seek.setThumb(shape(primaryControl,6));
        seek.setThumbOffset(dp(6)); seek.setSplitTrack(false); seek.setProgressDrawable(posterProgressDrawable(brightControls));
        seek.setPadding(0,0,0,0); seek.setContentDescription("Posição da música");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser) { }
            public void onStartTrackingTouch(SeekBar bar) { dragging=true; }
            public void onStopTrackingTouch(SeekBar bar) { seekNow(durationNow()*bar.getProgress()/1000); dragging=false; }
        });
        progressRow.addView(seek,new LinearLayout.LayoutParams(0,dp(34),1));
        horizontalGap(progressRow,10);
        PlayerIcon play=icon(playingNow()?"pause":"play",0xff18151a,20,
                "Reproduzir ou pausar",()->{
                    if(current()==null) navigate("library"); else togglePlayback();
                });
        if(brightControls) play.setBackgroundColor(Color.TRANSPARENT);
        else play.setBackground(shape(WHITE,26));
        add(progressRow,play,47,47);
        add(details,progressRow,-1,48);

        LinearLayout times=row(); times.setGravity(Gravity.CENTER_VERTICAL);
        elapsed=label(time(positionNow()),12,primaryControl,false);
        total=label(time(durationNow()),12,primaryControl,false);
        times.addView(elapsed,new LinearLayout.LayoutParams(0,dp(20),1));
        times.addView(total);
        times.addView(new View(this),new LinearLayout.LayoutParams(dp(57),1));
        add(details,times,-1,20);
        gap(details,5);

        LinearLayout actions=row(); actions.setGravity(Gravity.CENTER_VERTICAL);
        boolean favorited=isFavorite();
        PlayerIcon favorite=icon(favorited?"heartFill":"heart",
                brightControls?primaryControl:(favorited?0xff17131a:WHITE),15,"Favoritar faixa",()->{
            if(current()!=null) { toggleFavorite(); render(); }
        });
        if(brightControls) favorite.setBackgroundColor(Color.TRANSPARENT);
        else favorite.setBackground(shape(favorited?WHITE:0x44ffffff,20));
        add(actions,favorite,32,32);
        horizontalGap(actions,8);
        PlayerIcon shuffle=icon("shuffle",primaryControl,14,"Alternar reprodução aleatória",this::toggleShuffle);
        if(brightControls) shuffle.setBackgroundColor(Color.TRANSPARENT);
        else shuffle.setBackground(shape(isShuffleEnabled()?0x66ffffff:0x33ffffff,20));
        add(actions,shuffle,32,32);
        actions.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        add(actions,icon("rewind",primaryControl,17,"Faixa anterior",()->skip(false)),36,36);
        add(actions,icon("forward",primaryControl,17,"Próxima faixa",()->skip(true)),36,36);
        add(details,actions,-1,38);
        gap(details,3);

        LinearLayout volume=row(); volume.setGravity(Gravity.CENTER_VERTICAL);
        add(volume,icon("volume",mutedControl,15,"Volume da música",()->{}),24,24);
        horizontalGap(volume,5);
        volumeSeek=new SeekBar(this); volumeSeek.setMax(100); volumeSeek.setThumb(shape(WHITE,5));
        volumeSeek.setThumbOffset(dp(5)); volumeSeek.setSplitTrack(false);
        volumeSeek.setProgressDrawable(posterProgressDrawable(brightControls)); volumeSeek.setPadding(0,0,0,0);
        volumeSeek.setThumb(shape(primaryControl,5));
        volumeSeek.setContentDescription("Volume da música");
        volumeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser) { if(fromUser) setMusicVolume(value); }
            public void onStartTrackingTouch(SeekBar bar) { volumeDragging=true; }
            public void onStopTrackingTouch(SeekBar bar) { volumeDragging=false; updateVolumeBar(); }
        });
        volume.addView(volumeSeek,new LinearLayout.LayoutParams(0,dp(26),1));
        horizontalGap(volume,9);
        speedBadge=label("1,0x",10,primaryControl,true); speedBadge.setGravity(Gravity.CENTER);
        styleSpeedBadge();
        if(brightControls) { speedBadge.setBackgroundColor(Color.TRANSPARENT); speedBadge.setTextColor(primaryControl); }
        speedBadge.setOnClickListener(v->showPlaybackAdjustments());
        speedBadge.setContentDescription("Velocidade e ritmo");
        add(volume,speedBadge,48,23);
        add(details,volume,-1,27);
        gap(details,2);

        LinearLayout dock=row(); dock.setGravity(Gravity.CENTER);
        dock.addView(icon("star4",primaryControl,18,"Abrir gaveta de aplicativos",this::openAppDrawer),
                new LinearLayout.LayoutParams(dp(54),dp(31)));
        add(details,dock,-1,31);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            FrameLayout.LayoutParams params=(FrameLayout.LayoutParams)details.getLayoutParams();
            int bottom=dp(8)+insets.getSystemWindowInsetBottom();
            if(params.bottomMargin!=bottom) { params.bottomMargin=bottom; details.setLayoutParams(params); }
            return insets;
        });
        root.requestApplyInsets();
        updateProgress(); updateVolumeBar(); updateSpeedBadge();
        if(isBetaBuild()) updateLyrics();
    }

    private void toggleImmersiveLyrics() {
        if(immersiveLyricsStrip==null || lyricLines.isEmpty()) return;
        if(immersiveLyricsHidden) {
            immersiveLyricsHidden=false;
            getSharedPreferences("immersive",MODE_PRIVATE).edit().putBoolean("lyrics_hidden",false).apply();
            immersiveLyricsStrip.setVisibility(View.VISIBLE);
        } else showImmersiveLyricOptions(immersiveLyricsStrip);
    }
    private void showImmersiveLyricOptions(View anchor) {
        PopupMenu options=new PopupMenu(this,anchor);
        options.getMenu().add("Ver letra completa").setOnMenuItemClickListener(item->{ showFullLyrics(); return true; });
        options.getMenu().add(translationEnabled?"Trocar idioma ou desativar tradução":"Traduzir")
                .setOnMenuItemClickListener(item->{ chooseTranslation(); return true; });
        if(translationEnabled && displayedLyricIndex>=0 && displayedLyricIndex<lyricLines.size()) {
            String retryKey=translationCacheKey(lyricLines.get(displayedLyricIndex).text,translationSource,translationTarget);
            if(failedTranslations.contains(retryKey)) options.getMenu().add("Tentar tradução novamente")
                    .setOnMenuItemClickListener(item->{
                        failedTranslations.remove(retryKey); translationErrors.remove(retryKey);
                        fullTranslationAttempts.remove(fullTranslationJobKey(lyricTrackKey,translationSource,translationTarget));
                        updateLyrics(); return true;
                    });
        }
        options.getMenu().add("Esconder letra").setOnMenuItemClickListener(item->{
            immersiveLyricsHidden=true;
            getSharedPreferences("immersive",MODE_PRIVATE).edit().putBoolean("lyrics_hidden",true).apply();
            if(immersiveLyricsStrip!=null) immersiveLyricsStrip.setVisibility(View.GONE);
            return true;
        });
        options.show();
    }

    private void showFullLyrics() {
        if(lyricLines.isEmpty()) return;
        android.text.SpannableStringBuilder full=new android.text.SpannableStringBuilder();
        int currentIndex=LrcLyrics.indexAt(lyricLines,positionNow());
        for(int i=0;i<lyricLines.size();i++) {
            int start=full.length();
            String original=lyricLines.get(i).text;
            String shown=displayLyricForTheme(original);
            if(translationEnabled) {
                String translated=lyricTranslations.get(translationCacheKey(original,translationSource,translationTarget));
                if(translated!=null && !translated.isEmpty()) shown=translated;
            }
            full.append(shown);
            if(i==currentIndex && full.length()>start) {
                full.setSpan(new android.text.style.ForegroundColorSpan(ACCENT),start,full.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                full.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),start,full.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if(i+1<lyricLines.size()) full.append("\n\n");
        }
        TextView text=label("",16,WHITE,false);
        text.setText(full); text.setSingleLine(false); text.setEllipsize(null);
        text.setPadding(dp(18),dp(14),dp(18),dp(18)); text.setLineSpacing(dp(5),1f);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true);
        int maxHeight=Math.min(dp(540),Math.round(getResources().getDisplayMetrics().heightPixels*.68f));
        scroll.addView(text,new ScrollView.LayoutParams(-1,-2));
        scroll.setLayoutParams(new LinearLayout.LayoutParams(-1,maxHeight));
        showDialog(new AlertDialog.Builder(this).setTitle("Letra completa")
                .setView(scroll)
                .setPositiveButton("Fechar",null));
    }

    private void renderNightThemePlayer(Track active) {
        int screenWidth=getResources().getDisplayMetrics().widthPixels;
        int screenHeight=getResources().getDisplayMetrics().heightPixels;
        root.setBackgroundColor(0xff080808);
        artworkScene=new ArtworkScene(this);
        artworkScene.setArtwork(artwork);
        artworkScene.setSwipeListener(new ArtworkScene.SwipeListener() {
            @Override public void onPrevious() { skip(false); }
            @Override public void onNext() { skip(true); }
        });
        enableThemeSwitchLongPress(artworkScene);
        root.addView(artworkScene,new FrameLayout.LayoutParams(-1,-1));
        immersiveScrim=new View(this);
        immersiveScrim.setBackground(immersiveScrimDrawable());
        root.addView(immersiveScrim,new FrameLayout.LayoutParams(-1,-1));

        int statusResource=getResources().getIdentifier("status_bar_height","dimen","android");
        int statusHeight=statusResource==0?0:getResources().getDimensionPixelSize(statusResource);
        immersiveAppTitle=immersiveLabel(immersivePlayerName(),21,WHITE,true);
        TextView appTitle=immersiveAppTitle;
        appTitle.setContentDescription("Abrir gaveta de aplicativos");
        appTitle.setOnClickListener(v->openAppDrawer());
        FrameLayout.LayoutParams appTitleParams=new FrameLayout.LayoutParams(-2,dp(40),Gravity.TOP|Gravity.LEFT);
        appTitleParams.leftMargin=dp(22); appTitleParams.topMargin=statusHeight+dp(32);
        root.addView(appTitle,appTitleParams);
        PlayerIcon menu=immersiveIcon("star4",WHITE,19,"Abrir gaveta de aplicativos",this::openAppDrawer);
        menu.setBackground(shape(0x33202020,21));
        FrameLayout.LayoutParams menuParams=new FrameLayout.LayoutParams(dp(42),dp(42),Gravity.TOP|Gravity.RIGHT);
        menuParams.rightMargin=dp(20); menuParams.topMargin=statusHeight+dp(32);
        root.addView(menu,menuParams);

        LinearLayout lower=column();
        lower.setPadding(dp(22),0,dp(22),dp(4));
        FrameLayout.LayoutParams lowerParams=new FrameLayout.LayoutParams(-1,dp(278),Gravity.BOTTOM);
        lowerParams.bottomMargin=dp(17);
        root.addView(lower,lowerParams);

        LinearLayout trackRow=row(); trackRow.setGravity(Gravity.CENTER_VERTICAL);
        PlayerIcon lyrics=immersiveIcon("lyrics",WHITE,17,"Opções da letra sincronizada",this::toggleImmersiveLyrics);
        add(trackRow,lyrics,36,44);
        LinearLayout labels=column(); labels.setGravity(Gravity.CENTER);
        TextView title=immersiveLabel(active==null?"Sua música":active.title,17,WHITE,true);
        attachTitleSearch(title);
        title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); title.setGravity(Gravity.CENTER);
        TextView artist=immersiveLabel(active==null?"Escolha uma faixa":active.artist,13,0xffd4d0d2,false);
        attachArtistLaunch(artist);
        artist.setSingleLine(true); artist.setEllipsize(android.text.TextUtils.TruncateAt.END); artist.setGravity(Gravity.CENTER);
        add(labels,title,-1,24); add(labels,artist,-1,20);
        trackRow.addView(labels,new LinearLayout.LayoutParams(0,dp(48),1));
        boolean favoriteState=isFavorite();
        PlayerIcon favorite=immersiveIcon(favoriteState?"heartFill":"heart",WHITE,18,"Favoritar faixa",()->{
            if(current()!=null) { toggleFavorite(); render(); }
        });
        add(trackRow,favorite,36,44);
        add(lower,trackRow,-1,50);
        seek=new SeekBar(this); seek.setMax(1000); seek.setThumb(shape(0xfff07736,5));
        seek.setThumbOffset(dp(5)); seek.setSplitTrack(false); seek.setPadding(0,0,0,0);
        seek.setProgressDrawable(immersiveProgressDrawable()); seek.setContentDescription("Posição da música");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser) { }
            public void onStartTrackingTouch(SeekBar bar) { dragging=true; }
            public void onStopTrackingTouch(SeekBar bar) { seekNow(durationNow()*bar.getProgress()/1000); dragging=false; }
        });
        add(lower,seek,-1,22);

        LinearLayout times=row(); times.setGravity(Gravity.CENTER_VERTICAL);
        elapsed=immersiveLabel(time(positionNow()),11,WHITE,false);
        total=immersiveLabel(time(durationNow()),11,WHITE,false);
        times.addView(elapsed,new LinearLayout.LayoutParams(0,dp(24),1));
        TextView output=immersiveLabel("Saída de áudio",10,0xcfffffff,false);
        output.setGravity(Gravity.CENTER);
        output.setOnClickListener(v->chooseSource());
        times.addView(output,new LinearLayout.LayoutParams(0,dp(24),1));
        total.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        times.addView(total,new LinearLayout.LayoutParams(0,dp(24),1));
        add(lower,times,-1,25);
        gap(lower,14);

        LinearLayout controls=row(); controls.setGravity(Gravity.CENTER);
        FrameLayout previous=immersiveTransport("prev","Faixa anterior",()->skip(false),false);
        FrameLayout play=immersiveTransport(playingNow()?"pause":"play","Reproduzir ou pausar",()->{
            if(current()==null) navigate("library"); else togglePlayback();
        },true);
        FrameLayout next=immersiveTransport("next","Próxima faixa",()->skip(true),false);
        LinearLayout.LayoutParams prevParams=new LinearLayout.LayoutParams(0,dp(66),1);
        prevParams.rightMargin=dp(5); controls.addView(previous,prevParams);
        LinearLayout.LayoutParams playParams=new LinearLayout.LayoutParams(0,dp(66),1);
        playParams.leftMargin=dp(5); playParams.rightMargin=dp(5); controls.addView(play,playParams);
        LinearLayout.LayoutParams nextParams=new LinearLayout.LayoutParams(0,dp(66),1);
        nextParams.leftMargin=dp(5); controls.addView(next,nextParams);
        add(lower,controls,-1,66);
        if(isBetaBuild()) {
            addNightLyricsLine(lower,52);
        }

        updateImmersiveColors();
        root.setOnApplyWindowInsetsListener((view,insets)->{
            int bottom=insets.getSystemWindowInsetBottom();
            FrameLayout.LayoutParams lowerLayout=(FrameLayout.LayoutParams)lower.getLayoutParams();
            int lowerMargin=dp(17)+bottom;
            if(lowerLayout.bottomMargin!=lowerMargin) { lowerLayout.bottomMargin=lowerMargin; lower.setLayoutParams(lowerLayout); }
            if(lyricsCard!=null && lyricsCard.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams lyricsLayout=(FrameLayout.LayoutParams)lyricsCard.getLayoutParams();
                int lyricMargin=dp(17)+bottom;
                if(lyricsLayout.bottomMargin!=lyricMargin) { lyricsLayout.bottomMargin=lyricMargin; lyricsCard.setLayoutParams(lyricsLayout); }
            }
            return insets;
        });
        root.requestApplyInsets();
        updateProgress();
        if(isBetaBuild()) updateLyrics();
    }

    private void renderRetroThemePlayer(Track active) {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarDividerColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        root.setBackgroundColor(Color.BLACK);
        if(background!=null) background.setVisibility(View.GONE);
        retroWallpaper=new ImageView(this);
        retroWallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);
        retroWallpaper.setImageResource(R.drawable.retro_texture);
        root.addView(retroWallpaper,0,new FrameLayout.LayoutParams(-1,-1));
        loadRetroWallpaper(retroWallpaper);
        int width=getResources().getDisplayMetrics().widthPixels;
        int height=getResources().getDisplayMetrics().heightPixels;
        int statusId=getResources().getIdentifier("status_bar_height","dimen","android");
        int statusHeight=statusId==0?0:getResources().getDimensionPixelSize(statusId);
        if(!"hidden".equals(clockPosition)) {
            clockBadge=row(); clockBadge.setGravity(Gravity.CENTER_VERTICAL); clockBadge.setPadding(dp(8),dp(4),dp(9),dp(4));
            GradientDrawable clockSurface=shape(0xd9212124,9); clockSurface.setStroke(dp(1),0x99f0f0f1);
            clockBadge.setBackground(clockSurface); clockBadge.setElevation(dp(2));
            pixelClock=new PixelClockView(this,0xfff2f2f3,retroTypeface());
            clockBadge.addView(pixelClock,new LinearLayout.LayoutParams(dp(64),dp(20)));
            clockDate=label("",10,0xffd4d4d7,true); clockDate.setSingleLine(true);
            clockDate.setTypeface(retroTypeface());
            horizontalGap(clockBadge,dp(5)); clockBadge.addView(clockDate);
            int clockGravity="left".equals(clockPosition)?Gravity.TOP|Gravity.LEFT:
                    "center".equals(clockPosition)?Gravity.TOP|Gravity.CENTER_HORIZONTAL:Gravity.TOP|Gravity.RIGHT;
            FrameLayout.LayoutParams clockParams=new FrameLayout.LayoutParams(-2,dp(34),clockGravity);
            clockParams.topMargin=statusHeight+dp(8);
            if("left".equals(clockPosition)) clockParams.leftMargin=dp(18);
            else if("right".equals(clockPosition)) clockParams.rightMargin=dp(18);
            root.addView(clockBadge,clockParams); updateClock();
        }
        int discSize=Math.min(width-dp(24),Math.round(height*.50f));
        retroDisc=new RetroDiscView(this,systemThemeAccent());
        retroDisc.setArtwork(artwork);
        retroDisc.setOnLongClickListener(v->{ showHomeStyleSettings(); return true; });
        FrameLayout.LayoutParams discParams=new FrameLayout.LayoutParams(discSize,discSize,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        discParams.topMargin=statusHeight+dp(12);
        root.addView(retroDisc,discParams);

        LinearLayout details=column();
        details.setPadding(dp(15),dp(10),dp(15),dp(12));
        details.setBackground(retroControlPlate()); details.setElevation(dp(5));
        FrameLayout.LayoutParams detailsParams=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        detailsParams.bottomMargin=dp(13);
        root.addView(details,detailsParams);

        LinearLayout info=row(); info.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout names=column(); names.setGravity(Gravity.CENTER);
        TextView title=label(active==null?"Sua música":active.title,18,WHITE,true);
        title.setTypeface(retroTypeface());
        attachTitleSearch(title);
        title.setGravity(Gravity.CENTER); title.setSingleLine(true); title.setMaxWidth(width-dp(104));
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView artist=label(active==null?"Escolha uma faixa":active.artist,12,0xffc8c8cc,false);
        artist.setTypeface(retroTypeface());
        attachArtistLaunch(artist);
        artist.setGravity(Gravity.CENTER); artist.setSingleLine(true); artist.setMaxWidth(width-dp(104));
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(names,title,-1,24); add(names,artist,-1,20);
        info.addView(names,new LinearLayout.LayoutParams(0,dp(46),1));
        PlayerIcon favorite=icon("star",isFavorite()?0xff171719:WHITE,17,"Favoritar faixa",()->{
            if(current()!=null) { toggleFavorite(); render(); }
        });
        favorite.setBackground(shape(isFavorite()?0xffeeeeef:0xff4a4a4f,11));
        add(info,favorite,36,36);
        add(details,info,-1,48);
        gap(details,5);

        seek=new SeekBar(this); seek.setMax(1000); seek.setThumb(shape(0xfff0f0f1,5));
        seek.setThumbOffset(dp(5)); seek.setSplitTrack(false); seek.setPadding(0,0,0,0);
        seek.setProgressDrawable(retroProgressDrawable()); seek.setContentDescription("Posição da música");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser) { }
            public void onStartTrackingTouch(SeekBar bar) { dragging=true; }
            public void onStopTrackingTouch(SeekBar bar) { seekNow(durationNow()*bar.getProgress()/1000); dragging=false; }
        });
        add(details,seek,-1,28);
        LinearLayout times=row(); times.setGravity(Gravity.CENTER_VERTICAL);
        elapsed=label(time(positionNow()),11,0xffc8c8cc,false);
        total=label(time(durationNow()),11,0xffc8c8cc,false);
        elapsed.setTypeface(retroTypeface()); total.setTypeface(retroTypeface());
        times.addView(elapsed,new LinearLayout.LayoutParams(0,dp(22),1));
        total.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL); times.addView(total);
        add(details,times,-1,22); gap(details,6);

        LinearLayout controls=row(); controls.setGravity(Gravity.CENTER);
        add(controls,retroTransport("prev","Faixa anterior",()->skip(false),false),56,56);
        horizontalGap(controls,dp(13));
        add(controls,retroTransport(playingNow()?"pause":"play","Reproduzir ou pausar",()->{
            if(current()==null) navigate("library"); else togglePlayback();
        },true),60,60);
        horizontalGap(controls,dp(13));
        add(controls,retroTransport("next","Próxima faixa",()->skip(true),false),56,56);
        add(details,controls,-1,62); gap(details,6);

        LinearLayout audio=row(); audio.setGravity(Gravity.CENTER_VERTICAL);
        add(audio,icon("volume",0xffbcbcc1,15,"Volume da música",()->{}),24,24);
        horizontalGap(audio,5);
        volumeSeek=new SeekBar(this); volumeSeek.setMax(100); volumeSeek.setThumb(shape(0xfff0f0f1,4));
        volumeSeek.setThumbOffset(dp(4)); volumeSeek.setSplitTrack(false);
        volumeSeek.setProgressDrawable(retroProgressDrawable()); volumeSeek.setPadding(0,0,0,0);
        volumeSeek.setContentDescription("Volume da música");
        volumeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser) { if(fromUser) setMusicVolume(value); }
            public void onStartTrackingTouch(SeekBar bar) { volumeDragging=true; }
            public void onStopTrackingTouch(SeekBar bar) { volumeDragging=false; updateVolumeBar(); }
        });
        audio.addView(volumeSeek,new LinearLayout.LayoutParams(0,dp(25),1));
        horizontalGap(audio,dp(12));
        speedBadge=label("1,0x",10,WHITE,true); speedBadge.setTypeface(retroTypeface()); speedBadge.setGravity(Gravity.CENTER);
        speedBadge.setBackground(retroBadge()); speedBadge.setOnClickListener(v->showPlaybackAdjustments());
        speedBadge.setContentDescription("Velocidade e ritmo");
        add(audio,speedBadge,52,25); add(details,audio,-1,29);

        PlayerIcon apps=icon("star4",systemThemeAccent(),19,"Abrir gaveta de aplicativos",this::openAppDrawer);
        apps.setBackground(shape(0xff19191b,22));
        FrameLayout.LayoutParams appsParams=new FrameLayout.LayoutParams(dp(44),dp(44),Gravity.TOP|Gravity.RIGHT);
        appsParams.rightMargin=dp(18); appsParams.topMargin=statusHeight+dp(10); root.addView(apps,appsParams);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            int bottom=dp(13)+insets.getSystemWindowInsetBottom();
            if(detailsParams.bottomMargin!=bottom) { detailsParams.bottomMargin=bottom; details.setLayoutParams(detailsParams); }
            return insets;
        });
        root.requestApplyInsets();
        updateProgress(); updateVolumeBar(); updateSpeedBadge();
    }
    private FrameLayout retroTransport(String kind,String description,Runnable action,boolean primary) {
        FrameLayout button=new FrameLayout(this);
        button.setContentDescription(description); button.setClickable(true); button.setFocusable(true);
        button.setOnClickListener(v->action.run());
        button.setBackground(shape(primary?0xffeeeeef:0xff57575c,12));
        PlayerIcon glyph=new PlayerIcon(this,kind,primary?0xff171719:WHITE,primary?20:17);
        button.addView(glyph,new FrameLayout.LayoutParams(-1,-1));
        return button;
    }
    private GradientDrawable retroControlPlate() {
        GradientDrawable plate=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xec303034,0xf0141417,0xed232327});
        plate.setCornerRadius(dp(18)); plate.setStroke(dp(1),0x99d2d2d5);
        return plate;
    }
    private GradientDrawable retroBadge() {
        GradientDrawable badge=shape(0xff424247,10);
        badge.setStroke(dp(1),0x99eeeeef); return badge;
    }
    private android.graphics.drawable.Drawable retroProgressDrawable() {
        android.graphics.drawable.LayerDrawable layers=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{shape(0xff66666a,8),
                        new android.graphics.drawable.ClipDrawable(shape(0xfff0f0f1,8),Gravity.LEFT,
                                android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        layers.setId(0,android.R.id.background); layers.setId(1,android.R.id.progress);
        layers.setLayerHeight(0,dp(4)); layers.setLayerHeight(1,dp(4));
        layers.setLayerGravity(0,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        layers.setLayerGravity(1,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        return layers;
    }
    private void loadRetroWallpaper(ImageView target) {
        String saved=getSharedPreferences("display_preferences",MODE_PRIVATE).getString("retro_wallpaper",null);
        if(saved==null || saved.isEmpty()) return;
        io.execute(()->{
            Bitmap image=readRetroWallpaper(Uri.parse(saved));
            handler.post(()->{
                if(isDestroyed() || retroWallpaper!=target) return;
                if(image!=null) target.setImageBitmap(image);
                else Toast.makeText(this,"Não consegui carregar esse papel de parede. Escolha outra imagem.",Toast.LENGTH_LONG).show();
            });
        });
    }
    private Bitmap readRetroWallpaper(Uri uri) {
        if(uri==null || !("content".equalsIgnoreCase(uri.getScheme()) || "file".equalsIgnoreCase(uri.getScheme()))) return null;
        try {
            BitmapFactory.Options bounds=new BitmapFactory.Options(); bounds.inJustDecodeBounds=true;
            try(InputStream input=openRetroWallpaperInput(uri)) {
                if(input==null) return null;
                BitmapFactory.decodeStream(input,null,bounds);
            }
            int maxEdge=profile.lowMemory?1024:1600, sample=1;
            while(bounds.outWidth/sample>maxEdge || bounds.outHeight/sample>maxEdge) sample*=2;
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inSampleSize=sample; options.inPreferredConfig=profile.lowMemory?Bitmap.Config.RGB_565:Bitmap.Config.ARGB_8888;
            options.inDither=true;
            try(InputStream input=openRetroWallpaperInput(uri)) {
                return input==null?null:BitmapFactory.decodeStream(input,null,options);
            }
        } catch(Exception | OutOfMemoryError ignored) { return null; }
    }
    private InputStream openRetroWallpaperInput(Uri uri) throws IOException {
        return "file".equalsIgnoreCase(uri.getScheme())?new FileInputStream(uri.getPath()):getContentResolver().openInputStream(uri);
    }
    private void saveRetroWallpaper(Uri source) {
        io.execute(()->{
            File temporary=new File(getFilesDir(),"retro-wallpaper.new");
            File destination=new File(getFilesDir(),"retro-wallpaper.img");
            boolean saved=false;
            try(InputStream input=getContentResolver().openInputStream(source);
                FileOutputStream output=new FileOutputStream(temporary)) {
                if(input==null) throw new IOException("Imagem indisponível");
                byte[] buffer=new byte[16384]; int count,total=0;
                while((count=input.read(buffer))!=-1) {
                    total+=count;
                    if(total>32*1024*1024) throw new IOException("Imagem muito grande");
                    output.write(buffer,0,count);
                }
                output.flush();
                if(destination.exists() && !destination.delete()) throw new IOException("Não foi possível substituir a imagem");
                saved=temporary.renameTo(destination);
            } catch(Exception ignored) { }
            if(!saved) temporary.delete();
            final boolean success=saved;
            handler.post(()->{
                if(isDestroyed()) return;
                if(success) {
                    getSharedPreferences("display_preferences",MODE_PRIVATE).edit()
                            .putString("retro_wallpaper",Uri.fromFile(destination).toString()).apply();
                    render();
                    Toast.makeText(this,"Papel de parede retrô atualizado.",Toast.LENGTH_SHORT).show();
                } else Toast.makeText(this,"Não consegui salvar essa imagem. Escolha outra.",Toast.LENGTH_LONG).show();
            });
        });
    }
    private void chooseRetroWallpaper() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(intent,IMPORT_RETRO_WALLPAPER); }
        catch(ActivityNotFoundException e) { Toast.makeText(this,"Seletor de imagens indisponível.",Toast.LENGTH_SHORT).show(); }
    }
    private void clearRetroWallpaper() {
        getSharedPreferences("display_preferences",MODE_PRIVATE).edit().remove("retro_wallpaper").apply();
        new File(getFilesDir(),"retro-wallpaper.img").delete();
        render();
    }

    private FrameLayout immersiveTransport(String kind,String description,Runnable action,boolean primary) {
        FrameLayout button=new FrameLayout(this);
        button.setContentDescription(description);
        button.setClickable(true); button.setFocusable(true); button.setOnClickListener(v->action.run());
        button.setBackground(immersiveButtonSurface(primary));
        PlayerIcon glyph=new PlayerIcon(this,kind,WHITE,kind.equals("pause")||kind.equals("play")?19:18);
        immersiveIcons.add(glyph);
        button.addView(glyph,new FrameLayout.LayoutParams(-1,-1));
        immersiveButtons.add(button);
        return button;
    }
    private TextView immersiveLabel(String text,float size,int color,boolean bold) {
        TextView view=label(text,size,color,bold);
        immersiveTextViews.add(view);
        return view;
    }
    private void addNightLyricsLine(LinearLayout parent,int heightDp) {
        immersiveLyricsStrip=row();
        immersiveLyricsStrip.setGravity(Gravity.CENTER);
        immersiveLyricsStrip.setBackgroundColor(Color.TRANSPARENT);
        immersiveLyricsStrip.setOnClickListener(v->showImmersiveLyricOptions(v));
        lyricCurrent=immersiveLabel("",13,WHITE,true);
        lyricCurrent.setGravity(Gravity.CENTER);
        lyricCurrent.setSingleLine(false);
        lyricCurrent.setMaxLines(3);
        lyricCurrent.setEllipsize(null);
        immersiveLyricsStrip.addView(lyricCurrent,new LinearLayout.LayoutParams(-1,-2));
        lyricSecondary=label("",1,Color.TRANSPARENT,false);
        lyricSecondary.setVisibility(View.GONE);
        immersiveLyricsStrip.setVisibility(View.GONE);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(heightDp));
        params.topMargin=dp(8);
        parent.addView(immersiveLyricsStrip,params);
    }
    private PlayerIcon immersiveIcon(String kind,int color,float size,String description,Runnable action) {
        PlayerIcon view=icon(kind,color,size,description,action);
        immersiveIcons.add(view);
        return view;
    }
    private String immersivePlayerName() {
        MediaController external=sources==null?null:sources.current();
        if(external==null) return "Music";
        String name=appName(external.getPackageName());
        return name==null || name.trim().isEmpty()?"Music":name;
    }
    private boolean isArtworkBright(Bitmap bitmap) {
        if(bitmap==null || bitmap.isRecycled()) return false;
        long luminance=0; int count=0,bright=0;
        int step=Math.max(1,Math.max(bitmap.getWidth(),bitmap.getHeight())/24);
        try {
            for(int y=0;y<bitmap.getHeight();y+=step) for(int x=0;x<bitmap.getWidth();x+=step) {
                int color=bitmap.getPixel(x,y);
                int value=(Color.red(color)*299+Color.green(color)*587+Color.blue(color)*114)/1000;
                luminance+=value; count++; if(value>=188) bright++;
            }
        } catch(RuntimeException ignored) { return false; }
        return count>0 && (luminance/count>=174 || bright>count*.58f);
    }
    private int blendColor(int from,int to,float amount) {
        float keep=1f-amount;
        return Color.rgb(Math.round(Color.red(from)*keep+Color.red(to)*amount),
                Math.round(Color.green(from)*keep+Color.green(to)*amount),
                Math.round(Color.blue(from)*keep+Color.blue(to)*amount));
    }
    private GradientDrawable immersiveButtonSurface(boolean primary) {
        int foreground=immersiveDarkUi?0xff101010:WHITE;
        int base=immersiveDarkUi?0xff080808:(background==null?0xff33323c:background.dominantColor());
        int top=immersiveDarkUi?base:blendColor(base,0xffffffff,.12f);
        int bottom=immersiveDarkUi?base:blendColor(base,0xff000000,.12f);
        int first=withAlpha(top,primary?0xd8:0xc8);
        int last=withAlpha(bottom,primary?0xcd:0xbd);
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{first,last});
        surface.setCornerRadius(dp(19)); surface.setStroke(dp(1),withAlpha(foreground,0x24));
        return surface;
    }
    private android.graphics.drawable.Drawable immersiveProgressDrawable() {
        int active=immersiveDarkUi?0xff101010:WHITE;
        int track=immersiveDarkUi?0x55000000:0x66ffffff;
        android.graphics.drawable.LayerDrawable layers=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{shape(track,8),
                        new android.graphics.drawable.ClipDrawable(shape(active,8),Gravity.LEFT,
                                android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        layers.setId(0,android.R.id.background); layers.setId(1,android.R.id.progress);
        layers.setLayerHeight(0,dp(4)); layers.setLayerHeight(1,dp(4));
        layers.setLayerGravity(0,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        layers.setLayerGravity(1,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        return layers;
    }
    private GradientDrawable immersiveScrimDrawable() {
        if(immersiveDarkUi) return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000,0x00000000,0x4affffff,0xc8ffffff});
        int tint=background==null?0xff211621:background.dominantColor();
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000,0x00000000,withAlpha(tint,0x22),withAlpha(tint,0xd0)});
    }
    private void updateImmersiveColors() {
        immersiveDarkUi=isArtworkBright(artwork);
        int foreground=immersiveDarkUi?0xff101010:WHITE;
        for(TextView text:immersiveTextViews) text.setTextColor(foreground);
        for(PlayerIcon icon:immersiveIcons) icon.setColor(foreground);
        for(int i=0;i<immersiveButtons.size();i++) {
            View button=immersiveButtons.get(i);
            if(immersiveDarkUi) {
                button.setBackgroundColor(Color.TRANSPARENT);
            } else button.setBackground(immersiveButtonSurface(i==1));
        }
        if("night".equals(homeStyle) && seek!=null) {
            seek.setProgressDrawable(immersiveProgressDrawable());
            seek.setThumb(shape(immersiveDarkUi?0xff101010:0xfff07736,5));
        }
        if(immersiveScrim!=null) immersiveScrim.setBackground(immersiveScrimDrawable());
        if(immersiveLyricsStrip!=null) immersiveLyricsStrip.setBackgroundColor(Color.TRANSPARENT);
        if(lyricsCard!=null && "night".equals(homeStyle)) lyricsCard.setBackground(lyricAlbumPill(19));
        if("night".equals(homeStyle) && page.equals("player")) {
            View decor=getWindow().getDecorView();
            int flags=View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            if(immersiveDarkUi) flags|=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|
                    (Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);
            decor.setSystemUiVisibility(flags);
        }
    }

    private void renderCardThemePlayer(Track active) {
        int screenWidth=getResources().getDisplayMetrics().widthPixels;
        int screenHeight=getResources().getDisplayMetrics().heightPixels;
        int statusResource=getResources().getIdentifier("status_bar_height","dimen","android");
        int statusHeight=statusResource==0?0:getResources().getDimensionPixelSize(statusResource);
        root.setBackgroundColor(0xff080809);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            int bottom=insets.getSystemWindowInsetBottom();
            if(root.getPaddingBottom()!=bottom) root.setPadding(0,0,0,bottom);
            return insets;
        });
        root.requestApplyInsets();

        if(!"hidden".equals(clockPosition)) {
            LinearLayout clock=row(); clockBadge=clock; clock.setGravity(Gravity.CENTER);
            clock.setPadding(dp(11),dp(3),dp(11),dp(3)); clock.setMinimumHeight(dp(40));
            clock.setBackground(translucentAlbumPill(20));
            clockTime=label("",15,WHITE,true); clockTime.setSingleLine(true); clockTime.setEllipsize(android.text.TextUtils.TruncateAt.END);
            clockTime.setMaxWidth(dp(78));
            clockDate=label("",13,0xffe4dfe6,false); clockDate.setSingleLine(true); clockDate.setEllipsize(android.text.TextUtils.TruncateAt.END);
            clockDate.setMaxWidth(Math.max(dp(90),screenWidth-dp(156)));
            clock.addView(clockTime); horizontalGap(clock,dp(7)); clock.addView(clockDate);
            int gravity="left".equals(clockPosition)?Gravity.TOP|Gravity.LEFT:
                    "center".equals(clockPosition)?Gravity.TOP|Gravity.CENTER_HORIZONTAL:Gravity.TOP|Gravity.RIGHT;
            FrameLayout.LayoutParams clockParams=new FrameLayout.LayoutParams(-2,dp(40),gravity);
            clockParams.topMargin=statusHeight+dp(9);
            if("left".equals(clockPosition)) clockParams.leftMargin=dp(16);
            else if("right".equals(clockPosition)) clockParams.rightMargin=dp(66);
            root.addView(clock,clockParams); updateClock();
        }
        PlayerIcon settings=icon("menu",WHITE,21,"Configurações e opções",this::showDrawerMenu);
        settings.setBackground(shape(0x33202020,18));
        FrameLayout.LayoutParams settingsParams=new FrameLayout.LayoutParams(dp(42),dp(42),Gravity.TOP|Gravity.RIGHT);
        settingsParams.topMargin=statusHeight+dp(8); settingsParams.rightMargin=dp(15);
        root.addView(settings,settingsParams);

        ArrayList<Track> cardTracks=cardThemeTracks(active);
        int activeIndex=-1;
        if(active!=null) for(int i=0;i<cardTracks.size();i++) if(cardTracks.get(i).id==active.id) { activeIndex=i; break; }
        if(activeIndex<0 && active==null && !cardTracks.isEmpty() && cardTracks.get(0).id<0) activeIndex=0;

        FrameLayout viewport=new FrameLayout(this);
        FrameLayout.LayoutParams viewportParams=new FrameLayout.LayoutParams(-1,-1);
        viewportParams.topMargin=statusHeight+dp(56); viewportParams.bottomMargin=dp(64);
        root.addView(viewport,viewportParams);
        HorizontalScrollView carousel=new HorizontalScrollView(this);
        carousel.setHorizontalScrollBarEnabled(false); carousel.setVerticalScrollBarEnabled(false);
        carousel.setFillViewport(true); carousel.setClipToPadding(false);
        viewport.addView(carousel,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout cards=row(); cards.setGravity(Gravity.CENTER_VERTICAL);
        cards.setClipToPadding(false);
        carousel.addView(cards,new HorizontalScrollView.LayoutParams(-2,-1));

        boolean landscape=screenWidth>screenHeight;
        int cardWidth=landscape?dp(205):Math.min(dp(300),Math.round(screenWidth*.76f));
        int[] fallback={0xff70bfd5,0xffd93332,0xff16251b,0xff4a48bc};
        for(int i=0;i<cardTracks.size();i++) {
            Track item=cardTracks.get(i);
            boolean currentCard=active!=null && item.id==active.id;
            if(active==null && item.id<0) currentCard=true;
            int tone=currentCard && artwork!=null?dominantTint(artwork):fallback[i%fallback.length];
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(cardWidth,-1);
            params.leftMargin=dp(9); params.rightMargin=dp(9); params.topMargin=dp(3); params.bottomMargin=dp(3);
            cards.addView(buildThemeCard(item,cardTracks,i,currentCard,tone),params);
        }
        int selected=activeIndex<0?0:activeIndex;
        carousel.post(()->{
            if(carousel.getWidth()<=0 || cards.getChildCount()==0) return;
            View selectedCard=cards.getChildAt(Math.min(selected,cards.getChildCount()-1));
            int target=selectedCard.getLeft()+selectedCard.getWidth()/2-carousel.getWidth()/2;
            carousel.scrollTo(Math.max(0,target),0);
        });

        LinearLayout dock=row(); dock.setGravity(Gravity.CENTER);
        dock.addView(icon("star4",WHITE,21,"Abrir gaveta de aplicativos",this::openAppDrawer),
                new LinearLayout.LayoutParams(dp(70),dp(42)));
        FrameLayout.LayoutParams dockParams=new FrameLayout.LayoutParams(-2,dp(44),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        dockParams.bottomMargin=dp(2); root.addView(dock,dockParams);
        updateSpeedBadge(); updateVolumeBar();
        if(isBetaBuild()) updateLyrics();
    }
    private ArrayList<Track> cardThemeTracks(Track active) {
        ArrayList<Track> available=new ArrayList<>();
        boolean external=sources!=null && sources.current()!=null;
        if(external && active!=null) available.add(active);
        ArrayList<Track> base=new ArrayList<>();
        if(!external && service!=null) base=service.queueCopy();
        if(base.size()<2 && !tracks.isEmpty()) base=new ArrayList<>(tracks);
        if(base.isEmpty() && active!=null) base.add(active);
        for(Track item:base) {
            boolean duplicate=false;
            for(Track saved:available) if(saved.id==item.id) { duplicate=true; break; }
            if(!duplicate) available.add(item);
            if(available.size()>=12) break;
        }
        if(active!=null) {
            boolean found=false;
            for(Track item:available) if(item.id==active.id) { found=true; break; }
            if(!found) available.add(0,active);
        }
        if(available.isEmpty()) available.add(new Track(-1,0,0,"Sua música","Escolha uma faixa","",null));
        if(available.size()>12) return new ArrayList<>(available.subList(0,12));
        return available;
    }
    private LinearLayout buildThemeCard(Track track,ArrayList<Track> shown,int index,boolean currentCard,int tone) {
        LinearLayout card=column(); card.setBackground(cardSurface(tone)); card.setClipToOutline(true);
        LinearLayout cardHeader=row(); cardHeader.setGravity(Gravity.CENTER);
        String overline=currentCard?"Tocando agora":track.id<0?"Sua biblioteca":"Na fila";
        TextView small=label(overline,10,0xeaffffff,true); small.setGravity(Gravity.CENTER);
        add(card,small,-1,30);

        FrameLayout artFrame=new FrameLayout(this);
        card.addView(artFrame,new LinearLayout.LayoutParams(-1,0,.49f));
        ImageView image=new ImageView(this); image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setTag(track); image.setBackgroundColor(tone);
        artFrame.addView(image,new FrameLayout.LayoutParams(-1,-1));
        if(currentCard) {
            cover=image;
            if(artwork!=null) image.setImageBitmap(artwork);
            if(isBetaBuild() && !"poster".equals(homeStyle)) {
                addLyricsCard(artFrame);
                artFrame.post(()->{
                    if(lyricsCard!=null && lyricsCard.getParent()==artFrame)
                        setLyricsExpanded(lyricsExpanded,false,false);
                });
            }
        } else loadThemeCardArtwork(image,track,card,tone);

        LinearLayout details=column(); details.setPadding(dp(14),dp(8),dp(14),dp(11));
        card.addView(details,new LinearLayout.LayoutParams(-1,0,.51f));
        LinearLayout nameRow=row();
        LinearLayout names=column();
        TextView title=label(track.title,22,WHITE,true); title.setMaxLines(2); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        attachTitleSearch(title);
        TextView artist=label(track.artist,14,0xfff1edf2,false); artist.setSingleLine(true); artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        attachArtistLaunch(artist);
        add(names,title,-1,-2); add(names,artist,-1,-2);
        nameRow.addView(names,new LinearLayout.LayoutParams(0,-2,1));
        if(currentCard) {
            speedBadge=label("1,0x",10,WHITE,true); speedBadge.setGravity(Gravity.CENTER); styleSpeedBadge();
            speedBadge.setOnClickListener(v->showPlaybackAdjustments()); speedBadge.setContentDescription("Velocidade e ritmo");
            add(nameRow,speedBadge,48,22);
        }
        add(details,nameRow,-1,-2);
        TextView meta=label(track.format.isEmpty()?track.album:track.format+" | "+track.album,10,0xd8ffffff,false);
        meta.setSingleLine(true); meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(details,meta,-1,19); gap(details,3);

        SeekBar progress=new SeekBar(this); progress.setMax(1000); progress.setThumb(null); progress.setSplitTrack(false);
        progress.setProgressDrawable(themeProgressDrawable()); progress.setPadding(0,0,0,0);
        progress.setContentDescription("Posição da música");
        boolean isPlayingCard=currentCard && activeTrackMatches(track);
        if(isPlayingCard) {
            seek=progress;
            progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar bar,int value,boolean fromUser) { }
                public void onStartTrackingTouch(SeekBar bar) { dragging=true; }
                public void onStopTrackingTouch(SeekBar bar) { seekNow(durationNow()*bar.getProgress()/1000); dragging=false; }
            });
        } else progress.setEnabled(false);
        add(details,progress,-1,20);
        LinearLayout times=row(); times.setGravity(Gravity.CENTER_VERTICAL);
        TextView left=label(isPlayingCard?time(positionNow()):"0:00",11,WHITE,false);
        TextView right=label(time(track.duration),11,WHITE,false);
        times.addView(left,new LinearLayout.LayoutParams(0,dp(18),1)); times.addView(right);
        add(details,times,-1,18);
        if(isPlayingCard) { elapsed=left; total=right; }

        LinearLayout footer=row(); footer.setGravity(Gravity.CENTER_VERTICAL);
        PlayerIcon favorite=icon("heartFill",0xff18151a,14,"Favoritar faixa",()->{
            toggleFavoriteTrack(track); render();
        });
        favorite.setBackground(shape(isFavoriteTrack(track)?0xfff5f3fa:0x55ffffff,21)); add(footer,favorite,30,30);
        horizontalGap(footer,7);
        PlayerIcon shuffle=icon("shuffle",WHITE,14,"Alternar reprodução aleatória",this::toggleShuffle);
        shuffle.setBackground(shape(isShuffleEnabled()?0x66ffffff:0x2affffff,21)); add(footer,shuffle,30,30);
        footer.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        if(isPlayingCard) add(footer,icon("rewind",WHITE,15,"Faixa anterior",()->skip(false)),30,34);
        PlayerIcon play=icon(isPlayingCard && playingNow()?"pause":"play",0xff17131a,19,
                isPlayingCard?"Reproduzir ou pausar":"Reproduzir faixa",()->{
                    if(track.id<0) navigate("library");
                    else if(isPlayingCard) togglePlayback();
                    else playThemeTrack(track);
                });
        play.setBackground(shape(0xfff5f3fa,27)); add(footer,play,44,44);
        if(isPlayingCard) add(footer,icon("forward",WHITE,15,"Próxima faixa",()->skip(true)),30,34);
        add(details,footer,-1,46);
        if(isPlayingCard) {
            LinearLayout volume=row(); volume.setGravity(Gravity.CENTER_VERTICAL);
            add(volume,icon("volume",0xd9ffffff,14,"Volume da música",()->{}),21,20);
            volumeSeek=new SeekBar(this); volumeSeek.setMax(100); volumeSeek.setThumb(null); volumeSeek.setSplitTrack(false);
            volumeSeek.setProgressDrawable(themeProgressDrawable()); volumeSeek.setPadding(0,0,0,0);
            volumeSeek.setContentDescription("Volume da música");
            volumeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar bar,int value,boolean fromUser) { if(fromUser) setMusicVolume(value); }
                public void onStartTrackingTouch(SeekBar bar) { volumeDragging=true; }
                public void onStopTrackingTouch(SeekBar bar) { volumeDragging=false; updateVolumeBar(); }
            });
            volume.addView(volumeSeek,new LinearLayout.LayoutParams(0,dp(20),1));
            add(details,volume,-1,22);
        }
        return card;
    }
    private boolean activeTrackMatches(Track track) {
        Track current=current(); return current!=null && current.id==track.id;
    }
    private boolean isFavoriteTrack(Track track) {
        return track!=null && track.id>=0 && getSharedPreferences("favorites",MODE_PRIVATE)
                .getBoolean(Long.toString(track.id),false);
    }
    private void toggleFavoriteTrack(Track track) {
        if(track!=null && track.id>=0) getSharedPreferences("favorites",MODE_PRIVATE).edit()
                .putBoolean(Long.toString(track.id),!isFavoriteTrack(track)).apply();
    }
    private void playThemeTrack(Track track) {
        ArrayList<Track> source=service==null?new ArrayList<>():service.queueCopy();
        if(source.size()<2) source=new ArrayList<>(tracks);
        for(int i=0;i<source.size();i++) if(source.get(i).id==track.id) { playLocal(source,i); return; }
        Toast.makeText(this,"Essa faixa não está disponível na biblioteca local.",Toast.LENGTH_SHORT).show();
    }
    private android.graphics.drawable.Drawable themeProgressDrawable() {
        android.graphics.drawable.LayerDrawable layers=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{shape(0x66ffffff,8),
                        new android.graphics.drawable.ClipDrawable(shape(0xfff5f3fa,8),Gravity.LEFT,android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        layers.setId(0,android.R.id.background); layers.setId(1,android.R.id.progress);
        layers.setLayerHeight(0,dp(4)); layers.setLayerHeight(1,dp(4));
        layers.setLayerGravity(0,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        layers.setLayerGravity(1,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        return layers;
    }
    private android.graphics.drawable.Drawable posterProgressDrawable(boolean dark) {
        int track=dark?0x55000000:0x66ffffff;
        int progress=dark?0xff151515:0xfff5f3fa;
        android.graphics.drawable.LayerDrawable layers=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{shape(track,8),
                        new android.graphics.drawable.ClipDrawable(shape(progress,8),Gravity.LEFT,
                                android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        layers.setId(0,android.R.id.background); layers.setId(1,android.R.id.progress);
        layers.setLayerHeight(0,dp(4)); layers.setLayerHeight(1,dp(4));
        layers.setLayerGravity(0,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        layers.setLayerGravity(1,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        return layers;
    }
    private GradientDrawable cardSurface(int base) {
        float[] hsv=new float[3]; Color.colorToHSV(base,hsv);
        hsv[1]=Math.max(.45f,hsv[1]); hsv[2]=Math.max(.48f,hsv[2]);
        int vivid=Color.HSVToColor(hsv);
        int lower=Color.rgb((int)(Color.red(vivid)*.84f),(int)(Color.green(vivid)*.84f),(int)(Color.blue(vivid)*.84f));
        GradientDrawable card=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{vivid,lower});
        card.setCornerRadius(dp(25)); card.setStroke(dp(1),0x44ffffff); return card;
    }
    private int dominantTint(Bitmap bitmap) {
        if(bitmap==null || bitmap.isRecycled()) return 0xff5c5470;
        long red=0,green=0,blue=0,count=0;
        int step=Math.max(1,Math.max(bitmap.getWidth(),bitmap.getHeight())/18);
        for(int y=0;y<bitmap.getHeight();y+=step) for(int x=0;x<bitmap.getWidth();x+=step) {
            int color=bitmap.getPixel(x,y); red+=Color.red(color); green+=Color.green(color); blue+=Color.blue(color); count++;
        }
        return count==0?0xff5c5470:Color.rgb((int)(red/count),(int)(green/count),(int)(blue/count));
    }
    private void loadThemeCardArtwork(ImageView image,Track track,LinearLayout card,int fallback) {
        if(track==null || track.uri==null) return;
        Future<?> task=artWorker.submit(()->{
            Bitmap bitmap=null;
            if(track.albumId>0) {
                Uri uri=ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"),track.albumId);
                try {
                    BitmapFactory.Options bounds=new BitmapFactory.Options(); bounds.inJustDecodeBounds=true;
                    try(InputStream in=getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in,null,bounds); }
                    BitmapFactory.Options opts=new BitmapFactory.Options(); opts.inSampleSize=profile.sampleSize(bounds.outWidth,bounds.outHeight);
                    opts.inPreferredConfig=Bitmap.Config.RGB_565;
                    try(InputStream in=getContentResolver().openInputStream(uri)) { bitmap=BitmapFactory.decodeStream(in,null,opts); }
                } catch(Exception | OutOfMemoryError ignored) { }
            }
            if(bitmap==null && !Thread.currentThread().isInterrupted()) {
                MediaMetadataRetriever retriever=new MediaMetadataRetriever();
                try {
                    retriever.setDataSource(this,track.uri); byte[] bytes=retriever.getEmbeddedPicture();
                    if(bytes!=null && bytes.length<=profile.encodedImageLimit) {
                        BitmapFactory.Options bounds=new BitmapFactory.Options(); bounds.inJustDecodeBounds=true;
                        BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
                        BitmapFactory.Options opts=new BitmapFactory.Options(); opts.inSampleSize=profile.sampleSize(bounds.outWidth,bounds.outHeight);
                        bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                    }
                } catch(Exception | OutOfMemoryError ignored) { }
                finally { try { retriever.release(); } catch(Exception ignored) { } }
            }
            Bitmap result=bitmap;
            handler.post(()->{
                if(isDestroyed() || image.getTag()!=track || result==null) return;
                image.setImageBitmap(result); card.setBackground(cardSurface(dominantTint(result)));
            });
        });
        themeArtworkTasks.add(task);
    }
    private void clearThemeArtworkTasks() {
        for(Future<?> task:themeArtworkTasks) task.cancel(true);
        themeArtworkTasks.clear(); artWorker.purge();
    }
    private void updateClock() {
        if((clockTime==null && pixelClock==null) || clockDate==null) return;
        long now=System.currentTimeMillis(), minute=now/60000;
        if(minute==clockMinute) return;
        clockMinute=minute;
        Date date=new Date(now);
        if(pixelClock!=null) pixelClock.setText(new java.text.SimpleDateFormat("HH:mm",Locale.ROOT).format(date));
        else clockTime.setText(android.text.format.DateFormat.getTimeFormat(this).format(date));
        clockDate.setText(new java.text.SimpleDateFormat("EEE, d MMM",new Locale("pt","BR")).format(date));
    }
    private boolean isBetaBuild() { return "br.daplauncher.beta".equals(getPackageName()); }
    private void addLyricsCard(FrameLayout artStage) {
        lyricsCard=column();
        lyricsCard.setVisibility(View.GONE);
        lyricsCard.setPadding(dp(13),dp(9),dp(13),dp(9));
        lyricsCard.setBackground(lyricAlbumPill(19));
        lyricsCard.setElevation(dp(2));

        LinearLayout head=row();
        lyricHeading=label("Letra sincronizada",10,0xe8ffffff,true);
        lyricHeading.setLetterSpacing(.06f);
        lyricHeading.setSingleLine(true);
        lyricHeading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(lyricHeading,new LinearLayout.LayoutParams(0,dp(25),1));
        lyricsImportButton=label("LRC",10,WHITE,true);
        lyricsImportButton.setGravity(Gravity.CENTER);
        lyricsImportButton.setPadding(dp(9),0,dp(9),0);
        lyricsImportButton.setBackground(shape(0x3dffffff,12));
        lyricsImportButton.setContentDescription("Escolher arquivo de letra LRC sincronizada");
        lyricsImportButton.setOnClickListener(v->chooseLyrics());
        head.addView(lyricsImportButton,new LinearLayout.LayoutParams(-2,dp(25)));
        horizontalGap(head,5);
        romanizeButton=label("Rom.",9,WHITE,true);
        romanizeButton.setGravity(Gravity.CENTER);
        romanizeButton.setPadding(dp(7),0,dp(7),0);
        romanizeButton.setContentDescription("Ativar ou desativar romanização da letra");
        romanizeButton.setOnClickListener(v->{
            romanizationEnabled=!romanizationEnabled;
            getSharedPreferences("beta_lyrics",MODE_PRIVATE).edit().putBoolean("romanize",romanizationEnabled).apply();
            styleRomanizeButton(); updateLyrics();
        });
        head.addView(romanizeButton,new LinearLayout.LayoutParams(-2,dp(25)));
        horizontalGap(head,5);
        lyricsTranslateButton=label("Trad.",10,WHITE,true);
        lyricsTranslateButton.setGravity(Gravity.CENTER);
        lyricsTranslateButton.setPadding(dp(9),0,dp(9),0);
        lyricsTranslateButton.setBackground(shape(0x3dffffff,12));
        lyricsTranslateButton.setContentDescription("Configurar tradução da letra");
        lyricsTranslateButton.setOnClickListener(v->chooseTranslation());
        head.addView(lyricsTranslateButton,new LinearLayout.LayoutParams(-2,dp(25)));
        horizontalGap(head,5);
        lyricsToggle=icon("night".equals(homeStyle)?"up":"star4",0xff111111,13,"Recolher a caixa de letra",
                ()->setLyricsExpanded(false,true,true));
        lyricsToggle.setBackground(shape(0xffffffff,20));
        head.addView(lyricsToggle,new LinearLayout.LayoutParams(dp(25),dp(25)));
        styleRomanizeButton();
        add(lyricsCard,head,-1,25);

        lyricCurrent=label("",14,WHITE,true);
        lyricCurrent.setSingleLine(false);
        lyricCurrent.setMaxLines(3);
        lyricCurrent.setEllipsize(null);
        lyricCurrent.setGravity(Gravity.CENTER_VERTICAL);
        lyricCurrent.setOnClickListener(v->showFullLyrics());
        add(lyricsCard,lyricCurrent,-1,48);
        lyricSecondary=label("",11,0xd8ffffff,false);
        lyricSecondary.setSingleLine(false);
        lyricSecondary.setMaxLines(2);
        lyricSecondary.setEllipsize(null);
        lyricSecondary.setGravity(Gravity.CENTER_VERTICAL);
        lyricSecondary.setOnClickListener(v->{
            if(!translationEnabled || displayedLyricIndex<0 || displayedLyricIndex>=lyricLines.size()) return;
            String cacheKey=translationCacheKey(lyricLines.get(displayedLyricIndex).text,translationSource,translationTarget);
            if(failedTranslations.remove(cacheKey)) { translationErrors.remove(cacheKey); updateLyrics(); }
        });
        add(lyricsCard,lyricSecondary,-1,28);

        FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(-1,dp(124),Gravity.BOTTOM);
        params.leftMargin=dp(22); params.rightMargin=dp(22); params.bottomMargin=dp(17);
        artStage.addView(lyricsCard,params);
        if("night".equals(homeStyle)) {
            immersiveTextViews.add(lyricHeading); immersiveTextViews.add(lyricCurrent); immersiveTextViews.add(lyricSecondary);
            immersiveTextViews.add(lyricsImportButton); immersiveTextViews.add(romanizeButton); immersiveTextViews.add(lyricsTranslateButton);
            immersiveIcons.add(lyricsToggle);
        }
        setLyricsExpanded(lyricsExpanded,false,false);
        updateLyrics();
    }
    private void setLyricsExpanded(boolean expanded,boolean animate,boolean save) {
        lyricsExpanded=expanded;
        if(save && isBetaBuild()) getSharedPreferences("beta_lyrics",MODE_PRIVATE).edit()
                .putBoolean("expanded",expanded).apply();
        if(lyricsCard==null) return;
        if(lyricLines.isEmpty()) { lyricsCard.setVisibility(View.GONE); return; }
        if("night".equals(homeStyle) && !expanded) { lyricsCard.setVisibility(View.GONE); return; }
        if(expanded) lyricsCard.setVisibility(View.VISIBLE);
        if(lyricsToggle!=null) lyricsToggle.setContentDescription(expanded?"Recolher a caixa de letra":"Expandir a caixa de letra");
        if(lyricHeading!=null) lyricHeading.setText(expanded?
                (lyricSourceLabel.isEmpty()?"Letra sincronizada":"Letra · "+friendlyLyricsSource(lyricSourceLabel)):"Letra");
        if(lyricsImportButton!=null) lyricsImportButton.setVisibility(expanded?View.VISIBLE:View.GONE);
        if(romanizeButton!=null) romanizeButton.setVisibility(expanded?View.VISIBLE:View.GONE);
        if(lyricsTranslateButton!=null) lyricsTranslateButton.setVisibility(expanded?View.VISIBLE:View.GONE);
        if(lyricsToggle!=null) lyricsToggle.setVisibility(expanded?View.VISIBLE:View.GONE);
        boolean showNightPreview="night".equals(homeStyle) && !expanded;
        if(lyricCurrent!=null) lyricCurrent.setVisibility(expanded||showNightPreview?View.VISIBLE:View.GONE);
        if(lyricSecondary!=null) lyricSecondary.setVisibility(expanded?View.VISIBLE:View.GONE);
        if(lyricHeading!=null) {
            lyricHeading.setGravity(expanded||showNightPreview?Gravity.CENTER_VERTICAL:Gravity.CENTER);
            lyricHeading.setLayoutParams(new LinearLayout.LayoutParams(
                    expanded?0:-1,dp(expanded?25:showNightPreview?23:22),expanded?1f:0f));
        }
        lyricsCard.setOnClickListener(expanded?null:v->setLyricsExpanded(true,true,true));
        ViewGroup.LayoutParams raw=lyricsCard.getLayoutParams();
        if(!(raw instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams params=(FrameLayout.LayoutParams)raw;
        params.gravity=expanded?Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL:Gravity.BOTTOM|Gravity.RIGHT;
        params.leftMargin=expanded?dp(16):0;
        params.rightMargin=expanded?dp(16):dp("night".equals(homeStyle)?16:22);
        int artworkWidth=lyricsCard.getParent() instanceof View?((View)lyricsCard.getParent()).getWidth():0;
        if(artworkWidth<=0) artworkWidth=getResources().getDisplayMetrics().widthPixels;
        boolean nightPreview="night".equals(homeStyle) && !expanded;
        int targetWidth=expanded?Math.max(dp(100),artworkWidth-dp(32)):nightPreview?Math.max(dp(100),artworkWidth-dp(32)):
                (int)Math.ceil(lyricHeading==null?dp(52):lyricHeading.getPaint().measureText("Letra"))+dp(34);
        int targetHeight=dp(expanded?124:nightPreview?58:28);
        lyricsCard.setPadding(dp(expanded||nightPreview?13:14),dp(expanded||nightPreview?9:3),dp(expanded||nightPreview?13:14),dp(expanded||nightPreview?9:3));
        int startWidth=lyricsCard.getWidth()>0?lyricsCard.getWidth():targetWidth;
        int startHeight=lyricsCard.getHeight()>0?lyricsCard.getHeight():targetHeight;
        if(lyricsSizeAnimator!=null) { lyricsSizeAnimator.cancel(); lyricsSizeAnimator=null; }
        if(!animate || startWidth==targetWidth && startHeight==targetHeight) {
            params.width=targetWidth; params.height=targetHeight; lyricsCard.setLayoutParams(params);
            lyricsCard.setAlpha(1f); lyricsCard.setTranslationX(0); lyricsCard.setTranslationY(0); return;
        }
        float startTranslationX=expanded ?
                (getResources().getDisplayMetrics().widthPixels-startWidth)/2f-dp(22) : 0f;
        lyricsCard.setTranslationX(startTranslationX);
        params.width=startWidth; params.height=startHeight; lyricsCard.setLayoutParams(params);
        final int fromWidth=startWidth,fromHeight=startHeight;
        lyricsSizeAnimator=android.animation.ValueAnimator.ofFloat(0f,1f);
        lyricsSizeAnimator.setDuration(150);
        lyricsSizeAnimator.addUpdateListener(value->{
            float fraction=(Float)value.getAnimatedValue();
            ViewGroup.LayoutParams current=lyricsCard.getLayoutParams();
            current.width=fromWidth+Math.round((targetWidth-fromWidth)*fraction);
            current.height=fromHeight+Math.round((targetHeight-fromHeight)*fraction);
            lyricsCard.setLayoutParams(current);
            lyricsCard.setTranslationX(startTranslationX*(1f-fraction));
        });
        lyricsSizeAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if(lyricsSizeAnimator==animation) lyricsSizeAnimator=null;
            }
        });
        lyricsSizeAnimator.start();
    }
    private String lyricKey(Track track) {
        if(track==null) return "";
        return (track.artist+"|"+track.title).trim().toLowerCase(Locale.ROOT);
    }
    private String friendlyLyricsSource(String source) {
        if("PLAYER".equals(source)) return "player";
        if("LRC LOCAL".equals(source)) return "arquivo LRC";
        if("LRCLIB".equals(source)) return "busca online";
        if("MP3".equals(source)) return "arquivo MP3";
        return source==null?"":source;
    }
    private String lyricPrefKey(String key) { return "lrc."+Integer.toHexString(key.hashCode()); }
    private void chooseLyrics() {
        Track track=current();
        String key=lyricKey(track);
        if(key.isEmpty()) {
            Toast.makeText(this,"Inicie uma música antes de vincular a letra.",Toast.LENGTH_LONG).show();
            return;
        }
        pendingLyricKey=key;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { startActivityForResult(intent,IMPORT_LRC); }
        catch(ActivityNotFoundException e) { Toast.makeText(this,"Seletor de arquivos indisponível.",Toast.LENGTH_LONG).show(); }
    }
    private void chooseTranslation() {
        if(!translationEnabled) {
            translationSource="auto"; translationTarget="pt"; translationEnabled=true;
            failedTranslations.clear(); translationErrors.clear();
            fullTranslationAttempts.remove(fullTranslationJobKey(lyricTrackKey,translationSource,translationTarget));
            getSharedPreferences("beta_lyrics",MODE_PRIVATE).edit()
                    .putString("source",translationSource).putString("target",translationTarget)
                    .putBoolean("translate",true).apply();
            displayedLyricIndex=Integer.MIN_VALUE; updateLyrics();
            Toast.makeText(this,"Preparando a tradução da música inteira…",Toast.LENGTH_SHORT).show();
        } else {
            new AlertDialog.Builder(this).setTitle("Tradução da letra")
                    .setItems(new String[]{"Trocar idiomas","Desativar tradução"},(dialog,which)->{
                        if(which==0) chooseSourceLanguage();
                        else {
                            translationEnabled=false;
                            failedTranslations.clear();
                            getSharedPreferences("beta_lyrics",MODE_PRIVATE).edit().putBoolean("translate",false).apply();
                            displayedLyricIndex=Integer.MIN_VALUE; updateLyrics();
                        }
                    }).show();
        }
    }
    private void chooseSourceLanguage() {
        String[] names=new String[LYRIC_LANGUAGE_NAMES.length+1];
        String[] codes=new String[LYRIC_LANGUAGE_CODES.length+1];
        names[0]="Detectar automaticamente"; codes[0]="auto";
        System.arraycopy(LYRIC_LANGUAGE_NAMES,0,names,1,LYRIC_LANGUAGE_NAMES.length);
        System.arraycopy(LYRIC_LANGUAGE_CODES,0,codes,1,LYRIC_LANGUAGE_CODES.length);
        int checked="auto".equals(translationSource)?0:languageIndex(translationSource)+1;
        new AlertDialog.Builder(this).setTitle("Idioma original da letra")
                .setSingleChoiceItems(names,checked,(dialog,which)->{
                    translationSource=codes[which]; dialog.dismiss(); chooseTargetLanguage();
                }).setNegativeButton("Cancelar",null).show();
    }
    private void chooseTargetLanguage() {
        int checked=languageIndex(translationTarget);
        new AlertDialog.Builder(this).setTitle("Traduzir para")
                .setSingleChoiceItems(LYRIC_LANGUAGE_NAMES,checked,(dialog,which)->{
                    if(LYRIC_LANGUAGE_CODES[which].equals(translationSource)) {
                        Toast.makeText(this,"Escolha um idioma diferente do original.",Toast.LENGTH_SHORT).show();
                        return;
                    }
                    translationTarget=LYRIC_LANGUAGE_CODES[which];
                    translationEnabled=true;
                    failedTranslations.clear(); translationErrors.clear();
                    fullTranslationAttempts.remove(fullTranslationJobKey(lyricTrackKey,translationSource,translationTarget));
                    getSharedPreferences("beta_lyrics",MODE_PRIVATE).edit()
                            .putString("source",translationSource).putString("target",translationTarget)
                            .putBoolean("translate",true).apply();
                    displayedLyricIndex=Integer.MIN_VALUE; dialog.dismiss(); updateLyrics();
                }).setNegativeButton("Cancelar",null).show();
    }
    private int languageIndex(String code) {
        for(int i=0;i<LYRIC_LANGUAGE_CODES.length;i++) if(LYRIC_LANGUAGE_CODES[i].equals(code)) return i;
        return 0;
    }
    private void updateLyrics() {
        if(lyricCurrent==null || lyricSecondary==null || !isBetaBuild()) return;
        Track track=current();
        String key=lyricKey(track);
        MediaController active=sources==null?null:sources.current();
        String identity=key+"|"+(active==null?"local":MediaSources.key(active)+"#"+sources.revision());
        if(!key.equals(lyricTrackKey) || !identity.equals(lyricLoadIdentity)) {
            lyricTrackKey=key; lyricLoadIdentity=identity; lyricLines=Collections.emptyList();
            lyricSourceLabel=""; lyricLoading=!key.isEmpty(); displayedLyricIndex=Integer.MIN_VALUE;
            lyricCurrent.setText(""); lyricSecondary.setText("");
            updateLyricsVisibility();
            if(lyricHeading!=null) lyricHeading.setText(lyricsExpanded?"Letra sincronizada":"Letra");
            if(!key.isEmpty()) loadLyrics(key,identity,track);
            return;
        }
        if(lyricLines.isEmpty()) {
            lyricCurrent.setText(""); lyricSecondary.setText("");
            updateLyricsVisibility();
            return;
        }
        updateLyricsVisibility();
        int index=LrcLyrics.indexAt(lyricLines,positionNow());
        if(index!=displayedLyricIndex) displayedLyricIndex=index;
        if(index<0) {
            index=0;
            displayedLyricIndex=index;
        }
        LrcLyrics.Line line=lyricLines.get(index);
        lyricCurrent.setText(displayLyricForTheme(line.text));
        if(translationEnabled && !"poster".equals(homeStyle)) {
            requestFullLyricsTranslation(key,lyricLines,translationSource,translationTarget);
            String cacheKey=translationCacheKey(line.text,translationSource,translationTarget);
            String translated=lyricTranslations.get(cacheKey);
            if(translated!=null) {
                lyricCurrent.setText(translated);
                lyricSecondary.setText("");
            }
            else if(failedTranslations.contains(cacheKey)) {
                String error=translationErrors.getOrDefault(cacheKey,"Tradução indisponível; toque na letra para tentar novamente");
                lyricCurrent.setText(error);
                lyricSecondary.setText(error);
            }
            else {
                lyricCurrent.setText("Preparando tradução completa…");
                lyricSecondary.setText("Preparando tradução completa…");
            }
        } else if(index+1<lyricLines.size()) {
            lyricSecondary.setText("Depois: "+displayLyricForTheme(lyricLines.get(index+1).text));
        } else lyricSecondary.setText("♪");
    }
    private void updateLyricsVisibility() {
        boolean available=!lyricLines.isEmpty();
        if(lyricsCard!=null) {
            if(!available) lyricsCard.setVisibility(View.GONE);
            else if(lyricsCard.getVisibility()!=View.VISIBLE) setLyricsExpanded(lyricsExpanded,false,false);
        }
        if(immersiveLyricsStrip!=null)
            immersiveLyricsStrip.setVisibility(available && !immersiveLyricsHidden?View.VISIBLE:View.GONE);
    }
    private String displayLyricForTheme(String text) {
        return "poster".equals(homeStyle)?text:displayLyric(text);
    }
    private String displayLyric(String text) {
        return romanizationEnabled?LyricsRomanizer.romanize(text):text;
    }
    private void styleRomanizeButton() {
        if(romanizeButton==null) return;
        romanizeButton.setBackground(shape(romanizationEnabled?0x77ffffff:0x3dffffff,12));
        romanizeButton.setAlpha(romanizationEnabled?1f:.72f);
    }
    private void loadLyrics(String key,String identity,Track track) {
        String uriText=getSharedPreferences("beta_lyrics",MODE_PRIVATE).getString(lyricPrefKey(key),null);
        String sessionText=sessionLyricsText();
        Uri embeddedUri=embeddedLyricsUri(track);
        int generation=++lyricGeneration;
        Uri localLrc=uriText==null?null:Uri.parse(uriText);
        lyricsWorker.execute(()->{
            List<LrcLyrics.Line> parsed=Collections.emptyList();
            String sourceLabel="";
            if(sessionText!=null) {
                parsed=LrcLyrics.parse(sessionText);
                if(parsed.isEmpty()) parsed=parseLyricsForPlayback(sessionText,track==null?0:track.duration);
                if(!parsed.isEmpty()) sourceLabel="PLAYER";
            }
            if(parsed.isEmpty() && localLrc!=null) {
                try(InputStream input=getContentResolver().openInputStream(localLrc)) {
                    String text=readLyricsText(input);
                    parsed=LrcLyrics.parse(text);
                    if(parsed.isEmpty()) parsed=parseLyricsForPlayback(text,track==null?0:track.duration);
                    if(!parsed.isEmpty()) sourceLabel="LRC LOCAL";
                } catch(Exception ignored) { }
            }
            if(parsed.isEmpty() && embeddedUri!=null) {
                try(InputStream input=getContentResolver().openInputStream(embeddedUri)) {
                    if(input!=null) parsed=EmbeddedLyrics.read(input);
                    if(!parsed.isEmpty()) sourceLabel="MP3";
                } catch(Exception ignored) { }
            }
            if(parsed.isEmpty() && track!=null && !track.title.isEmpty()) {
                String online=fetchOnlineLyrics(track);
                parsed=parseLyricsForPlayback(online,track.duration);
                if(!parsed.isEmpty()) sourceLabel="LRCLIB";
            }
            final List<LrcLyrics.Line> loaded=parsed;
            final String source=sourceLabel;
            handler.post(()->{
                if(isDestroyed() || generation!=lyricGeneration || !identity.equals(lyricLoadIdentity)) return;
                lyricLoading=false; lyricLines=loaded; lyricSourceLabel=source; displayedLyricIndex=Integer.MIN_VALUE;
                if(lyricHeading!=null && lyricsExpanded)
                    lyricHeading.setText(source.isEmpty()?"Letra sincronizada":"Letra · "+friendlyLyricsSource(source));
                updateLyrics();
            });
        });
    }
    private List<LrcLyrics.Line> parseLyricsForPlayback(String source,long durationMs) {
        List<LrcLyrics.Line> timed=LrcLyrics.parse(source);
        if(!timed.isEmpty()) return timed;
        ArrayList<LrcLyrics.Line> lines=new ArrayList<>();
        if(source==null) return lines;
        String clean=source.replace("\r","").replaceAll("(?m)^\\s*\\[(?:verse|chorus|refrain|bridge|intro|outro)[^\\]]*\\]\\s*$","").trim();
        for(String row:clean.split("\\n")) {
            String value=row.trim();
            if(!value.isEmpty()) lines.add(new LrcLyrics.Line(0,value));
        }
        if(lines.isEmpty()) return lines;
        long span=Math.max(0,durationMs);
        ArrayList<LrcLyrics.Line> timedLines=new ArrayList<>(lines.size());
        for(int i=0;i<lines.size();i++) timedLines.add(new LrcLyrics.Line(lines.size()<2?0:span*i/lines.size(),lines.get(i).text));
        return timedLines;
    }
    private String fetchOnlineLyrics(Track track) {
        try {
            if(track.artist==null || track.artist.trim().isEmpty() || track.artist.equalsIgnoreCase("Artista desconhecido")) return null;
            String base="https://lrclib.net/api/get?track_name="+URLEncoder.encode(track.title,"UTF-8")+
                    "&artist_name="+URLEncoder.encode(track.artist,"UTF-8");
            if(track.album!=null && !track.album.equalsIgnoreCase("Álbum desconhecido"))
                base+="&album_name="+URLEncoder.encode(track.album,"UTF-8");
            if(track.duration>0) base+="&duration="+Math.max(1,track.duration/1000);
            String exact=httpGetLyrics(base);
            String lyrics=exact==null?null:readRemoteLyrics(new JSONObject(exact));
            if(lyrics!=null) return lyrics;
            String query="https://lrclib.net/api/search?q="+URLEncoder.encode(track.title+" "+track.artist,"UTF-8");
            String body=httpGetLyrics(query);
            if(body==null) return null;
            JSONArray matches=new JSONArray(body);
            String wantedTitle=normalizeLyricsMatch(track.title), wantedArtist=normalizeLyricsMatch(track.artist);
            for(int i=0;i<matches.length();i++) {
                JSONObject item=matches.optJSONObject(i);
                if(item==null || !wantedTitle.equals(normalizeLyricsMatch(item.optString("trackName","")))) continue;
                String candidateArtist=normalizeLyricsMatch(item.optString("artistName",""));
                if(!candidateArtist.isEmpty() && !wantedArtist.isEmpty() &&
                        !candidateArtist.contains(wantedArtist) && !wantedArtist.contains(candidateArtist)) continue;
                lyrics=readRemoteLyrics(item);
                if(lyrics!=null) return lyrics;
            }
        } catch(Exception ignored) { }
        return null;
    }
    private String httpGetLyrics(String address) {
        HttpURLConnection connection=null;
        try {
            connection=(HttpURLConnection)new URL(address).openConnection();
            connection.setRequestMethod("GET"); connection.setConnectTimeout(6000); connection.setReadTimeout(7000);
            connection.setRequestProperty("Accept","application/json");
            connection.setRequestProperty("User-Agent","LaunchDAP/0.0.2 (Android music launcher)");
            if(connection.getResponseCode()!=HttpURLConnection.HTTP_OK) return null;
            ByteArrayOutputStream output=new ByteArrayOutputStream(); byte[] buffer=new byte[8192]; int count,total=0;
            try(InputStream input=connection.getInputStream()) {
                while((count=input.read(buffer))!=-1) { total+=count; if(total>262144) return null; output.write(buffer,0,count); }
            }
            return new String(output.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
        } catch(Exception ignored) { return null; }
        finally { if(connection!=null) connection.disconnect(); }
    }
    private String readRemoteLyrics(JSONObject entry) {
        if(entry==null || entry.optBoolean("instrumental",false)) return null;
        String value=entry.optString("syncedLyrics","").trim();
        if(value.isEmpty()) value=entry.optString("plainLyrics","").trim();
        return value.isEmpty() || "null".equalsIgnoreCase(value)?null:value;
    }
    private String normalizeLyricsMatch(String value) {
        return value==null?"":java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll("\\s+"," ");
    }
    private String readLyricsText(InputStream input) throws IOException {
        if(input==null) throw new IOException("Arquivo indisponível");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192]; int count,total=0;
        while((count=input.read(buffer))!=-1) {
            total+=count; if(total>262144) throw new IOException("Arquivo de letra muito grande");
            bytes.write(buffer,0,count);
        }
        String source=new String(bytes.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
        return source.startsWith("\uFEFF")?source.substring(1):source;
    }
    private String sessionLyricsText() {
        MediaController controller=sources==null?null:sources.current();
        android.media.MediaMetadata metadata=controller==null?null:controller.getMetadata();
        if(metadata!=null) {
            for(String key:metadata.keySet()) {
                if(!isLyricsKey(key)) continue;
                String value=null;
                try {
                    value=metadata.getString(key);
                    if(value==null) {
                        CharSequence text=metadata.getText(key);
                        value=text==null?null:text.toString();
                    }
                } catch(RuntimeException ignored) { }
                if(value!=null && !value.trim().isEmpty()) return value.length()>262144?value.substring(0,262144):value;
            }
        }
        if(controller!=null) {
            String value=lyricsFromBundle(controller.getExtras());
            if(value!=null) return value;
            android.media.MediaDescription description=metadata==null?null:metadata.getDescription();
            value=description==null?null:lyricsFromBundle(description.getExtras());
            if(value!=null) return value;
        }
        return null;
    }
    private boolean isLyricsKey(String key) {
        if(key==null) return false;
        String normalized=key.toLowerCase(Locale.ROOT);
        return normalized.contains("lyric") || normalized.contains("lrc");
    }
    private String lyricsFromBundle(Bundle bundle) {
        if(bundle==null) return null;
        for(String key:bundle.keySet()) {
            Object value;
            try { value=bundle.get(key); } catch(RuntimeException ignored) { continue; }
            if(isLyricsKey(key)) {
                if(value instanceof CharSequence) {
                    String text=value.toString();
                    if(!text.trim().isEmpty()) return text.length()>262144?text.substring(0,262144):text;
                }
            }
            if(value instanceof Bundle) {
                String nested=lyricsFromBundle((Bundle)value);
                if(nested!=null) return nested;
            }
        }
        return null;
    }
    private Uri embeddedLyricsUri(Track track) {
        if(track!=null && track.uri!=null && "MP3".equalsIgnoreCase(track.format)) return track.uri;
        MediaController controller=sources==null?null:sources.current();
        android.media.MediaMetadata metadata=controller==null?null:controller.getMetadata();
        String value=metadata==null?null:metadata.getString(android.media.MediaMetadata.METADATA_KEY_MEDIA_URI);
        if(value==null || value.trim().isEmpty()) return null;
        try {
            Uri uri=Uri.parse(value);
            String scheme=uri.getScheme();
            return "content".equalsIgnoreCase(scheme) || "file".equalsIgnoreCase(scheme)?uri:null;
        } catch(RuntimeException ignored) { return null; }
    }
    private String translationCacheKey(String text,String source,String target) {
        return source+"|"+target+"|"+text;
    }
    private String fullTranslationJobKey(String key,String source,String target) {
        return key+"|"+source+"|"+target;
    }
    private void requestFullLyricsTranslation(String key,List<LrcLyrics.Line> lines,String source,String target) {
        if(lines==null || lines.isEmpty()) return;
        String jobKey=fullTranslationJobKey(key,source,target);
        if(fullTranslationAttempts.contains(jobKey)) return;
        boolean missing=false;
        for(LrcLyrics.Line line:lines)
            if(!lyricTranslations.containsKey(translationCacheKey(line.text,source,target))) { missing=true; break; }
        if(!missing) return;
        fullTranslationAttempts.add(jobKey); pendingTranslations.add(jobKey);
        ArrayList<String> sourceLines=new ArrayList<>();
        HashMap<String,String> existing=new HashMap<>(lyricTranslations);
        for(LrcLyrics.Line line:lines) sourceLines.add(line.text);
        translationWorker.execute(()->{
            HashMap<String,String> translated=new HashMap<>(), errors=new HashMap<>();
            String failure="Tradução indisponível; toque para tentar novamente";
            int start=0;
            while(start<sourceLines.size()) {
                ArrayList<String> group=new ArrayList<>(); StringBuilder joined=new StringBuilder();
                while(start<sourceLines.size() && group.size()<5) {
                    String line=sourceLines.get(start), cacheKey=translationCacheKey(line,source,target);
                    if(existing.containsKey(cacheKey)) { translated.put(cacheKey,existing.get(cacheKey)); start++; continue; }
                    int next=joined.length()+line.length()+(group.isEmpty()?0:1);
                    if(!group.isEmpty() && next>360) break;
                    if(!group.isEmpty()) joined.append('\n');
                    joined.append(line); group.add(line); start++;
                }
                if(group.isEmpty()) continue;
                try {
                    TranslationResult batch=translateChunk(joined.toString(),source,target);
                    String[] split=batch.text==null?new String[0]:batch.text.replace("\r","").split("\n",-1);
                    if(split.length==group.size()) {
                        for(int i=0;i<group.size();i++) {
                            String value=split[i].trim(), cacheKey=translationCacheKey(group.get(i),source,target);
                            if(!value.isEmpty()) translated.put(cacheKey,value);
                            else errors.put(cacheKey,batch.error==null?failure:batch.error);
                        }
                    } else if(group.size()==1 && batch.text!=null && !batch.text.trim().isEmpty()) {
                        translated.put(translationCacheKey(group.get(0),source,target),batch.text.trim());
                    } else {
                        for(String line:group) {
                            TranslationResult one=translateChunk(line,source,target);
                            String cacheKey=translationCacheKey(line,source,target);
                            if(one.text!=null && !one.text.trim().isEmpty()) translated.put(cacheKey,one.text.trim());
                            else errors.put(cacheKey,one.error==null?failure:one.error);
                        }
                    }
                } catch(Exception error) {
                    failure=error instanceof java.net.UnknownHostException?"Sem conexão para traduzir":"Falha no serviço de tradução";
                    for(String line:group) errors.put(translationCacheKey(line,source,target),failure);
                }
            }
            final HashMap<String,String> done=translated, failed=errors;
            final String fallback=failure;
            handler.post(()->{
                pendingTranslations.remove(jobKey);
                if(isDestroyed()) return;
                for(String line:sourceLines) {
                    String cacheKey=translationCacheKey(line,source,target), value=done.get(cacheKey);
                    if(value!=null && !value.isEmpty()) {
                        lyricTranslations.put(cacheKey,value); translationErrors.remove(cacheKey); failedTranslations.remove(cacheKey);
                    } else {
                        failedTranslations.add(cacheKey); translationErrors.put(cacheKey,failed.getOrDefault(cacheKey,fallback));
                    }
                }
                if(key.equals(lyricTrackKey)) updateLyrics();
            });
        });
    }
    private static final class TranslationResult {
        final String text,error;
        TranslationResult(String text,String error) { this.text=text; this.error=error; }
    }
    private TranslationResult translateChunk(String text,String source,String target) throws Exception {
        TranslationResult google=null;
        try { google=translateWithGoogle(text,source,target); } catch(Exception ignored) { }
        if(google!=null && google.text!=null && !google.text.isEmpty()) return google;
        TranslationResult memory=translateWithMyMemory(text,source,target);
        if(memory.text!=null && !memory.text.isEmpty()) return memory;
        TranslationResult libre=translateWithLibre(text,source,target);
        if(libre.text!=null && !libre.text.isEmpty()) return libre;
        return new TranslationResult(null,memory.error==null || memory.error.isEmpty()?
                (google==null?"Não consegui traduzir esta linha.":google.error):memory.error);
    }
    private TranslationResult translateWithLibre(String text,String source,String target) {
        String from="auto".equals(source)||"autodetect".equals(source)?"auto":source;
        String[] hosts={"https://translate.astian.org/translate","https://libretranslate.de/translate"};
        String failure="Serviço de tradução indisponível";
        for(String endpoint:hosts) {
            HttpURLConnection connection=null;
            try {
                connection=(HttpURLConnection)new URL(endpoint).openConnection();
                connection.setRequestMethod("POST"); connection.setConnectTimeout(7000); connection.setReadTimeout(10000);
                connection.setDoOutput(true); connection.setRequestProperty("Content-Type","application/json; charset=utf-8");
                JSONObject payload=new JSONObject(); payload.put("q",text); payload.put("source",from);
                payload.put("target",target); payload.put("format","text");
                byte[] bytes=payload.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                try(java.io.OutputStream output=connection.getOutputStream()) { output.write(bytes); }
                int status=connection.getResponseCode();
                if(status<200 || status>=300) { failure="Serviço de tradução indisponível ("+status+")"; continue; }
                String body;
                try(InputStream input=connection.getInputStream(); ByteArrayOutputStream output=new ByteArrayOutputStream()) {
                    byte[] buffer=new byte[2048]; int count;
                    while((count=input.read(buffer))!=-1) {
                        if(output.size()+count>256*1024) break;
                        output.write(buffer,0,count);
                    }
                    body=new String(output.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
                }
                String translated=new JSONObject(body).optString("translatedText","").trim();
                if(!translated.isEmpty()) return new TranslationResult(translated,"");
            } catch(Exception e) {
                failure=e instanceof java.net.UnknownHostException?"Sem conexão para traduzir":"Serviço de tradução indisponível";
            } finally { if(connection!=null) connection.disconnect(); }
        }
        return new TranslationResult(null,failure);
    }
    private TranslationResult translateWithGoogle(String text,String source,String target) throws Exception {
        String from="auto".equals(source)||"autodetect".equals(source)?"auto":source;
        Uri uri=new Uri.Builder().scheme("https").authority("translate.googleapis.com")
                .appendPath("translate_a").appendPath("single")
                .appendQueryParameter("client","gtx").appendQueryParameter("sl",from)
                .appendQueryParameter("tl",target).appendQueryParameter("dt","t")
                .appendQueryParameter("q",text).build();
        HttpURLConnection connection=(HttpURLConnection)new URL(uri.toString()).openConnection();
        connection.setRequestMethod("GET"); connection.setConnectTimeout(8000); connection.setReadTimeout(12000);
        connection.setRequestProperty("Accept","application/json");
        connection.setRequestProperty("User-Agent","LaunchDAP/0.0.2 Android");
        try {
            int status=connection.getResponseCode();
            if(status<200 || status>=300) return new TranslationResult(null,"Google Translate indisponível ("+status+")");
            String body;
            try(InputStream input=connection.getInputStream(); ByteArrayOutputStream output=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[4096]; int count;
                while((count=input.read(buffer))!=-1) {
                    if(output.size()+count>1024*1024) return new TranslationResult(null,"Resposta de tradução muito grande");
                    output.write(buffer,0,count);
                }
                body=new String(output.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
            }
            JSONArray root=new JSONArray(body);
            JSONArray segments=root.optJSONArray(0);
            if(segments==null) return new TranslationResult(null,"Google Translate não retornou uma tradução");
            StringBuilder translated=new StringBuilder();
            for(int i=0;i<segments.length();i++) {
                JSONArray segment=segments.optJSONArray(i);
                if(segment==null) continue;
                String part=segment.optString(0,"");
                if(!part.isEmpty()) translated.append(part);
            }
            String result=translated.toString().trim();
            return result.isEmpty()?new TranslationResult(null,"Google Translate não retornou uma tradução"):
                    new TranslationResult(result,"");
        } finally { connection.disconnect(); }
    }
    private TranslationResult translateWithMyMemory(String text,String source,String target) throws Exception {
        Uri uri=new Uri.Builder().scheme("https").authority("api.mymemory.translated.net").appendPath("get")
                .appendQueryParameter("q",text).appendQueryParameter("langpair",source+"|"+target)
                .appendQueryParameter("mt","1").build();
        HttpURLConnection connection=(HttpURLConnection)new URL(uri.toString()).openConnection();
        connection.setRequestMethod("GET"); connection.setConnectTimeout(8000); connection.setReadTimeout(10000);
        connection.setRequestProperty("Accept","application/json");
        try {
            int status=connection.getResponseCode();
            InputStream stream=status>=200 && status<400?connection.getInputStream():connection.getErrorStream();
            if(stream==null) return new TranslationResult(null,"Serviço de tradução indisponível ("+status+")");
            String body;
            try(InputStream input=stream; ByteArrayOutputStream output=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[4096]; int count;
                while((count=input.read(buffer))!=-1) output.write(buffer,0,count);
                body=new String(output.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
            }
            JSONObject response=new JSONObject(body);
            int responseStatus=response.optInt("responseStatus",status);
            JSONObject data=response.optJSONObject("responseData");
            String translated=data==null?"":data.optString("translatedText","").trim();
            translated=android.text.Html.fromHtml(translated,android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();
            String details=response.optString("responseDetails","").toUpperCase(Locale.ROOT);
            if(details.contains("ALL AVAILABLE FREE TRANSLATIONS") || details.contains("LIMIT"))
                return new TranslationResult(null,"Limite diário do serviço de tradução atingido");
            if(status==429 || status==403 || responseStatus>=400)
                return new TranslationResult(null,"Serviço de tradução recusou a solicitação ("+Math.max(status,responseStatus)+")");
            if(translated.isEmpty()) return new TranslationResult(null,"O serviço não retornou uma tradução; toque para tentar de novo");
            return new TranslationResult(translated,"");
        } finally { connection.disconnect(); }
    }
    private void addActivePlayers(LinearLayout parent,ArrayList<MediaController> active) {
        TextView heading=label("Tocando em outros apps",12,0xffe0d9e2,true);
        add(parent,heading,-1,-2);
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row=row();
        for(MediaController c:active) {
            LinearLayout chip=row(); chip.setBackground(shape(0x38ffffff,14));
            chip.setPadding(dp(6),0,dp(10),0);
            Bitmap art=MediaSources.artwork(c);
            if(art!=null) {
                ImageView image=new ImageView(this); image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setImageBitmap(art); add(chip,image,34,34);
            } else {
                add(chip,new PlayerIcon(this,"music",WHITE,18),32,32);
            }
            horizontalGap(chip,6);
            TextView title=label(MediaSources.title(c)+" · "+appName(c.getPackageName()),13,WHITE,true);
            title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setMaxWidth(dp(190)); chip.addView(title);
            chip.setOnClickListener(v->{
                if(service!=null && service.isPlaying()) service.pause();
                sources.select(c); render();
            });
            add(row,chip,-2,40); horizontalGap(row,8);
        }
        scroll.addView(row); add(parent,scroll,-1,42);
    }
    private void dockItem(LinearLayout dock,String kind,String title,Runnable action) {
        LinearLayout item=column(); item.setGravity(Gravity.CENTER);
        add(item,new PlayerIcon(this,kind,WHITE,19),32,24);
        add(item,label(title,11,WHITE,true),-2,-2);
        item.setContentDescription(title);
        item.setOnClickListener(v->action.run());
        dock.addView(item,new LinearLayout.LayoutParams(0,-1,1));
    }
    private void navItem(LinearLayout nav,String kind,String title) {
        LinearLayout item=column(); item.setGravity(Gravity.CENTER);
        add(item,new PlayerIcon(this,kind,WHITE,20),36,25);
        add(item,label(title,11,MUTED,false),-2,-2);
        item.setContentDescription(title); item.setOnClickListener(v->navigate(kind));
        nav.addView(item,new LinearLayout.LayoutParams(0,-1,1));
    }
    private void togglePlayback() {
        MediaController external=sources.current();
        if(external!=null) {
            boolean wasPlaying=MediaSources.playing(external);
            if(wasPlaying) external.getTransportControls().pause();
            else external.getTransportControls().play();
            drawnKey=""; return;
        }
        if(service==null) return;
        if(service.isPlaying()) service.pause();
        else if(service.current()!=null) service.resume();
        else if(!tracks.isEmpty()) playLocal(new ArrayList<>(tracks),0);
        else if(!hasMusicPermission()) askPermission();
        else navigate("library");
        drawnKey="";
    }
    private boolean playingNow() {
        MediaController external=sources.current();
        return external!=null ? MediaSources.playing(external) : service!=null && service.isPlaying();
    }
    private long durationNow() {
        MediaController external=sources.current();
        if(external!=null) return MediaSources.duration(external);
        if(service!=null && service.current()!=null) return Math.max(0,service.duration());
        Track t=current(); return t==null?0:t.duration;
    }
    private long positionNow() {
        MediaController external=sources.current();
        return external!=null ? MediaSources.position(external) : service==null?0:service.position();
    }
    private void seekNow(long position) {
        MediaController external=sources.current();
        if(external!=null) external.getTransportControls().seekTo(position);
        else if(service!=null) service.seek(position);
    }
    private void skip(boolean next) {
        MediaController external=sources.current();
        if(external!=null) {
            if(next) external.getTransportControls().skipToNext();
            else external.getTransportControls().skipToPrevious();
        } else if(service!=null) {
            if(next) service.next(); else service.previous();
        }
        drawnKey="";
    }
    private void playLocal(ArrayList<Track> queue,int index) {
        MediaController external=sources.current();
        if(external!=null && MediaSources.playing(external)) external.getTransportControls().pause();
        sources.select(null);
        sources.refresh(true,true);
        if(service!=null) service.playQueue(queue,index);
    }
    private String trackPreferenceKey() {
        Track t=current(); return t==null?"":Long.toString(t.id);
    }
    private boolean isFavorite() {
        String key=trackPreferenceKey();
        return !key.isEmpty() && getSharedPreferences("favorites",MODE_PRIVATE).getBoolean(key,false);
    }
    private void toggleFavorite() {
        String key=trackPreferenceKey();
        if(!key.isEmpty()) getSharedPreferences("favorites",MODE_PRIVATE).edit().putBoolean(key,!isFavorite()).apply();
    }
    private boolean isShuffleEnabled() {
        if(sources!=null && sources.current()!=null) return false;
        return service!=null && service.isShuffle();
    }
    private void toggleShuffle() {
        MediaController external=sources==null?null:sources.current();
        if(external!=null) {
            Toast.makeText(this,"A reprodução aleatória externa depende dos controles do player.",Toast.LENGTH_SHORT).show();
        } else if(service!=null) service.toggleShuffle();
        render();
    }
    private void toggleRepeat() {
        MediaController external=sources==null?null:sources.current();
        if(external!=null) {
            Toast.makeText(this,"A repetição externa depende dos controles do player.",Toast.LENGTH_SHORT).show();
        } else if(service!=null) service.toggleRepeat();
        render();
    }
    private void showPlaybackAdjustments() {
        MediaController external=sources.current();
        String trackKey=trackPreferenceKey();
        boolean speedAvailable=true;
        if(external!=null) {
            // Try the standard transport command even when the session omits ACTION_SET_PLAYBACK_SPEED.
            // That action flag only exists on API 31, while the transport command exists from API 29.
            speedAvailable=Build.VERSION.SDK_INT>=29;
        } else if(service==null) {
            Toast.makeText(this,"Player local ainda está iniciando.",Toast.LENGTH_SHORT).show(); return;
        }
        float initial=service==null?1f:service.speed();
        if(external!=null) {
            PlaybackState state=external.getPlaybackState();
            float reported=state==null?0f:state.getPlaybackSpeed();
            initial=reported>=0.5f && reported<=2f ? reported :
                    getSharedPreferences("playback",MODE_PRIVATE).getFloat("externalSpeed:"+trackKey,1f);
        }
        SharedPreferences preferences=getSharedPreferences("playback",MODE_PRIVATE);
        boolean local=external==null;
        boolean rhythm=local && service!=null && service.rhythmEnabled();
        int bpm=local && service!=null ? service.rhythmBpm() : 120;
        float intensity=local && service!=null ? service.rhythmDepth() : .35f;
        trackDialog(PlaybackAdjustments.show(this,initial,rhythm,bpm,intensity,local,speedAvailable,
                ()->navigate("library"),(speed,pulse,pulseBpm,depth)->{
            MediaController now=sources.current();
            if(!trackKey.equals(trackPreferenceKey()) ||
                    (external==null ? now!=null : now==null || !external.getSessionToken().equals(now.getSessionToken()))) {
                Toast.makeText(this,"A faixa mudou. Abra os ajustes novamente.",Toast.LENGTH_LONG).show(); return false;
            }
            if(external!=null) {
                if(Build.VERSION.SDK_INT<29) return false;
                try { external.getTransportControls().setPlaybackSpeed(speed); }
                catch(RuntimeException e) {
                    Toast.makeText(this,"O player não aceitou a velocidade.",Toast.LENGTH_LONG).show(); return false;
                }
                preferences.edit().putFloat("externalSpeed:"+trackKey,speed).apply();
            } else if(service==null || !service.setSpeed(speed)) {
                Toast.makeText(this,"O aparelho não aceitou essa velocidade.",Toast.LENGTH_LONG).show(); return false;
            } else service.setRhythm(pulse,pulseBpm,depth);
            updateSpeedBadge();
            Toast.makeText(this,external==null?"Ajustes aplicados":"Comando enviado. O app precisa aceitar velocidade.",
                    Toast.LENGTH_LONG).show();
            return true;
        }));
    }
    private String[] menuChoices() {
        String[] common={"Biblioteca local","Biblioteca MP3","Velocidade e ritmo","Fila de reprodução",
                "Players de música","Favoritas","YouTube","Ajustes","Definir como tela inicial","Gerenciar aplicativos",
                "Aplicativos ocultos","Definir capa para esta música","Restaurar capa original"};
        if(!"retro".equals(homeStyle)) return common;
        String[] retro=java.util.Arrays.copyOf(common,common.length+2);
        retro[common.length]="Trocar papel de parede retrô";
        retro[common.length+1]="Restaurar textura padrão";
        return retro;
    }
    private void selectOption(int which) {
        switch(which) {
            case 0: navigate("library"); break;
            case 1: navigate("mp3"); break;
            case 2: showPlaybackAdjustments(); break;
            case 3: navigate("queue"); break;
            case 4: chooseSource(); break;
            case 5: navigate("favorites"); break;
            case 6: navigate("youtube"); break;
            case 7: navigate("settings"); break;
            case 8: requestHomeRole(); break;
            case 9: navigate("apps"); break;
            case 10: showHiddenApps(); break;
            case 11: chooseManualArtwork(); break;
            case 12: clearManualArtwork(); break;
            case 13: chooseRetroWallpaper(); break;
            case 14: clearRetroWallpaper(); break;
        }
    }
    private void openAppDrawer() {
        int drawerHeight=(int)(getResources().getDisplayMetrics().heightPixels*.70f);
        LinearLayout panel=column();
        panel.setBackground(themeDialogSurface(24));
        panel.setElevation(dp(8));
        panel.setPadding(dp(18),dp(12),dp(18),dp(10));

        FrameLayout header=new FrameLayout(this);
        TextView title=label("Aplicativos",20,WHITE,true);
        FrameLayout.LayoutParams titleParams=new FrameLayout.LayoutParams(-2,-1,Gravity.LEFT|Gravity.CENTER_VERTICAL);
        header.addView(title,titleParams);
        PlayerIcon more=icon("more",WHITE,22,"Mais opções",()->{});
        more.setBackground(shape(systemThemeRaisedSurface(),24));
        FrameLayout.LayoutParams moreParams=new FrameLayout.LayoutParams(dp(44),dp(44),Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        header.addView(more,moreParams);
        add(panel,header,-1,48);
        gap(panel,8);
        appSearch="";
        showAppList(panel,true);

        AlertDialog drawer=new AlertDialog.Builder(this).setView(panel).create();
        more.setOnClickListener(v->{
            drawer.dismiss();
            showDrawerMenu();
        });
        trackDialog(drawer);
        drawer.setCanceledOnTouchOutside(true);
        panel.setAlpha(.96f); panel.setTranslationY(dp(10));
        drawer.show();
        Window window=drawer.getWindow();
        if(window!=null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params=window.getAttributes();
            params.width=WindowManager.LayoutParams.MATCH_PARENT;
            params.height=drawerHeight;
            params.gravity=Gravity.BOTTOM;
            params.dimAmount=.24f;
            window.setAttributes(params);
        }
        panel.animate().alpha(1f).translationY(0).setDuration(170)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    private void showDrawerMenu() {
        LinearLayout card=column(); card.setPadding(dp(16),dp(14),dp(16),dp(12));
        card.setBackground(themeDialogSurface(22));
        TextView heading=label("LaunchDAP",18,WHITE,true); add(card,heading,-1,32); gap(card,7);
        ScrollView scroll=new ScrollView(this); scroll.setVerticalScrollBarEnabled(false); scroll.addView(card);
        AlertDialog dialog=new AlertDialog.Builder(this).setView(scroll).create();
        String[] choices=menuChoices();
        for(int i=0;i<choices.length;i++) {
            final int item=i;
            addAppAction(card,choices[i],()->{dialog.dismiss();selectOption(item);});
        }
        trackDialog(dialog); dialog.setCanceledOnTouchOutside(true); dialog.show();
        Window window=dialog.getWindow();
        if(window!=null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params=window.getAttributes();
            params.width=Math.min(getResources().getDisplayMetrics().widthPixels-dp(36),dp(390));
            params.height=Math.min(getResources().getDisplayMetrics().heightPixels-dp(70),dp(620));
            params.gravity=Gravity.CENTER; params.dimAmount=.32f;
            window.setAttributes(params);
        }
    }
    private Bitmap captureDrawerBlur(int panelHeight) {
        if(root==null || root.getWidth()<=0 || root.getHeight()<=0) return null;
        Bitmap scaled=null;
        try {
            int screenWidth=root.getWidth(), screenHeight=root.getHeight();
            int width=Math.max(1,screenWidth/6), height=Math.max(1,screenHeight/6);
            scaled=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(scaled);
            canvas.scale(width/(float)screenWidth,height/(float)screenHeight);
            root.draw(canvas);
            int cropTop=Math.max(0,height-Math.max(1,Math.round(panelHeight*height/(float)screenHeight)));
            Bitmap crop=Bitmap.createBitmap(scaled,0,cropTop,width,height-cropTop);
            scaled.recycle();
            blurSmallBitmap(crop);
            return crop;
        } catch(OutOfMemoryError | RuntimeException ignored) {
            if(scaled!=null && !scaled.isRecycled()) scaled.recycle();
            return null;
        }
    }
    private void blurSmallBitmap(Bitmap bitmap) {
        int width=bitmap.getWidth(), height=bitmap.getHeight(), radius=3;
        int[] pixels=new int[width*height], horizontal=new int[width*height], output=new int[width*height];
        bitmap.getPixels(pixels,0,width,0,0,width,height);
        for(int y=0;y<height;y++) for(int x=0;x<width;x++) {
            int red=0,green=0,blue=0,count=0;
            for(int k=Math.max(0,x-radius);k<=Math.min(width-1,x+radius);k++) {
                int color=pixels[y*width+k]; red+=Color.red(color); green+=Color.green(color); blue+=Color.blue(color); count++;
            }
            horizontal[y*width+x]=Color.rgb(red/count,green/count,blue/count);
        }
        for(int y=0;y<height;y++) for(int x=0;x<width;x++) {
            int red=0,green=0,blue=0,count=0;
            for(int k=Math.max(0,y-radius);k<=Math.min(height-1,y+radius);k++) {
                int color=horizontal[k*width+x]; red+=Color.red(color); green+=Color.green(color); blue+=Color.blue(color); count++;
            }
            output[y*width+x]=Color.rgb(red/count,green/count,blue/count);
        }
        bitmap.setPixels(output,0,width,0,0,width,height);
    }
    private String appName(String packageName) {
        try {
            PackageManager pm=getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(packageName,0)).toString();
        } catch(Exception e) { return packageName; }
    }
    private void chooseSource() {
        sources.refresh(true,service!=null && service.isPlaying());
        ArrayList<MediaController> players=sources.list();
        ArrayList<String> labels=new ArrayList<>();
        labels.add("Player local");
        for(MediaController c:players) labels.add(appName(c.getPackageName())+" · "+MediaSources.title(c));
        if(!sources.hasAccess()) labels.add("Ativar acesso às sessões de mídia");
        showDialog(new AlertDialog.Builder(this).setTitle("Players de música")
                .setItems(labels.toArray(new String[0]),(dialog,which)->{
                    if(which==0) {
                        MediaController old=sources.current();
                        if(old!=null && MediaSources.playing(old)) old.getTransportControls().pause();
                        sources.select(null);
                        sources.refresh(true,true);
                        navigate("player");
                    } else if(which<=players.size()) {
                        if(service!=null && service.isPlaying()) service.pause();
                        sources.select(players.get(which-1)); navigate("player");
                    } else requestMediaAccess();
                }));
    }
    private void requestMediaAccess() {
        showDialog(new AlertDialog.Builder(this).setTitle("Acesso às sessões de mídia")
                .setMessage("O Android exige acesso às notificações para mostrar capas e controles de outros players. O LaunchDAP usa os dados das sessões de mídia publicadas.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Abrir ajustes",(d,w)->{
                    try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
                    catch(ActivityNotFoundException e) { Toast.makeText(this,"Ajuste indisponível neste aparelho.",Toast.LENGTH_LONG).show(); }
                }));
    }
    private String time(long ms) {
        long s=Math.max(0,ms/1000);
        return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);
    }
    private void updateProgress() {
        if(seek==null || dragging) return;
        updateSpeedBadge();
        long duration=durationNow();
        long pos=positionNow();
        int progress=duration>0 ? (int)(pos*1000/duration) : 0;
        if(seek.getProgress()!=progress) seek.setProgress(progress);
        if(elapsed!=null) { String value=time(pos); if(!value.contentEquals(elapsed.getText())) elapsed.setText(value); }
        if(total!=null) { String value=time(duration); if(!value.contentEquals(total.getText())) total.setText(value); }
        updateVolumeBar();
    }
    private AudioManager musicAudioManager() {
        return (AudioManager)getSystemService(AUDIO_SERVICE);
    }
    private int musicVolumePercent() {
        MediaController external=sources==null?null:sources.current();
        if(external!=null) {
            MediaController.PlaybackInfo info=external.getPlaybackInfo();
            if(info!=null && info.getPlaybackType()==MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE &&
                    info.getVolumeControl()==android.media.VolumeProvider.VOLUME_CONTROL_ABSOLUTE && info.getMaxVolume()>0)
                return Math.max(0,Math.min(100,Math.round(info.getCurrentVolume()*100f/info.getMaxVolume())));
        }
        if(external==null && service!=null && service.current()!=null)
            return Math.round(service.volume()*100f);
        AudioManager audio=musicAudioManager();
        if(audio==null) return 100;
        int max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max<=0?0:Math.round(audio.getStreamVolume(AudioManager.STREAM_MUSIC)*100f/max);
    }
    private void setMusicVolume(int percent) {
        int value=Math.max(0,Math.min(100,percent));
        MediaController external=sources==null?null:sources.current();
        if(external!=null) {
            MediaController.PlaybackInfo info=external.getPlaybackInfo();
            if(info!=null && info.getPlaybackType()==MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE &&
                    info.getVolumeControl()==android.media.VolumeProvider.VOLUME_CONTROL_ABSOLUTE && info.getMaxVolume()>0) {
                try {
                    external.setVolumeTo(Math.round(value*info.getMaxVolume()/100f),0);
                    return;
                } catch(RuntimeException ignored) { }
            }
        } else if(service!=null && service.current()!=null) {
            service.setVolume(value/100f);
            return;
        }
        AudioManager audio=musicAudioManager();
        if(audio!=null) {
            int max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            try { audio.setStreamVolume(AudioManager.STREAM_MUSIC,Math.round(value*max/100f),0); }
            catch(SecurityException ignored) { }
        }
    }
    private void updateVolumeBar() {
        if(volumeSeek==null || volumeDragging) return;
        int progress=musicVolumePercent();
        if(volumeSeek.getProgress()!=progress) volumeSeek.setProgress(progress);
    }
    private void updateSpeedBadge() {
        if(speedBadge==null) return;
        MediaController external=sources.current();
        float speed=service==null?1f:service.speed();
        if(external!=null) {
            PlaybackState state=external.getPlaybackState();
            speed=state==null?0f:state.getPlaybackSpeed();
            if(speed<0.5f || speed>2f) speed=getSharedPreferences("playback",MODE_PRIVATE)
                    .getFloat("externalSpeed:"+trackPreferenceKey(),1f);
        }
        String value=String.format(new Locale("pt","BR"),"%.1fx",speed);
        String text=value;
        if(!text.contentEquals(speedBadge.getText())) speedBadge.setText(text);
        speedBadge.setContentDescription("Velocidade e ritmo, "+value);
    }
    private void styleSpeedBadge() {
        if(speedBadge==null) return;
        int tint=background==null?0xff65527b:background.accentColor();
        GradientDrawable pill=shape(tint,12);
        pill.setStroke(dp(1),0x55ffffff);
        speedBadge.setBackground(pill);
        speedBadge.setElevation(0);
    }
    private GradientDrawable translucentAlbumPill(float radius) {
        int tint=background==null?0xff65527b:background.accentColor();
        GradientDrawable pill=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{withAlpha(tint,0xa0),withAlpha(tint,0x68)});
        pill.setCornerRadius(dp(radius));
        pill.setStroke(dp(1),0x55ffffff);
        return pill;
    }
    private GradientDrawable lyricAlbumPill(float radius) {
        if("night".equals(homeStyle)) {
            int tint=artwork==null?(background==null?0xff514d58:background.dominantColor()):dominantTint(artwork);
            int textColor=immersiveDarkUi?0xff101010:WHITE;
            GradientDrawable frosted=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{withAlpha(tint,0xc8),withAlpha(tint,0xa8)});
            frosted.setCornerRadius(dp(radius));
            frosted.setStroke(dp(1),withAlpha(textColor,0x28));
            return frosted;
        }
        int tint=background==null?0xff65527b:background.dominantColor();
        GradientDrawable pill=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{withAlpha(tint,0xc8),withAlpha(tint,0x9c)});
        pill.setCornerRadius(dp(radius));
        pill.setStroke(dp(1),0x55ffffff);
        return pill;
    }
    private GradientDrawable playerCardSurface() {
        int base=background==null?0xff65527b:background.dominantColor();
        float[] hsv=new float[3]; Color.colorToHSV(base,hsv);
        hsv[1]=Math.max(.46f,hsv[1]); hsv[2]=Math.max(.48f,hsv[2]);
        base=Color.HSVToColor(hsv);
        int lower=Color.rgb((int)(Color.red(base)*.84f),(int)(Color.green(base)*.84f),(int)(Color.blue(base)*.84f));
        GradientDrawable card=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{base,lower});
        card.setCornerRadius(dp(28)); card.setStroke(dp(1),0x44ffffff);
        return card;
    }
    private void updatePlayerCardSurface() {
        if(playerCard!=null) playerCard.setBackground(playerCardSurface());
    }
    private int withAlpha(int color,int alpha) {
        return (alpha<<24)|(color&0x00ffffff);
    }

    private void clearArtwork() {
        if(artworkTask!=null) { artworkTask.cancel(true); artworkTask=null; artWorker.purge(); }
        artLoadGeneration++; artId=Long.MIN_VALUE; artRevision=0; artwork=null;
        if(background!=null) background.setArtwork(null);
        if(artworkScene!=null) artworkScene.setArtwork(null);
        if(retroDisc!=null) retroDisc.setArtwork(null);
        if(cover!=null) cover.setImageDrawable(null);
    }
    private void loadArtwork(Track track) {
        long id=track==null ? -1 : track.id;
        MediaController external=sources.current();
        int revision=external==null?0:sources.revision();
        boolean retainedStoppedArtwork=external==null && track!=null && lastTrack!=null &&
                lastTrack.id==id && artId==id;
        if(artId==id && (artRevision==revision || retainedStoppedArtwork)) return;
        if(artworkTask!=null) { artworkTask.cancel(true); artWorker.purge(); }
        artId=id; artRevision=revision;
        final int generation=++artLoadGeneration;
        if(track==null) {
            artwork=null;
            if(background!=null) {
                background.setArtwork(null);
                if(page.equals("player")) getWindow().setNavigationBarColor(Color.TRANSPARENT);
            }
            updatePlayerCardSurface();
            if(artworkScene!=null) artworkScene.setArtwork(null);
            if(retroDisc!=null) retroDisc.setArtwork(null);
            if(cover!=null) cover.setImageDrawable(null);
            return;
        }
        if(external!=null) {
            Bitmap art=MediaSources.artwork(external);
            Uri uri=MediaSources.artworkUri(external);
            String title=MediaSources.title(external), packageName=external.getPackageName();
            String artistValue=MediaSources.artist(external);
            final String artist=artistValue!=null && artistValue.equalsIgnoreCase(packageName)?"":artistValue;
            boolean deezer=isDeezerPackage(packageName);
            String customUri=manualArtworkUri(track);
            artworkTask=artWorker.submit(()->{
                Bitmap bitmap=null;
                try {
                    if(customUri!=null) {
                        bitmap=readSessionArtwork(Uri.parse(customUri));
                        if(bitmap!=null) { publishArtwork(id,generation,fitArtwork(bitmap)); return; }
                    }
                    bitmap=fitArtwork(art);
                    if(isLowQualityArtwork(bitmap) && uri!=null) {
                        Bitmap uriArt=readSessionArtwork(uri);
                        if(artworkEdge(uriArt)>artworkEdge(bitmap)) bitmap=uriArt;
                    }
                    if(deezer) {
                        Bitmap saved=readCachedDeezerArtwork(title,artist);
                        if(artworkEdge(saved)>artworkEdge(bitmap)) bitmap=saved;
                    }
                    if(bitmap!=null) publishArtwork(id,generation,bitmap);
                    if(isLowQualityArtwork(bitmap)) {
                        Bitmap searched=fetchSearchedArtwork(title,artist,deezer);
                        if(artworkEdge(searched)>artworkEdge(bitmap)) {
                            bitmap=searched; publishArtwork(id,generation,searched);
                        }
                    }
                } catch(OutOfMemoryError | RuntimeException ignored) { }
                if(!Thread.currentThread().isInterrupted() && bitmap==null) publishArtwork(id,generation,null);
            });
            return;
        }
        String customUri=manualArtworkUri(track);
        artworkTask=artWorker.submit(()->{
            Bitmap bitmap=null;
            if(customUri!=null) {
                bitmap=readSessionArtwork(Uri.parse(customUri));
                if(bitmap!=null) { publishArtwork(id,generation,fitArtwork(bitmap)); return; }
            }
            Uri uri=ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"),track.albumId);
            try {
                if(track.albumId<=0) throw new java.io.FileNotFoundException();
                BitmapFactory.Options opts=new BitmapFactory.Options(); opts.inJustDecodeBounds=true;
                try(InputStream in=getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in,null,opts); }
                opts.inJustDecodeBounds=false; opts.inSampleSize=artworkSampleSize(opts.outWidth,opts.outHeight);
                try(InputStream in=getContentResolver().openInputStream(uri)) { bitmap=BitmapFactory.decodeStream(in,null,opts); }
            } catch(Exception | OutOfMemoryError ignored) { }
            if(bitmap==null && !Thread.currentThread().isInterrupted()) {
                MediaMetadataRetriever retriever=new MediaMetadataRetriever();
                try {
                    retriever.setDataSource(this,track.uri);
                    byte[] bytes=retriever.getEmbeddedPicture();
                    if(bytes!=null && bytes.length<=profile.encodedImageLimit) {
                        BitmapFactory.Options opts=new BitmapFactory.Options(); opts.inJustDecodeBounds=true;
                        BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                        opts.inJustDecodeBounds=false; opts.inSampleSize=artworkSampleSize(opts.outWidth,opts.outHeight);
                        bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                    }
                } catch(Exception | OutOfMemoryError ignored) { }
                finally { try { retriever.release(); } catch(Exception ignored) { } }
            }
            if(Thread.currentThread().isInterrupted()) return;
            if(bitmap!=null) publishArtwork(id,generation,bitmap);
            if(isLowQualityArtwork(bitmap)) {
                Bitmap searched=fetchSearchedArtwork(track.title,track.artist,false);
                if(artworkEdge(searched)>artworkEdge(bitmap)) {
                    bitmap=searched; publishArtwork(id,generation,searched);
                }
            }
            if(bitmap==null && !Thread.currentThread().isInterrupted()) publishArtwork(id,generation,null);
        });
    }
    private boolean isDeezerPackage(String packageName) {
        return packageName!=null && packageName.toLowerCase(Locale.ROOT).contains("deezer");
    }
    private int artworkEdge(Bitmap bitmap) {
        return bitmap==null || bitmap.isRecycled()?0:Math.max(bitmap.getWidth(),bitmap.getHeight());
    }
    private boolean isLowQualityArtwork(Bitmap bitmap) { return artworkEdge(bitmap)<420; }
    private boolean hasInternetConnection() {
        try {
            ConnectivityManager manager=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
            if(manager==null) return false;
            Network network=manager.getActiveNetwork();
            NetworkCapabilities capabilities=network==null?null:manager.getNetworkCapabilities(network);
            return capabilities!=null && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    (Build.VERSION.SDK_INT<23 || capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));
        } catch(RuntimeException ignored) { return false; }
    }
    private Bitmap fetchSearchedArtwork(String title,String artist,boolean cacheForDeezer) {
        if(cacheForDeezer) {
            Bitmap saved=readCachedDeezerArtwork(title,artist);
            if(saved!=null) return saved;
        }
        if(!hasInternetConnection() || title==null || title.trim().isEmpty()) return null;
        String imageUrl=searchArtworkUrl(title,artist);
        if(imageUrl==null || imageUrl.isEmpty() || Thread.currentThread().isInterrupted()) return null;
        HttpURLConnection connection=null;
        try {
            connection=(HttpURLConnection)new URL(imageUrl).openConnection();
            connection.setConnectTimeout(6500); connection.setReadTimeout(8000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept","image/avif,image/webp,image/*,*/*;q=0.8");
            connection.setRequestProperty("User-Agent","LaunchDAP/0.0.2 Android");
            if(connection.getResponseCode()<200 || connection.getResponseCode()>=300) return null;
            byte[] bytes;
            try(InputStream input=connection.getInputStream()) { bytes=readImageBytes(input); }
            if(bytes==null) return null;
            Bitmap bitmap=decodeArtworkBytes(bytes);
            if(bitmap!=null && cacheForDeezer) writeCachedDeezerArtwork(title,artist,bytes);
            return bitmap;
        } catch(Exception | OutOfMemoryError ignored) { return null; }
        finally { if(connection!=null) connection.disconnect(); }
    }
    private String searchArtworkUrl(String title,String artist) {
        String deezer=searchDeezerArtwork(title,artist);
        return deezer!=null?deezer:searchItunesArtwork(title,artist);
    }
    private String searchDeezerArtwork(String title,String artist) {
        try {
            String query=(artist==null || artist.trim().isEmpty()?"":"artist:\""+artist.trim()+"\" ")+"track:\""+title.trim()+"\"";
            Uri uri=new Uri.Builder().scheme("https").authority("api.deezer.com")
                    .appendPath("search").appendPath("track").appendQueryParameter("q",query)
                    .appendQueryParameter("limit","5").build();
            JSONObject response=new JSONObject(readArtworkSearch(uri.toString()));
            JSONArray results=response.optJSONArray("data");
            if(results==null) return null;
            int bestScore=0; String best=null;
            String wantedTitle=normalizeArtworkText(title), wantedArtist=normalizeArtworkText(artist);
            for(int i=0;i<results.length();i++) {
                JSONObject item=results.optJSONObject(i); if(item==null) continue;
                JSONObject performer=item.optJSONObject("artist"), album=item.optJSONObject("album");
                String candidateTitle=item.optString("title","");
                String candidateArtist=performer==null?"":performer.optString("name","");
                int score=artworkMatchScore(wantedTitle,wantedArtist,candidateTitle,candidateArtist);
                String cover=album==null?"":album.optString("cover_xl","");
                if(cover.isEmpty() && album!=null) cover=album.optString("cover_big","");
                if(score>bestScore && !cover.isEmpty()) { bestScore=score; best=cover; }
            }
            return bestScore>=3?best:null;
        } catch(Exception ignored) { return null; }
    }
    private String searchItunesArtwork(String title,String artist) {
        try {
            Uri uri=new Uri.Builder().scheme("https").authority("itunes.apple.com").appendPath("search")
                    .appendQueryParameter("term",(artist==null?"":artist+" ")+title)
                    .appendQueryParameter("entity","song").appendQueryParameter("limit","5").build();
            JSONObject response=new JSONObject(readArtworkSearch(uri.toString()));
            JSONArray results=response.optJSONArray("results");
            if(results==null) return null;
            int bestScore=0; String best=null;
            String wantedTitle=normalizeArtworkText(title), wantedArtist=normalizeArtworkText(artist);
            for(int i=0;i<results.length();i++) {
                JSONObject item=results.optJSONObject(i); if(item==null) continue;
                int score=artworkMatchScore(wantedTitle,wantedArtist,item.optString("trackName",""),
                        item.optString("artistName",""));
                String image=item.optString("artworkUrl100","");
                image=image.replace("100x100bb","600x600bb").replace("100x100","600x600");
                if(score>bestScore && !image.isEmpty()) { bestScore=score; best=image; }
            }
            return bestScore>=3?best:null;
        } catch(Exception ignored) { return null; }
    }
    private String readArtworkSearch(String address) throws IOException {
        HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
        connection.setConnectTimeout(5000); connection.setReadTimeout(6500);
        connection.setRequestProperty("Accept","application/json");
        connection.setRequestProperty("User-Agent","LaunchDAP/0.0.2 Android");
        try(InputStream input=connection.getInputStream(); ByteArrayOutputStream output=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[4096]; int count;
            while((count=input.read(buffer))!=-1) {
                if(output.size()+count>1024*1024 || Thread.currentThread().isInterrupted())
                    throw new IOException("Busca de capa interrompida");
                output.write(buffer,0,count);
            }
            return new String(output.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
        } finally { connection.disconnect(); }
    }
    private String normalizeArtworkText(String value) {
        if(value==null) return "";
        String normalized=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
        return normalized;
    }
    private int artworkMatchScore(String wantedTitle,String wantedArtist,String title,String artist) {
        String foundTitle=normalizeArtworkText(title), foundArtist=normalizeArtworkText(artist);
        if(foundTitle.isEmpty()) return 0;
        int score=0;
        if(!wantedTitle.isEmpty() && foundTitle.equals(wantedTitle)) score+=4;
        else if(!wantedTitle.isEmpty() && (foundTitle.contains(wantedTitle)||wantedTitle.contains(foundTitle))) score+=2;
        if(!wantedArtist.isEmpty() && !foundArtist.isEmpty() && foundArtist.equals(wantedArtist)) score+=3;
        else if(!wantedArtist.isEmpty() && !foundArtist.isEmpty() &&
                (foundArtist.contains(wantedArtist)||wantedArtist.contains(foundArtist))) score+=1;
        return score;
    }
    private Bitmap decodeArtworkBytes(byte[] bytes) {
        if(bytes==null || bytes.length==0) return null;
        BitmapFactory.Options options=new BitmapFactory.Options(); options.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        if(options.outWidth<=0 || options.outHeight<=0) return null;
        options.inSampleSize=artworkSampleSize(options.outWidth,options.outHeight);
        options.inJustDecodeBounds=false; options.inPreferredConfig=Bitmap.Config.RGB_565;
        Bitmap decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        return fitArtwork(decoded);
    }
    private String deezerArtworkCacheName(String title,String artist) {
        String value=normalizeArtworkText(artist)+"|"+normalizeArtworkText(title);
        try {
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex=new StringBuilder(digest.length*2);
            for(byte part:digest) hex.append(String.format(Locale.ROOT,"%02x",part&0xff));
            return hex.toString()+".jpg";
        } catch(Exception ignored) { return Integer.toHexString(value.hashCode())+".jpg"; }
    }
    private File deezerArtworkCacheFile(String title,String artist) {
        return new File(new File(getFilesDir(),"deezer-artwork"),deezerArtworkCacheName(title,artist));
    }
    private Bitmap readCachedDeezerArtwork(String title,String artist) {
        try {
            File file=deezerArtworkCacheFile(title,artist);
            if(!file.isFile() || file.length()<=0 || file.length()>profile.encodedImageLimit) return null;
            BitmapFactory.Options options=new BitmapFactory.Options(); options.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(file.getAbsolutePath(),options);
            if(options.outWidth<=0 || options.outHeight<=0) return null;
            options.inSampleSize=artworkSampleSize(options.outWidth,options.outHeight);
            options.inJustDecodeBounds=false; options.inPreferredConfig=Bitmap.Config.RGB_565;
            return fitArtwork(BitmapFactory.decodeFile(file.getAbsolutePath(),options));
        } catch(Exception | OutOfMemoryError ignored) { return null; }
    }
    private void writeCachedDeezerArtwork(String title,String artist,byte[] bytes) {
        try {
            File file=deezerArtworkCacheFile(title,artist), directory=file.getParentFile();
            if(directory==null || (!directory.isDirectory() && !directory.mkdirs())) return;
            File temporary=new File(directory,file.getName()+".part");
            try(FileOutputStream output=new FileOutputStream(temporary)) { output.write(bytes); output.flush(); output.getFD().sync(); }
            if(file.exists()) file.delete();
            if(!temporary.renameTo(file)) { temporary.delete(); return; }
            File[] files=directory.listFiles();
            if(files!=null && files.length>120) {
                Arrays.sort(files,Comparator.comparingLong(File::lastModified));
                for(int i=0;i<files.length-120;i++) if(files[i].isFile()) files[i].delete();
            }
        } catch(Exception ignored) { }
    }
    private Bitmap fitArtwork(Bitmap source) {
        if(source==null || source.isRecycled()) return null;
        int w=source.getWidth(), h=source.getHeight();
        int edge=profile.lowMemory?profile.artworkEdge:
                "night".equals(homeStyle)?Math.max(1024,profile.artworkEdge):profile.artworkEdge;
        float scale=Math.min(1f,(float)edge/Math.max(w,h));
        Bitmap fitted=scale<1f ? Bitmap.createScaledBitmap(source,Math.max(1,Math.round(w*scale)),
                Math.max(1,Math.round(h*scale)),true) : source;
        if(Build.VERSION.SDK_INT>=26 && fitted.getConfig()==Bitmap.Config.HARDWARE) {
            Bitmap copy=fitted.copy(Bitmap.Config.ARGB_8888,false);
            if(fitted!=source) fitted.recycle();
            return copy;
        }
        return fitted;
    }
    private Bitmap readSessionArtwork(Uri uri) {
        try {
            byte[] bytes;
            if("https".equalsIgnoreCase(uri.getScheme())) {
                HttpURLConnection connection=(HttpURLConnection)new URL(uri.toString()).openConnection();
                connection.setConnectTimeout(5000); connection.setReadTimeout(5000);
                try(InputStream in=connection.getInputStream()) { bytes=readImageBytes(in); }
                finally { connection.disconnect(); }
            } else if("content".equalsIgnoreCase(uri.getScheme())) {
                try(InputStream in=getContentResolver().openInputStream(uri)) { bytes=readImageBytes(in); }
            } else return null;
            if(bytes==null) return null;
            BitmapFactory.Options opts=new BitmapFactory.Options(); opts.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            opts.inJustDecodeBounds=false; opts.inSampleSize=artworkSampleSize(opts.outWidth,opts.outHeight);
            return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
        } catch(Exception ignored) { return null; }
    }
    private int artworkSampleSize(int width,int height) {
        int edge=profile.lowMemory?profile.artworkEdge:
                "night".equals(homeStyle)?Math.max(1024,profile.artworkEdge):profile.artworkEdge;
        int sample=1;
        while(width/sample>edge || height/sample>edge) sample*=2;
        return sample;
    }
    private byte[] readImageBytes(InputStream in) throws IOException {
        if(in==null) return null;
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[16384]; int count;
        while((count=in.read(buffer))!=-1) {
            if(out.size()+count>profile.encodedImageLimit || Thread.currentThread().isInterrupted()) return null;
            out.write(buffer,0,count);
        }
        return out.toByteArray();
    }
    private void publishArtwork(long id,int generation,Bitmap bitmap) {
        handler.post(()->{
            if(artId!=id || artLoadGeneration!=generation || isDestroyed()) return;
            artwork=bitmap;
            if(retroDisc!=null) retroDisc.setArtwork(bitmap);
            if(background!=null) {
                background.setArtwork(bitmap);
                if(page.equals("player")) getWindow().setNavigationBarColor(Color.TRANSPARENT);
            }
            updatePlayerCardSurface();
            updateImmersiveColors();
            styleSpeedBadge();
            if(clockBadge!=null) clockBadge.setBackground(translucentAlbumPill(22));
            if(lyricsCard!=null) lyricsCard.setBackground("poster".equals(homeStyle)?
                    translucentAlbumPill(21):lyricAlbumPill(19));
            if(artworkScene!=null) {
                artworkScene.animate().cancel();
                artworkScene.setArtwork(bitmap);
                artworkScene.setAlpha(.88f);
                artworkScene.animate().alpha(1f).setDuration(160)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }
            if(cover!=null) {
                cover.animate().cancel();
                if(bitmap==null) cover.setImageDrawable(null);
                else {
                    cover.setScaleType("poster".equals(homeStyle)?ImageView.ScaleType.CENTER_CROP:ImageView.ScaleType.FIT_CENTER);
                    cover.setImageBitmap(bitmap);
                }
                cover.setAlpha(.9f);
                cover.animate().alpha(1f).setDuration(160)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }
            // A capa costuma chegar depois da primeira composição da tela. Recrie o tema
            // especial para recalcular contraste dos controles com a arte já disponível.
            if(page.equals("player") && "poster".equals(homeStyle)) render();
        });
    }

    private boolean hasMusicPermission() {
        return checkSelfPermission(Build.VERSION.SDK_INT>=33 ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED;
    }
    private void askPermission() {
        requestPermissions(new String[]{Build.VERSION.SDK_INT>=33 ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE},PERMISSION);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(code,permissions,grants);
        if(code==PERMISSION) {
            if(hasMusicPermission()) { observeMedia(); scan(); }
            else { Toast.makeText(this,"Permita acesso à música para abrir a biblioteca.",Toast.LENGTH_LONG).show(); render(); }
        }
    }
    private void scan() {
        if(scanning) { scanAgain=true; return; }
        scanning=true;
        final boolean access=hasMusicPermission();
        scanPermission=access;
        io.execute(()->{
            ArrayList<Track> found=new ArrayList<>();
            Uri base=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] columns={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.ALBUM_ID,MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.MIME_TYPE,MediaStore.Audio.Media.DISPLAY_NAME};
            if(access) try(Cursor c=getContentResolver().query(base,columns,MediaStore.Audio.Media.IS_MUSIC+" != 0",null,
                    MediaStore.Audio.Media.TITLE+" COLLATE NOCASE ASC")) {
                if(c!=null) while(c.moveToNext()) {
                    long id=c.getLong(0);
                    found.add(new Track(id,c.getLong(1),c.getLong(2),c.getString(3),c.getString(4),c.getString(5),
                            ContentUris.withAppendedId(base,id),Track.audioFormat(c.getString(6),c.getString(7))));
                }
            } catch(Exception ignored) { }
            HashSet<String> seen=new HashSet<>();
            File[] local=audioDirectory().listFiles();
            if(local!=null) for(File file:local) {
                if(!file.isFile()) continue;
                String path=file.getAbsolutePath();
                seen.add(path);
                ImportedTrack cached=importedCache.get(path);
                if(cached!=null && cached.modified==file.lastModified() && cached.length==file.length()) {
                    found.add(cached.track); continue;
                }
                MediaMetadataRetriever metadata=new MediaMetadataRetriever();
                try {
                    String name=file.getName();
                    int separator=name.indexOf('_');
                    long id=UUID.fromString(name.substring(0,separator)).getMostSignificantBits() | Long.MIN_VALUE;
                    String fallback=name.substring(separator+1);
                    metadata.setDataSource(file.getAbsolutePath());
                    String title=metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                    String artist=metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
                    String album=metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);
                    String length=metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                    long duration=0;
                    try { duration=Long.parseLong(length); } catch(Exception ignored) { }
                    Track track=new Track(id,0,duration,title==null?fallback:title,artist,album,Uri.fromFile(file),
                            Track.audioFormat(null,fallback));
                    importedCache.put(path,new ImportedTrack(file.lastModified(),file.length(),track));
                    found.add(track);
                } catch(Exception ignored) { }
                finally { try { metadata.release(); } catch(Exception ignored) { } }
            }
            importedCache.keySet().retainAll(seen);
            Collections.sort(found,(a,b)->a.title.compareToIgnoreCase(b.title));
            handler.post(()->{
                scanning=false;
                if(isDestroyed()) return;
                libraryLoaded=true; tracks.clear(); tracks.addAll(found);
                if(page.equals("player") || page.equals("library") || page.equals("mp3") || page.equals("favorites")) {
                    if(started) render(); else pendingRender=true;
                }
                if(scanAgain) { scanAgain=false; scan(); }
            });
        });
    }
    private static final class ImportedTrack {
        final long modified,length;
        final Track track;
        ImportedTrack(long modified,long length,Track track) {
            this.modified=modified; this.length=length; this.track=track;
        }
    }

    private File audioDirectory() {
        File dir=new File(getFilesDir(),"offline-audio");
        if(!dir.exists()) dir.mkdirs();
        return dir;
    }
    private void chooseAudio() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        try { startActivityForResult(intent,IMPORT_AUDIO); }
        catch(ActivityNotFoundException e) { Toast.makeText(this,"Seletor de arquivos indisponível.",Toast.LENGTH_LONG).show(); }
    }
    private String artworkKey(Track track) {
        if(track==null) return "";
        return (track.artist+"|"+track.title).trim().toLowerCase(Locale.ROOT);
    }
    private String manualArtworkPreferenceKey(String key) { return "manual."+Integer.toHexString(key.hashCode()); }
    private String manualArtworkUri(Track track) {
        String key=artworkKey(track);
        if(key.isEmpty()) return null;
        return getSharedPreferences("manual_artwork",MODE_PRIVATE)
                .getString(manualArtworkPreferenceKey(key),null);
    }
    private void chooseManualArtwork() {
        Track track=current(); String key=artworkKey(track);
        if(key.isEmpty()) {
            Toast.makeText(this,"Inicie uma música antes de escolher a capa.",Toast.LENGTH_SHORT).show(); return;
        }
        pendingArtworkKey=key;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try { startActivityForResult(intent,IMPORT_COVER); }
        catch(ActivityNotFoundException e) { pendingArtworkKey=""; Toast.makeText(this,"Seletor de imagens indisponível.",Toast.LENGTH_SHORT).show(); }
    }
    private void clearManualArtwork() {
        String key=artworkKey(current());
        if(key.isEmpty()) return;
        getSharedPreferences("manual_artwork",MODE_PRIVATE).edit().remove(manualArtworkPreferenceKey(key)).apply();
        artId=Long.MIN_VALUE; loadArtwork(current());
        Toast.makeText(this,"Capa manual removida.",Toast.LENGTH_SHORT).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==IMPORT_RETRO_WALLPAPER) {
            if(result!=RESULT_OK || data==null || data.getData()==null) return;
            saveRetroWallpaper(data.getData());
            return;
        }
        if(request==IMPORT_COVER) {
            String key=pendingArtworkKey; pendingArtworkKey="";
            if(result!=RESULT_OK || data==null || data.getData()==null || key.isEmpty()) return;
            Uri uri=data.getData();
            try {
                int flags=data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(uri,flags);
            } catch(SecurityException | IllegalArgumentException ignored) { }
            getSharedPreferences("manual_artwork",MODE_PRIVATE).edit()
                    .putString(manualArtworkPreferenceKey(key),uri.toString()).apply();
            artId=Long.MIN_VALUE; loadArtwork(current());
            Toast.makeText(this,"Capa personalizada salva para esta música.",Toast.LENGTH_SHORT).show();
            return;
        }
        if(request==IMPORT_APP_ICON) {
            ComponentName component=editingAppIcon; editingAppIcon=null;
            if(result!=RESULT_OK || data==null || data.getData()==null || component==null) return;
            Uri uri=data.getData();
            try {
                int flags=data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(uri,flags);
            } catch(SecurityException | IllegalArgumentException ignored) { }
            getSharedPreferences("drawer_apps",MODE_PRIVATE).edit()
                    .putString("icon:"+component.flattenToString(),uri.toString()).apply();
            appEntries=null; if(page.equals("apps")) render();
            Toast.makeText(this,"Ícone atualizado.",Toast.LENGTH_SHORT).show();
            return;
        }
        if(request==IMPORT_LRC) {
            if(result!=RESULT_OK || data==null || data.getData()==null) return;
            Uri uri=data.getData();
            String key=pendingLyricKey.isEmpty()?lyricKey(current()):pendingLyricKey;
            pendingLyricKey="";
            if(key.isEmpty()) return;
            try {
                int flags=data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                getContentResolver().takePersistableUriPermission(uri,flags & Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch(SecurityException | IllegalArgumentException ignored) { }
            getSharedPreferences("beta_lyrics",MODE_PRIVATE).edit().putString(lyricPrefKey(key),uri.toString()).apply();
            lyricTrackKey=""; lyricLines=Collections.emptyList(); lyricGeneration++;
            updateLyrics();
            Toast.makeText(this,"Letra LRC vinculada a esta faixa.",Toast.LENGTH_SHORT).show();
            return;
        }
        if(request!=IMPORT_AUDIO || result!=RESULT_OK || data==null) return;
        ArrayList<Uri> selected=new ArrayList<>();
        if(data.getClipData()!=null) {
            for(int i=0;i<data.getClipData().getItemCount();i++) selected.add(data.getClipData().getItemAt(i).getUri());
        } else if(data.getData()!=null) selected.add(data.getData());
        io.execute(()->{
            int imported=0;
            for(Uri uri:selected) {
                File destination=null;
                try {
                    String name="audio";
                    try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
                        if(c!=null && c.moveToFirst() && c.getString(0)!=null) name=c.getString(0);
                    }
                    name=name.replaceAll("[^\\p{L}\\p{N}._ -]","_");
                    destination=new File(audioDirectory(),UUID.randomUUID()+"_"+name);
                    try(InputStream in=getContentResolver().openInputStream(uri); OutputStream out=new FileOutputStream(destination)) {
                        if(in==null) throw new IOException("Arquivo indisponível");
                        byte[] buffer=new byte[65536]; int count;
                        while((count=in.read(buffer))!=-1) out.write(buffer,0,count);
                    }
                    imported++;
                } catch(Exception e) { if(destination!=null) destination.delete(); }
            }
            final int count=imported;
            handler.post(()->{
                if(isDestroyed()) return;
                Toast.makeText(this,count+" arquivo(s) importado(s).",Toast.LENGTH_LONG).show();
                scan();
            });
        });
    }
    private void openYouTubeLibrary() {
        try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://music.youtube.com/library"))); }
        catch(ActivityNotFoundException e) { Toast.makeText(this,"YouTube Music indisponível.",Toast.LENGTH_LONG).show(); }
    }

    private void renderSubpage() {
        LinearLayout layout=column();
        layout.setPadding(dp(20),dp(14),dp(20),dp(16));
        root.addView(layout,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout header=row();
        PlayerIcon back=icon("back",WHITE,24,"Voltar ao player",()->navigate("player"));
        back.setBackground(shape(PANEL,24)); add(header,back,46,46);
        horizontalGap(header,14);
        String heading=page.equals("library")?"Biblioteca":page.equals("mp3")?"Biblioteca MP3":page.equals("favorites")?"Favoritas":page.equals("queue")?"Fila de reprodução":
                page.equals("apps")?"Aplicativos":page.equals("youtube")?"YouTube Music":page.equals("music_search")?"Pesquisar":"Ajustes";
        TextView headingView=label(heading,24,WHITE,true);
        header.addView(headingView,new LinearLayout.LayoutParams(0,-2,1));
        add(layout,header,-1,48); gap(layout,16);
        if(page.equals("apps")) { showAppList(layout); return; }
        if(page.equals("music_search")) { fillMusicSearch(layout); return; }
        if(page.equals("library") || page.equals("mp3")) {
            LinearLayout sources=row();
            TextView offline=label("Importar áudio",15,WHITE,true);
            offline.setGravity(Gravity.CENTER); offline.setBackground(shape(PANEL,18));
            offline.setOnClickListener(v->chooseAudio());
            sources.addView(offline,new LinearLayout.LayoutParams(0,dp(44),1));
            horizontalGap(sources,8);
            TextView youtube=label("YouTube Music ↗",15,WHITE,true);
            youtube.setGravity(Gravity.CENTER); youtube.setBackground(shape(PANEL,18));
            youtube.setOnClickListener(v->openYouTubeLibrary());
            sources.addView(youtube,new LinearLayout.LayoutParams(0,dp(44),1));
            add(layout,sources,-1,44); gap(layout,10);
            if(!hasMusicPermission()) {
                TextView permission=label("Permitir acesso à música do aparelho",14,ACCENT,true);
                permission.setGravity(Gravity.CENTER_VERTICAL);
                permission.setOnClickListener(v->askPermission());
                add(layout,permission,-1,42); gap(layout,8);
            }
            EditText field=new EditText(this);
            field.setSingleLine(true); field.setTextColor(WHITE); field.setHintTextColor(MUTED);
            field.setHint("Buscar faixa, artista ou álbum");
            field.setTextSize(15); field.setBackground(shape(PANEL,18));
            field.setPadding(dp(14),0,dp(14),0); field.setText(search);
            add(layout,field,-1,48); gap(layout,12);
            field.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s,int st,int count,int after) { }
                public void onTextChanged(CharSequence s,int st,int before,int count) {
                    search=s.toString(); fillTracks();
                }
                public void afterTextChanged(Editable e) { }
            });
        }
        if (page.equals("library") || page.equals("mp3") || page.equals("favorites") || page.equals("queue")) {
            boolean library=!page.equals("queue");
            ListView list=new ListView(this);
            list.setDivider(null); list.setVerticalScrollBarEnabled(false);
            list.setCacheColorHint(0);
            TextView empty=label(page.equals("favorites")?"Nenhuma faixa local favorita.":library?"Nenhuma música encontrada. Atualize a biblioteca.":"Fila vazia. Escolha uma faixa na biblioteca.",16,MUTED,false);
            empty.setGravity(Gravity.CENTER); empty.setPadding(dp(16),dp(24),dp(16),dp(24));
            layout.addView(empty,new LinearLayout.LayoutParams(-1,0,1));
            layout.addView(list,new LinearLayout.LayoutParams(-1,0,1));
            list.setEmptyView(empty);
            trackAdapter=new TrackAdapter(library);
            list.setAdapter(trackAdapter);
            list.setOnItemClickListener((parent,view,position,id)->{
                if(service==null || trackAdapter==null) return;
                Track selected=trackAdapter.items.get(position);
                ArrayList<Track> source=page.equals("mp3")?new ArrayList<>(trackAdapter.items):library?new ArrayList<>(tracks):service.queueCopy();
                for(int i=0;i<source.size();i++) if(source.get(i).id==selected.id) {
                    playLocal(source,i); navigate("player"); break;
                }
            });
            if(library) {
                fillTracks();
            }
            if(page.equals("library") || page.equals("mp3")) {
                TextView refresh=label("Atualizar biblioteca",15,WHITE,true);
                refresh.setGravity(Gravity.CENTER); refresh.setBackground(shape(PANEL,18));
                refresh.setOnClickListener(v->scan()); add(layout,refresh,-1,46);
            } else if(!library) {
                trackAdapter.items.addAll(service==null?new ArrayList<>():service.queueCopy());
                trackAdapter.notifyDataSetChanged();
            }
            return;
        }
        ScrollView scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        layout.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        results=column(); scroll.addView(results);
        switch(page) {
            case "library":
                if(!hasMusicPermission()) {
                    message("Acesse suas músicas","Permita o acesso aos arquivos de áudio para montar a biblioteca.");
                    button("Permitir acesso",this::askPermission);
                } else fillTracks();
                break;
            case "queue":
                ArrayList<Track> queue=service==null?new ArrayList<>():service.queueCopy();
                if(queue.isEmpty()) message("Fila vazia","Escolha uma faixa na biblioteca para começar.");
                else for(int i=0;i<queue.size();i++) {
                    final int n=i;
                    trackRow(queue.get(i),i==service.queueIndex(),()->{
                        if(service!=null) service.playQueue(queue,n);
                        navigate("player");
                    });
                }
                break;
            case "apps": fillApps(); break;
            case "youtube": fillYouTube(); break;
            case "settings": fillSettings(); break;
        }
    }
    private void fillMusicSearch(LinearLayout layout) {
        ScrollView scroll=new ScrollView(this); scroll.setVerticalScrollBarEnabled(false);
        layout.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        results=column(); scroll.addView(results);
        message("Músicas e capas","Pesquise a biblioteca do aparelho e resultados públicos da internet.");
        EditText query=labelledSearchField("Nome da música ou artista",musicSearchQuery);
        add(results,query,-1,48); gap(results,8);
        button("Pesquisar no aparelho e na internet",()->{
            musicSearchQuery=query.getText().toString().trim();
            onlineMusicResults.clear(); startOnlineMusicSearch(musicSearchQuery); render();
        });
        if(!coverSearchTargetKey.isEmpty()) message("Capa da faixa atual","Toque em uma capa da internet ou do aparelho para aplicar nesta música.");
        String normalized=musicSearchQuery.toLowerCase(Locale.ROOT);
        TextView localHeading=label("No aparelho",17,WHITE,true); add(results,localHeading,-1,30); gap(results,5);
        int localCount=0;
        for(int i=0;i<tracks.size() && localCount<24;i++) {
            Track t=tracks.get(i);
            if(!normalized.isEmpty() && !(t.title+" "+t.artist+" "+t.album).toLowerCase(Locale.ROOT).contains(normalized)) continue;
            final int index=i; localCount++;
            LinearLayout item=row(); item.setPadding(dp(10),dp(6),dp(8),dp(6));
            item.setBackground(shape(PANEL,14));
            PlayerIcon note=new PlayerIcon(this,"music",ACCENT,20); add(item,note,38,38); horizontalGap(item,8);
            LinearLayout text=column();
            TextView title=label(t.title,14,WHITE,true); title.setSingleLine(true);
            TextView artist=label(t.artist,12,MUTED,false); artist.setSingleLine(true);
            add(text,title,-1,-2); add(text,artist,-1,-2);
            item.addView(text,new LinearLayout.LayoutParams(0,-2,1));
            TextView play=label(coverSearchTargetKey.isEmpty()?"Tocar":"Capa",12,WHITE,true);
            play.setGravity(Gravity.CENTER); play.setBackground(shape(0xff414146,12));
            add(item,play,50,34);
            item.setOnClickListener(v->{
                if(!coverSearchTargetKey.isEmpty()) applyLocalSearchCover(t);
                else { if(service!=null) playLocal(new ArrayList<>(tracks),index); navigate("player"); }
            });
            add(results,item,-1,54); gap(results,6);
        }
        if(localCount==0) {
            TextView none=label("Nenhuma correspondência local",13,MUTED,false); add(results,none,-1,26);
        }
        TextView onlineHeading=label("Na internet",17,WHITE,true); gap(results,10); add(results,onlineHeading,-1,30);
        if(onlineMusicSearchPending) {
            TextView loading=label("Pesquisando capas e informações…",13,MUTED,false); add(results,loading,-1,28);
        } else if(onlineMusicResults.isEmpty()) {
            TextView empty=label("Pesquise para ver opções online.",13,MUTED,false); add(results,empty,-1,28);
        } else {
            for(OnlineMusicResult result:onlineMusicResults) addOnlineMusicResult(result);
        }
    }
    private EditText labelledSearchField(String hint,String value) {
        EditText field=new EditText(this); field.setSingleLine(true); field.setTextColor(WHITE);
        field.setHintTextColor(MUTED); field.setHint(hint); field.setTextSize(15);
        field.setBackground(shape(PANEL,16)); field.setPadding(dp(13),0,dp(13),0); field.setText(value);
        return field;
    }
    private void startOnlineMusicSearch(String query) {
        if(query==null || query.trim().isEmpty()) { onlineMusicSearchPending=false; return; }
        final int generation=++onlineMusicSearchGeneration;
        onlineMusicSearchPending=true; onlineMusicResults.clear();
        if(page.equals("music_search")) render();
        io.execute(()->{
            ArrayList<OnlineMusicResult> found=searchOnlineMusic(query.trim());
            handler.post(()->{
                if(isDestroyed() || generation!=onlineMusicSearchGeneration) return;
                onlineMusicResults.clear(); onlineMusicResults.addAll(found); onlineMusicSearchPending=false;
                if(page.equals("music_search")) render();
            });
        });
    }
    private ArrayList<OnlineMusicResult> searchOnlineMusic(String query) {
        ArrayList<OnlineMusicResult> found=new ArrayList<>(); HashSet<String> seen=new HashSet<>();
        try {
            Uri uri=new Uri.Builder().scheme("https").authority("api.deezer.com").appendPath("search").appendPath("track")
                    .appendQueryParameter("q",query).appendQueryParameter("limit","8").build();
            JSONArray data=new JSONObject(readArtworkSearch(uri.toString())).optJSONArray("data");
            if(data!=null) for(int i=0;i<data.length() && found.size()<8;i++) {
                JSONObject item=data.optJSONObject(i); if(item==null) continue;
                JSONObject artist=item.optJSONObject("artist"), album=item.optJSONObject("album");
                String cover=album==null?"":album.optString("cover_xl","");
                if(cover.isEmpty() && album!=null) cover=album.optString("cover_big","");
                addOnlineCandidate(found,seen,item.optString("title","Faixa"),
                        artist==null?"":artist.optString("name",""),album==null?"":album.optString("title",""),cover,"Deezer");
            }
        } catch(Exception ignored) { }
        try {
            Uri uri=new Uri.Builder().scheme("https").authority("itunes.apple.com").appendPath("search")
                    .appendQueryParameter("term",query).appendQueryParameter("entity","song").appendQueryParameter("limit","8").build();
            JSONArray data=new JSONObject(readArtworkSearch(uri.toString())).optJSONArray("results");
            if(data!=null) for(int i=0;i<data.length() && found.size()<16;i++) {
                JSONObject item=data.optJSONObject(i); if(item==null) continue;
                String cover=item.optString("artworkUrl100","").replace("100x100bb","600x600bb").replace("100x100","600x600");
                addOnlineCandidate(found,seen,item.optString("trackName","Faixa"),item.optString("artistName",""),
                        item.optString("collectionName",""),cover,"Apple Music");
            }
        } catch(Exception ignored) { }
        return found;
    }
    private void addOnlineCandidate(ArrayList<OnlineMusicResult> out,HashSet<String> seen,
                                    String title,String artist,String album,String cover,String source) {
        if(cover==null || cover.isEmpty() || !seen.add(cover)) return;
        out.add(new OnlineMusicResult(title,artist,album,cover,source));
    }
    private void addOnlineMusicResult(OnlineMusicResult candidate) {
        LinearLayout item=row(); item.setPadding(dp(8),dp(6),dp(8),dp(6)); item.setBackground(shape(PANEL,14));
        ImageView art=new ImageView(this); art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(shape(0xff303035,10)); add(item,art,42,42); horizontalGap(item,8);
        art.setTag(candidate.imageUrl);
        io.execute(()->{
            Bitmap bitmap=readSessionArtwork(Uri.parse(candidate.imageUrl));
            handler.post(()->{ if(bitmap!=null && candidate.imageUrl.equals(art.getTag())) art.setImageBitmap(bitmap); });
        });
        LinearLayout labels=column();
        TextView title=label(candidate.title,13,WHITE,true); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView subtitle=label(candidate.artist+" · "+candidate.source,11,MUTED,false); subtitle.setSingleLine(true);
        add(labels,title,-1,-2); add(labels,subtitle,-1,-2); item.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        TextView apply=label("Usar",12,WHITE,true); apply.setGravity(Gravity.CENTER); apply.setBackground(shape(0xff414146,12));
        add(item,apply,48,34);
        item.setOnClickListener(v->applyOnlineSearchCover(candidate));
        add(results,item,-1,56); gap(results,6);
    }
    private void applyOnlineSearchCover(OnlineMusicResult result) {
        if(coverSearchTargetKey.isEmpty()) {
            Toast.makeText(this,"Abra a pesquisa segurando o nome da música para escolher uma capa.",Toast.LENGTH_LONG).show(); return;
        }
        getSharedPreferences("manual_artwork",MODE_PRIVATE).edit()
                .putString(manualArtworkPreferenceKey(coverSearchTargetKey),result.imageUrl).apply();
        Track active=current();
        if(artworkKey(active).equals(coverSearchTargetKey)) { artId=Long.MIN_VALUE; navigate("player"); }
        else navigate("player");
        Toast.makeText(this,"Capa online aplicada.",Toast.LENGTH_SHORT).show();
    }
    private void applyLocalSearchCover(Track selected) {
        if(coverSearchTargetKey.isEmpty() || selected.albumId<=0) {
            Toast.makeText(this,"Esta faixa não tem uma capa local disponível.",Toast.LENGTH_SHORT).show(); return;
        }
        Uri uri=ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"),selected.albumId);
        getSharedPreferences("manual_artwork",MODE_PRIVATE).edit()
                .putString(manualArtworkPreferenceKey(coverSearchTargetKey),uri.toString()).apply();
        Track active=current();
        if(artworkKey(active).equals(coverSearchTargetKey)) artId=Long.MIN_VALUE;
        navigate("player"); Toast.makeText(this,"Capa do aparelho aplicada.",Toast.LENGTH_SHORT).show();
    }
    private void message(String title,String detail) {
        if(results==null) return;
        TextView a=label(title,21,WHITE,true); add(results,a,-1,-2); gap(results,6);
        TextView b=label(detail,15,MUTED,false); add(results,b,-1,-2); gap(results,16);
    }
    private void button(String title,Runnable action) {
        TextView v=label(title,16,WHITE,true); v.setGravity(Gravity.CENTER_VERTICAL);
        v.setBackground(shape(PANEL,16)); v.setPadding(dp(16),0,dp(16),0);
        v.setOnClickListener(w->action.run()); add(results,v,-1,50); gap(results,8);
    }
    private void fillTracks() {
        if(trackAdapter!=null) {
            trackAdapter.items.clear();
            String q=search.trim().toLowerCase(Locale.ROOT);
            for(Track t:tracks) {
                if(page.equals("favorites") && !getSharedPreferences("favorites",MODE_PRIVATE).getBoolean(Long.toString(t.id),false)) continue;
                if(page.equals("mp3") && !"MP3".equals(t.format)) continue;
                if((t.title+" "+t.artist+" "+t.album).toLowerCase(Locale.ROOT).contains(q)) trackAdapter.items.add(t);
            }
            trackAdapter.notifyDataSetChanged();
            return;
        }
        if(results==null) return;
        results.removeAllViews();
        if(tracks.isEmpty()) {
            message(scanning?"Buscando músicas…":"Nenhuma música encontrada",
                    "Adicione arquivos de áudio ao celular e atualize a biblioteca.");
            button("Atualizar biblioteca",this::scan); return;
        }
        String query=search.trim().toLowerCase(Locale.ROOT);
        int count=0;
        for(int i=0;i<tracks.size();i++) {
            Track t=tracks.get(i);
            if(!(t.title+" "+t.artist+" "+t.album).toLowerCase(Locale.ROOT).contains(query)) continue;
            final int n=i; count++;
            trackRow(t,service!=null && service.current()!=null && service.current().id==t.id,()->{
                if(service!=null) playLocal(new ArrayList<>(tracks),n);
                navigate("player");
            });
        }
        if(count==0) message("Sem resultados","Tente outro nome.");
    }
    private final class TrackAdapter extends android.widget.BaseAdapter {
        final ArrayList<Track> items=new ArrayList<>();
        TrackAdapter(boolean library) { }
        public int getCount() { return items.size(); }
        public Object getItem(int position) { return items.get(position); }
        public long getItemId(int position) { return items.get(position).id; }
        public View getView(int position,View convert,ViewGroup parent) {
            TrackHolder holder;
            if(convert==null) {
                LinearLayout outer=column();
                outer.setPadding(0,0,0,dp(8));
                LinearLayout r=row(); r.setPadding(dp(12),0,dp(12),0);
                PlayerIcon note=new PlayerIcon(MainActivity.this,"music",ACCENT,22);
                note.setBackground(shape(0x44ffffff,12)); add(r,note,44,44);
                horizontalGap(r,12);
                LinearLayout text=column();
                TextView title=label("",16,WHITE,true), artist=label("",13,MUTED,false);
                title.setSingleLine(true); artist.setSingleLine(true);
                title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
                add(text,title,-1,-2); add(text,artist,-1,-2);
                r.addView(text,new LinearLayout.LayoutParams(0,-2,1));
                horizontalGap(r,8);
                TextView duration=label("",12,MUTED,false); r.addView(duration);
                add(outer,r,-1,60);
                holder=new TrackHolder(r,title,artist,duration); outer.setTag(holder); convert=outer;
            } else holder=(TrackHolder)convert.getTag();
            Track t=items.get(position);
            holder.title.setText(t.title); holder.artist.setText(t.artist); holder.duration.setText(time(t.duration));
            boolean active=service!=null && service.current()!=null && service.current().id==t.id;
            holder.row.setBackground(shape(active?0x55c8b8ff:PANEL,16));
            return convert;
        }
    }
    private static final class TrackHolder {
        final LinearLayout row;
        final TextView title,artist,duration;
        TrackHolder(LinearLayout r,TextView t,TextView a,TextView d) { row=r; title=t; artist=a; duration=d; }
    }
    private void trackRow(Track t,boolean active,Runnable action) {
        LinearLayout r=row(); r.setBackground(shape(active?0x55c8b8ff:PANEL,16));
        r.setPadding(dp(12),dp(8),dp(12),dp(8));
        PlayerIcon note=new PlayerIcon(this,"music",ACCENT,22);
        note.setBackground(shape(0x44ffffff,12)); add(r,note,44,44);
        horizontalGap(r,12);
        LinearLayout text=column();
        TextView a=label(t.title,16,WHITE,true); a.setSingleLine(true); a.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView b=label(t.artist,13,MUTED,false); b.setSingleLine(true); b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(text,a,-1,-2); add(text,b,-1,-2);
        r.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        horizontalGap(r,8); r.addView(label(time(t.duration),12,MUTED,false));
        r.setOnClickListener(v->action.run()); add(results,r,-1,62); gap(results,8);
    }
    private void fillApps() {
        for(AppEntry app:installedApps()) {
            LinearLayout r=row(); r.setBackground(shape(PANEL,16)); r.setPadding(dp(12),0,dp(12),0);
            ImageView image=new ImageView(this);
            bindAppIcon(image,app);
            add(r,image,38,38); horizontalGap(r,14);
            TextView name=label(app.label,16,WHITE,true); r.addView(name);
            r.setOnClickListener(v->launchApp(app));
            r.setOnLongClickListener(v->{showAppOptions(app);return true;});
            add(results,r,-1,56); gap(results,8);
        }
    }
    private static final class AppEntry {
        final ResolveInfo info;
        final ComponentName component;
        String label;
        AppEntry(ResolveInfo info,PackageManager packages) {
            this.info=info;
            component=new ComponentName(info.activityInfo.packageName,info.activityInfo.name);
            label=info.loadLabel(packages).toString();
        }
        AppEntry(ResolveInfo info,PackageManager packages,String labelOverride) {
            this(info,packages);
            if(labelOverride!=null && !labelOverride.trim().isEmpty()) label=labelOverride;
        }
    }
    private static final class OnlineMusicResult {
        final String title,artist,album,imageUrl,source;
        OnlineMusicResult(String title,String artist,String album,String imageUrl,String source) {
            this.title=title; this.artist=artist; this.album=album; this.imageUrl=imageUrl; this.source=source;
        }
    }
    private ArrayList<AppEntry> installedApps() {
        if(appEntries!=null) return appEntries;
        PackageManager pm=getPackageManager();
        Intent query=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        ArrayList<AppEntry> apps=new ArrayList<>();
        Set<String> hidden=getSharedPreferences("drawer_apps",MODE_PRIVATE).getStringSet("hidden",Collections.emptySet());
        for(ResolveInfo info:pm.queryIntentActivities(query,0)) {
            if(info.activityInfo==null) continue;
            ComponentName component=new ComponentName(info.activityInfo.packageName,info.activityInfo.name);
            if(hidden.contains(component.flattenToString())) continue;
            String label=getSharedPreferences("drawer_apps",MODE_PRIVATE).getString("label:"+component.flattenToString(),null);
            apps.add(new AppEntry(info,pm,label));
        }
        Collections.sort(apps,(a,b)->a.label.compareToIgnoreCase(b.label));
        appEntries=apps;
        return apps;
    }
    private void showAppList(LinearLayout layout) { showAppList(layout,false); }
    private void showAppList(LinearLayout layout,boolean searchable) {
        ArrayList<AppEntry> apps=installedApps(), visible=new ArrayList<>();
        visible.addAll(apps);
        EditText filter=null;
        if(searchable) {
            filter=new EditText(this); filter.setSingleLine(true); filter.setTextSize(15);
            filter.setTextColor(WHITE); filter.setHintTextColor(MUTED); filter.setHint("Buscar aplicativo");
            filter.setPadding(dp(14),0,dp(14),0); filter.setBackground(shape(systemThemeRaisedSurface(),16));
            filter.setText(appSearch); add(layout,filter,-1,46); gap(layout,8);
        }
        ListView list=new ListView(this);
        list.setDivider(null); list.setCacheColorHint(0);
        list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        BaseAdapter adapter=new BaseAdapter() {
            public int getCount() { return visible.size(); }
            public Object getItem(int p) { return visible.get(p); }
            public long getItemId(int p) { return p; }
            public View getView(int p,View convert,ViewGroup parent) {
                LinearLayout cell;
                if(convert==null) {
                    cell=row(); cell.setPadding(dp(12),dp(5),dp(12),dp(5));
                    ImageView icon=new ImageView(MainActivity.this);
                    add(cell,icon,40,40); horizontalGap(cell,14);
                    TextView title=label("",16,WHITE,true);
                    title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    cell.addView(title,new LinearLayout.LayoutParams(0,-2,1));
                    cell.setTag(new Object[]{icon,title});
                } else cell=(LinearLayout)convert;
                Object[] holder=(Object[])cell.getTag(); AppEntry app=visible.get(p);
                bindAppIcon((ImageView)holder[0],app);
                ((TextView)holder[1]).setText(app.label);
                return cell;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent,view,position,id)->launchApp(visible.get(position)));
        list.setOnItemLongClickListener((parent,view,position,id)->{showAppOptions(visible.get(position));return true;});
        layout.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        if(filter!=null) filter.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) { }
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                appSearch=s.toString(); String query=appSearch.trim().toLowerCase(Locale.ROOT);
                visible.clear();
                for(AppEntry app:apps) if(app.label.toLowerCase(Locale.ROOT).contains(query)) visible.add(app);
                adapter.notifyDataSetChanged(); list.setSelection(0);
            }
            public void afterTextChanged(Editable e) { }
        });
    }
    private void bindAppIcon(ImageView image,AppEntry app) {
        String key=app.component.flattenToString();
        String saved=getSharedPreferences("drawer_apps",MODE_PRIVATE).getString("icon:"+key,null);
        if(saved==null || saved.isEmpty()) { appIcons.bind(image,app.component,app.info); return; }
        image.setTag(app.component); image.setImageDrawable(null);
        Uri uri=Uri.parse(saved);
        int target=Math.max(dp(40),dp(48));
        io.execute(()->{
            Bitmap bitmap=null;
            try {
                BitmapFactory.Options bounds=new BitmapFactory.Options(); bounds.inJustDecodeBounds=true;
                try(InputStream in=getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in,null,bounds); }
                BitmapFactory.Options options=new BitmapFactory.Options();
                int sample=1;
                while(Math.max(bounds.outWidth,bounds.outHeight)/sample>target*2) sample*=2;
                options.inSampleSize=sample; options.inPreferredConfig=Bitmap.Config.RGB_565;
                try(InputStream in=getContentResolver().openInputStream(uri)) { bitmap=BitmapFactory.decodeStream(in,null,options); }
            } catch(Exception ignored) { }
            Bitmap result=bitmap;
            handler.post(()->{ if(result!=null && app.component.equals(image.getTag())) image.setImageBitmap(result); });
        });
    }
    private void launchApp(AppEntry app) {
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch(ActivityNotFoundException e) { Toast.makeText(this,"Aplicativo indisponível.",Toast.LENGTH_SHORT).show(); }
    }
    private void showAppOptions(AppEntry app) {
        LinearLayout card=column(); card.setPadding(dp(16),dp(14),dp(16),dp(12));
        card.setBackground(themeDialogSurface(22));
        LinearLayout heading=row();
        ImageView image=new ImageView(this); bindAppIcon(image,app); add(heading,image,40,40); horizontalGap(heading,12);
        LinearLayout names=column();
        TextView name=label(app.label,17,WHITE,true); name.setSingleLine(true);
        TextView packageName=label(app.component.getPackageName(),11,0xd9ffffff,false); packageName.setSingleLine(true);
        add(names,name,-1,-2); add(names,packageName,-1,-2); heading.addView(names,new LinearLayout.LayoutParams(0,-2,1));
        add(card,heading,-1,46); gap(card,8);
        AlertDialog dialog=new AlertDialog.Builder(this).setView(card).create();
        addAppAction(card,"Abrir",()->{dialog.dismiss();launchApp(app);});
        addAppAction(card,"Editar nome e ícone",()->{dialog.dismiss();editApp(app);});
        addAppAction(card,"Informações do aplicativo",()->{
            dialog.dismiss();
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+app.component.getPackageName()))); }
            catch(ActivityNotFoundException ignored) { }
        });
        addAppAction(card,"Desinstalar",()->{
            dialog.dismiss();
            try { startActivity(new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+app.component.getPackageName()))); }
            catch(ActivityNotFoundException ignored) { }
        });
        addAppAction(card,"Ocultar da gaveta",()->{dialog.dismiss();hideApp(app);});
        trackDialog(dialog); dialog.setCanceledOnTouchOutside(true); dialog.show();
        Window window=dialog.getWindow();
        if(window!=null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params=window.getAttributes();
            params.width=Math.min(getResources().getDisplayMetrics().widthPixels-dp(36),dp(390));
            params.height=WindowManager.LayoutParams.WRAP_CONTENT; params.gravity=Gravity.CENTER; params.dimAmount=.32f;
            window.setAttributes(params);
        }
    }
    private void addAppAction(LinearLayout card,String title,Runnable action) {
        TextView item=label(title,14,WHITE,true); item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(12),0,dp(12),0); item.setBackground(shape(systemThemeRaisedSurface(),12));
        item.setOnClickListener(v->action.run()); add(card,item,-1,42); gap(card,6);
    }
    private void editApp(AppEntry app) {
        String key=app.component.flattenToString();
        EditText input=new EditText(this); input.setSingleLine(true); input.setTextColor(WHITE); input.setHintTextColor(MUTED);
        input.setHint("Nome na gaveta");
        String saved=getSharedPreferences("drawer_apps",MODE_PRIVATE).getString("label:"+key,null);
        input.setText(saved==null?app.label:saved);
        LinearLayout content=column(); content.setPadding(dp(16),dp(10),dp(16),0);
        content.addView(input,new LinearLayout.LayoutParams(-1,dp(48)));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Editar aplicativo").setView(content)
                .setNeutralButton("Escolher ícone",(d,w)->chooseAppIcon(app.component))
                .setNegativeButton("Cancelar",null)
                .setPositiveButton("Salvar",(d,w)->{
                    String value=input.getText().toString().trim();
                    getSharedPreferences("drawer_apps",MODE_PRIVATE).edit()
                            .putString("label:"+key,value.isEmpty()?app.label:value).apply();
                    appEntries=null; if(page.equals("apps")) render();
                }).create();
        trackDialog(dialog); dialog.show();
    }
    private void chooseAppIcon(ComponentName component) {
        editingAppIcon=component;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try { startActivityForResult(intent,IMPORT_APP_ICON); }
        catch(ActivityNotFoundException e) { Toast.makeText(this,"Seletor de imagens indisponível.",Toast.LENGTH_SHORT).show(); }
    }
    private void hideApp(AppEntry app) {
        android.content.SharedPreferences prefs=getSharedPreferences("drawer_apps",MODE_PRIVATE);
        HashSet<String> hidden=new HashSet<>(prefs.getStringSet("hidden",Collections.emptySet()));
        hidden.add(app.component.flattenToString());
        prefs.edit().putStringSet("hidden",hidden).apply(); appEntries=null;
        if(page.equals("apps")) render();
    }
    private void showHiddenApps() {
        android.content.SharedPreferences prefs=getSharedPreferences("drawer_apps",MODE_PRIVATE);
        Set<String> hidden=prefs.getStringSet("hidden",Collections.emptySet());
        if(hidden.isEmpty()) { Toast.makeText(this,"Nenhum aplicativo oculto.",Toast.LENGTH_SHORT).show(); return; }
        ArrayList<String> components=new ArrayList<>(hidden); ArrayList<String> labels=new ArrayList<>();
        PackageManager pm=getPackageManager();
        for(String value:components) {
            ComponentName component=ComponentName.unflattenFromString(value);
            String label=component==null?value:component.getPackageName();
            if(component!=null) try { label=pm.getActivityInfo(component,0).loadLabel(pm).toString(); } catch(Exception ignored) { }
            labels.add(label+" · mostrar novamente");
        }
        new AlertDialog.Builder(this).setTitle("Aplicativos ocultos")
                .setItems(labels.toArray(new String[0]),(dialog,which)->{
                    HashSet<String> next=new HashSet<>(prefs.getStringSet("hidden",Collections.emptySet()));
                    next.remove(components.get(which)); prefs.edit().putStringSet("hidden",next).apply();
                    appEntries=null; Toast.makeText(this,"Aplicativo exibido na gaveta.",Toast.LENGTH_SHORT).show();
                    showHiddenApps();
                }).setNegativeButton("Fechar",null).show();
    }
    private void fillYouTube() {
        message("YouTube no DAP","Cole o link de um vídeo ou de uma playlist pública para reproduzir aqui.");
        EditText input=new EditText(this);
        input.setSingleLine(true); input.setTextColor(WHITE); input.setHintTextColor(MUTED);
        input.setHint("Link do YouTube"); input.setText(youtubeInput);
        input.setBackground(shape(PANEL,16)); input.setPadding(dp(12),0,dp(12),0);
        add(results,input,-1,48); gap(results,8);
        button("Abrir no player",()->{
            youtubeInput=input.getText().toString().trim();
            String embed=youTubeEmbed(youtubeInput);
            if(embed.isEmpty()) {
                input.setError("Informe um link válido do YouTube.");
                return;
            }
            youtubeEmbed=embed;
            ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(input.getWindowToken(),0);
            render();
        });
        if(!youtubeEmbed.isEmpty()) {
            youtubeView=new WebView(this);
            youtubeView.getSettings().setJavaScriptEnabled(true);
            youtubeView.getSettings().setDomStorageEnabled(true);
            youtubeView.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) {
                    if(!request.isForMainFrame()) return false;
                    String host=request.getUrl().getHost();
                    return host==null || !(host.equals("www.youtube.com") || host.equals("youtube.com"));
                }
                @Override public boolean shouldOverrideUrlLoading(WebView view,String url) {
                    String host=Uri.parse(url).getHost();
                    return host==null || !(host.equals("www.youtube.com") || host.equals("youtube.com"));
                }
            });
            add(results,youtubeView,-1,240); gap(results,10);
            HashMap<String,String> headers=new HashMap<>();
            headers.put("Referer","https://"+getPackageName());
            youtubeView.loadUrl(youtubeEmbed,headers);
            button("Fechar player",()->{ youtubeEmbed=""; render(); });
        }
        button("Abrir conta e biblioteca oficial ↗",this::openYouTubeLibrary);
        button("Mostrar players ativos",this::chooseSource);
        button("Acesso às sessões de mídia",this::requestMediaAccess);
        sources.refresh(true,service!=null && service.isPlaying());
        for(MediaController c:sources.list()) {
            if(!c.getPackageName().contains("youtube")) continue;
            message(MediaSources.title(c),MediaSources.artist(c));
            button("Mostrar no player",()->{
                if(service!=null && service.isPlaying()) service.pause();
                sources.select(c); navigate("player");
            });
        }
    }
    private String youTubeEmbed(String input) {
        try {
            String value=input.trim();
            if(!value.contains("://")) value="https://"+value;
            Uri uri=Uri.parse(value);
            String host=uri.getHost();
            if(host==null) return "";
            host=host.toLowerCase(Locale.ROOT);
            boolean shortLink=host.equals("youtu.be");
            if(!shortLink && !(host.equals("youtube.com") || host.equals("www.youtube.com") ||
                    host.equals("m.youtube.com") || host.equals("music.youtube.com"))) return "";
            String video=shortLink?uri.getLastPathSegment():uri.getQueryParameter("v");
            if(video==null && uri.getPath()!=null && (uri.getPath().startsWith("/shorts/") || uri.getPath().startsWith("/embed/")))
                video=uri.getLastPathSegment();
            String list=uri.getQueryParameter("list");
            boolean validVideo=video!=null && video.matches("[A-Za-z0-9_-]{11}");
            boolean validList=list!=null && list.matches("[A-Za-z0-9_-]{10,100}");
            if(validVideo) return "https://www.youtube.com/embed/"+video+(validList?"?list="+list:"");
            if(validList) return "https://www.youtube.com/embed?listType=playlist&list="+list;
        } catch(Exception ignored) { }
        return "";
    }
    private void disposeYouTube() {
        if(youtubeView==null) return;
        if(youtubeView.getParent() instanceof ViewGroup) ((ViewGroup)youtubeView.getParent()).removeView(youtubeView);
        youtubeView.stopLoading(); youtubeView.destroy(); youtubeView=null;
    }
    private void fillSettings() {
        message("LaunchDAP","Player local para transformar seu Android em um tocador dedicado.");
        button(isDefaultHome()?"DAP é a tela inicial":"Definir como tela inicial",this::requestHomeRole);
        button("Relógio e data",this::showClockSettings);
        button("Estilo da tela inicial",this::showHomeStyleSettings);
        button("Aplicativos instalados",()->navigate("apps"));
        button("Aplicativos ocultos",this::showHiddenApps);
        button("Atualizar biblioteca",()->{
            if(hasMusicPermission()) { scan(); Toast.makeText(this,"Atualizando biblioteca",Toast.LENGTH_SHORT).show(); }
            else askPermission();
        });
        button("Configurações do Android",()->{
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
            catch(ActivityNotFoundException ignored) { }
        });
    }
    private void showClockSettings() {
        String[] options={"Esquerda","Centralizado","Direita","Ocultar data e relógio"};
        String[] values={"left","center","right","hidden"};
        int selected=Arrays.asList(values).indexOf(clockPosition);
        new AlertDialog.Builder(this).setTitle("Posição do relógio e da data")
                .setSingleChoiceItems(options,Math.max(0,selected),(dialog,which)->{
                    clockPosition=values[which];
                    getSharedPreferences("display_preferences",MODE_PRIVATE).edit()
                            .putString("clock_position",clockPosition).apply();
                    dialog.dismiss(); render();
                }).setNegativeButton("Cancelar",null).show();
    }
    private void showHomeStyleSettings() {
        String[] names={"Tema padrão","Play especial","Play imersivo","Tema AMOLED","Play disco"};
        String[] styles={"album","poster","night","android","retro"};
        int selected=0;
        for(int i=0;i<styles.length;i++) if(styles[i].equals(homeStyle)) { selected=i; break; }
        LinearLayout panel=column(); panel.setPadding(dp(20),dp(18),dp(20),dp(12));
        panel.setBackground(shape(Color.BLACK,24));
        TextView heading=label("Tema de tela inicial",20,WHITE,true); add(panel,heading,-1,32); gap(panel,8);
        AlertDialog dialog=new AlertDialog.Builder(this).setView(panel).create();
        for(int i=0;i<names.length;i++) {
            final int index=i;
            TextView option=label((i==selected?"●  ":"○  ")+names[i],16,
                    i==selected?0xffd9bdff:WHITE,i==selected);
            option.setGravity(Gravity.CENTER_VERTICAL); option.setPadding(dp(12),0,dp(12),0);
            option.setBackground(shape(i==selected?0xff25212b:Color.BLACK,14));
            option.setOnClickListener(v->{
                String next=styles[index];
                if(!next.equals(homeStyle)) { artId=Long.MIN_VALUE; clearThemeArtworkTasks(); }
                homeStyle=next;
                getSharedPreferences("display_preferences",MODE_PRIVATE).edit().putString("home_style",homeStyle).apply();
                dialog.dismiss(); render();
            });
            add(panel,option,-1,48); gap(panel,5);
        }
        TextView cancel=label("Cancelar",14,0xffbdbdc2,true); cancel.setGravity(Gravity.CENTER);
        cancel.setOnClickListener(v->dialog.dismiss()); add(panel,cancel,-1,42);
        trackDialog(dialog); dialog.setCanceledOnTouchOutside(true); dialog.show();
        if(dialog.getWindow()!=null) dialog.getWindow().setBackgroundDrawable(shape(Color.BLACK,24));
    }

    private static final class FrostedDrawerDrawable extends android.graphics.drawable.Drawable {
        private final Bitmap snapshot;
        private final float radius, strokeWidth;
        private final Paint image=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG|Paint.DITHER_FLAG);
        private final Paint tint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border=new Paint(Paint.ANTI_ALIAS_FLAG);
        FrostedDrawerDrawable(Bitmap snapshot,float radius,float strokeWidth) {
            this.snapshot=snapshot; this.radius=radius; this.strokeWidth=strokeWidth;
            tint.setColor(0xd91a1a1e);
            border.setStyle(Paint.Style.STROKE); border.setStrokeWidth(strokeWidth); border.setColor(0x38ffffff);
        }
        @Override public void draw(Canvas canvas) {
            Rect bounds=getBounds();
            RectF rect=new RectF(bounds);
            canvas.save();
            Path clip=new Path(); clip.addRoundRect(rect,radius,radius,Path.Direction.CW);
            canvas.clipPath(clip);
            canvas.drawBitmap(snapshot,null,rect,image);
            canvas.drawRoundRect(rect,radius,radius,tint);
            float inset=strokeWidth*.5f;
            rect.inset(inset,inset);
            canvas.drawRoundRect(rect,radius,radius,border);
            canvas.restore();
        }
        @Override public void setAlpha(int alpha) { tint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { image.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static final class DiscDrawable extends android.graphics.drawable.Drawable {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            Rect r=getBounds(); float x=r.exactCenterX(), y=r.exactCenterY(), radius=Math.min(r.width(),r.height())*.43f;
            p.setShader(new LinearGradient(r.left,r.top,r.right,r.bottom,0xff8271a0,0xff352c50,Shader.TileMode.CLAMP));
            c.drawRect(r,p); p.setShader(null);
            p.setShader(new RadialGradient(x-radius*.25f,y-radius*.35f,radius*1.5f,
                    0xff65567f,0xff211a32,Shader.TileMode.CLAMP));
            c.drawCircle(x,y,radius,p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1,radius*.006f)); p.setColor(0x557e6e9f);
            for(int i=3;i<20;i++) c.drawCircle(x,y,radius*i/20,p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xffb5a0e5); c.drawCircle(x,y,radius*.24f,p);
            p.setColor(0xff362b50); c.drawCircle(x,y,radius*.055f,p);
        }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }
}
