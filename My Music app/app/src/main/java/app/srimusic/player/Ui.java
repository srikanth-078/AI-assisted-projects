package app.srimusic.player;

import android.animation.ValueAnimator;
import android.app.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.Locale;
import java.util.function.*;
import static android.view.ViewGroup.LayoutParams.*;
import static app.srimusic.player.Style.*;

/** Small native View builders shared by the player, library and settings. */
abstract class Ui extends Activity {
    Style s;
    MusicService music;
    Dialog dialog;
    LinearLayout sheetBody;
    int dp(float n){ return Math.round(n*getResources().getDisplayMetrics().density); }
    int height(){ return getResources().getConfiguration().screenHeightDp; }
    int width(){ return getResources().getConfiguration().screenWidthDp; }
    int px(int n){ return n<0?n:dp(n); }
    LinearLayout box(boolean vertical){
        LinearLayout l=new LinearLayout(this); l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    LinearLayout col(){ return box(true); }
    LinearLayout row(){ return box(false); }
    <T extends View> T add(LinearLayout parent,T view,int w,int h,float weight){
        parent.addView(view,new LinearLayout.LayoutParams(px(w),px(h),weight)); return view;
    }
    <T extends View> T add(LinearLayout parent,T view,int w,int h){ return add(parent,view,w,h,0); }
    <T extends View> T block(LinearLayout parent,T view,int h){ return add(parent,view,MATCH_PARENT,h); }
    <T extends View> T stretch(LinearLayout parent,T view){
        return parent.getOrientation()==LinearLayout.HORIZONTAL ? add(parent,view,0,MATCH_PARENT,1):add(parent,view,MATCH_PARENT,0,1);
    }
    void pad(View v,int x,int y){ v.setPadding(dp(x),dp(y),dp(x),dp(y)); }
    void gap(LinearLayout l,int n){ add(l,new Space(this),n,n); }
    TextView text(String label,float size,int color,boolean bold){
        TextView t=new TextView(this); t.setText(label); t.setTextSize(TypedValue.COMPLEX_UNIT_SP,size);
        t.setTag(R.id.tint_role,color==s.active?1:color==s.front?3:0); t.setTextColor(color); t.setIncludeFontPadding(false); t.setGravity(Gravity.CENTER_VERTICAL);
        t.setTypeface(Typeface.create(Typeface.SANS_SERIF,bold?650:400,false));
        t.setSingleLine(true); t.setHorizontallyScrolling(false); t.setEllipsize(TextUtils.TruncateAt.END); return t;
    }
    TextView note(String label){
        TextView t=text(label,14,s.muted,false); t.setSingleLine(false); t.setLineSpacing(dp(2),1.04f); return t;
    }
    TextView center(TextView v){ v.setGravity(Gravity.CENTER); return v; }
    void bind(ImageView v,int id,int tint,String desc) {
        v.setTag(R.id.tint_role,tint==s.active?1:tint==s.b?2:tint==s.front?3:0); v.setImageResource(id); v.setColorFilter(tint); v.setContentDescription(desc);
    }
    ImageView icon(int id,int size,int hit,int tint,String desc){
        ImageView v=new ImageView(this); v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bind(v,id,tint,desc); pad(v,(hit-size)/2,(hit-size)/2); return v;
    }
    boolean animate(){ return s.motion!=4 && ValueAnimator.areAnimatorsEnabled(); }
    // This listener observes touch feedback only. The View handles its own click.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    void click(View v,Runnable r){
        v.setOnClickListener(a->{ if(s.haptics) a.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); r.run(); });
        if(v.getBackground()==null) v.setBackground(new RippleDrawable(ColorStateList.valueOf(fade(s.ink,32)),null,shape(dp(25),Color.WHITE)));
        v.setOnTouchListener((view,e)->{
            if(ValueAnimator.areAnimatorsEnabled() && s.touch!=2) {
                boolean down=e.getActionMasked()==MotionEvent.ACTION_DOWN;
                if(down || e.getActionMasked()==MotionEvent.ACTION_UP || e.getActionMasked()==MotionEvent.ACTION_CANCEL){
                    int mode=s.touch==9 ? new int[]{0,1,3,4,5,6,7,8}[java.util.concurrent.ThreadLocalRandom.current().nextInt(8)]:s.touch;
                    float size=mode==0?.88f:mode==3?1.08f:mode==7?.84f:1;
                    view.animate().cancel();
                    view.animate().scaleX(down?(mode==5?1.05f:size):1).scaleY(down?(mode==5?.75f:size):1)
                        .rotation(down?(mode==4?-11:mode==7?38:0):0)
                        .rotationY(down && mode==8?58:0).translationY(down && mode==6?-dp(6):0)
                        .alpha(down && mode==1?.4f:1).setDuration(down?93:220)
                        .setInterpolator(down?new android.view.animation.DecelerateInterpolator():
                            new android.view.animation.OvershootInterpolator(1.25f)).start();
                }
            }
            return false;
        });
    }
    ImageView button(LinearLayout l,int id,int size,int hit,int tint,String desc,Runnable r){
        ImageView v=add(l,icon(id,size,hit,tint,desc),hit,hit); click(v,r); return v;
    }
    TextView primary(String label,Runnable r){
        TextView t=center(text(label,16,s.front,true)); t.setBackground(shape(dp(28),s.a,s.b)); pad(t,18,0); click(t,r); return t;
    }
    TextView chip(String label,boolean selected,Runnable r){
        TextView t=center(text(label,14,selected?s.front:s.ink,true)); pad(t,16,0);
        t.setBackground(selected?shape(dp(24),s.a,s.b):shape(dp(24),s.line)); click(t,r); return t;
    }
    EditText input(String hint,String value){
        EditText e=new EditText(this); e.setTextColor(s.ink); e.setHintTextColor(s.muted); e.setTextSize(16);
        e.setHint(hint); e.setSingleLine(true); e.setText(value); e.setSelection(value.length());
        e.setBackground(shape(dp(15),s.line)); pad(e,16,4); return e;
    }
    void watch(EditText e,Consumer<String> change){
        e.addTextChangedListener(new TextWatcher(){
            public void onTextChanged(CharSequence v,int a,int b,int c){ change.accept(v.toString()); }
            public void beforeTextChanged(CharSequence v,int a,int b,int c){}
            public void afterTextChanged(Editable e){}
        });
    }
    void keyboard(View v){
        v.requestFocus();
        v.postDelayed(()->getSystemService(InputMethodManager.class).showSoftInput(v,InputMethodManager.SHOW_IMPLICIT),150);
    }
    void hideKeyboard(){ if(getCurrentFocus()!=null) getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getCurrentFocus().getWindowToken(),0); }
    SeekBar slider(int max,int value,String name,IntConsumer change){
        SeekBar b=new SeekBar(this); b.setMax(max); b.setProgress(value); b.setContentDescription(name);
        b.setProgressTintList(ColorStateList.valueOf(s.active)); b.setProgressBackgroundTintList(ColorStateList.valueOf(s.line));
        b.setThumbTintList(ColorStateList.valueOf(s.active)); pad(b,12,0);
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int n,boolean user){ if(user)change.accept(n); }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        }); return b;
    }
    void closeSheet(){ if(dialog!=null){ dialog.dismiss(); dialog=null; } }
    LinearLayout sheet(String title){
        closeSheet();
        Dialog d=dialog=new Dialog(this,android.R.style.Theme_Material_Dialog_NoActionBar);
        d.setCanceledOnTouchOutside(true);
        LinearLayout root=col(); root.setGravity(Gravity.TOP);
        root.setBackground(shape(dp(26),mix(s.bg,s.ink,.072f)));
        root.setPadding(dp(16),dp(9),dp(16),dp(16));
        LinearLayout bar=block(root,row(),52);
        gap(bar,6);
        TextView titleView=stretch(bar,text(title,21,s.ink,true));
        button(bar,R.drawable.ic_x,22,46,s.muted,"Close",this::closeSheet);
        ScrollView scroll=new ScrollView(this){
            @Override protected void onMeasure(int w,int h){
                int limit=dp(Math.max(142,Math.round(height()*.8f)-86));
                super.onMeasure(w,MeasureSpec.makeMeasureSpec(Math.min(limit,MeasureSpec.getSize(h)),MeasureSpec.AT_MOST));
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        sheetBody=col(); sheetBody.setGravity(Gravity.TOP); scroll.addView(sheetBody);
        block(root,scroll,WRAP_CONTENT);
        d.setContentView(root);
        Window win=d.getWindow();
        win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT)); win.setGravity(Gravity.BOTTOM);
        win.setDimAmount(.57f); win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.show(); win.setLayout(dp(Math.min(530,width())),WRAP_CONTENT);
        if(Build.VERSION.SDK_INT>=30) root.setOnApplyWindowInsetsListener((v,in)->{
            int bottom=in.getInsets(WindowInsets.Type.navigationBars()).bottom;
            root.setPadding(dp(16),dp(9),dp(16),dp(16)+bottom); return in;
        });
        return sheetBody;
    }
    void description(String val){
        TextView t=note(val); pad(t,7,9); block(sheetBody,t,WRAP_CONTENT);
    }
    void heading(String val){
        TextView t=text(val,13,s.active,true); t.setLetterSpacing(.055f); pad(t,7,0);
        block(sheetBody,t,40);
    }
    LinearLayout option(int image,String name,String detail,Runnable action){
        LinearLayout l=block(sheetBody,row(),detail.isEmpty()?51:64); pad(l,5,0);
        add(l,icon(image,22,32,s.active,null),32,32); gap(l,10);
        LinearLayout v=stretch(l,col());
        block(v,text(name,16,s.ink,false),24);
        if(!detail.isEmpty())block(v,text(detail,13,s.muted,false),20);
        if(action!=null)click(l,()->{closeSheet(); action.run();});
        return l;
    }
    void choose(String title,String[] names,int now,IntConsumer save){
        sheet(title);
        for(int i=0;i<names.length;i++){
            final int k=i;
            LinearLayout l=option(i==now?R.drawable.ic_check:R.drawable.ic_disc_3,names[i],"",()->save.accept(k));
            if(i==now) l.setBackground(shape(dp(14),fade(s.a,38)));
        }
    }
    void confirm(String title,String body,String ok,Runnable done){
        sheet(title); description(body); gap(sheetBody,8);
        block(sheetBody,primary(ok,()->{closeSheet();done.run();}),52);
    }
    static String clock(long ms){
        long n=Math.max(0,ms/1000);
        return n>=3600 ? String.format(Locale.ROOT,"%d:%02d:%02d",n/3600,n/60%60,n%60)
            :String.format(Locale.ROOT,"%d:%02d",n/60,n%60);
    }
    static String count(int n){ return n+(n==1?" track":" tracks"); }
    void toast(String msg){ Toast.makeText(this,msg,Toast.LENGTH_SHORT).show(); }
    abstract void refresh();
    abstract void chooseFolder();
    abstract void openPage(int page);
}
