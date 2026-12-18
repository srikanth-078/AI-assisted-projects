package app.srimusic.player;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class QueueTest {
    private final List<String> names=Arrays.asList("Song 1.mp3","Song 2.MP3","Song 10.mp3");
    private final Queue<String> queue=new Queue<>();

    @Test public void extensionAndType() {
        assertTrue(Queue.accepts("A track.Mp3",false));
        for (String name:Arrays.asList("mp3","a.mp3.zip","example.ogg","song.m4a","a.mp3 ",null)) {
            assertFalse(Queue.accepts(name,false));
        }
        assertFalse(Queue.accepts("A folder.mp3",true));
    }
    @Test public void fileOrder() {
        List<String> files=new ArrayList<>(names);
        Collections.reverse(files); files.sort(Queue::compareNames);
        assertEquals(names,files);
        assertTrue(Queue.compareNames("2.mp3","111111111111111111111.mp3")<0);
    }
    @Test public void sequentialPlaybackStopsButManualButtonsWrap() {
        queue.set(names,null);
        assertEquals(names.get(0),queue.current());
        assertTrue(queue.advance(1,true)); assertEquals(names.get(1),queue.current());
        assertTrue(queue.advance(1,true)); assertEquals(names.get(2),queue.current());
        assertFalse(queue.advance(1,true)); assertTrue(queue.advance(1,false));
        assertEquals(names.get(0),queue.current());
        assertTrue(queue.advance(-1,false)); assertEquals(names.get(2),queue.current());
    }
    @Test public void repeatOneAndAll() {
        queue.set(names,names.get(2)); queue.repeat=1;
        assertTrue(queue.advance(1,true)); assertEquals(names.get(0),queue.current());
        queue.repeat=2; assertTrue(queue.advance(1,true)); assertEquals(names.get(0),queue.current());
        queue.advance(1,false); assertEquals(names.get(1),queue.current());
    }
    @Test public void shuffleKeepsCurrentAndRestoresOrder() {
        for(int i=0;i<50;i++){
            queue.set(names,names.get(1)); queue.shuffle(true);
            assertEquals(names.get(1),queue.current());
            Set<String> played=new HashSet<>();
            do {assertTrue(played.add(queue.current()));} while(queue.advance(1,true));
            assertEquals(3,played.size());
            String song=queue.current();queue.shuffle(false);assertEquals(names,queue.order);assertEquals(song,queue.current());
        }
    }
    @Test public void playNextAndPlaylistSnapshot(){
        ArrayList<String> original=new ArrayList<>(names);
        queue.set(original,names.get(1)); original.clear();
        queue.after(names.get(0)); assertEquals(names.get(1),queue.current()); assertEquals(3,queue.order.size());
        queue.advance(1,true); assertEquals(names.get(0),queue.current());
        queue.after("Extra.mp3"); queue.advance(1,true); assertEquals("Extra.mp3",queue.current());
    }
    @Test public void emptyAndOneItem(){
        queue.set(Collections.emptyList(),null); queue.shuffle(true); assertNull(queue.current());
        assertFalse(queue.advance(-1,false)); queue.after("Only.mp3");
        assertEquals("Only.mp3",queue.current());assertFalse(queue.advance(1,true));
    }
}
