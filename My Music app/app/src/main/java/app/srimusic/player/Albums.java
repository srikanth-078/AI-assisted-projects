package app.srimusic.player;

import android.graphics.*;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import android.content.Context;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;

final class Albums {
    final String title;
    final List<Track> songs=new ArrayList<>();
    Albums(String title){ this.title=title; }
    static String label(Track track,int by){
        String name=by==2?track.artist:track.album;
        return name==null || name.trim().isEmpty()?(by==2?"Unknown artist":"Unknown album"):name.trim();
    }
    static boolean matches(Track t,String query){
        if(query.isEmpty())return true;
        return (t.title+" "+t.album+" "+t.artist+" "+t.file).toLowerCase(Locale.ROOT)
            .contains(query.toLowerCase(Locale.ROOT));
    }
    static List<Albums> group(List<Track> tracks,int by,String query){
        Map<String,Albums> grouped=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(Track t:tracks){
            String name=label(t,by);
            grouped.computeIfAbsent(name,Albums::new).songs.add(t);
        }
        ArrayList<Albums> result=new ArrayList<>(grouped.values());
        if(!query.isEmpty())result.removeIf(g->g.songs.stream().noneMatch(t->matches(t,query)));
        return result;
    }
    String subtitle(int by){
        Set<String> unique=new HashSet<>();
        for(Track t:songs) unique.add(label(t,by==1?2:1));
        if(unique.size()==1)return unique.iterator().next();
        return by==1?"Various artists":unique.size()+" albums";
    }
}

/** Two readers keep document I/O off the UI thread. Recycled rows reject late results. */
final class CoverLoader {
    private final ExecutorService workers=Executors.newFixedThreadPool(2);
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<Track> missing=ConcurrentHashMap.newKeySet();
    private final LruCache<Track,Bitmap> cache=new LruCache<Track,Bitmap>(12*1024*1024){
        @Override protected int sizeOf(Track t,Bitmap b){return b.getAllocationByteCount();}
    };
    private static final class Request {volatile boolean cancelled;}
    private volatile int generation;
    void reset(){generation++; missing.clear();cache.evictAll();}
    void close(){reset(); workers.shutdownNow();main.removeCallbacksAndMessages(null);}
    private void display(ImageView view,Bitmap result){
        view.setTag(R.id.tint_role,0);view.clearColorFilter();
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setPadding(0,0,0,0);view.setClipToOutline(true);
        view.setImageBitmap(result);
    }
    void load(ImageView view,List<Track> songs,Bitmap existing){
        Request before=(Request)view.getTag(R.id.art_request);
        if(before!=null)before.cancelled=true;
        Request req=new Request();view.setTag(R.id.art_request,req);
        if(existing!=null){display(view,existing);return;}
        Track first=null;
        for(Track t:songs)if(!missing.contains(t)){first=t;break;}
        if(first==null)return;
        Bitmap found=cache.get(first);
        if(found!=null){display(view,found);return;}
        Context app=view.getContext().getApplicationContext();
        int token=generation;
        workers.execute(()->{
            for(Track t:songs){
                if(req.cancelled || token!=generation || Thread.currentThread().isInterrupted())return;
                if(missing.contains(t))continue;
                Bitmap img=cache.get(t);
                if(img==null)img=t.artwork(app,320);
                if(token!=generation)return;
                if(img==null){missing.add(t);continue;}
                cache.put(t,img);
                Bitmap result=img;
                main.post(()->{
                    if(token==generation && !req.cancelled && view.getTag(R.id.art_request)==req)
                        display(view,result);
                });
                break;
            }
        });
    }
}
