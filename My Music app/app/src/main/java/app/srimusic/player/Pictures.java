package app.srimusic.player;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReferenceArray;
import static android.content.pm.PackageManager.*;

final class Pictures {
    static final int PAPER=3,LOGO=4,REQUEST=610;
    static final String[] names={"Planet","Aurora","Record","Lotus"};
    static final int[] icons={R.mipmap.sri_music,R.mipmap.aurora,R.mipmap.ember,R.mipmap.lotus};
    static final int[] logos={R.drawable.planet,R.drawable.logo_aurora,R.drawable.logo_ember,R.drawable.logo_lotus};
    private static final AtomicReferenceArray<Bitmap> bitmaps=new AtomicReferenceArray<>(5);
    private static AtomicFile file(Context c,int slot){return new AtomicFile(new File(c.getFilesDir(),"picture"+slot+".png"));}
    static Bitmap get(int slot){return slot<0 || slot>LOGO?null:bitmaps.get(slot);}
    static int available(){
        int mask=0;
        for(int i=0;i<3;i++)if(get(i)!=null)mask|=1<<i;
        return mask;
    }
    static Bitmap photo(Style style,long clock){
        int mask=available();
        if(mask==0)return null;
        if(!style.randomArt && get(style.photoIndex)!=null)return get(style.photoIndex);
        int selected=Style.pick(clock/(1000L*style.interval),Integer.bitCount(mask),style.visualSeed+205);
        for(int i=0;i<3;i++)if((mask&(1<<i))!=0 && selected--==0)return get(i);
        return null;
    }
    static synchronized void load(Context c){
        for(int i=0;i<5;i++){
            if(get(i)!=null)continue;
            try(InputStream in=file(c,i).openRead()){bitmaps.set(i,BitmapFactory.decodeStream(in));}
            catch(IOException|OutOfMemoryError ignored){}
        }
    }
    static synchronized void put(Context c,int slot,Uri image)throws IOException{
        AtomicFile out=file(c,slot);
        if(image==null){out.delete();bitmaps.set(slot,null);return;}
        int max=slot==PAPER?1320:slot==LOGO?288:900;
        Bitmap bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(),image),(decoder,info,source)->{
            int w=info.getSize().getWidth(),h=info.getSize().getHeight();
            float ratio=Math.min(1,max/(float)Math.max(w,h));
            decoder.setTargetSize(Math.max(1,Math.round(ratio*w)),Math.max(1,Math.round(ratio*h)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        FileOutputStream stream=out.startWrite();
        try{
            if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,stream))throw new IOException();
            out.finishWrite(stream);
        }catch(IOException|RuntimeException e){out.failWrite(stream);throw e;}
        bitmaps.set(slot,bitmap);
    }
    static ComponentName alias(Context c,int id){return new ComponentName(c,c.getPackageName()+".Launcher"+id);}
    static void changeIcon(Context c,int selected){
        PackageManager pm=c.getPackageManager();
        // Enable the replacement first on older launchers to keep an entry available.
        if(Build.VERSION.SDK_INT>=33){
            List<PackageManager.ComponentEnabledSetting> states=new ArrayList<>();
            for(int i=0;i<icons.length;i++)states.add(new PackageManager.ComponentEnabledSetting(alias(c,i),
                selected==i?COMPONENT_ENABLED_STATE_ENABLED:COMPONENT_ENABLED_STATE_DISABLED,DONT_KILL_APP));
            pm.setComponentEnabledSettings(states);
        }else{
            pm.setComponentEnabledSetting(alias(c,selected),COMPONENT_ENABLED_STATE_ENABLED,DONT_KILL_APP);
            for(int i=0;i<icons.length;i++)if(i!=selected)
                pm.setComponentEnabledSetting(alias(c,i),COMPONENT_ENABLED_STATE_DISABLED,DONT_KILL_APP);
        }
    }
    static boolean pin(Activity a,Bitmap photo){
        ShortcutManager sm=a.getSystemService(ShortcutManager.class);
        if(sm==null || !sm.isRequestPinShortcutSupported() || photo==null)return false;
        int size=Math.min(photo.getWidth(),photo.getHeight());
        Bitmap square=Bitmap.createBitmap(photo,(photo.getWidth()-size)/2,(photo.getHeight()-size)/2,size,size);
        ShortcutInfo shortcut=new ShortcutInfo.Builder(a,"sri-picture")
            .setShortLabel(a.getString(R.string.app_name)).setIcon(Icon.createWithBitmap(square))
            .setIntent(new Intent(a,MainActivity.class).setAction(Intent.ACTION_VIEW)).build();
        sm.updateShortcuts(Collections.singletonList(shortcut));
        return sm.requestPinShortcut(shortcut,null);
    }
}

final class Backdrop extends Drawable {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Style style;
    private Shader gradient;
    private int oldA,oldB,oldBg,oldH;
    Backdrop(Style style){this.style=style;}
    public void draw(Canvas c){
        Rect area=getBounds();
        int h=area.height();
        if(h==0)return;
        if(oldA!=style.a || oldBg!=style.bg || oldB!=style.b || oldH!=h){
            oldA=style.a;oldB=style.b;oldBg=style.bg;oldH=h;
            gradient=new LinearGradient(0,0,0,h,new int[]{
                Style.mix(oldBg,oldA,style.cycle && style.cycleBg?.16f:.075f),oldBg,oldBg,
                Style.mix(oldBg,oldB,style.cycle && style.cycleBg?.105f:.028f)},null,Shader.TileMode.CLAMP);
        }
        ink.setAlpha(255);ink.setShader(gradient);c.drawRect(area,ink);
        Bitmap bg=Pictures.get(Pictures.PAPER);
        if(bg!=null){
            ink.setShader(null);ink.setAlpha(style.prefs.getInt("paperAlpha",39));
            float z=Math.max(area.width()/(float)bg.getWidth(),area.height()/(float)bg.getHeight());
            c.save();c.translate(area.exactCenterX(),area.exactCenterY());c.scale(z,z);
            c.drawBitmap(bg,-bg.getWidth()*.5f,-bg.getHeight()*.5f,ink);c.restore();
        }
    }
    @Override public void setAlpha(int alpha){}
    @Override public void setColorFilter(ColorFilter filter){}
    @Override public int getOpacity(){return PixelFormat.OPAQUE;}
}
