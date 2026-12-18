package app.srimusic.player;

import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import java.nio.*;
import java.util.concurrent.*;

/**
 * Reads a short window of the selected file with a separate decoder. We use the
 * player's position to sample this window, so speed changes and seeks stay aligned.
 * No microphone, audio capture permission, or audio from other apps is involved.
 */
final class PulseMeter {
    static final int STEP=32, SPAN=46080;
    private final ExecutorService decoder=Executors.newSingleThreadExecutor();
    private final Context context;
    private volatile Window current, next;
    private volatile Track unavailable;
    private long lastRead;
    private float level;
    private Track last;
    private final MusicService music;
    PulseMeter(MusicService s){context=s.getApplicationContext();music=s;}
    static final class Window {
        final Track track;
        final int from;
        final float[] peaks=new float[SPAN/STEP];
        volatile int through=-1;
        volatile boolean cancelled,complete;
        Window(Track track,int start){this.track=track; from=Math.max(0,start-350);}
        boolean covers(Track t,int pos){return track==t && pos>=from && pos<from+SPAN;}
        float at(int pos){
            int i=(pos-from)/STEP;
            if(i<0 || i>=peaks.length || i>through)return 0;
            float now=peaks[i];
            if(i>0)now=Math.max(now,peaks[i-1]*.70f);
            if(i>1)now=Math.max(now,peaks[i-2]*.38f);
            float background=0; int count=0;
            for(int k=i-3;k>=Math.max(i-16,0);k--){background+=peaks[k];count++;}
            float onset=Math.max(0,now-background/Math.max(1,count));
            return Math.min(1,now*1.8f+onset*3.4f);
        }
        void push(int ms,float energy){
            int i=(ms-from)/STEP;
            if(i<0 || i>=peaks.length)return;
            peaks[i]=Math.max(peaks[i],energy);
            through=Math.max(through,i);
        }
    }
    static float rms(ShortBuffer samples){
        if(!samples.hasRemaining())return 0;
        double sum=0;int n=samples.remaining();
        while(samples.hasRemaining()){double v=samples.get()/32768.0;sum+=v*v;}
        return (float)Math.sqrt(sum/n);
    }
    private Window start(Track t,int at){
        Window window=new Window(t,at);
        decoder.execute(()->read(window)); return window;
    }
    float value(){
        if(!music.playing() || decoder.isShutdown())return 0;
        Track t=music.current(); if(t==null || t==unavailable)return 0;
        long now=SystemClock.uptimeMillis();
        if(last==t && now-lastRead<25)return level;
        if(last!=t){level=0;last=t;}
        lastRead=now;
        int pos=music.position();
        if(next!=null && next.covers(t,pos) && (current==null || !current.covers(t,pos))){
            if(current!=null)current.cancelled=true;
            current=next;next=null;
        }
        if(current==null || !current.covers(t,pos)){
            clear(); current=start(t,pos);
        }
        int end=current.from+SPAN;
        if(next==null && pos>end-5000 && t.duration>end) next=start(t,end);
        float target=current.at(pos);
        level=target>level?target:level*.56f+target*.44f;
        return level;
    }
    void clear(){
        if(current!=null)current.cancelled=true;
        if(next!=null)next.cancelled=true;
        current=next=null;level=0;
    }
    void close(){clear();decoder.shutdownNow();}
    private void read(Window w){
        if(w.cancelled)return;
        MediaExtractor ex=null;MediaCodec codec=null;
        try{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            ex=new MediaExtractor();ex.setDataSource(context,w.track.uri,null);
            MediaFormat fmt=null;String mime=null;
            for(int i=0;i<ex.getTrackCount();i++){
                MediaFormat f=ex.getTrackFormat(i);
                String m=f.getString(MediaFormat.KEY_MIME);
                if(m!=null && m.startsWith("audio/")){ex.selectTrack(i);fmt=f;mime=m;break;}
            }
            if(fmt==null)throw new IllegalArgumentException();
            if(w.from>0)ex.seekTo(w.from*1000L,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            codec=MediaCodec.createDecoderByType(mime);
            codec.configure(fmt,null,null,0);codec.start();
            boolean eos=false; int waiting=0;
            int rate=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels=fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            while(!w.cancelled && !Thread.currentThread().isInterrupted() && waiting<150){
                if(!eos){
                    int id=codec.dequeueInputBuffer(3000);
                    if(id>=0){
                        ByteBuffer buf=codec.getInputBuffer(id);buf.clear();
                        int size=ex.readSampleData(buf,0);
                        long us=ex.getSampleTime();
                        if(size<=0 || us/1000>w.from+SPAN+150L){
                            codec.queueInputBuffer(id,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);eos=true;
                        }else {codec.queueInputBuffer(id,0,size,us,0); ex.advance();}
                    }
                }
                int id=codec.dequeueOutputBuffer(info,5000);
                if(id==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    MediaFormat format=codec.getOutputFormat();
                    rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE);channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if(format.containsKey(MediaFormat.KEY_PCM_ENCODING) && format.getInteger(MediaFormat.KEY_PCM_ENCODING)!=AudioFormat.ENCODING_PCM_16BIT)
                        throw new IllegalStateException("Unsupported PCM format");
                }else if(id>=0){
                    waiting=0;
                    if(info.size>1){
                        ByteBuffer block=codec.getOutputBuffer(id);
                        block.position(info.offset);block.limit(info.offset+info.size);
                        ShortBuffer samples=block.slice().order(ByteOrder.nativeOrder()).asShortBuffer();
                        int stride=Math.max(1,rate*channels*STEP/1000);
                        while(samples.hasRemaining()){
                            int ms=(int)(info.presentationTimeUs/1000)+1000*samples.position()/(rate*channels);
                            ShortBuffer chunk=samples.slice();
                            chunk.limit(Math.min(stride,samples.remaining()));
                            w.push(ms,rms(chunk));samples.position(samples.position()+chunk.limit());
                        }
                    }
                    codec.releaseOutputBuffer(id,false);
                    if((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
                }else waiting++;
            }
            if(!w.cancelled && w.through<0)unavailable=w.track;
        }catch(Exception|LinkageError ignored){
            if(!w.cancelled)unavailable=w.track;
        }finally{
            if(codec!=null)try{codec.release();}catch(Exception ignored){}
            if(ex!=null)try{ex.release();}catch(Exception ignored){}
            w.complete=true;
        }
    }
}
