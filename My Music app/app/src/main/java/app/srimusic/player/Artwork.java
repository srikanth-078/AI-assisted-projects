package app.srimusic.player;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import android.widget.SeekBar;
import static java.lang.Math.*;
import static app.srimusic.player.Style.*;

/** The optional energy meter follows the MP3 playback clock without recording audio. */
final class Artwork extends View {
    final Style style;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final Path path=new Path();
    final RectF oval=new RectF(-466,-117,466,117);
    Shader glow,ring,record,label;
    private int cachedA,cachedB;
    private final Scenes scenes=new Scenes();
    Bitmap photo;
    PulseMeter meter;
    int fixed=-1;
    float pulse;
    long visualClock;
    private final Paint tintPaint=new Paint();
    private final ColorMatrix matrix=new ColorMatrix();
    private final float[] hueValues=new float[20];
    private int lastHue=-1;
    private void colorRotation(float t){
        int angle=(int)(t*42)%360;
        if(lastHue==angle)return;
        lastHue=angle;
        float u=(float)cos(toRadians(angle)),v=(float)sin(toRadians(angle));
        float x=(1-u)/3, y=v*.57735027f;
        float[] m=hueValues;
        m[0]=m[6]=m[12]=u+x; m[1]=m[7]=m[10]=x-y; m[2]=m[5]=m[11]=x+y;m[18]=1;
        matrix.set(m);tintPaint.setColorFilter(new ColorMatrixColorFilter(matrix));
    }
    final float[] stars=new float[180], lines=new float[720];
    Bitmap cover;
    boolean live;
    long last;
    float time;
    private static final Shader.TileMode CLAMP=Shader.TileMode.CLAMP;

    public Artwork(Context context){ this(context,new Style(context.getSharedPreferences("settings",0))); }
    Artwork(Context context,Style s){
        super(context); style=s;
        setPalette();
        java.util.Random r=new java.util.Random(84);
        for(int i=0;i<stars.length;i+=3){
            stars[i]=r.nextFloat()*948-474; stars[i+1]=r.nextFloat()*730-365; stars[i+2]=r.nextFloat()*2.8f+.7f;
        }
        p.setStrokeCap(Paint.Cap.ROUND);
    }
    private void setPalette(){
        int a=style.a,b=style.b,h=mix(a,b,.5f);
        cachedA=a;cachedB=b;
        glow=new RadialGradient(0,0,390,new int[]{fade(h,110),fade(a,73),fade(h,0)},new float[]{0,.52f,1},CLAMP);
        ring=new SweepGradient(0,0,new int[]{b,mix(b,0xffffc57d,.48f),a,mix(a,0xff6681ff,.55f),a,b},null);
        record=new SweepGradient(0,0,new int[]{0xff12101d,0xff383148,0xff151322,0xff080813,
            0xff191625,0xff534969,0xff13121e,0xff070714,0xff211930,0xff12101d},
            new float[]{0,.115f,.21f,.32f,.45f,.59f,.66f,.77f,.9f,1});
        label=new LinearGradient(-130,-140,90,145,new int[]{0xff4646a1,a,b,0xffffd186},null,CLAMP);
    }
    @Override public boolean performClick(){ return super.performClick(); }
    void update(Bitmap image,boolean playing){
        if(!live || !playing)last=0;
        cover=image; live=playing; invalidate();
    }
    void fill(int c){ p.setShader(null); p.setColor(c); p.setStyle(Paint.Style.FILL); }
    void stroke(int c,float w){ fill(c); p.setStrokeWidth(w); p.setStyle(Paint.Style.STROKE); }
    void star(Canvas c,float x,float y,float d) {
        path.reset(); path.moveTo(x,y-d);
        path.quadTo(x+1,y-1,x+d*.74f,y);
        path.quadTo(x+1,y+1,x,y+d);
        path.quadTo(x-1,y+1,x-d*.74f,y);
        path.quadTo(x-1,y-1,x,y-d); c.drawPath(path,p);
    }
    void landscape(Canvas c,float radius){
        c.save();
        c.scale(radius/160,radius/160);
        path.reset(); path.addCircle(0,0,160,Path.Direction.CW); c.clipPath(path);
        fill(Color.WHITE);
        if(cover!=null){
            float scale=320f/min(cover.getWidth(),cover.getHeight());
            c.scale(scale,scale);
            c.drawBitmap(cover,-cover.getWidth()*.5f,-cover.getHeight()*.5f,p);
        } else {
            fill(Color.WHITE); p.setShader(label); c.drawRect(-162,-162,162,162,p);
            fill(0xffffeed7); c.drawCircle(29,-18,59,p);
            for(int i=0;i<48;i++){
                float x=stars[3*i]/3f,y=stars[3*i+1]/4-60;
                if(y<0)c.drawCircle(x,y,stars[3*i+2]*.43f,p);
            }
            star(c,-58,-70,10); star(c,85,-82,6);
            for(int k=0;k<4;k++){
                path.reset(); path.moveTo(-165,165);
                for(int i=-165;i<=165;i+=3){
                    float y=(float)(15+26*k+23*sin(.023*i+2.3*k)+9*sin(.063*i+k)+1.6*cos(.22*i)-.15*abs(i));
                    path.lineTo(i,y);
                }
                path.lineTo(165,165); path.close();
                fill(mix(0xff191432,style.a,.55f-k*.17f)); c.drawPath(path,p);
            }
        }
        c.restore();
    }
    void trail(Canvas c,boolean front){
        c.save(); c.rotate(-22);
        float start=front?0:180;
        stroke(Color.WHITE,front?3.8f:2.7f); p.setShader(ring);
        c.drawArc(oval,start,180,false,p);
        stroke(fade(style.ink,65),1.3f);
        c.drawArc(-485,-125,485,125,start+10,135,false,p);
        float angle=(float)(time*.52+2.78);
        for(int i=0;i<3;i++,angle+=2.0944f){
            if((sin(angle)>0)!=front)continue;
            float x=466*(float)cos(angle),y=117*(float)sin(angle);
            int clr=i==0?style.b:style.a;
            fill(fade(clr,42)); c.drawCircle(x,y,i==0?25:13,p);
            fill(clr); c.drawCircle(x,y,i==0?14:7,p);
            fill(0xfffff1e5); c.drawCircle(x-3,y-3,i==0?5:2,p);
        }
        c.restore();
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        long now=SystemClock.elapsedRealtime();
        if(live || visualClock==0)visualClock=now;
        boolean animate=live && (style.motion!=4 || style.randomArt) && ValueAnimator.areAnimatorsEnabled();
        if(animate && last>0)time+=min(70,now-last)*style.rate*.001f;
        last=now;
        pulse=animate && style.reactive && meter!=null?meter.value()*style.strength:0;
        render(c,getWidth(),getHeight(),visualClock);
        if(animate)postInvalidateDelayed(32);
        else if(live && style.randomArt)postInvalidateDelayed(500);
    }
    void render(Canvas c,int width,int height,long clock){
        if(cachedA!=style.a || cachedB!=style.b)setPalette();
        if(fixed<0 && isAttachedToWindow())photo=Pictures.photo(style,clock);
        int mode=fixed>=0?fixed:style.currentArt(clock,photo!=null || Pictures.available()!=0);
        int move=fixed>=0 || mode==4?0:style.currentMovement(clock);
        c.save();
        c.translate(width*.5f,height*.5f);
        float scale=min(width/1000f,height/785f);
        float depth=style.depth,boost=1+pulse*.095f;
        if(move!=0 || style.reactive)scale*=.91f;
        if(move==1 || move==2 || move==4)scale*=.88f;
        if((style.randomArt || style.randomMove) && live && fixed<0 && ValueAnimator.areAnimatorsEnabled()){
            long interval=style.interval*1000L;
            float u=Math.min(clock%interval,interval-clock%interval);
            if(u<260)scale*=.86f+.14f*(u/260f);
        }
        c.scale(scale*boost,scale*boost);
        switch(move){
            case 1: c.rotate(time*(10+32*depth));break;
            case 2: c.rotate(-time*(14+43*depth));break;
            case 3: c.translate(14*depth*(float)cos(time*1.4f),32*depth*(float)sin(time*2));break;
            case 4:
                c.translate(depth*(float)(27*sin(time*4.9)+9*cos(time*8)),depth*(float)(19*sin(time*7)+13*cos(time*3.2)));
                c.rotate(depth*(float)(12*sin(time*4.4)+9*cos(time*6.7)));break;
            case 5: c.rotate(depth*14*(float)sin(1.7f*time));break;
            case 6: float z=.94f+depth*.105f*(float)sin(time*2);c.scale(z,z);break;
            case 7: c.translate(depth*(float)cos(time)*49,depth*(float)sin(2*time)*29);c.rotate(depth*5*(float)cos(time));break;
            case 8: colorRotation(time*(.4f+depth)); c.saveLayer(-520,-425,520,425,tintPaint);break;
        }
        if(mode>=5 && mode<=16)scenes.draw(c,mode,style.a,style.b,time,pulse);
        else {
            Bitmap saved=cover;
            if(mode==Style.PHOTO && photo!=null)cover=photo;
            disc(c,mode==Style.PHOTO?3:mode);
            cover=saved;
        }
        if(move==8)c.restore();
        c.restore();
    }
    private void disc(Canvas c,int mode){
        fill(Color.WHITE); p.setShader(glow); c.drawCircle(0,0,470,p);
        for(int i=0;i<stars.length;i+=3){
            float x=stars[i],y=stars[i+1];
            if(x*x+y*y>89000){
                fill(fade(i%2==0?style.a:style.ink, (int)(109+64*sin(i+time*2))));
                c.drawCircle(x,y,stars[i+2],p);
            }
        }
        fill(style.b); star(c,346,-240,20); star(c,-334,265,11);
        fill(style.a); star(c,-371,-149,14); star(c,374,184,13);
        if(mode==0 || mode==4) trail(c,false);
        if(mode==3){
            c.save();
            float r=303+(float)sin(time*2)*6;
            landscape(c,r);
            stroke(Color.WHITE,6); p.setShader(ring); c.drawCircle(0,0,r,p); c.restore();
        } else {
            if(mode!=2){
                c.save();
                c.rotate(time*5);
                float base=mode==1?245:279;
                for(int i=0;i<180;i++){
                    double a=i*PI/90;
                    double wave=.52+.25*sin(7*a+time*3)+.14*sin(13*a-time*4)+.09*sin(i*37+time*7);
                    float r=base+(float)(mode==1?12+127*wave*wave:9+67*wave*wave)+pulse*34;
                    float x=(float)cos(a),y=(float)sin(a);
                    lines[i*4]=base*x; lines[i*4+1]=base*y; lines[i*4+2]=r*x; lines[i*4+3]=r*y;
                }
                stroke(Color.WHITE,mode==1?5.4f:4.8f); p.setShader(ring); c.drawLines(lines,p);
                c.restore();
            }
            float r=mode==1?227:mode==2?312:262;
            c.save(); c.scale(r/262,r/262);
            fill(0xff0d0b19); c.drawCircle(0,0,267,p);
            stroke(Color.WHITE,4); p.setShader(ring); c.drawCircle(0,0,265,p);
            c.save(); c.rotate(time*16);
            fill(Color.WHITE); p.setShader(record); c.drawCircle(0,0,256,p);
            for(int i=0;i<24;i++){
                stroke(i%5==0?0x99aaa3de:0x37e5d8fa,i%5==0?1.9f:1.1f); c.drawCircle(0,0,153+i*4.25f,p);
            }
            stroke(0x66ffffff,2);c.drawArc(-241,-241,241,241,186,29,false,p);
            c.restore();
            fill(0xff131023); c.drawCircle(0,0,148,p);
            if(mode==2) c.rotate(time*19);
            fill(Color.WHITE); landscape(c,140);
            stroke(0x66ffffff,2.8f); c.drawCircle(0,0,141,p);
            c.restore();
            if(mode==0 || mode==4) trail(c,true);
        }

    }
}

/** A seekable, decorative progress pattern seeded by the selected filename. */
final class WaveBar extends SeekBar {
    final Style s;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    int seed;
    boolean live;
    Shader gradient;
    public WaveBar(Context context){ this(context,new Style(context.getSharedPreferences("settings",0))); }
    WaveBar(Context c,Style s){
        super(c); this.s=s; setPadding(0,0,0,0); setThumb(null); setBackground(null);
        setMax(10000); setContentDescription("Seek through track");
        p.setStrokeCap(Paint.Cap.ROUND);
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){
        super.onSizeChanged(w,h,ow,oh);
        if(w>0) gradient=new LinearGradient(0,0,w,0,s.a,s.b,Shader.TileMode.CLAMP);
    }
    void paletteChanged(){
        if(getWidth()>0)gradient=new LinearGradient(0,0,getWidth(),0,s.a,s.b,Shader.TileMode.CLAMP);
        invalidate();
    }
    @Override protected synchronized void onDraw(Canvas c){
        float w=getWidth(),h=getHeight(),mid=h/2;
        float end=w*getProgress()/getMax();
        boolean animate=live && s.motion!=4 && ValueAnimator.areAnimatorsEnabled();
        float time=animate?SystemClock.uptimeMillis()%100000L*.005f*s.rate:0;
        int n=Math.max(32,Math.min(100,(int)(w/(4.55f*getResources().getDisplayMetrics().density))));
        p.setStrokeWidth(w/n*.58f);
        for(int i=0;i<n;i++){
            float x=(i+.5f)*w/n;
            double v=abs(sin(i*9.8+seed*.1)*cos(i*.17)+.4*sin(.59*i+seed));
            float dy=(float)(mid*(.09+.48*v+.11*sin(time+i*.38)));
            dy=Math.max(2,dy);
            p.setColor(x<=end?Color.WHITE:mix(s.ink,s.bg,.68f));
            p.setShader(x<=end?gradient:null);
            c.drawLine(x,mid-dy,x,mid+dy,p);
        }
        p.setShader(null); p.setColor(s.active); p.setStrokeWidth(w/n*.67f);
        float x=Math.max(w/n*.4f,Math.min(w-w/n*.4f,end));
        c.drawLine(x,h*.07f,x,h*.93f,p);
        if(animate) postInvalidateDelayed(60);
    }
}
