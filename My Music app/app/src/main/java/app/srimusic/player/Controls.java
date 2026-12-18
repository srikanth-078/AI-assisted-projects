package app.srimusic.player;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;
import static android.view.ViewGroup.LayoutParams.*;
import static app.srimusic.player.Style.*;

/** Actions work identically in the player, track rows and configurable shortcuts. */
abstract class Controls extends Ui {
    String playlist;
    int page;
    void doAction(int key){
        Track t=music.current();
        if(t==null) return;
        switch(s.mapping[key]){
            case 0: music.toggle(); break;
            case 1: music.step(1); break;
            case 2: music.step(-1); break;
            case 3: favorite(t); break;
            case 4: music.seek(music.position()+10000); break;
            case 5: music.seek(music.position()-10000); break;
            case 6: equalizer(); break;
            case 7: timer(); break;
            case 8: addTo(t); break;
            case 9: openPage(5); break;
            case 10: speed(); break;
            case 11: info(t); break;
            case 12: shuffle(); break;
            case 13: repeat(); break;
        }
    }
    void shuffle(){
        music.shuffle(); toast(music.queue.shuffled?"Shuffle on":"Original order");
    }
    void repeat(){
        music.repeat(); toast(new String[]{"Repeat off","Repeat all","Repeat one"}[music.queue.repeat]);
    }
    boolean loved(Track t){ return music.lib.favorites.contains(t.id); }
    void favorite(Track t){
        if(!music.lib.favorites.remove(t.id)) music.lib.favorites.add(t.id);
        music.lib.save(); refresh();
    }
    void more(){
        Track t=music.current();
        sheet(t==null?getString(R.string.app_name):t.title);
        if(t!=null){
            option(R.drawable.ic_timer,"Sleep timer",timerLabel(),this::timer);
            option(R.drawable.ic_gauge,"Playback speed",speedLabel(music.speed),this::speed);
            option(R.drawable.ic_sliders_vertical,"Equalizer & sound",music.mode,this::equalizer);
            option(R.drawable.ic_list_plus,"Add to playlist","",()->addTo(t));
            option(R.drawable.ic_list_music,"Play queue",count(music.queue.order.size()),()->openPage(5));
            option(R.drawable.ic_info,"Song info","",()->info(t));
            option(R.drawable.ic_repeat,"Loop a section",loopLabel(),this::loop);
        }
        option(R.drawable.ic_palette,"Customize","Colors, animations and controls",this::customize);
        folderOptions();
        if(t!=null) option(R.drawable.ic_circle_stop,"Stop playback","",music::stopPlayback);
        option(R.drawable.ic_circle_help,"About Sri music","",this::about);
    }
    void folderOptions(){
        if(music.lib.tree!=null) option(R.drawable.ic_refresh_cw,"Rescan folder",music.lib.name,()->music.scan(music.lib.tree));
        option(R.drawable.ic_folder_open,music.lib.tree==null?"Choose folder":"Change folder","MP3 files in one folder",this::chooseFolder);
    }
    void about(){
        sheet("Sri music 2.0");
        description("Play local MP3s from one folder at a time. Files in subfolders are skipped. Rescan after adding or removing songs.");
        description("Each folder has its own favorites, playlists and recent tracks. All settings stay on this device.");
        description("Use the palette to change colors, animations and gestures. Music response reads sound levels from the current MP3. The seek bar pattern is decorative. Sri music has no internet or recording permissions.");
        try (Scanner sc=new Scanner(getAssets().open("Lucide-LICENSE.txt"),"UTF-8")) {
            sc.useDelimiter("\\A"); if(sc.hasNext()) description(sc.next());
        } catch(Exception ignored){}
    }
    void rowMenu(Track t){
        sheet(t.title);
        option(R.drawable.ic_list_start,"Play next","",()->{
            if(t==music.current()) toast("Already selected");
            else { music.queue.after(t); refresh(); toast("Playing next"); }
        });
        option(R.drawable.ic_list_plus,"Add to playlist","",()->addTo(t));
        option(loved(t)?R.drawable.ic_heart_filled:R.drawable.ic_heart,loved(t)?"Remove from favorites":"Add to favorites","",()->favorite(t));
        option(R.drawable.ic_info,"Song info","",()->info(t));
        if(page==2 && playlist!=null){
            ArrayList<String> list=music.lib.playlists.get(playlist);
            int pos=list.indexOf(t.id);
            if(pos>0) option(R.drawable.ic_arrow_up,"Move up","",()->{Collections.swap(list,pos,pos-1); music.lib.save(); refresh();});
            if(pos>=0 && pos<list.size()-1) option(R.drawable.ic_arrow_down,"Move down","",()->{Collections.swap(list,pos,pos+1); music.lib.save(); refresh();});
            option(R.drawable.ic_trash_2,"Remove from playlist","",()->{list.remove(t.id); music.lib.save(); refresh();});
        }
    }
    void info(Track t){
        sheet("Song info");
        String bytes=t.size<0?"Unknown":android.text.format.Formatter.formatFileSize(this,t.size);
        String format="MP3  ·  "+bytes+(t.bitrate>0?"  ·  "+t.bitrate+" kbps":"");
        heading("TITLE"); description(t.title);
        heading("ARTIST"); description(t.byline("Unknown artist"));
        if(!t.album.isEmpty()){heading("ALBUM"); description(t.album);}
        option(R.drawable.ic_pencil,"Edit movie & artist","Saved in Sri music only",()->{
            sheet("Edit grouping");
            description("Use the same movie name for every song in a film. Clear a field to use its original tag.");
            EditText album=block(sheetBody,input("Album or movie",t.album),52);gap(sheetBody,10);
            EditText artist=block(sheetBody,input("Artist",t.artist),52);gap(sheetBody,16);
            block(sheetBody,primary("Save",()->{
                music.lib.label(t,album.getText().toString().trim(),artist.getText().toString().trim());
                closeSheet(); music.updateDetails(); openPage(1);
            }),50);
        });
        heading("FILE"); description(music.lib.name+" / "+t.file);
        description(format+(t.duration>0?"  ·  "+clock(t.duration):""));
    }
    void newList(String current,Track add,Consumer<String> complete){
        sheet(current==null?"New playlist":"Rename playlist");
        EditText e=block(sheetBody,input("Playlist name",current==null?"":current),52);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        gap(sheetBody,15);
        Runnable save=()->{
            String name=e.getText().toString().trim();
            if(name.isEmpty()){ e.setError("Enter a name"); return; }
            Map<String,ArrayList<String>> all=music.lib.playlists;
            for(String key:all.keySet()) if(key.equalsIgnoreCase(name) && !key.equals(current)){e.setError("Name already used");return;}
            ArrayList<String> ids=current==null?new ArrayList<>():all.remove(current);
            if(ids==null) return;
            if(add!=null) ids.add(add.id);
            all.put(name,ids); music.lib.save(); closeSheet(); complete.accept(name);
        };
        block(sheetBody,primary(current!=null?"Save name":add==null?"Create playlist":"Create and add",save),50);
        e.setOnEditorActionListener((v,id,event)->{save.run();return true;}); keyboard(e);
    }
    void addTo(Track t){
        sheet("Add to playlist");
        option(R.drawable.ic_circle_plus,"New playlist","",()->newList(null,t,name->{toast("Added to "+name);refresh();}));
        for(String key:music.lib.playlists.keySet()){
            ArrayList<String> ids=music.lib.playlists.get(key);
            boolean has=ids.contains(t.id);
            option(has?R.drawable.ic_check:R.drawable.ic_list_plus,key,has?"Already added":count(ids.size()),()->{
                if(!has) { ids.add(t.id); music.lib.save(); toast("Added to "+key); refresh(); }
            });
        }
    }
    void manageList(String key){
        sheet(key);
        option(R.drawable.ic_list_plus,"Edit tracks","",()->editList(key));
        option(R.drawable.ic_pencil,"Rename","",()->newList(key,null,name->{if(playlist!=null)playlist=name;refresh();}));
        option(R.drawable.ic_trash_2,"Delete playlist","",()->confirm("Delete playlist?","Your MP3 files will stay in their folder.","Delete",()->{
            music.lib.playlists.remove(key); music.lib.save(); playlist=null; refresh();
        }));
    }
    abstract void editList(String key);

    String speedLabel(float n){return new java.text.DecimalFormat("0.##").format(n)+"×";}
    void speed(){
        sheet("Playback speed");
        TextView title=block(sheetBody,center(text(speedLabel(music.speed),32,s.active,true)),55);
        SeekBar bar=block(sheetBody,slider(30,Math.round((music.speed-.5f)*20),"Playback speed",n->{
            float value=(10+n)/20f; title.setText(speedLabel(value)); music.setSpeed(value);
        }),52);
        LinearLayout line=block(sheetBody,row(),46);
        for(float n:new float[]{.5f,1,1.25f,1.5f,2}){
            TextView choice=chip(speedLabel(n),false,()->{bar.setProgress(Math.round(n*20-10)); music.setSpeed(n); title.setText(speedLabel(n));});
            pad(choice,0,0); stretch(line,choice); if(n<2)gap(line,5);
        }
        description("Speed changes in steps of 0.05×. Pitch stays the same.");
    }
    String timerLabel(){
        return music.sleepAtEnd?"End of song":music.sleepUntil==0?"Off":
            clock(Math.max(0,music.sleepUntil-SystemClock.elapsedRealtime()+999));
    }
    void timer(){
        sheet("Sleep timer");
        if(music.sleepUntil!=0 || music.sleepAtEnd) option(R.drawable.ic_x,"Cancel timer",timerLabel(),()->{music.setTimer(0);refresh();});
        option(R.drawable.ic_moon,"End of this song","",()->setTimer(-1));
        for(int n:new int[]{10,15,30,45,60,90}) option(R.drawable.ic_timer,n+" minutes","",()->setTimer(n));
        option(R.drawable.ic_plus,"Custom duration","",()->{
            sheet("Custom timer");
            EditText e=block(sheetBody,input("Minutes, 1 to 720",""),54); e.setInputType(InputType.TYPE_CLASS_NUMBER);
            gap(sheetBody,12);
            block(sheetBody,primary("Start timer",()->{
                int n=0; try{n=Integer.parseInt(e.getText().toString());}catch(Exception ignored){}
                if(n<1 || n>720){e.setError("Enter 1 to 720 minutes");return;}
                closeSheet(); setTimer(n);
            }),52); keyboard(e);
        });
    }
    void setTimer(int minutes){ music.setTimer(minutes); toast("Sleep timer · "+timerLabel()); refresh(); }
    String loopLabel(){
        return music.loopA<0?"Off":clock(music.loopA)+" – "+(music.loopB<0?"…":clock(music.loopB));
    }
    void loop(){
        sheet("A–B loop");
        description("Set A at the start of a section. Play or seek forward, then return here to set B. The section will repeat until you clear it or change songs.");
        option(R.drawable.ic_play,"Set A here",clock(music.position()),()->{
            music.loopA=music.position(); music.loopB=-1; toast("Start set at "+clock(music.loopA)); refresh();
        });
        if(music.loopA>=0) {
            option(R.drawable.ic_repeat,"Set B here",clock(music.position()),()->{
                int b=music.position();
                if(b-music.loopA<600){toast("Move at least 0.6 seconds past A");return;}
                music.sleepAtEnd=false; music.loopB=b; music.seek(music.loopA); refresh();
            });
            option(R.drawable.ic_x,"Clear loop",loopLabel(),()->{music.clearLoop();refresh();});
        }
    }
    void equalizer(){
        sheet("Equalizer");
        try {
            if(music.bands()==0 && !music.playing()){
                description("Pick a preset now. Start a track to see the equalizer bands available on your phone.");
                for(String preset:new String[]{"Flat","Bass","Vocals","Bright","Rock","Custom"})
                    option(preset.equals(music.mode)?R.drawable.ic_check:R.drawable.ic_sliders_vertical,preset,"",()->{
                        music.sound(preset);toast("Preset · "+preset);
                    });
                return;
            }
            if(music.bands()==0){
                description(music.playing()?"Android hasn’t provided an equalizer for this audio output.":"Start a track to check the available equalizer bands.");
                option(R.drawable.ic_headphones,"System sound effects","If your device supports them",()->{
                    try {startActivity(new android.content.Intent(android.media.audiofx.AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                        .putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION,music.audioSession())
                        .putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME,getPackageName()));}
                    catch(Exception e){toast("No system effects panel available");}
                });
                return;
            }
            String[] names={"Flat","Bass","Vocals","Bright","Rock","Custom"};
            for(int n=0;n<2;n++){
                LinearLayout line=block(sheetBody,row(),43);
                for(int i=0;i<3;i++){
                    String mode=names[n*3+i];
                    TextView item=chip(mode,mode.equals(music.mode),()->{music.sound(mode);equalizer();});
                    pad(item,0,0); if(i>0)gap(line,6); stretch(line,item);
                }
                gap(sheetBody,7);
            }
            TextView status=block(sheetBody,text("  "+music.mode+"  ·  "+music.bands()+" bands",14,s.active,true),36);
            int low=music.low(),high=music.high();
            for(int i=0;i<music.bands();i++){
                int hz=music.hz(i),v=music.level(i);
                String label=hz>=1000?new java.text.DecimalFormat("0.#").format(hz/1000f)+"k":String.valueOf(hz);
                LinearLayout line=block(sheetBody,row(),49);
                add(line,text(label+" Hz",13,s.ink,true),65,MATCH_PARENT);
                TextView value=center(text(db(v),12,s.muted,false));
                stretch(line,slider(high-low,v-low,label+" Hz",x->{
                    music.adjust(hz,x+low); value.setText(db(x+low)); status.setText(R.string.custom);
                }));
                add(line,value,59,MATCH_PARENT);
            }
            description("Move any band to save a custom mix. Flat turns off the equalizer.");
        } catch(RuntimeException e){description("Audio effects are unavailable for this output.");}
    }
    String db(int n){return String.format(Locale.ROOT,"%+.1f dB",n/100f);}

    void applyTheme(){
        s=new Style(music.settings); refresh(); customize();
    }
    void customize(){
        sheet("Customize");
        heading("THEMES");
        for(int row=0;row<2;row++){
            LinearLayout line=block(sheetBody,row(),70);
            for(int col=0;col<3;col++){
                int i=row*3+col;
                int[] colors=presets[i];
                LinearLayout swatch=stretch(line,col()); swatch.setGravity(Gravity.CENTER);
                GradientDrawable g=shape(dp(17),colors[0]);
                g.setStroke(dp(s.bg==colors[0] && s.a==colors[1] && s.b==colors[2]?2:1),s.bg==colors[0] && s.a==colors[1] && s.b==colors[2]?s.active:s.line);
                swatch.setBackground(g);
                View sample=add(swatch,new View(this),47,16); sample.setBackground(shape(dp(12),colors[1],colors[2]));
                gap(swatch,6);
                add(swatch,text(themes[i],12,Color.luminance(colors[0])>.4?Color.BLACK:Color.WHITE,true),WRAP_CONTENT,18);
                click(swatch,()->{ music.settings.edit().putInt("bg",colors[0]).putInt("a",colors[1]).putInt("b",colors[2]).putBoolean("randomColors",false).apply(); applyTheme(); });
                if(col<2) gap(line,8);
            }
            gap(sheetBody,8);
        }
        heading("YOUR COLORS");
        LinearLayout colors=block(sheetBody,row(),48);
        colors(colors);
        option(R.drawable.ic_sparkles,"Artwork & motion",s.randomArt?"Random artwork":animations[s.motion]+"  ·  "+speedLabel(s.rate),this::motion);
        pictureOptions();
        option(R.drawable.ic_pointer,"Gestures & shortcuts","Choose what taps, holds and swipes do",this::gestures);
        String[] effects=presses;
        option(R.drawable.ic_hand,"Button animation",effects[s.touch],()->choose("Button animation",effects,s.touch,k->{
            music.settings.edit().putInt("press",k).apply(); applyTheme();
        }));
        option(R.drawable.ic_waves,"Touch vibration",s.haptics?"On":"Off",()->{
            music.settings.edit().putBoolean("haptic",!s.haptics).apply();applyTheme();
        });
        option(R.drawable.ic_rotate_ccw,"Reset customization","",()->confirm("Restore defaults?","Reset colors, motion and controls. Keep your images, icon, playlists and sound settings.","Reset",()->{
            android.content.SharedPreferences.Editor edit=music.settings.edit();
            for(String key:new String[]{"a","b","bg","press","haptic","motion","rate","randomColors","dynamicBg","randomArt","randomMove","reactive","movement","strength","depth","interval","family","mediaFrames","mediaPhoto","paperAlpha"}) edit.remove(key);
            for(int i=0;i<defaults.length;i++)edit.remove("action"+i);
            edit.apply(); applyTheme();
        }));
    }
    void colorPicker(String key,String label,int old){
        sheet(label+" color");
        int[] rgb={Color.red(old),Color.green(old),Color.blue(old)};
        View preview=block(sheetBody,new View(this),78); preview.setBackground(shape(dp(16),old));
        gap(sheetBody,12);
        EditText hex=block(sheetBody,input("#RRGGBB",hex(old)),48);
        hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        SeekBar[] sliders=new SeekBar[3];
        for(int i=0;i<3;i++){
            int index=i;
            LinearLayout row=block(sheetBody,row(),50); add(row,text(new String[]{"Red","Green","Blue"}[i],14,s.muted,true),60,MATCH_PARENT);
            sliders[i]=stretch(row,slider(255,rgb[i],new String[]{"Red","Green","Blue"}[i],v->{
                rgb[index]=v; int c=Color.rgb(rgb[0],rgb[1],rgb[2]); hex.setText(hex(c)); preview.setBackground(shape(dp(16),c));
            }));
        }
        watch(hex,val->{
            if(!val.matches("#?[0-9a-fA-F]{6}")) return;
            int c=Color.parseColor("#"+val.replace("#",""));
            preview.setBackground(shape(dp(16),c)); rgb[0]=Color.red(c); rgb[1]=Color.green(c); rgb[2]=Color.blue(c);
            for(int i=0;i<3;i++) sliders[i].setProgress(rgb[i]);
        });
        block(sheetBody,primary("Apply color",()->{
            if(!hex.getText().toString().matches("#?[0-9a-fA-F]{6}")) {hex.setError("Use six hex digits");return;}
            int c=Color.rgb(rgb[0],rgb[1],rgb[2]);
            music.settings.edit().putInt(key,c).putBoolean("randomColors",false).apply();applyTheme();
        }),52);
    }
    String hex(int color){return String.format(Locale.ROOT,"#%06X",color&0xffffff);}
    abstract void motion();
    abstract void colors(LinearLayout bar);
    abstract void pictureOptions();
    void gestures(){
        sheet("Gestures & shortcuts");
        for(int i=0;i<gestures.length;i++){
            int k=i;
            option(actionIcons[s.mapping[i]],gestures[i],actions[s.mapping[i]],()->choose(gestures[k],actions,s.mapping[k],a->{
                music.settings.edit().putInt("action"+k,a).apply();s=new Style(music.settings);refresh();gestures();
            }));
        }
    }
}
