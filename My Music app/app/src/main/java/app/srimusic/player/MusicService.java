package app.srimusic.player;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.media.*;
import android.media.audiofx.Equalizer;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.widget.Toast;
import java.util.*;
import java.util.concurrent.*;
import static android.media.session.PlaybackState.*;

public final class MusicService extends Service {
    static final int UI=1, LIBRARY=2, METADATA=3, PICTURES=4;
    interface Listener { void changed(int kind); }
    Listener listener;
    final class LocalBinder extends Binder { MusicService get(){ return MusicService.this; } }
    @Override public IBinder onBind(Intent i){ return new LocalBinder(); }
    final Handler main=new Handler(Looper.getMainLooper());
    final ExecutorService indexing=Executors.newSingleThreadExecutor(), images=Executors.newSingleThreadExecutor();
    final Queue<Track> queue=new Queue<>();
    Library lib=new Library();
    SharedPreferences settings;
    Bitmap cover;
    PulseMeter meter;
    private MediaPicture mediaPicture;
    private Bitmap mediaFrame;
    private final Runnable frames=new Runnable(){
        public void run(){
            if(closed || !foreground || !playing() || !settings.getBoolean("mediaFrames",false))return;
            if(getSystemService(PowerManager.class).isInteractive())publish();
            else main.postDelayed(this,3500);
        }
    };
    void visualsChanged(){
        if(mediaPicture!=null)mediaPicture.reset();
        if(!settings.getBoolean("reactive",false) && meter!=null)meter.clear();
        publish();
    }
    private MediaPlayer player;
    private MediaSession session;
    private Equalizer eq;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private final AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private boolean ready, requested, resumeOnFocus, hasFocus, foreground, started, closed;
    private volatile int generation;
    private int failures, pending;
    boolean scanning, sleepAtEnd;
    long sleepUntil;
    int volume, loopA=-1, loopB=-1;
    float speed;
    String mode;
    private Track artTrack;
    private final BroadcastReceiver unplugged=new BroadcastReceiver(){
        @Override public void onReceive(Context c, Intent i){ if(playing()) pause(); }
    };
    private final Runnable expire=()->{ if(!requested) endSession(); };
    private final Runnable sleepTick=new Runnable(){
        public void run(){
            if(sleepUntil==0) return;
            long left=sleepUntil-SystemClock.elapsedRealtime();
            if(left<=0){ sleepUntil=0; pause(); }
            else main.postDelayed(this,Math.min(left,15000));
        }
    };
    private final Runnable monitor=new Runnable(){
        public void run() {
            if(!playing()) return;
            if(loopB>loopA && loopA>=0 && position()>=loopB) seek(loopA);
            main.postDelayed(this,loopB>=0 ? 60 : 600);
        }
    };
    private final Runnable checkpoint=new Runnable(){
        public void run(){
            if(!playing()) return;
            savePosition(); main.postDelayed(this,10000);
        }
    };

    @Override public void onCreate(){
        super.onCreate();
        settings=getSharedPreferences("settings",MODE_PRIVATE);
        meter=new PulseMeter(this);mediaPicture=new MediaPicture(this);
        images.execute(()->{
            Pictures.load(this);
            main.post(()->{if(!closed){visualsChanged(); notifyUI(PICTURES);}});
        });
        volume=settings.getInt("volume",85);
        speed=settings.getFloat("speed",1);
        mode=settings.getString("mode","Flat");
        queue.shuffled=settings.getBoolean("shuffle",false);
        queue.repeat=settings.getInt("repeat",0);
        audio=getSystemService(AudioManager.class);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs)
            .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(change->{
                if(change==AudioManager.AUDIOFOCUS_GAIN){
                    if(resumeOnFocus){ resumeOnFocus=false; hasFocus=true; play(); }
                } else if(change==AudioManager.AUDIOFOCUS_LOSS) {
                    pause();
                } else if(requested) { pauseInternal(true); }
            },main).build();
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if(Build.VERSION.SDK_INT>=33) registerReceiver(unplugged,filter,RECEIVER_NOT_EXPORTED);
        else registerReceiver(unplugged,filter);
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("music","Playback",NotificationManager.IMPORTANCE_LOW));
        session=new MediaSession(this,getString(R.string.app_name));
        session.setSessionActivity(openPlayer());
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){ play(); }
            @Override public void onPause(){ pause(); }
            @Override public void onStop(){ pause(); endSession(); }
            @Override public void onSkipToNext(){ step(1); }
            @Override public void onSkipToPrevious(){ step(-1); }
            @Override public void onSeekTo(long ms){ seek((int)ms); }
            @Override public void onFastForward(){ seek(position()+10000); }
            @Override public void onRewind(){ seek(position()-10000); }
        });
        String tree=settings.getString("tree","");
        if(!tree.isEmpty()) scan(Uri.parse(tree));
    }
    @Override public int onStartCommand(Intent i,int flags,int id) {
        String action=i==null?null:i.getAction();
        if("play".equals(action)) play();
        if("pause".equals(action)) pause();
        if("next".equals(action)) step(1);
        if("prev".equals(action)) step(-1);
        if("stop".equals(action)){ pause(); endSession(); }
        if(!started) stopSelf(id);
        return START_NOT_STICKY;
    }
    private void notifyUI(int kind){ if(listener!=null) listener.changed(kind); }
    void message(String s){ Toast.makeText(this,s,Toast.LENGTH_SHORT).show(); }
    Track current(){ return queue.current(); }
    boolean playing(){ return ready && requested; }
    boolean active(){ return requested; }
    int position(){
        if(ready && player!=null) try { return Math.max(0,player.getCurrentPosition()); } catch(RuntimeException ignored){}
        return pending;
    }
    void savePosition(){
        if(lib.prefs!=null && current()!=null) lib.prefs.edit().putString("last",current().id)
            .putInt("position",position()).apply();
    }
    private void releaseGrant(Uri tree) {
        if(tree!=null) try { getContentResolver().releasePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch(RuntimeException ignored){}
    }
    void scan(Uri tree){
        if(tree==null) return;
        final int token=++generation;
        scanning=true; notifyUI(UI);
        indexing.execute(()->{
            try {
                Library next=Library.scan(this,tree);
                main.post(()->{
                    if(closed || token!=generation) return;
                    String previous=settings.getString("tree","");
                    savePosition();
                    pause(); dispose(); endSession(); setTimer(0); clearLoop();
                    if(!previous.isEmpty() && !previous.equals(tree.toString())) releaseGrant(Uri.parse(previous));
                    settings.edit().putString("tree",tree.toString()).apply();
                    lib=next; lib.loadLists();
                    Track restored=lib.byId.get(lib.prefs.getString("last",""));
                    queue.set(lib.tracks,restored);
                    pending=restored==null?0:lib.prefs.getInt("position",0);
                    cover=null; artTrack=null; getCover();
                    scanning=false; notifyUI(LIBRARY);
                    indexing.execute(()->index(next,token));
                });
            } catch(Exception ex) {
                main.post(()->{
                    if(token!=generation || closed) return;
                    scanning=false;
                    if(!tree.toString().equals(settings.getString("tree",""))) releaseGrant(tree);
                    message("Couldn’t read that folder. Choose a local music folder again.");
                    notifyUI(UI);
                });
            }
        });
    }
    private void index(Library source,int token) {
        long last=0;
        for(Track t:source.tracks){
            if(token!=generation || Thread.currentThread().isInterrupted()) return;
            Track.Tags info=t.inspect(this);
            boolean refresh=SystemClock.elapsedRealtime()-last>650;
            if(refresh) last=SystemClock.elapsedRealtime();
            main.post(()->{
                if(token!=generation || closed) return;
                if(info!=null) {info.apply(t); source.labels(t);}
                if(current()==t) publish();
                if(refresh || current()==t) notifyUI(METADATA);
            });
        }
        main.post(()->{ if(token==generation && !closed) notifyUI(METADATA); });
    }
    private void getCover(){
        Track t=current();
        if(artTrack==t) return;
        cover=null; mediaFrame=null; artTrack=t; mediaPicture.reset();
        if(t==null) return;
        images.execute(()->{
            Bitmap result=t.artwork(this);
            main.post(()->{
                if(closed || t!=current()) return;
                cover=result; publish(); notifyUI(METADATA);
            });
        });
    }
    void select(Collection<Track> tracks,Track t){
        if(t==null || !tracks.contains(t)) return;
        queue.set(tracks,t); changedTrack();
    }
    void jump(int index){
        if(index>=0 && index<queue.order.size()){ queue.index=index; changedTrack(); }
    }
    void step(int direction){
        if(queue.advance(direction,false)) changedTrack();
    }
    void shuffle(){
        queue.shuffle(!queue.shuffled);
        settings.edit().putBoolean("shuffle",queue.shuffled).apply();
        notifyUI(UI);
    }
    void repeat(){
        queue.repeat=(queue.repeat+1)%3;
        settings.edit().putInt("repeat",queue.repeat).apply(); notifyUI(UI);
    }
    private void changedTrack(){
        pending=0; clearLoop(); dispose(); getCover(); play();
    }
    void toggle(){ if(requested) pause(); else play(); }
    void play(){
        if(current()==null) return;
        main.removeCallbacks(expire); resumeOnFocus=false;
        requested=true;
        try {
            if(!started){
                startService(new Intent(this,MusicService.class));
                started=true;
            }
            if(!foreground){
                startForeground(11,notification());
                foreground=true;
            }
            if(!hasFocus) hasFocus=audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if(!hasFocus){ pause(); message("Audio is busy. Try Play again."); return; }
            session.setActive(true);
        } catch(RuntimeException e){
            requested=false; endSession(); message("Open Sri music to start playback."); notifyUI(UI); return;
        }
        if(ready){ startAudio(); return; }
        if(player!=null){ publish(); notifyUI(UI); return; }
        MediaPlayer p=player=new MediaPlayer();
        p.setOnPreparedListener(mp->{
            if(player!=mp) return;
            ready=true;
            current().duration=mp.getDuration();
            if(pending>0 && pending<current().duration-250) mp.seekTo(pending,MediaPlayer.SEEK_CLOSEST);
            pending=0;
            if(requested) startAudio();
            else { publish(); notifyUI(UI); }
        });
        p.setOnCompletionListener(mp->{
            if(mp!=player || !requested) return;
            if(sleepAtEnd){ setTimer(0); finishTrack(); }
            else if(loopB>loopA && loopA>=0){ seek(loopA); mp.start(); }
            else if(queue.advance(1,true)) changedTrack();
            else finishTrack();
        });
        p.setOnErrorListener((mp,what,extra)->{ if(mp==player) failed(mp); return true; });
        try {
            p.setAudioAttributes(attrs);
            p.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            p.setDataSource(this,current().uri);
            p.prepareAsync();
            publish(); notifyUI(UI);
        } catch(Exception e){ failed(p); }
    }
    private void startAudio(){
        try {
            if(eq==null) try { eq=new Equalizer(0,player.getAudioSessionId()); applyEQ(); }
            catch(RuntimeException e) { dropEQ(); }
            setGain();
            player.start();
            applySpeed();
            failures=0;
            lib.remember(current());
            savePosition();
            main.removeCallbacks(monitor); main.post(monitor);
            main.removeCallbacks(checkpoint); main.postDelayed(checkpoint,10000);
            publish(); notifyUI(UI);
        } catch(RuntimeException e){ failed(player); }
    }
    private void finishTrack(){
        pause(); dispose(); pending=0; clearLoop(); savePosition(); publish(); notifyUI(UI);
    }
    private void failed(MediaPlayer p){
        if(player!=p) return;
        String file=current().file;
        boolean skip=requested && ++failures<queue.order.size() && queue.index+1<queue.order.size();
        dispose(); pending=0;
        if(failures<=1 || !skip) message("Can’t play "+file);
        if(skip) {
            final Track failed=current();
            main.post(()->{ if(!closed && requested && current()==failed && player==null) step(1); });
        } else { failures=0; pause(); }
    }
    void pause(){ pauseInternal(false); }
    private void pauseInternal(boolean temporary){
        resumeOnFocus=temporary;
        requested=false;
        if(ready) try { player.pause(); } catch(RuntimeException ignored){}
        if(!temporary && hasFocus) { hasFocus=false; audio.abandonAudioFocusRequest(focus); }
        savePosition(); publish(); notifyUI(UI);
        main.removeCallbacks(expire);
        if(started) main.postDelayed(expire, 5*60*1000L);
    }
    void seek(int ms){
        if(current()==null) return;
        int duration=current().duration;
        int value=Math.max(0,Math.min(duration>0 ? duration-1 : Integer.MAX_VALUE,ms));
        if(ready) player.seekTo(value,MediaPlayer.SEEK_CLOSEST);
        else pending=value;
        publish(); notifyUI(UI);
    }
    void setVolume(int percent) {
        volume=Math.max(0,Math.min(100,percent));
        settings.edit().putInt("volume",volume).apply(); setGain();
    }
    private void setGain(){
        if(ready) player.setVolume(volume/100f,volume/100f);
    }
    void setSpeed(float value){
        speed=value;
        settings.edit().putFloat("speed",speed).apply();
        if(playing()) applySpeed();
        publish(); notifyUI(UI);
    }
    private void applySpeed(){
        try { player.setPlaybackParams(new PlaybackParams().setPitch(1).setSpeed(speed)); }
        catch(RuntimeException ex){
            speed=1; settings.edit().putFloat("speed",1).apply();
            message("This audio output doesn’t support that speed.");
        }
    }
    void clearLoop(){ loopA=-1; loopB=-1; }
    void setTimer(int minutes){
        main.removeCallbacks(sleepTick);
        sleepAtEnd=minutes<0;
        sleepUntil=minutes>0 ? SystemClock.elapsedRealtime()+minutes*60000L:0;
        if(sleepUntil!=0) main.post(sleepTick);
        if(sleepAtEnd) clearLoop();
    }
    int bands(){ try { return eq==null?0:eq.getNumberOfBands(); } catch(RuntimeException e){ return 0; } }
    int hz(int band){ return eq.getCenterFreq((short)band)/1000; }
    int low(){ return eq.getBandLevelRange()[0]; }
    int high(){ return eq.getBandLevelRange()[1]; }
    int level(int band){ return eq.getBandLevel((short)band); }
    void sound(String name){
        mode=name;
        settings.edit().putString("mode",mode).apply();
        if(eq!=null) try { applyEQ(); } catch(RuntimeException e){ dropEQ(); message("Equalizer unavailable on this output."); }
        notifyUI(UI);
    }
    void adjust(int hz,int value){
        settings.edit().putInt("band-"+hz,value).apply();
        if(eq==null) return;
        try {
            mode="Custom";
            settings.edit().putString("mode",mode).apply();
            short i=eq.getBand(hz*1000);
            eq.setEnabled(true); eq.setBandLevel(i,(short)value);
        } catch(RuntimeException e){ message("Equalizer unavailable."); }
    }
    private void applyEQ(){
        eq.setEnabled(!mode.equals("Flat"));
        for(int i=0;i<bands();i++){
            int hz=hz(i), v=0;
            switch(mode){
                case "Bass": v=hz<160?550:hz<500?220:hz>5000?80:-80; break;
                case "Vocals": v=hz<250?-250:hz<4500?370:60; break;
                case "Bright": v=hz>=4000?480:hz>=1000?180:-120; break;
                case "Rock": v=hz<200?400:hz<900?-140:hz>5000?360:160; break;
                case "Custom": v=settings.getInt("band-"+hz,0); break;
            }
            eq.setBandLevel((short)i,(short)Math.max(low(),Math.min(high(),v)));
        }
    }
    private void dropEQ(){ if(eq!=null){ eq.release(); eq=null; } }
    private void dispose(){
        main.removeCallbacks(monitor); main.removeCallbacks(checkpoint); main.removeCallbacks(frames); meter.clear();
        dropEQ(); ready=false;
        if(player!=null){ player.release(); player=null; }
    }
    private PendingIntent openPlayer(){
        return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification.Action button(int icon,String action){
        PendingIntent pi=PendingIntent.getService(this,0,new Intent(this,MusicService.class).setAction(action),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,icon),action,pi).build();
    }
    private Notification notification(){
        Track t=current();
        return new Notification.Builder(this,"music").setSmallIcon(R.drawable.ic_audio_lines)
            .setContentTitle(t.title).setContentText(t.byline(lib.name)).setLargeIcon(mediaFrame)
            .setContentIntent(openPlayer()).setOnlyAlertOnce(true).setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(button(R.drawable.ic_skip_back,"prev"))
            .addAction(requested?button(R.drawable.ic_pause,"pause"):button(R.drawable.ic_play,"play"))
            .addAction(button(R.drawable.ic_skip_forward,"next")).addAction(button(R.drawable.ic_x,"stop"))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2))
            .build();
    }
    // This service only posts MediaStyle notifications with its MediaSession token.
    // Media-session notifications are exempt from POST_NOTIFICATIONS on API 33+.
    @android.annotation.SuppressLint("NotificationPermission")
    private void publish(){
        Track t=current();
        if(t==null || !started || closed) return;
        main.removeCallbacks(frames);
        boolean live=playing() && settings.getBoolean("mediaFrames",false);
        if(live)main.postDelayed(frames,1250);
        float energy=live && settings.getBoolean("reactive",false)?meter.value():0;
        try {mediaFrame=mediaPicture.get(t,cover,playing(),position(),energy);}
        catch(RuntimeException|OutOfMemoryError ignored){mediaFrame=null;}
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,t.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST,t.byline(lib.name))
            .putString(MediaMetadata.METADATA_KEY_ALBUM,t.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION,t.duration)
            .putBitmap(MediaMetadata.METADATA_KEY_ART,mediaFrame).build());
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(ACTION_PLAY|ACTION_PAUSE|ACTION_PLAY_PAUSE|ACTION_STOP|ACTION_SEEK_TO|ACTION_SKIP_TO_NEXT|ACTION_SKIP_TO_PREVIOUS)
            .setState(requested?(ready?STATE_PLAYING:STATE_BUFFERING):STATE_PAUSED,position(),playing()?speed:0).build());
        if(foreground) getSystemService(NotificationManager.class).notify(11,notification());
    }
    int audioSession(){return player==null?0:player.getAudioSessionId();}
    void updateDetails(){ publish(); notifyUI(METADATA); }
    void stopPlayback(){
        pause(); dispose(); pending=0; clearLoop(); setTimer(0); savePosition();
        endSession(); notifyUI(UI);
    }
    private void endSession(){
        main.removeCallbacks(frames);
        resumeOnFocus=false;
        if(hasFocus){ audio.abandonAudioFocusRequest(focus); hasFocus=false; }
        session.setActive(false);
        if(foreground){ stopForeground(STOP_FOREGROUND_REMOVE); foreground=false; }
        if(started){ started=false; stopSelf(); }
    }
    @Override public void onDestroy(){
        closed=true; generation++; listener=null;
        savePosition(); main.removeCallbacksAndMessages(null);
        indexing.shutdownNow(); images.shutdownNow(); meter.close();
        dispose(); endSession(); session.release();
        unregisterReceiver(unplugged); super.onDestroy();
    }
}
