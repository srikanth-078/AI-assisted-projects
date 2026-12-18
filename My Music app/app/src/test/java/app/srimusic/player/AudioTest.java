package app.srimusic.player;
import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowMediaPlayer;
import org.robolectric.shadows.util.DataSource;
import android.os.Looper;
import android.net.Uri;
import java.util.*;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class AudioTest {
    @org.junit.Before public void filesProvider(){
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("app.srimusic.player.fixture",new Fixtures());
    }
    static final Uri uri=Uri.parse("content://app.srimusic.player.fixture/tree/TestMusic");
    @Test public void files() {
        Library l=Library.scan(RuntimeEnvironment.getApplication(),uri);
        assertEquals(3,l.tracks.size());
        assertEquals("Track1.mp3",l.tracks.get(0).file);
        assertEquals("Track2.MP3",l.tracks.get(1).file);
        assertEquals("Track10.mp3",l.tracks.get(2).file);
        l.remember(l.tracks.get(1));l.remember(l.tracks.get(0));l.remember(l.tracks.get(1));
        l.favorites.add(l.tracks.get(0).id);
        l.playlists.put("Test",new ArrayList<>(l.recent));l.save();
        Library restored=Library.scan(RuntimeEnvironment.getApplication(),uri);
        restored.loadLists();
        assertEquals(l.recent,restored.recent);assertEquals(l.playlists,restored.playlists);
        assertEquals(2,restored.recent.size());assertEquals(l.favorites,restored.favorites);
        Library other=Library.scan(RuntimeEnvironment.getApplication(),Uri.parse("content://app.srimusic.player.fixture/tree/FolderB"));
        other.loadLists();
        assertTrue(other.favorites.isEmpty());assertTrue(other.recent.isEmpty());assertTrue(other.playlists.isEmpty());
    }
    void waitFor(int ms){ Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS); }
    @Test public void playback(){
        MusicService service=Robolectric.buildService(MusicService.class).create().get();
        Library l=service.lib=Library.scan(service,uri);
        for(Track t:l.tracks) ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(service,t.uri),new ShadowMediaPlayer.MediaInfo(2000,10));
        service.select(l.tracks,l.tracks.get(0));waitFor(500);
        assertTrue(service.playing());assertTrue(service.position()>0);
        service.pause();assertFalse(service.playing());int paused=service.position();waitFor(200);assertEquals(paused,service.position());
        service.play();waitFor(1700);assertSame(service.current(),l.tracks.get(1));
        service.step(-1);waitFor(100);assertSame(service.current(),l.tracks.get(0));
        service.step(1);waitFor(100);assertSame(service.current(),l.tracks.get(1));
        service.setTimer(-1);waitFor(2500);assertFalse(service.playing());assertSame(service.current(),l.tracks.get(1));
        service.play();waitFor(500);service.queue.repeat=2;service.setTimer(1);waitFor(60500);
        assertFalse(service.playing());assertEquals(0,service.sleepUntil);
        service.stopPlayback();
    }
}
