package app.srimusic.player;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import static android.graphics.Color.*;

final class Style {
    static final String[] themes={"Supernova","Lagoon","Solar flare","Orchid","Eclipse","Daybreak"};
    static final int[][] presets={
        {0xff0e0c19,0xffb89bff,0xffff80ac},
        {0xff07191e,0xff56edcf,0xff50a9ff},
        {0xff1a0e12,0xffffb761,0xffff527d},
        {0xff1b0d23,0xfff395ff,0xff9b93ff},
        {0xff000000,0xffd0ff65,0xff15e5a8},
        {0xfffff8f5,0xff613bd3,0xffda3e70}
    };
    static final String[] animations={"Halo","Pulse","Vinyl","Cover","Still",
        "Pine valley","Ocean tide","Fireflies","Saturn","Eclipse","Spiral galaxy",
        "Lotus","Zen garden","Moon lake","Neon city","Light tunnel","Sound bloom","My photo"};
    static final String[] movements={"Original","Rotate","Reverse spin","Float","Jumble","Sway","Zoom","Drift","Color shift"};
    static final String[] presses={"Bounce","Fade","None","Spring","Tilt","Squeeze","Lift","Twirl","Flip","Random"};
    static final String[] families={"Record","Nature","Space","Peace","Vibe"};
    static final int PHOTO=17;
    int movement,interval,photoIndex,visualSeed;
    boolean cycle,cycleBg,randomArt,randomMove,reactive;
    float strength,depth;
    long lastTick=-1;
    static int pick(long slot,int choices,int salt){
        // Alternate halves of a permuted list to prevent back-to-back repeats.
        if(choices<2)return 0;
        int half=choices/2;
        int offset=(slot&1)==0?0:half;
        long bits=(slot+salt)*0x9E3779B97F4A7C15L;
        bits=(bits^(bits>>>30))*0xBF58476D1CE4E5B9L;
        int i=offset+Math.floorMod((int)(bits^(bits>>>31)),offset==0?half:choices-half);
        return Math.floorMod(i*19+salt,choices);
    }
    int currentArt(long ms,boolean hasPhoto){
        if(!randomArt)return motion;
        int family=prefs.getInt("family",0);
        int offset=(family-1)*3+5;
        if(family>=1 && family<=4)return offset+pick(ms/(1000L*interval),3,visualSeed+17);
        int k=pick(ms/(1000L*interval),hasPhoto?17:16,visualSeed+7);
        return k<4?k:k+1;
    }
    int currentMovement(long ms){return randomMove?1+pick(ms/(1000L*interval),movements.length-1,visualSeed+43):movement;}
    static int[] pair(long slot,int seed,boolean bright){
        float hue=pick(slot,12,seed)*30f+Math.floorMod((int)(slot*37+seed),23);
        float shift=42f+Math.floorMod((int)(slot*61+seed),86);
        return new int[]{
            HSVToColor(new float[]{hue,bright?.76f:.52f,bright?.61f:1f}),
            HSVToColor(new float[]{(hue+shift)%360,bright?.8f:.48f,bright?.56f:1f}),
            HSVToColor(new float[]{(hue+25)%360,bright?.10f:.57f,bright?1f:.155f})
        };
    }
    boolean updateColors(long ms) {
        if(!cycle)return false;
        long key=ms/5000L;
        int part=(int)Math.min(ms%5000L,900);
        long stamp=key*5000+part;
        if(stamp==lastTick)return false;
        lastTick=stamp;
        int base=prefs.getInt("bg",presets[0][0]);
        boolean bright=luminance(base)>.34;
        int[] from=pair(key-1,visualSeed,bright), to=pair(key,visualSeed,bright);
        float f=part/900f;f=f*f*(3-2*f);
        a=mix(from[0],to[0],f); b=mix(from[1],to[1],f);
        bg=cycleBg?mix(from[2],to[2],f):base;
        tones();return true;
    }
    private void tones(){
        light=luminance(bg)>.34;
        ink=light?0xff171321:0xfffaf8ff;
        muted=mix(bg,ink,light?.73f:.68f);
        panel=mix(bg,ink,.075f);
        line=mix(bg,ink,.14f);
        active=contrast(a,bg)<3?mix(a,ink,.7f):a;
        front=luminance(mix(a,b,.5f))>.24?0xff100d1e:WHITE;
    }
    static final String[] actions={"Play or pause","Next track","Previous track","Favorite","Forward 10 seconds","Back 10 seconds",
        "Equalizer","Sleep timer","Add to playlist","Queue","Speed","Song info","Shuffle","Repeat","Do nothing"};
    static final int[] actionIcons={R.drawable.ic_play,R.drawable.ic_skip_forward,R.drawable.ic_skip_back,R.drawable.ic_heart,
        R.drawable.ic_rotate_cw,R.drawable.ic_rotate_ccw,R.drawable.ic_sliders_vertical,R.drawable.ic_timer,R.drawable.ic_list_plus,
        R.drawable.ic_list_music,R.drawable.ic_gauge,R.drawable.ic_info,R.drawable.ic_shuffle,R.drawable.ic_repeat,R.drawable.ic_x};
    static final String[] gestures={"Tap artwork","Double-tap artwork","Hold artwork","Swipe left","Swipe right","Hold play button","Volume row shortcut",
        "Hold previous","Hold next","Hold favorite","Hold shuffle","Hold repeat","Hold speaker","Hold shortcut"};
    static final int[] defaults={0,3,11,1,2,7,6,5,4,8,9,10,6,8};
    final int[] mapping=new int[defaults.length];
    final SharedPreferences prefs;
    int bg,a,b,ink,muted,panel,line,active,front,motion,touch;
    float rate;
    boolean light,haptics;
    Style(SharedPreferences p) {
        prefs=p;
        bg=p.getInt("bg",presets[0][0]); a=p.getInt("a",presets[0][1]); b=p.getInt("b",presets[0][2]);
        cycle=p.getBoolean("randomColors",false); cycleBg=p.getBoolean("dynamicBg",true);
        randomArt=p.getBoolean("randomArt",false); randomMove=p.getBoolean("randomMove",false);
        movement=p.getInt("movement",0);
        reactive=p.getBoolean("reactive",false);
        strength=p.getFloat("strength",.76f);depth=p.getFloat("depth",.72f);
        interval=Math.max(3,p.getInt("interval",5));
        photoIndex=p.getInt("photoIndex",0);
        visualSeed=p.getInt("visualSeed",597);
        if(!updateColors(android.os.SystemClock.elapsedRealtime()))tones();
        motion=p.getInt("motion",0);
        rate=p.getFloat("rate",1);
        haptics=p.getBoolean("haptic",true);
        touch=p.getInt("press",0);
        for(int i=0;i<defaults.length;i++) mapping[i]=p.getInt("action"+i,defaults[i]);
    }
    static float contrast(int a,int b) {
        float x=luminance(a),y=luminance(b);
        return (Math.max(x,y)+.05f)/(Math.min(x,y)+.05f);
    }
    static int fade(int color,int alpha) { return (color&0xffffff)|(alpha<<24); }
    static int mix(int a,int b,float f) {
        return rgb((int)(red(a)*(1-f)+red(b)*f),(int)(green(a)*(1-f)+green(b)*f),(int)(blue(a)*(1-f)+blue(b)*f));
    }
    static GradientDrawable shape(float r,int... colors) {
        GradientDrawable d=new GradientDrawable();
        if(colors.length==1) d.setColor(colors[0]);
        else { d.setOrientation(GradientDrawable.Orientation.TL_BR); d.setColors(colors); }
        d.setCornerRadius(r); return d;
    }
    GradientDrawable background() {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{mix(bg,a,.075f),bg,bg,mix(bg,b,.028f)});
    }
}
