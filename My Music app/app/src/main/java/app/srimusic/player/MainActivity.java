package app.srimusic.player;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;
import static app.srimusic.player.Style.*;

public final class MainActivity extends Studio {
    private static final String[] TABS={"Player","Tracks","Playlists","Favorites","Recent","Queue"};
    private static final int[] ICONS={R.drawable.ic_disc_3,R.drawable.ic_audio_lines,R.drawable.ic_list_music,R.drawable.ic_heart,R.drawable.ic_clock_3};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private LinearLayout root,body;
    private TextView song,byline,elapsed,total,status;
    private ImageView play,heart,shuffle,repeat,mute,miniIcon;
    private WaveBar wave;
    private SeekBar gain;
    private Artwork art;
    private ListView list;
    private Songs adapter;
    private final CoverLoader thumbnails=new CoverLoader();
    private int browse;
    private String collection;
    private GroupAdapter groups;
    private GridView grid;
    private final String[] modes={"Songs","Albums","Artists"};
    private int oldGain=85, sort=0;
    private boolean dragging,visible,bound,searching;
    private String query="",editing;
    private final LinkedHashSet<String> selection=new LinkedHashSet<>();
    private Library displayed;
    private Track drawn;
    private final ServiceConnection connection=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName name,IBinder binder){
            music=((MusicService.LocalBinder)binder).get();
            s=new Style(music.settings);
            if(visible) music.listener=MainActivity.this::changed;
            refresh();
        }
        @Override public void onServiceDisconnected(ComponentName name){ music=null; }
    };
    // Change existing controls in place. Rebuilding every five seconds would
    // lose list positions, interrupt scrubbing and close the keyboard.
    private final Runnable colorTick=new Runnable(){
        public void run(){
            if(!visible)return;
            long now=SystemClock.elapsedRealtime();
            int oldA=s.a,oldB=s.b,oldBg=s.bg;
            if(s.updateColors(now)){
                root.invalidate();
                tintViews(root,oldA,oldB,oldBg);
                if(dialog!=null && dialog.isShowing()){
                    tintViews(sheetBody,oldA,oldB,oldBg);
                    colorSwatches();
                }
                if(wave!=null)wave.paletteChanged();
                if(gain!=null){
                    android.content.res.ColorStateList tint=android.content.res.ColorStateList.valueOf(s.active);
                    gain.setThumbTintList(tint); gain.setProgressTintList(tint);
                }
            }
            long slot=now%5000;
            handler.postDelayed(this,!s.cycle?650:slot<900?58:5000-slot);
        }
    };
    private void tintViews(View v,int oldA,int oldB,int oldBg){
        Object role=v.getTag(R.id.tint_role);
        if(role instanceof Integer && (int)role!=0){
            int clr=(int)role==1?s.active:(int)role==2?s.b:s.front;
            if(v instanceof TextView)((TextView)v).setTextColor(clr);
            else if(v instanceof ImageView)((ImageView)v).setColorFilter(clr);
        }
        if(v.getBackground() instanceof android.graphics.drawable.GradientDrawable){
            android.graphics.drawable.GradientDrawable d=(android.graphics.drawable.GradientDrawable)v.getBackground();
            int[] pair=d.getColors();
            if(pair!=null && pair.length==2){
                if(pair[0]==oldA && pair[1]==oldB)d.setColors(new int[]{s.a,s.b});
                else if(pair[0]==mix(oldBg,oldA,.16f))d.setColors(new int[]{mix(s.bg,s.a,.16f),mix(s.bg,s.b,.09f)});
            }
        }
        if(v instanceof Artwork)v.invalidate();
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int k=0;k<group.getChildCount();k++)tintViews(group.getChildAt(k),oldA,oldB,oldBg);
        }
    }
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(visible){
                if(music!=null && wave!=null && !dragging) updateTime();
                handler.postDelayed(this,300);
            }
        }
    };
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        s=new Style(getSharedPreferences("settings",MODE_PRIVATE));
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        root=col(); root.setGravity(Gravity.TOP); root.setBackground(new Backdrop(s));
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,in)->{
                Insets i=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                root.setPadding(i.left,i.top,i.right,i.bottom); return in;
            });
        }
        if(Build.VERSION.SDK_INT>=33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::back);
        setContentView(root);
        stretch(root,center(text(getString(R.string.app_name),29,s.active,true)));
        bound=bindService(new Intent(this,MusicService.class),connection,BIND_AUTO_CREATE);
    }
    @Override protected void onStart(){
        super.onStart();visible=true;
        if(music!=null){
            music.listener=this::changed;
            if(displayed!=music.lib) changed(MusicService.LIBRARY); else sync();
        }
        handler.post(tick);handler.post(colorTick);
    }
    @Override protected void onStop(){
        visible=false; handler.removeCallbacks(tick);handler.removeCallbacks(colorTick);
        if(music!=null){music.listener=null; music.savePosition();}
        super.onStop();
    }
    @Override protected void onDestroy(){
        closeSheet();
        thumbnails.close();
        if(bound) unbindService(connection);
        super.onDestroy();
    }
    // API 33+ uses the OnBackInvokedDispatcher registered in onCreate.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed(){back();}
    private void back(){
        if(music==null){finish(); return;}
        if(editing!=null){editing=null;searching=false;query="";refresh();}
        else if(searching){searching=false;query="";hideKeyboard();refresh();}
        else if(collection!=null){collection=null; refresh();}
        else if(page==1 && browse!=0){setBrowse(0);}
        else if(playlist!=null) openPage(2);
        else if(page!=0) openPage(0);
        else moveTaskToBack(true);
    }
    @Override void chooseFolder(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        i.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        if(music.lib.tree!=null)i.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,music.lib.tree);
        try { startActivityForResult(i,44); } catch(ActivityNotFoundException e){toast("Your phone needs a folder picker.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request>=Pictures.REQUEST && request<=Pictures.REQUEST+Pictures.LOGO){
            if(result==RESULT_OK && data!=null && data.getData()!=null)imported(request-Pictures.REQUEST,data.getData());
            return;
        }
        if(request!=44 || result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri tree=data.getData();
        try {
            getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(music!=null) music.scan(tree);
            else getSharedPreferences("settings",MODE_PRIVATE).edit().putString("tree",tree.toString()).apply();
        } catch(SecurityException ex){toast("Choose a local folder and allow access.");}
    }
    private void changed(int type){
        if(type==MusicService.PICTURES){
            if(Pictures.get(Pictures.LOGO)!=null || Pictures.get(Pictures.PAPER)!=null || Pictures.available()!=0)refresh();
            return;
        }
        if(type==MusicService.LIBRARY){
            closeSheet(); openPage(music.current()==null?0:1);
        } else if(music.current()==null || displayed!=music.lib) refresh();
        else sync();
    }
    @Override void openPage(int n){
        hideKeyboard(); collection=null;
        if(n==1)browse=music.settings.getInt("browse",0);
        playlist=null; editing=null; page=n; query="";searching=false;
        refresh();
        if(animate() && body!=null){
            body.setAlpha(.48f); body.setTranslationY(dp(10));
            body.animate().translationY(0).alpha(1).setDuration(200).start();
        }
    }
    @Override void editList(String key){
        page=2; editing=playlist=key; query=""; searching=false; selection.clear();
        selection.addAll(music.lib.playlists.get(key)); refresh();
    }
    private void windowStyle(){
        root.setBackground(new Backdrop(s));
        if(Build.VERSION.SDK_INT>=30){
            int both=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController c=getWindow().getInsetsController();
            if(c!=null)c.setSystemBarsAppearance(s.light?both:0,both);
        }
    }
    @Override void refresh(){
        if(music==null) return;
        int top=list==null?0:list.getFirstVisiblePosition();
        int offset=list==null || list.getChildCount()==0?0:list.getChildAt(0).getTop();
        int lastPage=body==null?-1:(int)body.getTag();
        boolean restore=lastPage==page && editing==null;
        if(displayed!=music.lib)thumbnails.reset();
        displayed=music.lib; drawn=null; dragging=false; groups=null;grid=null;
        root.removeAllViews(); windowStyle();
        wave=null; art=null; play=heart=shuffle=repeat=mute=miniIcon=null;
        song=byline=elapsed=total=status=null; adapter=null;list=null;gain=null;
        body=stretch(root,col()); body.setTag(page); body.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        if(music.current()==null){ header(body); welcome(); return; }
        if(page==0) player();
        else { library(); if(editing==null) mini(); }
        if(editing==null) navigation();
        sync();
        if(restore && list!=null && top>0) list.setSelectionFromTop(top,offset);
    }
    private void header(LinearLayout parent){
        LinearLayout bar=block(parent,row(),height()<670?51:62); pad(bar,12,0);
        ImageView logo=new ImageView(this); logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap custom=Pictures.get(Pictures.LOGO);
        if(custom==null){
            logo.setImageResource(Pictures.logos[music.settings.getInt("launcher",0)]);
            add(bar,logo,48,48); logo.setScaleX(1.23f);logo.setScaleY(1.23f);
        }else{
            gap(bar,6);add(bar,logo,35,35);gap(bar,8);
            logo.setBackground(shape(dp(18),s.panel));logo.setClipToOutline(true);logo.setImageBitmap(custom);
        }
        TextView brand=stretch(bar,text(getString(R.string.app_name),25,s.ink,true)); brand.setLetterSpacing(-.045f);
        button(bar,R.drawable.ic_palette,23,48,s.ink,"Customize",this::customize);
        button(bar,R.drawable.ic_ellipsis_vertical,24,44,s.ink,"More options",this::more);
    }
    private void welcome(){
        ScrollView scroll=stretch(body,new ScrollView(this)); scroll.setFillViewport(true);
        LinearLayout content=col(); content.setGravity(Gravity.CENTER); scroll.addView(content);
        int artSize=Math.min(Math.max(170,(int)(height()*.43)),385);
        art=block(content,new Artwork(this,s),artSize); art.update(null,true);
        gap(content,12);
        boolean empty=music.lib.tree!=null, loading=music.scanning;
        TextView h=center(text(loading?"Finding your music…":empty?"No MP3s here":"Your music, your way",Math.min(30,width()/12f),s.ink,true));
        h.setLetterSpacing(-.036f); block(content,h,52);
        TextView details=center(note(loading?"Reading the selected folder":empty?
            "Add MP3 files directly to "+music.lib.name+" and rescan, or choose another folder.":
            "Choose a folder on your phone to play the MP3s inside it."));
        pad(details,36,5);block(content,details,WRAP_CONTENT); gap(content,25);
        if(!loading){
            LinearLayout cta=add(content,row(),Math.min(248,width()-54),58); cta.setGravity(Gravity.CENTER);
            cta.setBackground(shape(dp(35),s.a,s.b));click(cta,this::chooseFolder);
            add(cta,icon(R.drawable.ic_folder_open,23,30,s.front,null),30,30); gap(cta,6);
            add(cta,text("Choose folder",17,s.front,true),WRAP_CONTENT,40);
            gap(content,13);
            if(empty) add(content,chip("Rescan folder",false,()->music.scan(music.lib.tree)),180,46);
            else {
                TextView caption=center(text("Offline  ·  No ads  ·  No account",13,s.muted,false));
                block(content,caption,38);
            }
        }
        gap(content,32);
    }
    private void hold(View control,int key){
        control.setOnLongClickListener(v->{doAction(key);return true;});
    }
    private void player(){
        header(body);
        ScrollView scroll=stretch(body,new ScrollView(this)); scroll.setFillViewport(true); scroll.setVerticalScrollBarEnabled(false);
        LinearLayout stack=col(); stack.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL); scroll.addView(stack);
        boolean small=height()<725; int maxWidth=Math.min(width(),530);
        art=add(stack,new Artwork(this,s),MATCH_PARENT,small?162:232,1);
        art.meter=music.meter;
        art.setContentDescription("Track artwork. Tap to "+actions[s.mapping[0]].toLowerCase(Locale.ROOT));
        gesturesOnArt();
        LinearLayout controls=add(stack,col(),maxWidth,WRAP_CONTENT);
        int edge=width()<350?16:25; pad(controls,edge,0);
        LinearLayout title=block(controls,row(),small?60:73);
        LinearLayout info=stretch(title,col());
        song=block(info,text("",width()<355?23:27,s.ink,true),37); song.setLetterSpacing(-.028f);
        byline=block(info,text("",15,s.muted,false),24);
        click(info,()->info(music.current()));
        gap(title,7); heart=button(title,R.drawable.ic_heart,28,47,s.ink,"Favorite",()->favorite(music.current()));
        hold(heart,9);
        gap(controls,small?4:13);
        wave=block(controls,new WaveBar(this,s),small?38:48);
        wave.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            int target;
            @Override public void onProgressChanged(SeekBar b,int value,boolean user){
                if(user && music.current()!=null){
                    target=(int)((long)value*music.current().duration/10000); elapsed.setText(clock(target));
                    if(!dragging)music.seek(target);
                }
            }
            public void onStartTrackingTouch(SeekBar b){ dragging=true; target=music.position(); }
            public void onStopTrackingTouch(SeekBar b){ dragging=false; music.seek(target); }
        });
        LinearLayout times=block(controls,row(),24);
        elapsed=add(times,text("",12,s.muted,true),WRAP_CONTENT,MATCH_PARENT);
        status=stretch(times,center(text("",12,s.active,true)));click(status,this::more);
        total=add(times,text("",12,s.muted,true),WRAP_CONTENT,MATCH_PARENT);
        gap(controls,small?4:12);
        int playSize=small?66:76,side=width()<350?44:50;
        LinearLayout buttons=block(controls,row(),playSize+6);
        shuffle=button(buttons,R.drawable.ic_shuffle,22,44,s.muted,"Shuffle",this::shuffle);
        stretch(buttons,new Space(this));
        hold(button(buttons,R.drawable.ic_skip_back,30,side,s.ink,"Previous track",()->music.step(-1)),7);
        stretch(buttons,new Space(this));
        play=button(buttons,R.drawable.ic_play,32,playSize,s.front,"Play",music::toggle);
        play.setBackground(shape(dp(45),s.a,s.b)); play.setElevation(dp(7));
        hold(play,5);hold(shuffle,10);
        stretch(buttons,new Space(this));
        hold(button(buttons,R.drawable.ic_skip_forward,30,side,s.ink,"Next track",()->music.step(1)),8);
        stretch(buttons,new Space(this));
        repeat=button(buttons,R.drawable.ic_repeat,22,44,s.muted,"Repeat",this::repeat);
        hold(repeat,11);
        gap(controls,small?5:14);
        LinearLayout volume=block(controls,row(),50);
        mute=button(volume,R.drawable.ic_volume_2,22,42,s.muted,"Mute",()->{
            if(music.volume>0){oldGain=music.volume; music.setVolume(0);}else music.setVolume(oldGain);
            gain.setProgress(music.volume); volumeIcon();
        });
        gain=stretch(volume,slider(100,music.volume,"Player volume",n->{music.setVolume(n);volumeIcon();}));
        hold(mute,12);
        hold(button(volume,actionIcons[s.mapping[6]],22,42,s.muted,actions[s.mapping[6]],()->doAction(6)),13);
        gap(controls,small?2:12);
    }
    private void volumeIcon(){
        boolean quiet=music.volume==0;
        bind(mute,quiet?R.drawable.ic_volume_x:R.drawable.ic_volume_2,s.muted,quiet?"Unmute":"Mute");
    }
    // Single taps are confirmed by GestureDetector, which calls performClick below.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void gesturesOnArt(){
        GestureDetector detector=new GestureDetector(this,new GestureDetector.SimpleOnGestureListener(){
            public boolean onDown(MotionEvent ev){return true;}
            public boolean onSingleTapConfirmed(MotionEvent ev){if(art!=null)art.performClick(); return true;}
            public boolean onDoubleTap(MotionEvent ev){doAction(1);return true;}
            public void onLongPress(MotionEvent ev){doAction(2);}
            public boolean onFling(MotionEvent first,MotionEvent last,float vx,float vy){
                if(first==null) return false;
                float dx=last.getX()-first.getX();
                if(Math.abs(dx)<dp(46) || Math.abs(vx)<=Math.abs(vy))return false;
                doAction(dx<0?3:4);return true;
            }
        });
        art.setOnClickListener(v->doAction(0)); art.setOnTouchListener((v,event)->detector.onTouchEvent(event));
    }
    private void navigation(){
        LinearLayout nav=block(root,row(),height()<660?60:72);
        nav.setBackgroundColor(mix(s.bg,s.ink,.045f)); pad(nav,3,0);
        for(int i=0;i<ICONS.length;i++){
            int pos=i; boolean selected=i==page;
            LinearLayout tab=stretch(nav,col()); tab.setGravity(Gravity.CENTER);
            int tint=selected?s.active:s.muted;
            ImageView icon=icon(ICONS[i],22,28,tint,null); add(tab,icon,28,28);
            gap(tab,3);
            TextView label=center(text(TABS[i],width()<365?10.5f:11.5f,tint,selected));
            block(tab,label,17); tab.setSelected(selected); click(tab,()->openPage(pos));
        }
    }
    private void mini(){
        LinearLayout wrap=block(body,col(),76);pad(wrap,12,5);
        LinearLayout m=block(wrap,row(),64);
        m.setBackground(shape(dp(18),mix(s.bg,s.a,.16f),mix(s.bg,s.b,.09f)));
        pad(m,7,0);click(m,()->openPage(0));
        miniIcon=add(m,icon(R.drawable.ic_disc_3,30,46,s.active,null),46,46);
        gap(m,5);
        LinearLayout title=stretch(m,col());
        song=block(title,text("",15,s.ink,true),22);byline=block(title,text("",12,s.muted,false),19);
        play=button(m,R.drawable.ic_play,22,44,s.ink,"Play",music::toggle);
        button(m,R.drawable.ic_skip_forward,22,44,s.ink,"Next track",()->music.step(1));
    }
    private void updateTime(){
        Track t=music.current();
        if(t==null || wave==null) return;
        int ms=music.position();
        wave.setProgress(t.duration<=0?0:(int)(ms*10000L/t.duration));
        elapsed.setText(clock(ms)); total.setText(t.duration>0?clock(t.duration):"–:––");
        ArrayList<String> info=new ArrayList<>();
        if(music.speed!=1) info.add(speedLabel(music.speed));
        if(music.sleepUntil>0 || music.sleepAtEnd)info.add("Sleep "+timerLabel());
        if(music.loopA>=0)info.add("A–B "+loopLabel());
        if(info.isEmpty())info.add((music.queue.index+1)+" / "+music.queue.order.size());
        status.setText(String.join("  ·  ",info));
    }
    private void sync(){
        Track t=music.current(); if(t==null)return;
        if(song!=null){
            song.setText(t.title); byline.setText(t.byline(music.lib.name));
            bind(play,music.active()?R.drawable.ic_pause:R.drawable.ic_play,page==0?s.front:s.ink,music.active()?"Pause":"Play");
        }
        if(art!=null && wave!=null){
            if(t!=drawn && animate()){
                art.setScaleX(.9f); art.setScaleY(.9f); art.setAlpha(.6f);
                art.animate().scaleX(1).scaleY(1).alpha(1).setDuration(320).start();
            }
            art.update(music.cover,music.playing());
            boolean fav=loved(t);
            bind(heart,fav?R.drawable.ic_heart_filled:R.drawable.ic_heart,fav?s.b:s.ink,fav?"Remove favorite":"Favorite");
            shuffle.setTag(R.id.tint_role,music.queue.shuffled?1:0);shuffle.setColorFilter(music.queue.shuffled?s.active:s.muted);
            shuffle.setBackground(shape(dp(23),music.queue.shuffled?fade(s.a,34):Color.TRANSPARENT));
            bind(repeat,music.queue.repeat==2?R.drawable.ic_repeat_1:R.drawable.ic_repeat,
                music.queue.repeat!=0?s.active:s.muted,new String[]{"Repeat off","Repeat all","Repeat one"}[music.queue.repeat]);
            repeat.setBackground(shape(dp(23),music.queue.repeat!=0?fade(s.a,34):Color.TRANSPARENT));
            wave.live=music.playing(); wave.seed=t.file.hashCode(); wave.invalidate();
            volumeIcon(); if(!dragging)updateTime();
        }
        if(miniIcon!=null){
            if(music.cover!=null){miniIcon.setTag(R.id.tint_role,0);miniIcon.clearColorFilter();miniIcon.setImageBitmap(music.cover); pad(miniIcon,3,3);}
            else { bind(miniIcon,R.drawable.ic_disc_3,s.active,null); pad(miniIcon,8,8); }
        }
        if(adapter!=null) adapter.rebuild();
        if(groups!=null)groups.rebuild();
        drawn=t;
    }
    private TextView counter;
    private void library(){
        Library lib=music.lib;
        boolean edit=editing!=null, playlists=page==2 && playlist==null;
        LinearLayout bar=block(body,row(),62); pad(bar,12,0);
        if(playlist!=null || page==5 || collection!=null) button(bar,R.drawable.ic_arrow_left,23,44,s.ink,"Back",this::back);
        else gap(bar,7);
        String title=edit?"Edit tracks":playlist!=null?playlist:collection!=null?collection:TABS[page];
        TextView name=stretch(bar,text(title,playlist!=null || collection!=null?22:27,s.ink,true)); name.setLetterSpacing(-.034f);
        if(!playlists && page!=5)button(bar,searching?R.drawable.ic_x:R.drawable.ic_search,22,45,s.ink,"Search",()->{
            searching=!searching;query=""; hideKeyboard(); refresh();
        });
        if(page==1 && (browse==0 || collection!=null)){
            button(bar,R.drawable.ic_arrow_down_wide_narrow,22,45,s.ink,"Sort",()->choose("Sort tracks",
                new String[]{"File name","Song title","Artist","Duration"},sort,n->{sort=n;refresh();}));
        }
        if(playlist!=null && !edit)button(bar,R.drawable.ic_list_plus,24,46,s.active,"Edit tracks",()->editList(playlist));
        if(!edit)button(bar,R.drawable.ic_ellipsis_vertical,24,43,s.ink,"More options",()->{
            if(playlist!=null) manageList(playlist);
            else if(page==4 && !lib.recent.isEmpty())confirm("Clear history?","This clears recent tracks for "+lib.name+".","Clear history",()->{lib.recent.clear();lib.save();refresh();});
            else more();
        });
        if(playlists){playlists();return;}
        if(page==1 && collection==null){
            LinearLayout tabs=block(body,row(),51);pad(tabs,16,5);
            for(int i=0;i<3;i++){
                final int index=i;
                if(i>0)gap(tabs,7);
                TextView tab=chip(modes[i],i==browse,()->setBrowse(index));
                pad(tab,1,0);stretch(tabs,tab);
            }
        }
        if(searching){
            LinearLayout wrap=block(body,row(),56);pad(wrap,15,3);
            EditText search=stretch(wrap,input("Song, album, artist or file",query));
            watch(search,v->{query=v.trim(); if(adapter!=null)adapter.rebuild(); if(groups!=null)groups.rebuild();}); keyboard(search);
        }
        LinearLayout detail=block(body,row(),54); pad(detail,17,3);
        if(page==1){
            add(detail,icon(R.drawable.ic_folder_open,19,27,s.active,null),27,38); gap(detail,4);
            click(detail,()->{sheet(lib.name);folderOptions();});
        }
        counter=stretch(detail,text("",14,s.muted,false));
        if(page==1 && browse!=0 && collection==null){
            grid=new GridView(this);grid.setNumColumns(width()>600?3:2);grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
            grid.setHorizontalSpacing(dp(13));grid.setVerticalSpacing(dp(15));grid.setClipToPadding(false);
            pad(grid,16,6);grid.setVerticalScrollBarEnabled(false);
            groups=new GroupAdapter();grid.setAdapter(groups); stretch(body,grid);groups.rebuild();
            return;
        }
        if(!edit && page!=5) {
            TextView playAll=chip("Play all",true,()->{
                if(adapter.tracks.isEmpty()){toast("No tracks here");return;}
                if(music.queue.shuffled)music.shuffle();
                music.select(new ArrayList<>(adapter.tracks),adapter.tracks.get(0)); openPage(0);
            });
            add(detail,playAll,94,39);
        } else if(page==5){
            add(detail,chip("Current",false,()->list.setSelection(music.queue.index)),100,39);
        }
        FrameLayout frame=stretch(body,new FrameLayout(this));
        list=new ListView(this); list.setDivider(null);list.setVerticalScrollBarEnabled(false);
        list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        frame.addView(list);
        LinearLayout empty=col();empty.setGravity(Gravity.CENTER);pad(empty,28,8);
        frame.addView(empty,new FrameLayout.LayoutParams(MATCH_PARENT,MATCH_PARENT));
        String[] blanks={"","No matching tracks","Pick songs for this playlist","No favorites yet","No recent tracks","Queue is empty"};
        String[] hints={"","Try another search.","Add a few tracks to get started.","Tap the heart next to a song to save it here.","Songs you play will appear here.",""};
        add(empty,icon(searching?R.drawable.ic_search:ICONS[Math.min(4,page)],40,60,s.active,null),60,60);
        block(empty,center(text(searching?blanks[1]:blanks[page],19,s.ink,true)),40);
        block(empty,center(note(searching?hints[1]:hints[page])),WRAP_CONTENT);
        if(playlist!=null && !searching && !edit){gap(empty,18);add(empty,primary("Add tracks",()->editList(playlist)),175,50);}
        list.setEmptyView(empty);
        adapter=new Songs(); list.setAdapter(adapter);adapter.rebuild();
        if(page==5)list.setSelection(Math.max(0,music.queue.index-1));
        if(edit){
            LinearLayout actions=block(body,row(),70);pad(actions,17,9);
            add(actions,chip("Cancel",false,this::back),100,49);gap(actions,12);
            stretch(actions,primary("Save tracks",()->{
                lib.playlists.put(editing,new ArrayList<>(selection));lib.save(); editing=null;
                query="";searching=false;hideKeyboard();refresh();
            }));
        }
    }
    private void setBrowse(int mode){
        music.settings.edit().putInt("browse",mode).apply();
        browse=mode;collection=null;query="";searching=false;hideKeyboard();refresh();
    }
    private class GroupAdapter extends BaseAdapter {
        List<Albums> data=Collections.emptyList();
        void rebuild(){
            data=Albums.group(music.lib.tracks,browse,query);
            counter.setText(String.format(Locale.ROOT,"%s  ·  %d %s",music.lib.name,data.size(),modes[browse].toLowerCase(Locale.ROOT)));
            notifyDataSetChanged();
        }
        public int getCount(){return data.size();}
        public Albums getItem(int i){return data.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int n,View old,ViewGroup parent){
            Albums g=getItem(n);
            LinearLayout card=old instanceof LinearLayout?(LinearLayout)old:col();
            ImageView photo;
            if(old==null){
                card.setGravity(Gravity.TOP);
                photo=new ImageView(MainActivity.this);
                int size=(Math.min(width(),1200)-32-(width()>600?26:13))/(width()>600?3:2);
                block(card,photo,size);gap(card,7);
                block(card,text("",16,s.ink,true),23);
                block(card,text("",12.5f,s.muted,false),20);
                block(card,text("",12,s.active,true),20);
            }else photo=(ImageView)card.getChildAt(0);
            photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int inset=Math.max(16,(Math.min(width(),1200)-44)/(width()>600?9:6)); pad(photo,inset,inset);
            int color=mix(s.a,s.b,Math.floorMod(g.title.hashCode(),11)/10f);
            photo.setBackground(shape(dp(18),mix(s.bg,color,.45f),mix(s.bg,color,.09f)));
            bind(photo,browse==1?R.drawable.ic_album:R.drawable.ic_user_round,s.ink,null);
            thumbnails.load(photo,g.songs,null);
            ((TextView)card.getChildAt(2)).setText(g.title);((TextView)card.getChildAt(3)).setText(g.subtitle(browse));
            ((TextView)card.getChildAt(4)).setText(count(g.songs.size()));
            click(card,()->{collection=g.title;query="";searching=false;hideKeyboard();refresh();});
            return card;
        }
    }
    private void playlists(){
        LinearLayout addBar=block(body,row(),70);pad(addBar,18,9);
        stretch(addBar,primary("＋  New playlist",()->newList(null,null,this::editList)));
        ScrollView scroll=stretch(body,new ScrollView(this));
        LinearLayout lists=col();scroll.addView(lists); pad(lists,12,8);
        if(music.lib.playlists.isEmpty()){
            gap(lists,50);
            block(lists,center(text("Make your first playlist",21,s.ink,true)),46);
            block(lists,center(note("Pick tracks from "+music.lib.name+" and arrange them in your own order.")),WRAP_CONTENT);
        }
        for(String key:music.lib.playlists.keySet()){
            LinearLayout line=block(lists,row(),78);pad(line,7,0);
            ImageView glyph=icon(R.drawable.ic_list_music,25,48,s.front,null);
            glyph.setBackground(shape(dp(16),s.a,s.b));add(line,glyph,48,48);gap(line,14);
            LinearLayout info=stretch(line,col());
            block(info,text(key,18,s.ink,true),26); block(info,text(count(music.lib.playlists.get(key).size()),14,s.muted,false),22);
            click(line,()->{playlist=key;refresh();});
            button(line,R.drawable.ic_ellipsis_vertical,23,46,s.muted,"Manage "+key,()->manageList(key));
        }
    }
    private class Songs extends BaseAdapter {
        final ArrayList<Track> tracks=new ArrayList<>();
        void rebuild(){
            Library lib=music.lib;
            tracks.clear();
            if(editing!=null || page==1){
                tracks.addAll(lib.tracks);
                if(page==1 && collection!=null)tracks.removeIf(t->!Albums.label(t,browse).equalsIgnoreCase(collection));
                if(sort==1) tracks.sort((a,b)->Queue.compareNames(a.title,b.title));
                if(sort==2) tracks.sort((a,b)->Queue.compareNames(a.artist,b.artist));
                if(sort==3) tracks.sort(Comparator.comparingInt(t->t.duration));
            }else if(page==2)tracks.addAll(lib.resolve(lib.playlists.get(playlist)));
            else if(page==3)tracks.addAll(lib.resolve(lib.favorites));
            else if(page==4)tracks.addAll(lib.resolve(lib.recent));
            else if(page==5)tracks.addAll(music.queue.order);
            if(!query.isEmpty()){
                String q=query.toLowerCase(Locale.ROOT);
                tracks.removeIf(t->!Albums.matches(t,q));
            }
            String label=editing!=null?getString(R.string.selected,selection.size()):(page==1?lib.name+"  ·  ":"")+count(tracks.size());
            counter.setText(label);
            notifyDataSetChanged();
        }
        @Override public int getCount(){return tracks.size();}
        @Override public Track getItem(int n){return tracks.get(n);}
        @Override public long getItemId(int n){return n;}
        @Override public View getView(int n,View recycled,ViewGroup parent){
            Track t=getItem(n); Holder h;
            if(recycled==null)h=new Holder(); else h=(Holder)recycled.getTag();
            boolean edit=editing!=null, selected=edit?selection.contains(t.id):music.current()==t;
            if(selected) h.line.setBackground(shape(dp(17),fade(s.a,30)));
            else h.line.setBackground(null);
            int tone=mix(s.a,s.b,Math.floorMod(t.file.hashCode(),9)/8f);
            h.symbol.setBackground(shape(dp(13),mix(s.bg,tone,.2f)));
            h.symbol.setScaleType(ImageView.ScaleType.FIT_CENTER);pad(h.symbol,11,11);
            bind(h.symbol,selected?(edit?R.drawable.ic_check:R.drawable.ic_audio_lines):R.drawable.ic_music_2,
                contrast(tone,s.bg)>2.9f?tone:s.active,null);
            if(!edit || !selected)thumbnails.load(h.symbol,Collections.singletonList(t),music.current()==t?music.cover:null);
            else thumbnails.load(h.symbol,Collections.emptyList(),null);
            h.title.setTag(R.id.tint_role,selected?1:0);h.title.setText(t.title); h.title.setTextColor(selected?s.active:s.ink);
            String sub=t.byline(music.lib.name)+(t.duration>0?"  ·  "+clock(t.duration):"");
            h.subtitle.setText(sub);
            boolean fav=loved(t);
            bind(h.star,fav?R.drawable.ic_heart_filled:R.drawable.ic_heart,fav?s.b:s.muted,fav?"Remove favorite":"Favorite");
            h.star.setVisibility(edit?View.GONE:View.VISIBLE);
            bind(h.more,edit?(selected?R.drawable.ic_check:R.drawable.ic_plus):R.drawable.ic_ellipsis_vertical,s.muted,edit?"Toggle track":"Track options");
            Runnable pick=()->{
                if(!selection.remove(t.id))selection.add(t.id);
                counter.setText(getString(R.string.selected,selection.size())); notifyDataSetChanged();
            };
            click(h.star,()->favorite(t)); click(h.more,edit?pick:()->rowMenu(t));
            click(h.line,edit?pick:()->{
                if(page==5)music.jump(n); else music.select(new ArrayList<>(tracks),t);
                openPage(0);
            });
            return h.frame;
        }
    }
    private class Holder {
        final LinearLayout frame=row(),line;
        final TextView title,subtitle;
        final ImageView symbol,star,more;
        Holder(){
            frame.setTag(this);pad(frame,10,1);
            line=add(frame,row(),MATCH_PARENT,70);pad(line,8,0);
            symbol=add(line,icon(R.drawable.ic_music_2,23,46,s.active,null),46,46);gap(line,13);
            LinearLayout names=stretch(line,col());
            title=block(names,text("",16,s.ink,true),24); subtitle=block(names,text("",13,s.muted,false),22);
            star=add(line,icon(R.drawable.ic_heart,20,44,s.muted,"Favorite"),44,44);
            more=add(line,icon(R.drawable.ic_ellipsis_vertical,20,38,s.muted,"Track options"),38,44);
        }
    }
}
