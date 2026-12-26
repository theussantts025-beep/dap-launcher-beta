package br.daplauncher;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

final class MediaSources {
    private final MediaSessionManager manager;
    private final ComponentName listener;
    private final String ownPackage;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ArrayList<MediaController> controllers=new ArrayList<>();
    private final HashMap<MediaSession.Token,Watch> watches=new HashMap<>();
    private MediaController selected;
    private Runnable changeListener;
    private MediaSession.Token preferred;
    private long lastRefresh, manualUntil, localUntil;
    private boolean access, registered, localPlaying, running;
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions=active->{
        if(running) { install(active); lastRefresh=SystemClock.elapsedRealtime(); }
    };

    MediaSources(Context context) {
        manager=(MediaSessionManager)context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        listener=new ComponentName(context,MediaAccessService.class);
        ownPackage=context.getPackageName();
    }
    void start(boolean localPlaying) { running=true; refresh(true,localPlaying); }
    void setChangeListener(Runnable listener) { changeListener=listener; }
    void stop() {
        running=false;
        if(registered) {
            try { manager.removeOnActiveSessionsChangedListener(sessions); } catch(RuntimeException ignored) { }
            registered=false;
        }
        for(Watch w:watches.values()) w.controller.unregisterCallback(w);
        watches.clear(); controllers.clear(); selected=null; access=false;
    }
    void refresh(boolean force,boolean localPlaying) {
        this.localPlaying=localPlaying;
        long now=SystemClock.elapsedRealtime();
        // Active-session callbacks handle changes. Poll less often as a fallback for permission changes.
        if(force || now-lastRefresh>=(registered?30000:10000)) {
            lastRefresh=now;
            try {
                List<MediaController> active=manager.getActiveSessions(listener);
                if(!registered && running) {
                    manager.addOnActiveSessionsChangedListener(sessions,listener,main);
                    registered=true;
                }
                access=true; install(active);
            } catch(SecurityException | IllegalStateException e) {
                access=false; clearControllers();
                if(registered) {
                    try { manager.removeOnActiveSessionsChangedListener(sessions); } catch(RuntimeException ignored) { }
                    registered=false;
                }
            }
        }
        choose();
    }
    private void clearControllers() {
        for(Watch w:watches.values()) w.controller.unregisterCallback(w);
        watches.clear(); controllers.clear(); selected=null;
    }
    private void install(List<MediaController> active) {
        ArrayList<MediaController> next=new ArrayList<>();
        HashSet<MediaSession.Token> seen=new HashSet<>();
        if(active!=null) for(MediaController c:active) {
            if(ownPackage.equals(c.getPackageName())) continue;
            MediaSession.Token token=c.getSessionToken();
            if(!seen.add(token)) continue;
            Watch w=watches.get(token);
            if(w==null) {
                w=new Watch(c); watches.put(token,w); c.registerCallback(w,main);
            }
            next.add(w.controller);
        }
        for(MediaSession.Token token:new ArrayList<>(watches.keySet())) if(!seen.contains(token)) {
            Watch w=watches.remove(token); w.controller.unregisterCallback(w);
        }
        controllers.clear(); controllers.addAll(next); choose(); notifyChanged();
    }
    private final class Watch extends MediaController.Callback {
        final MediaController controller;
        int version;
        Watch(MediaController c) { controller=c; }
        @Override public void onMetadataChanged(MediaMetadata metadata) { version++; notifyChanged(); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { choose(); notifyChanged(); }
        @Override public void onSessionDestroyed() { main.post(()->refresh(true,localPlaying)); }
    }
    private void choose() {
        long now=SystemClock.elapsedRealtime();
        if(now<localUntil) { selected=null; return; }
        MediaController wanted=null, playing=null, old=null;
        for(MediaController c:controllers) {
            if(c.getSessionToken().equals(preferred)) wanted=c;
            if(playing==null && playing(c)) playing=c;
            if(selected!=null && c.getSessionToken().equals(selected.getSessionToken())) old=c;
        }
        if(wanted!=null && (playing(wanted) || now<manualUntil)) selected=wanted;
        else if(playing!=null) selected=playing;
        else if(localPlaying) selected=null;
        else if(wanted!=null) selected=wanted;
        else selected=old;
    }
    private void notifyChanged() { if(changeListener!=null) changeListener.run(); }
    boolean hasAccess() { return access; }
    int revision() {
        if(selected==null) return 0;
        Watch w=watches.get(selected.getSessionToken());
        return 31*selected.getSessionToken().hashCode()+(w==null?0:w.version);
    }
    ArrayList<MediaController> list() { return new ArrayList<>(controllers); }
    ArrayList<MediaController> playingList() {
        ArrayList<MediaController> list=new ArrayList<>();
        for(MediaController c:controllers) if(playing(c)) list.add(c);
        return list;
    }
    MediaController current() { return selected; }
    void select(MediaController c) {
        selected=c; preferred=c==null?null:c.getSessionToken();
        manualUntil=SystemClock.elapsedRealtime()+10000;
        localUntil=c==null?SystemClock.elapsedRealtime()+2000:0;
    }
    static boolean playing(MediaController c) {
        PlaybackState s=c==null?null:c.getPlaybackState();
        return s!=null && (s.getState()==PlaybackState.STATE_PLAYING || s.getState()==PlaybackState.STATE_BUFFERING);
    }
    static String title(MediaController c) {
        MediaMetadata m=c==null?null:c.getMetadata();
        CharSequence s=m==null?null:m.getDescription().getTitle();
        return s==null?"Música desconhecida":s.toString();
    }
    static String artist(MediaController c) {
        MediaMetadata m=c==null?null:c.getMetadata();
        CharSequence s=m==null?null:m.getDescription().getSubtitle();
        return s==null?(c==null?"":c.getPackageName()):s.toString();
    }
    static long duration(MediaController c) {
        MediaMetadata m=c==null?null:c.getMetadata();
        return m==null?0:Math.max(0,m.getLong(MediaMetadata.METADATA_KEY_DURATION));
    }
    static long position(MediaController c) {
        PlaybackState s=c==null?null:c.getPlaybackState();
        if(s==null || s.getPosition()<0) return 0;
        long position=s.getPosition();
        if(s.getState()==PlaybackState.STATE_PLAYING && s.getLastPositionUpdateTime()>0)
            position+=(long)((SystemClock.elapsedRealtime()-s.getLastPositionUpdateTime())*s.getPlaybackSpeed());
        long duration=duration(c);
        return Math.max(0,duration>0?Math.min(position,duration):position);
    }
    static Bitmap artwork(MediaController c) {
        MediaMetadata m=c==null?null:c.getMetadata();
        if(m==null) return null;
        Bitmap art=m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if(art==null) art=m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if(art==null) art=m.getDescription().getIconBitmap();
        return art;
    }
    static Uri artworkUri(MediaController c) {
        MediaMetadata m=c==null?null:c.getMetadata();
        return m==null?null:m.getDescription().getIconUri();
    }
    static String key(MediaController c) {
        return c==null?"":c.getPackageName()+"|"+title(c)+"|"+artist(c);
    }
}
