package org.brlog.safetylight.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.brlog.safetylight.layout.TrimPosition.Outcome;
import org.brlog.safetylight.layout.TrimPosition.Placement;
import org.junit.jupiter.api.Test;

class TrimPositionTest {
    private static final String OWN = "own";

    private static List<String> ids(String... s) {
        return new ArrayList<>(Arrays.asList(s));
    }

    @Test
    void captureTakesNearestNeighboursSkippingNullsAndOwn() {
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a", null, "b", "c", OWN, "d", "", "e", "f", "g"), OWN);
        assertEquals(4, p.index());
        assertEquals(List.of("c", "b", "a"), p.before());
        assertEquals(List.of("d", "e", "f"), p.after());
        assertEquals("TOP", p.side());
    }

    @Test
    void captureAtEdgesAndMissing() {
        TrimPosition first = TrimPosition.capture("TOP", "bar", ids(OWN, "a"), OWN);
        assertEquals(List.of(), first.before());
        assertEquals(List.of("a"), first.after());
        assertNull(TrimPosition.capture("TOP", "bar", ids("a", "b"), OWN));
        assertNull(TrimPosition.capture("TOP", "bar", null, OWN));
    }

    @Test
    void codecRoundTrip() {
        TrimPosition p = TrimPosition.capture("TOP", "org.eclipse.ui.main.toolbar", ids("x", "y", OWN, "z"), OWN);
        String enc = p.encode();
        assertEquals("1|TOP|org.eclipse.ui.main.toolbar|2|y,x|z", enc);
        assertEquals(p, TrimPosition.decode(enc));
    }

    @Test
    void codecAllowsEmptyBarId() {
        TrimPosition p = TrimPosition.capture("LEFT", null, ids(OWN, "a"), OWN);
        assertEquals("", p.barId());
        assertEquals(p, TrimPosition.decode(p.encode()));
    }

    @Test
    void decodeRejectsGarbageWithoutThrowing() {
        assertNull(TrimPosition.decode(null));
        assertNull(TrimPosition.decode(""));
        assertNull(TrimPosition.decode("garbage"));
        assertNull(TrimPosition.decode("2|TOP|bar|1|a|b"));
        assertNull(TrimPosition.decode("1||bar|1|a|b"));
        assertNull(TrimPosition.decode("1|TOP|bar|x|a|b"));
        assertNull(TrimPosition.decode("1|TOP|bar|1||"));
        assertNull(TrimPosition.decode("1|TOP|bar|1|a,,b|c"));
        assertNull(TrimPosition.decode("1|TOP|bar|1|a,b,c,d|e"));
        assertNull(TrimPosition.decode("1|TOP|bar|1|a|b|extra"));
        assertNull(TrimPosition.decode("1|TOP|bar|1|a\u0001|b"));
        assertNull(TrimPosition.decode("1|TOP|bar|1|" + "x".repeat(5000) + "|b"));
    }

    @Test
    void decodeClampsIndex() {
        assertEquals(0, TrimPosition.decode("1|TOP|bar|-5|a|b").index());
        assertEquals(10_000, TrimPosition.decode("1|TOP|bar|99999999|a|b").index());
        assertNotNull(TrimPosition.decode("1|TOP||0|a|"));
    }

    @Test
    void idsWithSeparatorsAreDroppedAtCapture() {
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a,b", "ok", "p|q", OWN, "tail"), OWN);
        assertEquals(List.of("ok"), p.before());
        assertEquals(List.of("tail"), p.after());
    }

    @Test
    void resolvePlacesAfterNearestExistingPredecessor() {
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a", "b", "c", OWN, "d"), OWN);
        // toolbar starts at its default place, at the end
        Placement pl = p.resolve(OWN, ids("a", "b", "c", "d", OWN));
        assertEquals(Outcome.APPLY, pl.outcome());
        assertEquals(3, pl.insertIndex()); // after c in [a,b,c,d]
    }

    @Test
    void resolveFallsBackToFartherPredecessorThenSuccessor() {
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a", "b", "c", OWN, "d"), OWN);
        Placement pl = p.resolve(OWN, ids("a", "d", OWN)); // b and c are gone, a remains
        assertEquals(Outcome.APPLY, pl.outcome());
        assertEquals(1, pl.insertIndex());
        TrimPosition front = TrimPosition.capture("TOP", "bar", ids(OWN, "d", "e"), OWN);
        Placement pl2 = front.resolve(OWN, ids("x", "d", "e", OWN));
        assertEquals(Outcome.APPLY, pl2.outcome());
        assertEquals(1, pl2.insertIndex()); // before d
    }

    @Test
    void resolveAlreadyInPlace() {
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a", "b", OWN, "c"), OWN);
        assertEquals(Outcome.ALREADY, p.resolve(OWN, ids("a", "b", OWN, "c")).outcome());
        assertEquals(Outcome.APPLY, p.resolve(OWN, ids("a", "b", "z", "z2")).outcome());
    }

    @Test
    void resolveWhenToolbarIsInAnotherBar() {
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a", "b", OWN), OWN);
        Placement pl = p.resolve(OWN, ids("a", "b", "c")); // own not in this bar
        assertEquals(Outcome.APPLY, pl.outcome());
        assertEquals(2, pl.insertIndex());
    }

    @Test
    void resolveNoNeighbourLeavesItAlone() {
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a", OWN, "b"), OWN);
        assertEquals(Outcome.NO_NEIGHBOUR, p.resolve(OWN, ids("x", "y", OWN)).outcome());
        assertEquals(Outcome.NO_NEIGHBOUR, p.resolve(OWN, null).outcome());
        assertEquals(Outcome.NO_NEIGHBOUR, p.resolve(OWN, ids()).outcome());
    }

    @Test
    void resolveHandlesNullIdsInChildren() {
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a", OWN, "b"), OWN);
        Placement pl = p.resolve(OWN, ids(null, "a", null, "b", OWN));
        assertEquals(Outcome.APPLY, pl.outcome());
        assertEquals(2, pl.insertIndex());
    }

    @Test
    void insertIndexIsClampedToTheList() {
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a", OWN), OWN);
        Placement pl = p.resolve(OWN, ids(OWN, "a"));
        assertEquals(Outcome.APPLY, pl.outcome());
        assertEquals(1, pl.insertIndex());
    }

    @Test
    void movingBackwardAndForwardIsConsistent() {
        // after applying, resolving again must report ALREADY
        TrimPosition p = TrimPosition.capture("TOP", "bar", ids("a", "b", OWN, "c", "d"), OWN);
        List<String> now = ids("a", "b", "c", "d", OWN);
        Placement pl = p.resolve(OWN, now);
        now.remove(OWN);
        now.add(pl.insertIndex(), OWN);
        assertEquals(ids("a", "b", OWN, "c", "d"), now);
        assertEquals(Outcome.ALREADY, p.resolve(OWN, now).outcome());
    }
}
