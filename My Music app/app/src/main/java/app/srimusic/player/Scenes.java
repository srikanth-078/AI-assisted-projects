package app.srimusic.player;

import android.graphics.*;
import static java.lang.Math.*;
import static app.srimusic.player.Style.*;

/** Drawn in artwork coordinates, with the disc center at 0,0. */
final class Scenes {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape=new Path();
    private final float[] points=new float[720];
    private int a,b,low,hi,scene;
    private Shader sky,shine,edge,planet;
    private float t,pulse;
    Scenes(){
        p.setStrokeCap(Paint.Cap.ROUND);
        java.util.Random random=new java.util.Random(256);
        for(int i=0;i<points.length;i++)points[i]=random.nextFloat();
    }
    private void color(int c){p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(c);}
    private void line(int c,float w){color(c);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(w);}
    private void dot(Canvas c,int col,float x,float y,float r){color(col);c.drawCircle(x,y,r,p);}
    private void prepare(int which,int accent,int glow){
        if(scene==which && a==accent && b==glow)return;
        scene=which; a=accent;b=glow;
        int k=which-5;
        int[] dark={0xff092029,0xff043456,0xff05202d,0xff170d3e,0xff150a22,0xff060724,
            0xff411d42,0xff193642,0xff112049,0xff0e0648,0xff100c29,0xff16082a};
        int[] light={0xff7ae2aa,0xff6ae3ff,0xff8adb67,0xff9282ff,0xffffaa53,0xffb884ff,
            0xffffb2a2,0xff8eeee3,0xff92dfff,0xffff4eb8,0xff4be8ff,0xffff6f93};
        low=dark[k];hi=mix(light[k],glow,.23f);
        sky=new LinearGradient(0,-330,0,330,new int[]{low,mix(low,hi,.80f),low},new float[]{0,.62f,1},Shader.TileMode.CLAMP);
        shine=new RadialGradient(0,0,330,new int[]{fade(hi,185),fade(hi,73),fade(hi,0)},null,Shader.TileMode.CLAMP);
        edge=new SweepGradient(0,0,new int[]{b,hi,a,hi,b},null);
        planet=new RadialGradient(-43,-122,278,new int[]{0xffffeed7,hi,mix(a,low,.48f),low},null,Shader.TileMode.CLAMP);
    }
    void draw(Canvas c,int which,int accent,int glow,float time,float beat){
        prepare(which,accent,glow);t=time;pulse=beat;
        c.save();
        float scale=.97f+.03f*beat;c.scale(scale,scale);
        color(0xffffffff);p.setShader(shine);
        c.save();c.scale(1.22f,1.22f);c.drawCircle(0,0,330,p);c.restore();
        c.save();
        shape.reset();shape.addCircle(0,0,316,Path.Direction.CW);c.clipPath(shape);
        color(low);c.drawPaint(p);
        if(which<=6 || which>=11 && which<=14){
            color(Color.WHITE);p.setShader(sky);c.drawRect(-320,-320,320,320,p);
        }else{color(Color.WHITE);p.setShader(shine);c.drawCircle(0,0,330,p);}
        stars(c,90,.5f);
        switch(which){
            case 5: forest(c,false);break;
            case 6: ocean(c);break;
            case 7: forest(c,true);break;
            case 8: saturn(c);break;
            case 9: eclipse(c);break;
            case 10: galaxy(c);break;
            case 11: lotus(c);break;
            case 12: garden(c);break;
            case 13: lake(c);break;
            case 14: city(c);break;
            case 15: tunnel(c);break;
            case 16: bloom(c);break;
        }
        c.restore();
        line(Color.WHITE,5);p.setShader(edge);c.drawCircle(0,0,317,p);
        line(fade(hi,105),2);c.drawCircle(0,0,330,p);
        c.rotate(t*17);
        line(Color.WHITE,5);p.setShader(edge);
        c.drawArc(-342,-342,342,342,-54,89,false,p);
        c.drawArc(-342,-342,342,342,126,89,false,p);
        dot(c,hi,342,0,7+beat*6);dot(c,a,-342,0,6);
        c.restore();
    }
    private void stars(Canvas c,int count,float drift){
        for(int i=0;i<count;i++){
            float x=points[3*i]*640-320+(float)sin(t*drift+i)*8;
            float y=points[3*i+1]*640-320;
            dot(c,fade(0xfffcf8ea,(int)(133+92*sin(i*3+t))),x,y,.6f+2.2f*points[i*3+2]);
        }
    }
    private void moon(Canvas c,float x,float y,float r){
        dot(c,fade(0xffffebbd,23),x,y,r*1.52f+10*pulse);
        dot(c,fade(0xffffebbd,52),x,y,r*1.19f+4*pulse);
        dot(c,0xffffefd2,x,y,r);
    }
    private void hills(Canvas c,float base,int layers){
        for(int k=0;k<layers;k++){
            shape.reset();shape.moveTo(-330,350);
            for(int x=-330;x<=330;x+=5){
                float y=base+50*k+(float)(38*sin(.015*x+k*2+t*.12)+17*cos(.028*x+k)+4*cos(.099*x)+3*sin(.135*x));
                shape.lineTo(x,y);
            }
            shape.lineTo(330,350);shape.close();color(mix(hi,low,.42f+.13f*k));c.drawPath(shape,p);
        }
    }
    private void tree(Canvas c,float x,float y,float h,int col){
        c.save();c.translate(x,y);c.skew((float)sin(t+x*.1)*.025f,0);
        color(col);c.drawRect(-h*.022f,-.86f*h,h*.022f,0,p);
        for(int i=0;i<5;i++){
            float w=h*(.085f+.034f*i),top=h*(-1+i*.137f);
            shape.reset();shape.moveTo(0,top);shape.lineTo(-w,top+h*.32f);shape.lineTo(0,top+h*.28f);
            shape.lineTo(w,top+h*.32f);shape.close();c.drawPath(shape,p);
        }
        c.restore();
    }
    private void forest(Canvas c,boolean night){
        moon(c,night?-80:64,night?-148:-115,night?54:82);
        hills(c,night?-8:-54,4);
        for(int k=0;k<3;k++){
            for(int i=0;i<27;i++){
                float x=-334+i*26+k*9;
                float y=132+73*k+(float)cos(.02*x)*19;
                tree(c,x,y,48+points[i+37*k]*85+abs(x)*.22f,mix(low,hi,.19f-k*.07f));
            }
        }
        color(0xff081821);c.drawRect(-330,245,330,343,p);
        tree(c,-195,286,480,0xff071823);tree(c,213,271,382,0xff0a1d29);
        if(night)for(int i=0;i<54;i++){
            float x=points[i]*564-282+(float)sin(i+t*.92)*25;
            float y=points[200+i]*448-181+(float)sin(i*3+t)*16;
            float r=2.6f+1.7f*(float)sin(t*2.3+i)+pulse*2;
            dot(c,0x26d2ff5a,x,y,4*r);dot(c,0xffe3ff90,x,y,r);
        }
    }
    private void ocean(Canvas c){
        moon(c,-53,-115,68);
        for(int k=0;k<11;k++){
            shape.reset();shape.moveTo(-330,346);
            for(int x=-330;x<=330;x+=6){
                float y=-12+32*k+(float)(sin(k+2*t+.018*x)*14+cos(t+k*.7+x*.047)*5);
                shape.lineTo(x,y);
            }
            shape.lineTo(330,346);shape.close();
            color(mix(hi,low,.13f+k*.082f));c.drawPath(shape,p);
            line(0x80d8fbff,2.5f);c.drawPath(shape,p);
        }
        ripples(c,-53,8);
        for(int i=0;i<4;i++){
            float x=83+i*29+(float)cos(t*.5+i)*18,y=-171+i*19;
            line(low,3.6f);shape.reset();shape.moveTo(x-17,y-6);
            shape.quadTo(x-6,y-10,x,y);shape.quadTo(x+5,y-9,x+17,y-7);c.drawPath(shape,p);
        }
    }
    private void ripples(Canvas c,float x,float y){
        for(int i=0;i<50;i++){
            float dx=x+(points[i]-.5f)*(28+2.35f*i)+(float)sin(i+t)*7;
            line(0x92fff6cb,2+points[75+i]*2);c.drawLine(dx-8,y+4*i,dx+12+points[i]*12,y+4*i,p);
        }
    }
    private void saturn(Canvas c){
        c.save();c.rotate(-21);
        float offset=9*(float)cos(t);c.translate(0,offset);
        for(int i=0;i<18;i++){
            line(mix(a,b,i/18f),3);c.drawOval(-260-i*3,-69-i*1.5f,260+i*3,69+i*1.5f,p);
        }
        color(Color.WHITE);p.setShader(planet);c.drawCircle(0,0,171,p);
        c.save();shape.reset();shape.addCircle(0,0,171,Path.Direction.CW);c.clipPath(shape);
        for(int i=0;i<21;i++){
            float y=-197+18*i+(float)sin(t+i)*3;
            line(fade(i%2==0?hi:low,50),4+points[i]*11); c.drawArc(-240,y-80,240,y+24,0,180,false,p);
        }
        c.restore();
        for(int i=0;i<18;i++){
            line(mix(hi,0xffffd0a5,i/18f),2.4f);c.drawArc(-260-i*3,-69-i*1.5f,260+i*3,69+i*1.5f,0,180,false,p);
        }
        c.restore();dot(c,0xffd6f1ff,(float)(223*cos(t*.35)), -209,18);
    }
    private void eclipse(Canvas c){
        c.save();c.rotate(t*6);
        for(int i=0;i<150;i++){
            c.rotate(2.4f);line(fade(hi,90),3);c.drawLine(0,-139,0,-171-(float)sin(i*4+t)*14-50*points[i]-25*pulse,p);
        }
        c.restore();
        for(int r=193;r>152;r-=3){line(fade(hi,28+(193-r)*3),7);c.drawCircle(0,0,r,p);}
        dot(c,0xffffeed3,0,0,163);
        dot(c,low,10*(float)sin(t*.5),6,156);
        dot(c,0xfffff9df,-103,-121,16+8*pulse);
        line(0xaaffebcc,3);c.drawLine(-205,-121,2,-121,p);
    }
    private void galaxy(Canvas c){
        c.save();c.rotate(t*9);
        for(int k=0;k<5;k++){
            c.rotate(72);
            for(int i=0;i<160;i++){
                float r=24+i*1.89f;
                double angle=.019*i+t*.06+points[i+k*65]*.39;
                float x=(float)cos(angle)*r,y=(float)sin(angle)*r;
                int base=mix(hi,a,points[i+70]);
                dot(c,fade(base,42),x,y,9+points[i]*10);
                dot(c,fade(0xfffaf6ff,173),x,y,points[i+45]*3.7f+.3f);
            }
        }
        moon(c,0,0,33+7*pulse);c.restore();
    }
    private void lotus(Canvas c){
        moon(c,0,-99,122);
        c.save();c.translate(0,122);c.scale(1+(.02f*(float)sin(t)+pulse*.08f),1);
        for(int row=0;row<3;row++){
            for(int j=-3;j<=3;j++){
                c.save();c.rotate(j*(26+row*5+(float)sin(t)*1.5f));
                float h=245-44*row;
                shape.reset();shape.moveTo(0,0);shape.cubicTo(-84,-83,-46,-h*.80f,0,-h);
                shape.cubicTo(46,-h*.80f,84,-83,0,0);
                color(mix(low,b,.42f+row*.26f));c.drawPath(shape,p);
                line(0xcaffefb7,3);c.drawPath(shape,p);c.restore();
            }
        }
        c.restore();dot(c,0xffffe3a9,0,107,21);ripples(c,0,136);
    }
    private void garden(Canvas c){
        moon(c,82,-156,60);
        hills(c,-28,3);
        for(int i=0;i<9;i++){
            line(fade(hi,105),2);c.drawOval(-134-24*i,120-9*i,134+24*i,190+9*i,p);
        }
        for(int i=0;i<4;i++){
            float r=134-28*i,x=(float)sin(i*4+t*.55)*13,y=123-63*i-i*(4-i)*6;
            color(mix(low,hi,.085f*i));c.drawOval(x-r,y-42,x+r,y+43,p);
            line(fade(0xffeafffa,195),4);c.drawArc(x-r+13,y-37,x+r-12,y+37,194,104,false,p);
        }
        for(int i=0;i<14;i++){
            float x=points[i]*500-250+21*(float)cos(i+t), y=(points[41+i]*690+t*22)%690-350;
            c.save();c.translate(x,y);c.rotate(i*23+t*35);color(hi);c.drawOval(-6,-12,6,12,p);c.restore();
        }
    }
    private void lake(Canvas c){
        moon(c,0,-107,91);
        hills(c,-4,3);color(low);c.drawRect(-320,66,320,320,p);
        for(int i=0;i<40;i++){
            float x=(points[i]*590)-295;
            line(fade(hi,105),3);c.drawLine(x-24,76+i*6,x+24,76+i*6,p);
        }
        ripples(c,0,66);
        for(int i=0;i<7;i++){tree(c,-249+18*i,98,280-i*28,0xff0a1233);tree(c,249-17*i,88,238-i*25,0xff0a1233);}
    }
    private void city(Canvas c){
        dot(c,0xffffbf85,0,-100,135);
        for(int i=0;i<12;i++){line(mix(hi,low,.18f),2+i*.85f);c.drawLine(-150,-151+i*16,150,-151+i*16,p);}
        for(int i=0;i<22;i++){
            float x=-330+i*31,y=35-points[i+110]*185-65*pulse;
            color(mix(low,a,.12f*points[i]));c.drawRect(x,y,x+33,77,p);
            for(float win=y+11;win<64;win+=17){color((i%3==0)?0xaa84faff:0xccff77bb);c.drawRect(x+5,win,x+11,win+4,p);}
        }
        color(0xff0a0732);c.drawRect(-320,76,320,340,p);
        line(a,2);for(int k=-9;k<=9;k++)c.drawLine(k*20,77,k*145,330,p);
        line(b,2.7f);for(int i=0;i<11;i++){float y=77+(float)pow((i+t*1.4)%11,2)*2.34f;c.drawLine(-320,y,320,y,p);}
    }
    private void tunnel(Canvas c){
        c.save();c.rotate(t*14);
        for(int i=0;i<21;i++){
            float f=((i+t*2)%21)/21f, r=12+f*f*413+11*pulse;
            c.rotate(4.4f+(float)sin(t)*2);
            line(mix(a,hi,f),2+5*f);shape.reset();
            for(int j=0;j<6;j++){
                float x=r*(float)cos(j*PI/3),y=r*(float)sin(j*PI/3);
                if(j==0)shape.moveTo(x,y);else shape.lineTo(x,y);
            }
            shape.close();c.drawPath(shape,p);
        }c.restore();
    }
    private void bloom(Canvas c){
        c.save();c.rotate(t*9);
        for(int i=0;i<60;i++){
            c.rotate(6);float y=(float)(132+76*pow(sin(i*PI/12+t*.9),2)+43*pow(sin(i*.9+t*1.5),2)+41*pulse);
            int col=mix(hi,a,points[i]);line(fade(col,50),16);c.drawLine(0,-65,0,-y,p);
            line(col,7);c.drawLine(0,-78,0,-y,p);dot(c,0xffffefc6,0,-y-14,3.8f);
        }
        dot(c,low,0,0,75);line(hi,4);c.drawCircle(0,0,59+8*pulse,p);c.restore();
    }
}
