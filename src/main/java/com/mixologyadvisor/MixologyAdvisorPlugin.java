package com.mixologyadvisor;

import com.google.inject.Provides;
import java.util.concurrent.*;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import org.slf4j.LoggerFactory;

@PluginDescriptor(name = "Mixology Advisor",
                  description = "Plans Mastering Mixology orders for a resin goal by rounds, time or herbs",
                  tags = {"mastering", "mixology", "herblore", "resin", "digweed", "reagent"})
public final class MixologyAdvisorPlugin extends Plugin
{
    @Inject Client client;
    @Inject AdvisorConfig config;
    @Inject OverlayManager overlays;
    private final AdvisorOverlay overlay = new AdvisorOverlay();
    @Inject ScheduledExecutorService worker;
    private final Session session = new Session();

    @Provides AdvisorConfig provideConfig(ConfigManager manager)
    {
        return manager.getConfig(AdvisorConfig.class);
    }
    @Override protected void startUp()
    {
        overlays.add(overlay);
    }
    private void clear()
    {
        session.clear();
        overlay.frame = null;
    }
    @Override protected synchronized void shutDown()
    {
        clear();
        overlays.remove(overlay);
    }
    @Subscribe public synchronized void onGameStateChanged(GameStateChanged event)
    {
        if (event.getGameState() != GameState.LOGGED_IN)
            clear();
    }
    @Subscribe public synchronized void onGameTick(GameTick event)
    {
        Live live = Live.read(client);
        if (live == null)
        {
            clear();
            return;
        }
        overlay.frame = session.update(live, config, worker);
    }

    static final class Session
    {
        private Future<Planner.Result> job;
        private Live previous;
        private Planner.Settings settings;
        private int done;
        private boolean spent;

        void clear()
        {
            if (job != null)
                job.cancel(true);
            job = null;
            previous = null;
            done = 0;
            spent = false;
        }

        AdvisorOverlay.Frame update(Live live, AdvisorConfig config, ExecutorService worker)
        {
            Planner.Settings options = Planner.Settings.read(config);
            boolean same = live.sameBoard(previous);
            boolean reset = !same || !options.equals(settings);
            int wasDone = done;
            done = live.done(previous, same ? done : 0);
            if (same && !spent && wasDone != done && job != null && job.isDone() && !job.isCancelled())
            {
                // A finished order will be handed in even if the old plan skipped it.
                try
                {
                    Planner.Action action = job.get().action;
                    if (action != null && (done & ~action.mask) != 0)
                        reset = true;
                }
                catch (InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }
                catch (ExecutionException e)
                {
                    reset = true;
                }
            }
            if (!same)
                spent = false;
            // Keep the advice stable during brewing. Hopper deductions are already
            // included in the plan. A fresh digweed or a refill can change it.
            if (same)
            {
                if (previous.held && !live.held)
                    spent = true;
                if (live.held && !previous.held)
                {
                    reset = true;
                    spent = false;
                }
                if (!spent)
                    for (int j = 0; j < 3; j++)
                        if (live.stock[j] > previous.stock[j])
                            reset = true;
            }
            if (reset || job == null)
            {
                if (job != null)
                    job.cancel(true);
                Planner.Input input = live.input(options, done, live.mixed(done, 7));
                job = worker.submit(() -> {
                    try
                    {
                        return new Planner(input).plan();
                    }
                    catch (CancellationException e)
                    {
                        throw e;
                    }
                    catch (RuntimeException e)
                    {
                        LoggerFactory.getLogger(MixologyAdvisorPlugin.class)
                            .warn("Mixology forecast failed", e);
                        throw e;
                    }
                });
            }
            previous = live;
            settings = options;
            return new AdvisorOverlay.Frame(live, options, job, done, spent, config.details());
        }
    }
}
