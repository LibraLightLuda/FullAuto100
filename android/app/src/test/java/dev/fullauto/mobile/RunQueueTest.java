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
        RunQueue q = new RunQueue(selection,Set.of());
        selection.clear();
        assertFalse(q.prize("b"));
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
    @Test public void eachMemberCanStartOnlyOnceEvenWithDelayedCallbacks() {
        RunQueue queue=new RunQueue(List.of("a","b","c","d"),Set.of("a"));
        assertEquals("123",MemberKey.fromProbe("\"ready.123\""));
        for (String bad:List.of("\"login\"","\"ready.0\"","\"ready.123x\"","null","\"hidden\"")) {
            assertEquals("",MemberKey.fromProbe(bad));
        }
        assertTrue(queue.claim("a","first"));
        assertFalse(queue.claim("a","first"));
        assertFalse(queue.claim("a","second"));
        assertTrue(queue.advance("a"));
        assertFalse(queue.claim("a","second"));
        assertTrue(queue.claim("b","second"));
        assertTrue(queue.advance("b"));
        assertFalse(queue.claim("c","first"));
        assertTrue(queue.advance("c"));
        assertTrue(queue.claim("d","third"));
        assertTrue(queue.advance("d"));
        assertNull(queue.current());
    }
    @Test public void parallelSlotsRefillOutOfOrderAndNeverDuplicateMembers() {
        Set<String> prizes=new HashSet<>(List.of("a","d","out-of-scope"));
        RunQueue q=new RunQueue(List.of("a","b","c","d","e","a"),prizes,3);
        prizes.clear();
        assertTrue(q.prize("a"));
        assertFalse(q.prize("b"));
        assertFalse(q.prize("out-of-scope"));
        assertEquals(List.of("a","b","c"),q.active());
        assertTrue(q.claim("a","101"));
        assertTrue(q.claim("b","202"));
        assertFalse(q.claim("c","101"));
        assertFalse(q.claim("d","404"));
        assertTrue(q.advance("b"));
        assertEquals(List.of("a","c","d"),q.active());
        assertTrue(q.prize("d"));
        assertFalse(q.prize("c"));
        assertTrue(q.claim("d","404"));
        assertTrue(q.advance("c"));
        assertEquals(List.of("a","d","e"),q.active());
        assertFalse(q.claim("e","202"));
        assertFalse(q.advance("b"));
        assertTrue(q.advance("e"));
        assertEquals(3,q.completed());
        q.stop();
        assertFalse(q.advance("a"));
        assertTrue(q.active().isEmpty());
    }
    @Test public void cancelRejectsLateFinish() {
        RunQueue q = new RunQueue(Arrays.asList("first","second"),Set.of("second"));
        q.stop();
        assertFalse(q.advance("first"));
        assertNull(q.current());
    }
    @Test(expected=IllegalArgumentException.class) public void emptySelection() {
        new RunQueue(Collections.emptyList(),Set.of());
    }
}
