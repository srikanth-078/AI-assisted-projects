package app.srimusic.player;

import android.graphics.*;
import android.os.*;
import android.content.*;
import static app.srimusic.player.Style.*;

/** Android accepts a bitmap for the media controls. Render a small, silent sequence
 * of snapshots, with the real song cover inset whenever one is available. */
final class MediaPicture {
    private final Context context;
    private Style style;
    private Artwork renderer;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private Bitmap last, source;
    private Track track;
    private long lastFrame;
    MediaPicture(Context c){context=c;}
    void reset(){renderer=null;style=null;track=null;last=null;source=null;lastFrame=0;}
    Bitmap get(Track current,Bitmap song,boolean playing,int ms,float energy){
        long clock=SystemClock.elapsedRealtime();
        SharedPreferences settings=context.getSharedPreferences("settings",0);
        boolean moving=settings.getBoolean("mediaFrames",false);
        boolean changed=track!=current || source!=song;
        if(!changed && last!=null && (!moving || !playing || clock-lastFrame<1000))return last;
        source=song;track=current;lastFrame=clock;
        if(!moving && song!=null){
            float f=Math.min(1f,384f/Math.max(song.getWidth(),song.getHeight()));
            last=f==1f?song:Bitmap.createScaledBitmap(song,Math.max(1,Math.round(song.getWidth()*f)),Math.max(1,Math.round(song.getHeight()*f)),true);
            return last;
        }
        if(style==null){style=new Style(settings);renderer=new Artwork(context,style);}
        style.rate=settings.getFloat("rate",1f);style.depth=settings.getFloat("depth",.72f);
        style.strength=settings.getFloat("strength",.76f);
        style.updateColors(clock);
        Bitmap out=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(out);
        p.setShader(new LinearGradient(0,0,320,320,mix(style.bg,style.a,.46f),mix(style.bg,style.b,.24f),Shader.TileMode.CLAMP));
        c.drawPaint(p);p.setShader(null);
        boolean animated=moving && (style.motion!=4 || style.randomArt) && android.animation.ValueAnimator.areAnimatorsEnabled();
        renderer.time=animated?ms*.001f*style.rate:0;
        renderer.cover=song;
        renderer.photo=moving && settings.getBoolean("mediaPhoto",false)?Pictures.photo(style,clock):null;
        renderer.pulse=animated && style.reactive?energy*style.strength:0;
        c.save();c.scale(1.18f,1.18f,160,160);renderer.render(c,320,320,clock);c.restore();
        if(song!=null){
            int side=Math.min(song.getWidth(),song.getHeight());
            int x=(song.getWidth()-side)/2,y=(song.getHeight()-side)/2;
            p.setColor(style.a);c.drawCircle(250,247,59,p);
            p.setColor(style.bg);c.drawCircle(250,247,55,p);
            Path mask=new Path();mask.addCircle(250,247,52,Path.Direction.CW);c.clipPath(mask);
            c.drawBitmap(song,new Rect(x,y,x+side,y+side),new RectF(198,195,302,299),p);
        }
        last=out;return out;
    }
}
