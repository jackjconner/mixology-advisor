package com.mixologyadvisor;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/** One session, one drain task. The client replaces pending work without waiting for the planner. */
final class ForecastWorker
{
    private Runnable pending;
    private boolean scheduled;

    // Session updates and clear are serialized by the plugin. The worker only takes work.
    void submit(Executor executor, Runnable task)
    {
        synchronized (this)
        {
            pending = task;
            if (scheduled)
                return;
            scheduled = true;
        }
        try
        {
            executor.execute(this::drain);
        }
        catch (RejectedExecutionException rejected)
        {
            synchronized (this)
            {
                pending = null;
                scheduled = false;
            }
            throw rejected;
        }
    }

    synchronized void clear()
    {
        // A submitted drain still owns the slot, even across logout and login.
        pending = null;
    }

    private synchronized Runnable take()
    {
        Runnable task = pending;
        pending = null;
        if (task == null)
            scheduled = false;
        return task;
    }

    private void drain()
    {
        // CompletableFuture.completeAsync captures planner exceptions in the job.
        Runnable task;
        while ((task = take()) != null)
            task.run();
    }
}
