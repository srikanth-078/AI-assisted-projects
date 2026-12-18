package app.srimusic.player;
import android.net.Uri;
import android.content.*;
import android.database.*;
import android.provider.DocumentsContract.Document;

/** Read-only mock index, including a subfolder that the app must never enter. */
public class Fixtures extends ContentProvider {
    public boolean onCreate(){return true;}
    public String getType(Uri uri){return "audio/mpeg";}
    public int update(Uri uri,ContentValues cv,String s,String[] a){return 0;}
    public int delete(Uri uri,String s,String[] a){return 0;}
    public Uri insert(Uri uri,ContentValues cv){return null;}
    public Cursor query(Uri uri,String[] fields,String s,String[] a,String sort){
        MatrixCursor results=new MatrixCursor(fields);
        if(!uri.getLastPathSegment().equals("children")) results.addRow(new Object[]{"TestMusic"});
        else {
            if(uri.toString().contains("Nested"))throw new AssertionError("Subfolder entered");
            for(String f:new String[]{"Track10.mp3","Track2.MP3","Track1.mp3","Skip.txt","Nested"})
                results.addRow(new Object[]{f,f,f.equals("Nested")?Document.MIME_TYPE_DIR:f.endsWith(".txt")?"text/plain":"audio/mpeg",552000L});
        }
        return results;
    }
}
