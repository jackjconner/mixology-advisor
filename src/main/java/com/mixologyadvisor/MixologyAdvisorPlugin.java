package com.mixologyadvisor;

import com.google.inject.Provides;
import java.util.concurrent.*;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.BeforeRender;
import net.runelite.client.callback.ClientThread;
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
    @Inject AdvisorOverlay overlay;
    @Inject ClientThread clientThread;
    @Inject ScheduledExecutorService worker;
    private final Session session = new Session();
    private final OptimizerChat debug = new OptimizerChat();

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
        debug.clear();
        overlay.frame = null;
    }
    @Override protected synchronized void shutDown()
    {
        clear();
        overlays.remove(overlay);
        clientThread.invoke(overlay::reset);
    }
    @Subscribe public synchronized void onGameStateChanged(GameStateChanged event)
    {
        if (event.getGameState() != GameState.LOGGED_IN)
            clear();
    }
    @Subscribe public void onBeforeRender(BeforeRender event)
    {
        overlay.refresh();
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
        debug.update(client, config.debug(), overlay.frame);
    }

    static final class Session
    {
        private CompletableFuture<Planner.Result> job;
        private Live previous;
        private Planner.Settings settings;
        private int done;
        private boolean spent;

        void clear()
        {
            if (job != null)
                job.cancel(false);
            job = null;
            previous = null;
            done = 0;
            spent = false;
        }

        AdvisorOverlay.Frame update(Live live, AdvisorConfig config, Executor worker)
        {
            Planner.Settings options = Planner.Settings.read(config);
            boolean same = live.sameBoard(previous);
            boolean reset = !same || !options.equals(settings);
            int wasDone = done;
            done = live.done(previous, same ? done : 0);
            if (same && !spent && wasDone != done && job != null)
            {
                // Replan if the player finished a skipped order or the plan is still pending.
                Planner.Result result = job.isCompletedExceptionally() ? null : job.getNow(null);
                if (result == null || (result.action != null && (done & ~result.action.mask) != 0))
                    reset = true;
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
                    job.cancel(false);
                Planner.Input input = live.input(options, done, live.mixed(done, 7));
                // Capture this specific delivery so an old task cannot publish into a new board.
                CompletableFuture<Planner.Result> next = new CompletableFuture<>();
                job = next;
                next.completeAsync(() -> new Planner(input, next::isCancelled).plan(), worker);
                next.whenComplete((result, error) -> {
                    if (error != null && !next.isCancelled())
                        LoggerFactory.getLogger(MixologyAdvisorPlugin.class)
                            .warn("Mixology forecast failed", error);
                });
            }
            previous = live;
            settings = options;
            return new AdvisorOverlay.Frame(live, options, job, done, spent, config.details());
        }
    }
}
