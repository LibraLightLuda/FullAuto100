package dev.fullauto.mobile;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class RunQueueTest {
    @Test public void versionComparison() {
        assertTrue(Releases.newer("1.10.0","1.9.4"));
        assertFalse(Releases.newer("1.0.0","1.0.0"));
        assertFalse(Releases.newer("0.9.9","1.0.0"));
    }
    @Test public void ordersAndDeduplicates() {
        List<String> selection = new ArrayList<>(Arrays.asList("b","a","b","c"));
        RunQueue q = new RunQueue(selection, false);
        selection.clear();
        assertFalse(q.prize);
        assertEquals("b", q.current());
        assertFalse(q.advance("c"));
        assertTrue(q.advance("b"));
        assertFalse(q.advance("b"));
        assertEquals("a", q.current());
        assertTrue(q.advance("a"));
        assertEquals("3 / 3",q.progress());
        assertTrue(q.advance("c"));
        assertNull(q.current());
    }
    @Test public void cancelRejectsLateFinish() {
        RunQueue q = new RunQueue(Arrays.asList("first","second"), true);
        q.stop();
        assertFalse(q.advance("first"));
        assertNull(q.current());
    }
    @Test(expected=IllegalArgumentException.class) public void emptySelection() {
        new RunQueue(Collections.emptyList(),false);
    }
}
