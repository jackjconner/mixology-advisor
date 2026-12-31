package com.mixologyadvisor;

import org.junit.Test;
import static org.junit.Assert.*;

public class PaceTest
{
    private final Planner.Settings defaults = Planner.Settings.read(new AdvisorConfig(){});

    @Test public void learnsStationAndDeliveryCostsAndRejectsPauses()
    {
        Pace pace = new Pace();
        long tick = 0;
        for (int turn = 0; turn <= 40; turn++)
        {
            Live before = new Live(), after = new Live();
            after.points[0] = 20;
            int n = turn % 2 + 1;
            before.finished[0] = n;
            int station = turn % 3;
            before.station[0] = before.station[1] = station;
            tick += 10 + n * (20 + 5 * station);
            pace.observe(before, after, (1 << n) - 1, tick, defaults);
            if (turn < 6)
                assertSame(defaults, pace.apply(defaults));
        }
        Planner.Settings fit = pace.apply(defaults);
        assertTrue(fit.stationSeconds[0] < fit.stationSeconds[1]);
        assertTrue(fit.stationSeconds[1] < fit.stationSeconds[2]);
        assertEquals(6, fit.delivery, 1);
        Live before = new Live(), after = new Live();
        before.finished[0] = 1;
        after.points[0] = 20;
        for (int i = 0; i < 20; i++)
            pace.observe(before, after, 1, tick += 500, defaults);
        assertEquals(fit, pace.apply(defaults));
    }

    @Test public void choosesFasterOfIdenticalOrders()
    {
        Live live = new Live();
        live.level = 90;
        live.board[0] = live.board[1] = 2;
        live.board[2] = 1;
        live.station[1] = 1;
        live.station[2] = 2;
        int[] target = defaults.target();
        System.arraycopy(target, 0, live.points, 0, 3);
        live.points[2] -= 1000;
        Planner.Settings fast = defaults.withPace(new int[]{5, 9, 35, 20, 0, 5});
        Planner planner = new Planner(live.input(fast, 0, 0));
        Planner.Action a = planner.decision();
        assertEquals(1, a.mask);
        assertEquals(14, planner.boardSeconds(a));
        assertEquals(2, new Planner(live.input(defaults.withPace(new int[]{5,35,9,20,0,5}),0,0)).decision().mask);
        assertEquals(5, Planner.boardSeconds(a, fast, 1, live.station));
    }

    @Test public void splitStationsChargeOneMoveAndPreparedBasesOnlyPayProcessing()
    {
        Planner.Settings pace = defaults.withPace(new int[]{5, 16, 16, 16, 3, 5});
        int[] board = {2, 2, 1};
        Planner.Action pair = new Planner.Action(board, 3, -1, -1, 0);
        Planner.Action ready = new Planner.Action(board, 3, -1, -1, 1);
        assertEquals(37, Planner.boardSeconds(pair, pace, 0, new int[]{0,0,2}));
        assertEquals(40, Planner.boardSeconds(pair, pace, 0, new int[]{0,1,2}));
        assertEquals(35, Planner.boardSeconds(ready, pace, 0, new int[]{0,1,2}));
        assertEquals(21, Planner.boardSeconds(pair, pace, 1, new int[]{0,1,2}));
    }

    @Test public void learnsCreationAndSwitchingFromDistinctSignals()
    {
        Pace pace = new Pace();
        long tick = 0;
        for (int i = 0; i <= 40; i++)
        {
            Live start = new Live(), one = new Live(), two = new Live();
            one.bases[0] = 1;
            two.bases[0] = 2;
            pace.observe(start, one, 0, tick + 6, defaults);
            pace.observe(one, two, 0, tick + 12, defaults);
            Live before = new Live(), after = new Live();
            after.points[0] = 20;
            before.finished[0] = 2;
            before.station[0] = i % 3;
            before.station[1] = (i + i % 2) % 3;
            tick += 60 + 5 * (i % 2);
            pace.observe(before, after, 3, tick, defaults);
        }
        Planner.Settings settings = pace.apply(defaults);
        assertEquals(4, settings.mixSeconds);
        assertEquals(3, settings.switchSeconds, 1);
        assertTrue(settings.paceLabel().contains("Mix 4s"));
    }

    @Test public void startingEstimateRoundsOncePerBatch()
    {
        Planner.Settings initial = defaults.startingPace(89);
        int[] board = {2,2,1};
        Planner.Action pair = new Planner.Action(board, 3, -1, -1, 0);
        // 11 first base + 8 second + 2 load + 8 + 1 reload + 8 + 4 belt.
        assertEquals(25, Planner.boardSeconds(pair, initial, 0, new int[]{1,1,0}));
        assertEquals(27, Planner.boardSeconds(pair, initial, 0, new int[]{1,2,0}));
        assertEquals(37, Planner.boardSeconds(pair, defaults, 0, new int[]{1,2,0}));
    }
}
