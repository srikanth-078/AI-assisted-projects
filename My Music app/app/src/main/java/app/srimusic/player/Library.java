package app.srimusic.player;

import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Track {
    final String id, file;
    final Uri uri;
    final long size;
    String title, artist="", album="", taggedAlbum="", taggedArtist="";
    int duration, bitrate;
    Track(String id, String name, Uri uri, long bytes) {
        this.id=id; file=name; this.uri=uri; size=bytes;
        title=name.length()>4 ? name.substring(0,name.length()-4) : name;
    }
    String byline(String fallback) { return artist.isEmpty()?fallback:artist; }

    static final class Tags {
        String title,artist,album;
        int duration,bitrate;
        void apply(Track t) {
            if (!title.isEmpty()) t.title=title;
            t.artist=t.taggedArtist=artist; t.album=t.taggedAlbum=album;
            if (duration>0 && t.duration==0) t.duration=duration;
            t.bitrate=bitrate;
        }
    }
    private static String field(MediaMetadataRetriever m, int field) {
        String s=m.extractMetadata(field);
        return s==null?"":s.trim();
    }
    private static int number(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException ex) { return 0; }
    }
    Tags inspect(Context c) {
        MediaMetadataRetriever m=new MediaMetadataRetriever(); try {
            m.setDataSource(c,uri);
            Tags r=new Tags();
            r.title=field(m,7); r.artist=field(m,2); r.album=field(m,1);
            r.duration=number(field(m,9)); r.bitrate=number(field(m,20))/1000;
            return r;
        } catch (Exception ignored) { return null; } finally {try {m.release();} catch(Exception ignored) {}}
    }
    Bitmap artwork(Context c) {return artwork(c,768);}
    Bitmap artwork(Context c,int limit) {
        MediaMetadataRetriever m=new MediaMetadataRetriever(); try {
            m.setDataSource(c,uri);
            byte[] b=m.getEmbeddedPicture();
            if (b==null) return null;
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(b,0,b.length,o);
            o.inJustDecodeBounds=false; o.inSampleSize=1;
            while (Math.max(o.outWidth,o.outHeight)/o.inSampleSize>limit) o.inSampleSize*=2;
            return BitmapFactory.decodeByteArray(b,0,b.length,o);
        } catch (Exception | OutOfMemoryError ignored) { return null; } finally {try {m.release();} catch(Exception ignored) {}}
    }
}

final class Library {
    final ArrayList<Track> tracks=new ArrayList<>();
    final Map<String,Track> byId=new HashMap<>();
    final LinkedHashSet<String> favorites=new LinkedHashSet<>();
    final ArrayList<String> recent=new ArrayList<>();
    final Map<String, ArrayList<String>> playlists=new LinkedHashMap<>();
    String name="";
    SharedPreferences prefs;
    Uri tree;

    static Library scan(Context context, Uri tree) {
        Library lib=new Library();
        lib.tree=tree;
        ContentResolver cr=context.getContentResolver();
        String id=DocumentsContract.getTreeDocumentId(tree);
        lib.name=id.substring(Math.max(id.lastIndexOf(':'),id.lastIndexOf('/'))+1);
        try (Cursor c=cr.query(DocumentsContract.buildDocumentUriUsingTree(tree,id),
                new String[]{Document.COLUMN_DISPLAY_NAME},null,null,null)) {
            if (c!=null && c.moveToFirst() && !c.isNull(0)) lib.name=c.getString(0);
        } catch (RuntimeException ignored) {}
        if(lib.name.isEmpty()) lib.name="Music";
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
        String[] fields={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE};
        try(Cursor c=cr.query(children,fields,null,null,null)) {
            if(c==null) throw new IllegalStateException("Unavailable folder");
            while(c.moveToNext()) {
                String doc=c.getString(0), file=c.getString(1);
                if (!Queue.accepts(file,Document.MIME_TYPE_DIR.equals(c.getString(2))) || doc==null || lib.byId.containsKey(doc)) continue;
                Track t=new Track(doc,file,DocumentsContract.buildDocumentUriUsingTree(tree,doc),c.isNull(3)?-1:c.getLong(3));
                lib.tracks.add(t); lib.byId.put(doc,t);
            }
        }
        lib.tracks.sort((a,b)->Queue.compareNames(a.file,b.file));
        String key=UUID.nameUUIDFromBytes(tree.toString().getBytes(StandardCharsets.UTF_8)).toString();
        lib.prefs=context.getSharedPreferences("folder-"+key,Context.MODE_PRIVATE);
        return lib;
    }

    void labels(Track t) {
        t.album=prefs.getString("album."+t.id,t.taggedAlbum);
        t.artist=prefs.getString("artist."+t.id,t.taggedArtist);
    }
    void label(Track t,String album,String artist){
        SharedPreferences.Editor ed=prefs.edit();
        if(album.isEmpty() || album.equals(t.taggedAlbum))ed.remove("album."+t.id); else ed.putString("album."+t.id,album);
        if(artist.isEmpty() || artist.equals(t.taggedArtist))ed.remove("artist."+t.id); else ed.putString("artist."+t.id,artist);
        ed.apply();labels(t);
    }
    void loadLists() {
        for(Track t:tracks) labels(t);
        try {
            favorites.addAll(ids(new JSONArray(prefs.getString("likes","[]"))));
            recent.addAll(ids(new JSONArray(prefs.getString("recent","[]"))));
            JSONArray lists=new JSONArray(prefs.getString("lists","[]"));
            for(int i=0;i<lists.length();i++){
                JSONArray p=lists.getJSONArray(i);
                playlists.put(p.getString(0),ids(p.getJSONArray(1)));
            }
        } catch(JSONException ignored) {}
    }
    private ArrayList<String> ids(JSONArray arr) {
        ArrayList<String> out=new ArrayList<>();
        for(int i=0;i<arr.length();i++){
            String id=arr.optString(i);
            if(byId.containsKey(id)) out.add(id);
        }
        return out;
    }
    ArrayList<Track> resolve(Collection<String> ids) {
        ArrayList<Track> out=new ArrayList<>();
        if(ids!=null) for(String id:ids) if(byId.containsKey(id)) out.add(byId.get(id));
        return out;
    }
    void remember(Track t) {
        recent.remove(t.id);
        recent.add(0,t.id);
        if(recent.size()>100) recent.remove(100);
        prefs.edit().putString("recent",new JSONArray(recent).toString()).apply();
    }
    void save() {
        if(prefs==null) return;
        JSONArray lists=new JSONArray();
        for(String name:playlists.keySet())
            lists.put(new JSONArray().put(name).put(new JSONArray(playlists.get(name))));
        prefs.edit().putString("likes",new JSONArray(favorites).toString())
            .putString("lists",lists.toString()).putString("recent",new JSONArray(recent).toString()).apply();
    }
}
