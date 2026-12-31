package com.mixologyadvisor;

import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class PerformanceTest
{
    private final Planner.Settings pace = Planner.Settings.read(new AdvisorConfig() {});
    private final Planner.ForecastCache cache = new Planner.ForecastCache();

    private Planner.Input board(int level, int need, boolean held)
    {
        return new Planner.Input(pace, level, new int[]{need, 500, 1000}, new int[3],
            new int[]{2, 2, 3}, held, 0, 0);
    }

    @Test public void decisionIsFinalBeforeForecastAndDoesNotDependOnCachedPolicy()
    {
        Planner.Input input = board(90, 980, false);
        cache.remember(board(90, 1000, false), 3);
        AdvisorOverlay.Job job = new AdvisorOverlay.Job();
        Planner.Result full = new Planner(input).plan(cache, pick -> {
            assertFalse(job.isDone());
            job.recommendation = pick;
        });
        assertSame(job.recommendation.action, full.action);
        assertEquals(Feedback.decision(new Planner(input).decision()), Feedback.decision(full.action));
        assertTrue(full.seconds > 0);
    }

    @Test public void limitsReuseToNearbyBalancesAndSameSettings()
    {
        Planner.Input input = board(90, 1000, false);
        cache.remember(input, 4);
        assertEquals(-1, cache.lookup(board(80, 1000, false)));
        assertEquals(-1, cache.lookup(board(90, 899, false)));
        assertEquals(-1, cache.lookup(board(90, 1001, false)));
        assertEquals(-1, cache.lookup(new Planner.Input(pace.startingPace(90),90,input.need,
            input.stock,input.board,false,0,0)));
        for (int i = 0; i < 12; i++)
            assertEquals(4, cache.lookup(board(90, 980, false)));
        assertEquals(-1, cache.lookup(input));
    }

    @Test public void heldDigweedIgnoresCachedForecastPolicy()
    {
        Planner.Input input = board(90, 1000, true);
        cache.remember(input, 9999);
        Planner.Result plain = new Planner(input).plan();
        Planner.Result cached = new Planner(input).plan(cache, pick ->
            assertEquals(Feedback.decision(plain.action), Feedback.decision(pick.action)));
        assertEquals(plain.seconds, cached.seconds);
        assertEquals(9999, cache.lookup(input));
    }

    @Test public void cancelledForecastCannotPopulateCache()
    {
        AdvisorOverlay.Job job = new AdvisorOverlay.Job();
        Planner.Input input = board(90, 1000, false);
        assertThrows(CancellationException.class, () ->
            new Planner(input, job::isCancelled).plan(cache, pick -> job.cancel(false)));
        assertEquals(-1, cache.lookup(input));
    }
}
