package com.mixologyadvisor;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import org.junit.Test;
import static com.mixologyadvisor.AdvisorConfig.Mode;
import static com.mixologyadvisor.Data.MAL;
import static net.runelite.api.gameval.ItemID.MM_LAB_SPECIAL_HERB;
import static org.junit.Assert.*;

public class PremixTest
{
    private final int[] board = {4,6,7};
    private final Planner.Settings pace = AdvisorTest.options(Mode.TIME);

    private Planner planner(int level, boolean room, int plain, int[] need)
    {
        return new Planner(new Planner.Input(pace, level, need, new int[3], board, true,
            0, 0, new int[10], 0, plain, room));
    }

    @Test public void timePlannerCanStoreForLaterOrFinishImmediately()
    {
        int[] need = {1200,0,1700};
        Planner.Result r = planner(90, true, 0, need).plan();
        Planner.Action a = r.action;
        assertTrue(a.premix);
        assertTrue(a.needsBase);
        assertEquals(-1, a.weed);
        assertEquals(3, a.n);
        assertArrayEquals(new int[]{40,30,50}, a.cost);
        assertArrayEquals(new int[]{42,28,56}, a.gain);
        assertEquals(58, a.seconds(pace, 0));
        Live live = new Live();
        live.held = true;
        System.arraycopy(board, 0, live.board, 0, 3);
        AdvisorOverlay.Frame frame = new AdvisorOverlay.Frame(live, pace,
            CompletableFuture.completedFuture(r), 0, false, true);
        assertTrue(AdvisorOverlay.details(frame, r).contains("Keep it unfinished"));
        assertTrue(OptimizerChat.lines(frame, r, false).stream().anyMatch(s -> s.contains("save MAL*")));
        Planner.Result end = planner(90, true, 0, new int[]{0,0,40}).plan();
        assertFalse(end.action.premix);
        assertEquals(2, end.action.weed);
        assertEquals(21, end.seconds);
    }

    @Test public void requiresLevelAndRoomOrAnExistingBase()
    {
        int[] need = {1200,1200,1200};
        assertFalse(planner(80, true, 0, need).plan().action.premix);
        assertFalse(planner(90, false, 0, need).plan().action.premix);
        Planner.Action reuse = planner(90, false, 1, need).plan().action;
        assertTrue(reuse.premix);
        assertFalse(reuse.needsBase);
        assertArrayEquals(new int[]{30,20,40}, reuse.cost);
        assertEquals(53, reuse.seconds(pace, 0));
    }

    @Test public void oneSavedBasePaysAndBoostsOnlyOneDuplicate()
    {
        Planner p = planner(90, true, 0, new int[]{100,100,100});
        int[] saved = new int[10];
        Planner.consume(new Planner.Action(board, 7, -1, -1, 0, 0, 0, true, true), board, 0, saved);
        assertEquals(1, saved[MAL]);
        assertFalse(Arrays.stream(p.future(board, false, saved)).anyMatch(a -> a.off == MAL));
        int[] next = {9,7,9};
        Planner.Action[] options = p.future(next, true, saved);
        for (Planner.Action a : options)
        {
            if (a.weed >= 0)
                assertEquals(0, a.enhanced & (1 << a.weed));
            if ((a.mask & 5) != 0)
                assertEquals(1, Integer.bitCount(a.enhanced));
        }
        Planner.Action second = Arrays.stream(options).filter(a -> a.mask == 4 && !a.premix)
            .findFirst().orElseThrow();
        assertEquals(4, second.enhanced);
        assertEquals(16, second.seconds(pace, 0));
        assertArrayEquals(new int[3], second.cost);
        assertArrayEquals(new int[]{40,40,40}, second.gain);
        Planner.Action both = Arrays.stream(options).filter(a -> a.mask == 7 && a.weed == 2)
            .findFirst().orElseThrow();
        assertArrayEquals(new int[]{126,112,140}, both.gain);
        assertArrayEquals(new int[]{20,10,30}, both.cost);
        Planner.consume(both, next, 0, saved);
        assertEquals(0, saved[MAL]);
        assertTrue(Arrays.stream(p.future(next, false, saved)).allMatch(a -> a.enhanced == 0));
    }

    @Test public void savedCopiesCanAccumulateAndCarryOverIndependently()
    {
        int[] saved = new int[10];
        saved[MAL] = 3;
        Planner p = planner(90, true, 0, new int[]{160,200,220});
        int[] next = {9,7,9};
        Planner.Action all = Arrays.stream(p.future(next, false, saved)).filter(a -> a.mask == 7)
            .findFirst().orElseThrow();
        assertEquals(5, all.enhanced);
        assertArrayEquals(new int[]{126,112,140}, all.gain);
        assertEquals(43, all.seconds(pace, 0));
        Planner.consume(all, next, 0, saved);
        assertEquals(1, saved[MAL]);
    }

    private Live snapshot(boolean held)
    {
        Live live = new Live();
        live.bases[7] = 1;
        live.held = held;
        return live;
    }

    @Test public void noCreditForDropFailedClickOrExpiredObservation()
    {
        Enhancements tracker = new Enhancements();
        Live prev = snapshot(true), now = snapshot(false);
        tracker.update(prev, now);
        assertEquals(0, now.boostedBases[7]);
        tracker.used(Live.BASES[7], MM_LAB_SPECIAL_HERB);
        for (int i = 0; i < 5; i++)
            tracker.update(prev, snapshot(true));
        tracker.update(prev, now);
        assertEquals(0, now.boostedBases[7]);
        tracker.used(Live.BASES[7], MM_LAB_SPECIAL_HERB);
        tracker.clear();
        tracker.update(prev, now);
        assertEquals(0, now.boostedBases[7]);
        tracker.used(Live.BASES[7], MM_LAB_SPECIAL_HERB);
        tracker.update(prev, now);
        assertEquals(1, now.boostedBases[7]);
        Live missing = new Live();
        tracker.update(now, missing);
        assertEquals(0, missing.boostedBases[7]);
    }

    @Test public void twoEnhancedBasesSurviveSeparatePickupsAndOneRedemption()
    {
        Enhancements tracker = new Enhancements();
        Live first = snapshot(true);
        tracker.used(MM_LAB_SPECIAL_HERB, Live.BASES[7]);
        Live one = snapshot(false);
        tracker.update(first, one);
        Live pair = snapshot(true);
        pair.bases[7] = 2;
        tracker.update(one, pair);
        tracker.used(MM_LAB_SPECIAL_HERB, Live.BASES[7]);
        Live two = snapshot(false);
        two.bases[7] = 2;
        tracker.update(pair, two);
        assertEquals(2, two.boostedBases[7]);
        Live processed = snapshot(false);
        processed.finished[7] = 1;
        tracker.update(two, processed);
        assertEquals(1, processed.boostedBases[7]);
        assertEquals(1, processed.boostedFinished[7]);
        Live delivered = snapshot(false);
        tracker.update(processed, delivered);
        assertEquals(1, delivered.boostedBases[7]);
        assertEquals(0, delivered.boostedFinished[7]);
    }

    @Test public void aFinishedBoostCannotReceiveDigweedTwice()
    {
        Enhancements tracker = new Enhancements();
        Live prev = new Live(), now = new Live();
        prev.held = true;
        prev.finished[7] = now.finished[7] = 1;
        tracker.used(Live.FINISHED[7], MM_LAB_SPECIAL_HERB);
        tracker.update(prev, now);
        now.board[0] = 7;
        now.level = 90;
        now.held = true;
        now.points[0] = pace.target()[0];
        now.points[1] = pace.target()[1];
        now.points[2] = pace.target()[2] - 40;
        Planner.Result r = new Planner(now.input(pace, 1, 0)).plan();
        assertEquals(1, r.action.enhanced);
        assertEquals(-1, r.action.weed);
        assertArrayEquals(new int[]{20,0,40}, r.action.gain);
        assertEquals(5, r.seconds);
    }
}
