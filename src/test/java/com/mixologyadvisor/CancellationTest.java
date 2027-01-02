package com.mixologyadvisor;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.RejectedExecutionException;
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
        assertEquals(1, tasks.size());
        assertFalse(active.job.isDone());
        session.clear();
        tasks.remove().run();
        assertTrue(active.job.isCancelled());
        assertTrue(tasks.isEmpty());
    }

    @Test public void newSessionCanReuseQueuedDrainWithoutRunningOldWork()
    {
        Queue<Runnable> tasks = new ArrayDeque<>();
        var session = new MixologyAdvisorPlugin.Session();
        var old = session.update(board(), CONFIG, tasks::add);
        session.clear();
        var latest = session.update(board(), CONFIG, tasks::add);
        assertEquals(1, tasks.size());
        tasks.remove().run();
        assertTrue(old.job.isCancelled());
        assertNull(session.reportFrame(old));
        assertNotNull(latest.job.getNow(null).action);
    }

    @Test public void arrivalsDuringWorkReplaceOnlyThePendingForecast()
    {
        var worker = new ForecastWorker();
        Queue<Runnable> tasks = new ArrayDeque<>();
        StringBuilder calls = new StringBuilder();
        worker.submit(tasks::add, () -> {
            calls.append("start ");
            worker.submit(tasks::add, () -> fail("Obsolete forecast started"));
            worker.submit(tasks::add, () -> calls.append("latest"));
            assertTrue(tasks.isEmpty());
            calls.append("finish ");
        });
        tasks.remove().run();
        assertEquals("start finish latest", calls.toString());
        worker.submit(tasks::add, () -> calls.append(" again"));
        tasks.remove().run();
        assertEquals("start finish latest again", calls.toString());
    }

    @Test public void rejectedSubmissionRecoversAfterOneWaitingTick()
    {
        var session = new MixologyAdvisorPlugin.Session();
        var failed = session.update(board(), CONFIG, task -> { throw new RejectedExecutionException(); });
        assertTrue(failed.job.isCompletedExceptionally());
        assertSame(failed.job, session.update(board(), CONFIG, Runnable::run).job);
        var recovered = session.update(board(), CONFIG, Runnable::run);
        assertNotNull(recovered.job.getNow(null).action);
        assertNull(session.reportFrame(failed));
        assertSame(failed.live, session.reportFrame(recovered).live);
    }

    @Test public void repeatedFailureKeepsAdviceAndStopsRetryingUntilBoardChanges()
    {
        var session = new MixologyAdvisorPlugin.Session();
        Queue<Runnable> tasks = new ArrayDeque<>();
        var first = session.update(board(), CONFIG, tasks::add);
        var preview = new Planner(board().input(first.settings, 0, 0)).plan();
        ((AdvisorOverlay.Job) first.job).recommendation = preview;
        assertTrue(first.job.completeExceptionally(new IllegalStateException("forecast failed")));
        tasks.remove().run();
        assertSame(first.job, session.update(board(), CONFIG, tasks::add).job);
        var retry = session.update(board(), CONFIG, tasks::add);
        assertNotSame(first.job, retry.job);
        assertSame(preview, ((AdvisorOverlay.Job) retry.job).recommendation);
        assertTrue(retry.job.completeExceptionally(new IllegalStateException("retry failed")));
        tasks.remove().run();
        for (int i = 0; i < 20; i++)
            assertSame(retry.job, session.update(board(), CONFIG, tasks::add).job);
        assertTrue(tasks.isEmpty());
        Live changed = board();
        changed.held = true;
        var next = session.update(changed, CONFIG, tasks::add);
        assertNull(((AdvisorOverlay.Job) next.job).recommendation);
        assertEquals(1, tasks.size());
        session.clear();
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
