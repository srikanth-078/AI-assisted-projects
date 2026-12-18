package app.srimusic.player;

import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.*;
import static android.view.ViewGroup.LayoutParams.*;
import static app.srimusic.player.Style.*;

/** Artwork gallery and player customization. All saved images stay in private storage. */
abstract class Studio extends Controls {
    private static final String[] pool={"All artwork","Nature","Space","Peace","Vibe"};
    private static final int[] seconds={3,5,10,15,30,60};
    private static final String[] intervals={"3 seconds","5 seconds","10 seconds","15 seconds","30 seconds","1 minute"};
    private static final int GALLERY=0,MOTION=1,MEDIA=2;
    private int tab;
    private Artwork demo;
    private LinearLayout previewBox;
    private final TextView[] colorButtons=new TextView[3];

    @Override void applyTheme(){
        reload();customize();
    }
    private void reload(){
        s=new Style(music.settings);
        music.visualsChanged();refresh();
    }
    private void visualSetting(String key,int value){
        music.settings.edit().putInt(key,value).apply();
        reload();motion();
    }
    private void switchRow(int icon,String title,String details,String key,boolean defaultValue,Consumer<Boolean> changed){
        LinearLayout row=option(icon,title,details,null);
        Switch control=add(row,new Switch(this),WRAP_CONTENT,48);
        control.setContentDescription(title);
        control.setChecked(music.settings.getBoolean(key,defaultValue));
        control.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{s.active,s.muted}));
        control.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{fade(s.active,100),s.line}));
        control.setOnCheckedChangeListener((v,on)->{
            SharedPreferences.Editor edit=music.settings.edit().putBoolean(key,on);
            if(on && (key.equals("randomColors")||key.equals("randomArt")||key.equals("randomMove")))
                if(!music.settings.contains("visualSeed"))edit.putInt("visualSeed",new Random().nextInt(100000));
            edit.apply();changed.accept(on);
        });
        click(row,control::toggle);
    }
    @Override void colors(LinearLayout bar){
        for(int i=0;i<3;i++){
            int k=i;
            String key=new String[]{"a","b","bg"}[i],name=new String[]{"Accent","Glow","Canvas"}[i];
            TextView chip=colorButtons[i]=center(text(name,13,s.ink,true));
            chip.setTag(R.id.tint_role,0);
            click(chip,()->colorPicker(key,name,new int[]{s.a,s.b,s.bg}[k]));
            stretch(bar,chip);if(i<2)gap(bar,6);
        }
        colorSwatches();
        gap(sheetBody,9);
        switchRow(R.drawable.ic_shuffle,"Random colors","New accent and glow every 5 seconds","randomColors",false,v->{
            reload();colorSwatches();
        });
        switchRow(R.drawable.ic_paintbrush,"Match background","Tint the canvas with each color pair","dynamicBg",true,v->{
            reload();colorSwatches();
        });
    }
    void colorSwatches(){
        for(int i=0;i<3;i++){
            TextView t=colorButtons[i];
            if(t==null)continue;
            int color=i==0?s.a:i==1?s.b:s.bg;
            t.setTextColor(Color.luminance(color)>.21f?Color.BLACK:Color.WHITE);
            GradientDrawable draw=shape(dp(15),color);draw.setStroke(dp(1),s.line);t.setBackground(draw);
        }
    }
    @Override void pictureOptions(){
        option(R.drawable.ic_images,"Photos & background","Choose artwork or a wallpaper",this::photos);
        option(R.drawable.ic_smartphone,"App icon","Launcher, header and photo shortcut",this::appImages);
    }
    private void preview(){
        if(previewBox==null)return;
        previewBox.removeAllViews();
        demo=block(previewBox,new Artwork(this,s),151);
        demo.photo=Pictures.photo(s,SystemClock.elapsedRealtime());demo.meter=music.meter;
        demo.update(music.cover,true);
    }
    private void switchTabs(int index){
        tab=index;motion();
    }
    @Override void motion(){
        sheet("Artwork & motion");
        LinearLayout tabs=block(sheetBody,row(),41);
        for(int i=0;i<3;i++){
            int k=i;
            TextView item=chip(new String[]{"Artwork","Movement","Lock screen"}[i],i==tab,()->switchTabs(k));
            pad(item,0,0);item.setTextSize(13);stretch(tabs,item);if(i!=2)gap(tabs,5);
        }
        previewBox=block(sheetBody,col(),151);preview();
        if(tab==GALLERY)gallery();
        if(tab==MOTION)movement();
        if(tab==MEDIA)media();
        gap(sheetBody,12);block(sheetBody,primary("Done",this::closeSheet),50);
    }
    private void sliderOption(String name,String key,float start,int min,int max,Consumer<Float> update){
        TextView value=block(sheetBody,text("",14,s.ink,true),27);
        Consumer<Integer> set=n->value.setText(String.format(Locale.ROOT,"  %s   ·   %d%%",name,n));
        set.accept(Math.round(start*100));
        block(sheetBody,slider(max-min,Math.round(start*100)-min,name,n->{
            float v=(min+n)*.01f;
            set.accept(min+n); music.settings.edit().putFloat(key,v).apply();update.accept(v);
        }),42);
    }
    private void cycleSpeed(){
        int index=1;for(int i=0;i<seconds.length;i++)if(s.interval==seconds[i])index=i;
        final int current=index;
        option(R.drawable.ic_timer,"Shuffle interval",intervals[index],()->choose("Shuffle interval",intervals,current,
            i->visualSetting("interval",seconds[i])));
    }
    private void gallery(){
        switchRow(R.drawable.ic_shuffle,"Random artwork","Cycle through a collection","randomArt",false,v->{
            reload();preview();
        });
        int family=music.settings.getInt("family",0);
        option(R.drawable.ic_library,"Shuffle collection",pool[family],()->choose("Shuffle collection",pool,family,
            k->{music.settings.edit().putBoolean("randomArt",true).apply();visualSetting("family",k);}));
        cycleSpeed();
        option(R.drawable.ic_image_plus,"My photos","Pick a picture from this phone",this::photos);
        for(int g=0;g<5;g++){
            heading(families[g].toUpperCase(Locale.ROOT));
            int start=g==0?0:5+(g-1)*3,end=g==0?5:start+3;
            for(int first=start; first<end;first+=3){
                LinearLayout cards=block(sheetBody,row(),114);
                for(int j=0;j<3;j++){
                    int mode=first+j;
                    if(j>0)gap(cards,6);
                    if(mode>=end){stretch(cards,new Space(this));continue;}
                    boolean selected=mode==s.motion && !s.randomArt;
                    LinearLayout card=stretch(cards,col());card.setGravity(Gravity.CENTER);
                    GradientDrawable bg=shape(dp(18),s.bg);
                    if(selected)bg.setStroke(dp(2),s.active);
                    card.setBackground(bg);
                    Artwork thumb=block(card,new Artwork(this,s),79);thumb.fixed=mode;thumb.update(music.cover,false);
                    block(card,center(text(animations[mode],11.5f,selected?s.active:s.ink,true)),23);
                    click(card,()->{
                        music.settings.edit().putBoolean("randomArt",false).putInt("motion",mode).apply();
                        reload();closeSheet();toast(animations[mode]+" selected");
                    });
                }
                gap(sheetBody,7);
            }
        }
    }
    private void movement(){
        switchRow(R.drawable.ic_audio_waveform,"Move with music","Pulse with the song’s loudness and attacks","reactive",false,on->{
            reload();preview();
        });
        sliderOption("Music response","strength",s.strength,10,100,x->s.strength=x);
        switchRow(R.drawable.ic_move,"Random movement","Rotate, float, jumble, zoom and more","randomMove",false,on->{
            reload();preview();
        });
        cycleSpeed();
        option(R.drawable.ic_orbit,"Movement",s.randomMove?"Random":movements[s.movement],()->choose("Movement",movements,s.movement,k->{
            music.settings.edit().putBoolean("randomMove",false).apply();visualSetting("movement",k);
        }));
        sliderOption("Motion speed","rate",s.rate,25,250,x->s.rate=x);
        sliderOption("Movement amount","depth",s.depth,0,100,x->s.depth=x);
        description("Music response reads this MP3 on your phone. It starts when playback begins. Still and the system’s reduced motion setting pause movement.");
    }
    private void media(){
        switchRow(R.drawable.ic_lock,"Changing media art","Notification and lock screen","mediaFrames",false,on->{
            reload();preview();
        });
        switchRow(R.drawable.ic_image,"Show my photos","Allow custom artwork in public controls","mediaPhoto",false,on->{
            reload();preview();
        });
        description("During playback, Sri music sends a new picture about once per second while the screen is awake. Song covers appear in the corner. Your phone may crop the picture or keep a single frame.");
        description("This can use extra battery. Leave photos off to keep imported pictures out of the lock screen. Embedded song covers can still appear.");
    }
    private void pick(int slot){
        closeSheet();
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{startActivityForResult(i,Pictures.REQUEST+slot);}catch(ActivityNotFoundException e){toast("No image picker available");}
    }
    void imported(int slot,Uri uri){
        Context context=getApplicationContext();
        SharedPreferences prefs=getSharedPreferences("settings",MODE_PRIVATE);
        new Thread(()->{
            try{
                Pictures.put(context,slot,uri);
                if(slot<Pictures.PAPER){
                    if(uri!=null)prefs.edit().putInt("motion",Style.PHOTO).putInt("photoIndex",slot).putBoolean("randomArt",false).apply();
                    else if(Pictures.available()==0 && prefs.getInt("motion",0)==Style.PHOTO)prefs.edit().putInt("motion",0).apply();
                }
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()||music==null)return;
                    reload();if(slot==Pictures.LOGO)appImages();else photos();
                });
            }catch(Exception|OutOfMemoryError ex){runOnUiThread(()->toast("Couldn’t load that picture. Try a smaller JPEG or PNG."));}
        },"Sri picture import").start();
    }
    private ImageView imageView(Bitmap bitmap,int side){
        ImageView v=new ImageView(this);v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setBackground(shape(dp(16),s.line));v.setClipToOutline(true);
        if(bitmap!=null)v.setImageBitmap(bitmap);
        else {bind(v,R.drawable.ic_image_plus,s.muted,"Select photo");pad(v,side/3,side/3);}
        return v;
    }
    private void photos(){
        sheet("Photos & background");
        description("Choose a photo to use it as artwork. A resized copy stays on your phone. All artwork shuffle includes imported photos.");
        for(int i=0;i<4;i++){
            int slot=i; Bitmap img=Pictures.get(i);
            if(i==3)heading("PLAYER WALLPAPER");
            LinearLayout line=block(sheetBody,row(),79);
            ImageView picture=add(line,imageView(img,62),62,62);gap(line,12);
            LinearLayout detail=stretch(line,col());
            block(detail,text(i==3?"Background":"Photo "+(i+1),16,s.ink,true),23);
            boolean selected=i<3 && s.motion==Style.PHOTO && !s.randomArt && s.photoIndex==i;
            block(detail,text(img==null?"Choose image":i==3?"Change picture":selected?"Selected":"Use as artwork",13,selected?s.active:s.muted,false),22);
            click(line,()->{
                if(img==null || slot==3){pick(slot);return;}
                music.settings.edit().putInt("motion",Style.PHOTO).putInt("photoIndex",slot).putBoolean("randomArt",false).apply();
                reload();closeSheet();
            });
            if(img!=null){
                button(line,R.drawable.ic_pencil,20,42,s.muted,"Replace",()->pick(slot));
                button(line,R.drawable.ic_x,20,42,s.muted,"Remove copy",()->imported(slot,null));
            }
        }
        if(Pictures.get(Pictures.PAPER)!=null){
            heading("WALLPAPER OPACITY");
            block(sheetBody,slider(90,music.settings.getInt("paperAlpha",39),"Wallpaper opacity",n->{
                music.settings.edit().putInt("paperAlpha",n).apply();getWindow().getDecorView().invalidate();
                ViewGroup frame=findViewById(android.R.id.content);
                if(frame.getChildCount()>0)frame.getChildAt(0).invalidate();
            }),54);
        }
        option(R.drawable.ic_smartphone,"App icon","",this::appImages);
    }
    private void appImages(){
        sheet("App icon");
        heading("LAUNCHER ICON");
        int chosen=music.settings.getInt("launcher",0);
        LinearLayout icons=block(sheetBody,row(),100);
        for(int i=0;i<Pictures.icons.length;i++){
            int id=i;LinearLayout option=stretch(icons,col());option.setGravity(Gravity.CENTER);
            ImageView icon=add(option,new ImageView(this),58,58);icon.setImageResource(Pictures.icons[id]);
            gap(option,6);
            block(option,center(text(Pictures.names[i],13,i==chosen?s.active:s.ink,true)),22);
            click(option,()->{
                try{
                    Pictures.changeIcon(this,id);
                    music.settings.edit().putInt("launcher",id).apply();refresh();appImages();
                    toast("Icon changed. Your launcher may take a moment.");
                }catch(RuntimeException ex){toast("The launcher couldn’t change this icon.");}
            });
        }
        heading("PERSONAL IMAGE");
        Bitmap own=Pictures.get(Pictures.LOGO);
        LinearLayout line=block(sheetBody,row(),74);
        add(line,imageView(own,56),56,56);gap(line,12);
        stretch(line,text(own==null?"Use a photo in the header":"Change header photo",15,s.ink,true));
        click(line,()->pick(Pictures.LOGO));
        if(own!=null){
            button(line,R.drawable.ic_x,23,44,s.muted,"Remove photo",()->imported(Pictures.LOGO,null));
            option(R.drawable.ic_plus,"Add photo shortcut","Pin to the home screen",()->{
                try{if(!Pictures.pin(this,own))toast("This launcher doesn’t support pinned shortcuts.");}
                catch(RuntimeException e){toast("Couldn’t add a photo shortcut on this launcher.");}
            });
        }
        description("The four icons above change the launcher entry. A personal photo can be used in the player header and on a separate home screen shortcut.");
    }
}
