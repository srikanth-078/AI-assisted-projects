package app.srimusic.player;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import android.graphics.*;
import android.view.*;
import android.os.*;
import android.widget.*;
import android.app.*;
import android.content.*;
import android.net.Uri;
import java.io.*;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="w384dp-h832dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UiTest {
    void shot(View v,String name,int w,int h)throws Exception{
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(0,0,w,h);
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b);v.draw(c);
        File dir=new File("build/test-screens"); dir.mkdirs();
        try(FileOutputStream f=new FileOutputStream(new File(dir,name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,f);}
    }
    @Test public void render() throws Exception{
        Application app=RuntimeEnvironment.getApplication();
        MusicService service=Robolectric.buildService(MusicService.class).create().get();
        Shadows.shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app,MusicService.class),service.onBind(new Intent()));
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(a.music);
        View view=a.findViewById(android.R.id.content);
        shot(view,"welcome",768,1560);
        Library lib=a.music.lib;
        lib.name="My Music";lib.prefs=app.getSharedPreferences("test",0);
        for(int i=1;i<=12;i++){
            Track t=new Track(""+i,"Track "+i+".mp3",Uri.EMPTY,1452);
            t.title=i==1?"Midnight Drive":"Song "+i;t.artist="Audio test"; t.duration=175020;
            lib.byId.put(t.id,t);lib.tracks.add(t);
        }
        a.music.queue.set(lib.tracks,lib.tracks.get(0));a.music.seek(64000);
        a.openPage(0);a.refresh();Shadows.shadowOf(Looper.getMainLooper()).idleFor(500,java.util.concurrent.TimeUnit.MILLISECONDS);shot(view,"player",768,1560);
        a.favorite(a.music.current());assertTrue(a.loved(a.music.current()));
        a.openPage(1);a.refresh();shot(view,"tracks",768,1560);
        for(int p=2;p<=5;p++){ a.openPage(p);a.refresh();shot(view,"page"+p,768,1560); }
        a.openPage(0);a.refresh();a.customize();assertTrue(a.dialog.isShowing());shot(a.sheetBody,"theme",700,1280);
        a.motion();a.gestures();a.speed();a.equalizer();a.timer();a.more();a.info(a.music.current());a.closeSheet();
        a.colorPicker("a","Accent",a.s.a);a.closeSheet();
        a.music.lib.playlists.put("Test",new ArrayList<>());a.editList("Test");shot(view,"edit",768,1560);
    }
}
