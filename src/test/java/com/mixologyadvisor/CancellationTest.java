package com.mixologyadvisor;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class CancellationTest
{
    private static final AdvisorConfig CONFIG = new AdvisorConfig() {};

    private static Live board()
    {
        Live live = new Live();
        live.level = 85;
        live.board[1] = 1;
        live.board[2] = 2;
        return live;
    }

    @Test public void replacingOrClearingBoardCancelsQueuedWork()
    {
        Queue<Runnable> tasks = new ArrayDeque<>();
        MixologyAdvisorPlugin.Session session = new MixologyAdvisorPlugin.Session();
        AdvisorOverlay.Frame first = session.update(board(), CONFIG, tasks::add);
        Live second = board();
        second.held = true;
        AdvisorOverlay.Frame active = session.update(second, CONFIG, tasks::add);
        assertTrue(first.job.isCancelled());
        tasks.remove().run();
        assertNull(active.job.getNow(null));
        session.clear();
        tasks.remove().run();
        assertTrue(active.job.isCancelled());
        assertTrue(tasks.isEmpty());
    }

    @Test public void runningSimulationChecksForCancellation()
    {
        Planner.Input input = board().input(Planner.Settings.read(CONFIG), 0, 0);
        int[] polls = {0};
        Planner planner = new Planner(input, () -> ++polls[0] == 2);
        assertThrows(CancellationException.class, planner::plan);
        assertEquals(2, polls[0]);
    }
}
