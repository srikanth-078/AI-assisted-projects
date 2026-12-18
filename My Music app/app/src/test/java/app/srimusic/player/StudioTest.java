package app.srimusic.player;

import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.widget.*;
import android.view.*;
import android.app.Application;
import java.util.*;
import java.nio.*;
import java.io.*;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="w384dp-h832dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StudioTest {
    Application app;
    SharedPreferences prefs;
    @Before public void setup(){
        app=RuntimeEnvironment.getApplication();
        prefs=app.getSharedPreferences("settings",0);prefs.edit().clear().commit();
    }
    @Test public void fiveSecondCycleLandsOnNewColorsAndRestoresBase(){
        prefs.edit().putBoolean("randomColors",true).putInt("a",0xffefe123).apply();
        Style s=new Style(prefs);
        s.updateColors(4000);int a=s.a,b=s.b,bg=s.bg;
        assertFalse(s.updateColors(4999));
        s.updateColors(5000);assertEquals(a,s.a);
        s.updateColors(5900);
        assertNotEquals(a,s.a);assertNotEquals(b,s.b);assertNotEquals(bg,s.bg);
        prefs.edit().putBoolean("dynamicBg",false).apply();s=new Style(prefs);
        for(int n=1;n<200;n++){
            s.updateColors(5000*n+950);assertEquals(Style.presets[0][0],s.bg);
            assertTrue(Style.contrast(s.active,s.bg)>=3);
        }
        prefs.edit().putBoolean("randomColors",false).apply();
        assertEquals(0xffefe123,new Style(prefs).a);
    }
    @Test public void shuffleWithinCategoryDoesNotRepeat(){
        prefs.edit().putBoolean("randomArt",true).putBoolean("randomMove",true).putInt("interval",3).apply();
        Style s=new Style(prefs);
        for(int family=0;family<=4;family++){
            prefs.edit().putInt("family",family).apply();int last=-1,motion=-1;
            for(int i=0;i<120;i++){
                long time=i*3000L;
                int art=s.currentArt(time,false), move=s.currentMovement(time);
                assertNotEquals(last,art);assertNotEquals(motion,move);
                assertEquals(art,s.currentArt(time+2999,false));
                assertTrue(art<17 && art!=4 && art>=0);
                if(family>0)assertEquals(family,1+(art-5)/3);
                last=art;motion=move;
            }
        }
    }
    @Test public void energyDetectsTransientsAndSilence(){
        short[] tone=new short[1536];
        assertEquals(0,PulseMeter.rms(ShortBuffer.wrap(tone)),0);
        for(int i=0;i<tone.length;i++)tone[i]=(short)(Math.sin(Math.PI*i/16)*19000);
        float rms=PulseMeter.rms(ShortBuffer.wrap(tone));assertEquals(.41f,rms,.01f);
        PulseMeter.Window w=new PulseMeter.Window(null,0);
        w.push(0,0);w.push(128,rms);w.push(160,0);w.push(270,0);
        assertEquals(0,w.at(32),0);assertTrue(w.at(128)>.9f);assertTrue(w.at(160)>0);assertEquals(0,w.at(270),0);
    }
    static Track item(int id,String album,String artist){
        Track t=new Track(""+id,"Song "+id+".mp3",Uri.EMPTY,1200);
        t.album=t.taggedAlbum=album;t.artist=t.taggedArtist=artist; t.duration=180000;return t;
    }
    @Test public void albumAndArtistGroupingAndLocalEdits(){
        Library lib=new Library();lib.prefs=app.getSharedPreferences("local",0);
        Collections.addAll(lib.tracks,item(1,"Movie A","Jane"),item(2,"Movie a","Lee"),item(3,"Movie B","Jane"),item(4,"",""));
        assertEquals(3,Albums.group(lib.tracks,1,"").size());
        assertEquals(2,Albums.group(lib.tracks,1,"movie a").get(0).songs.size());
        assertEquals(2,Albums.group(lib.tracks,2,"Jane").get(0).songs.size());
        Track t=lib.tracks.get(3);lib.label(t,"Movie B","Lee");
        assertEquals(2,Albums.group(lib.tracks,1,"").size());
        assertEquals(2,Albums.group(lib.tracks,2,"").size());
        lib.label(t,"","");assertEquals("Unknown album",Albums.label(t,1));
    }
    @Test public void mediaFramesUseSongImageAndRespectPrivacy() throws Exception {
        MediaPicture art=new MediaPicture(app);Track t=item(1,"Movie","Test");
        Bitmap cover=Bitmap.createBitmap(190,240,Bitmap.Config.ARGB_8888);cover.eraseColor(0xff13a443);
        assertTrue(cover.sameAs(art.get(t,cover,true,0,0)));
        prefs.edit().putBoolean("mediaFrames",true).putInt("motion",14).apply();art.reset();
        Bitmap first=art.get(t,cover,true,200,0);
        assertEquals(0xff13a443,first.getPixel(250,247));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1350,TimeUnit.MILLISECONDS);
        Bitmap second=art.get(t,cover,true,1550,0);
        assertEquals(320,second.getWidth());assertFalse(first.sameAs(second));
        assertSame(second,art.get(t,cover,false,1550,0));
    }
    @Test public void defaultLauncherResolves(){
        Intent start=app.getPackageManager().getLaunchIntentForPackage(app.getPackageName());
        assertNotNull(start);
        assertEquals(Pictures.alias(app,0),start.getComponent());
    }
    @Test public void personalPhotoRequiresLockScreenOptIn() throws Exception{
        File tmp=new File(app.getCacheDir(),"private.png");
        Bitmap source=Bitmap.createBitmap(86,86,Bitmap.Config.ARGB_8888);source.eraseColor(Color.CYAN);
        try(FileOutputStream stream=new FileOutputStream(tmp)){source.compress(Bitmap.CompressFormat.PNG,100,stream);}
        Pictures.put(app,0,Uri.fromFile(tmp));
        try{
            prefs.edit().putBoolean("mediaFrames",true).putInt("motion",Style.PHOTO).apply();
            Track t=item(10,"Movie","Song");
            MediaPicture out=new MediaPicture(app);
            assertNotEquals(Color.CYAN,out.get(t,null,true,0,0).getPixel(160,160));
            prefs.edit().putBoolean("mediaPhoto",true).apply();out.reset();
            assertEquals(Color.CYAN,out.get(t,null,true,0,0).getPixel(160,160));
            prefs.edit().putBoolean("mediaPhoto",false).apply();out.reset();
            assertNotEquals(Color.CYAN,out.get(t,null,true,0,0).getPixel(160,160));
        }finally{Pictures.put(app,0,null);}
    }
    @Test public void photoImportAndRemoval() throws Exception{
        File tmp=new File(app.getCacheDir(),"cover.png");
        Bitmap source=Bitmap.createBitmap(40,62,Bitmap.Config.ARGB_8888);source.eraseColor(Color.CYAN);
        try(FileOutputStream stream=new FileOutputStream(tmp)){source.compress(Bitmap.CompressFormat.PNG,100,stream);}
        Pictures.put(app,0,Uri.fromFile(tmp));
        try{
            assertNotNull(Pictures.photo(new Style(prefs),0));
            assertEquals(Color.CYAN,Pictures.get(0).getPixel(24,24));
        }finally{Pictures.put(app,0,null);}
        assertNull(Pictures.get(0));assertTrue(tmp.exists());
    }
    @Test public void sceneGalleryAndMovementFrames() throws Exception {
        Style s=new Style(prefs);Artwork art=new Artwork(app,s);
        Bitmap all=Bitmap.createBitmap(960,1280,Bitmap.Config.ARGB_8888);
        Canvas grid=new Canvas(all);grid.drawColor(s.bg);
        for(int k=0;k<12;k++){
            int col=k%3,row=k/3;
            s.motion=k+5;
            Bitmap first=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888);
            Bitmap second=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888);
            art.time=0;art.render(new Canvas(first),320,320,1000);
            art.time=1.76f;art.render(new Canvas(second),320,320,2760);
            assertFalse(Style.animations[s.motion],first.sameAs(second));
            grid.drawBitmap(second,col*320,row*320-10,null);
            Paint label=new Paint(Paint.ANTI_ALIAS_FLAG);label.setTextSize(22);label.setColor(s.ink);
            label.setTextAlign(Paint.Align.CENTER);
            grid.drawText(Style.animations[k+5],col*320+160,row*320+302,label);
        }
        for(int k=0;k<Style.movements.length;k++){
            s.movement=k;
            art.render(grid,1,1,0);
        }
        File dir=new File("build/test-screens");dir.mkdirs();
        try(FileOutputStream stream=new FileOutputStream(new File(dir,"scenes.png"))){
            all.compress(Bitmap.CompressFormat.PNG,100,stream);
        }
    }
    View find(View v,String name){
        if(v instanceof TextView && name.contentEquals(((TextView)v).getText()))return v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                View hit=find(group.getChildAt(i),name);if(hit!=null)return hit;
            }
        }
        return null;
    }
    @Test public void openAlbumsAndStudio() throws Exception {
        MusicService service=Robolectric.buildService(MusicService.class).create().get();
        Shadows.shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app,MusicService.class),service.onBind(new Intent()));
        MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        Library lib=a.music.lib;lib.name="Songs";lib.prefs=app.getSharedPreferences("test",0);
        for(int i=0;i<9;i++){
            Track t=item(i,new String[]{"Midnight Drive","Sea of Stars","Monsoon","Afterglow","Dreams"}[i/2],"Artist "+(i%3+1));
            lib.tracks.add(t);lib.byId.put(t.id,t);
        }
        a.music.queue.set(lib.tracks,lib.tracks.get(0));
        Bitmap cover=Bitmap.createBitmap(240,240,Bitmap.Config.ARGB_8888);
        cover.eraseColor(0xfffc7140);
        a.music.cover=cover;
        View v=a.findViewById(android.R.id.content);
        UiTest render=new UiTest();
        a.openPage(1);a.refresh();render.shot(v,"songs",768,1560);
        find(v,"Albums").performClick();render.shot(v,"albums",768,1560);
        assertNotNull(find(v,"Midnight Drive"));
        View card=find(v,"Midnight Drive");
        ((View)card.getParent()).performClick();render.shot(v,"movie",768,1560);
        assertNotNull(find(v,"Song 0"));assertNull(find(v,"Song 2"));
        a.openPage(1);a.refresh();render.shot(v,"groups",768,1560);
        find(v,"Artists").performClick();render.shot(v,"artists",768,1560);
        assertNotNull(find(v,"Artist 1"));
        a.openPage(0);a.refresh();a.customize();
        View setting=find(a.sheetBody,"Random colors");
        ((View)setting.getParent().getParent()).performClick();
        assertTrue(a.s.cycle);
        a.motion();render.shot(a.sheetBody,"gallery",700,2480);
        find(a.sheetBody,"Movement").performClick();render.shot(a.sheetBody,"motions",700,1710);
        find(a.sheetBody,"Lock screen").performClick();render.shot(a.sheetBody,"lock",700,1470);
        a.closeSheet();
    }
}
