package com.mixologyadvisor;

import com.google.inject.Provides;
import java.util.Arrays;
import java.util.concurrent.*;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.widgets.Widget;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.BeforeRender;
import net.runelite.client.callback.ClientThread;
import net.runelite.api.events.GameTick;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.KeyManager;
import net.runelite.client.util.HotkeyListener;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import org.slf4j.LoggerFactory;

@PluginDescriptor(name = "Mixology Advisor",
                  description = "Companion for Mastering Mixology. Choose orders to reach your rewards faster or with fewer herbs",
                  tags = {"mastering", "mixology", "herblore", "resin", "digweed", "reagent", "pouch", "aldarium"})
public final class MixologyAdvisorPlugin extends Plugin
{
    @Inject Client client;
    @Inject PluginManager plugins;
    @Inject ConfigManager profiles;
    @Inject KeyManager keys;
    @Inject AdvisorConfig config;
    @Inject OverlayManager overlays;
    @Inject AdvisorOverlay overlay;
    @Inject ClientThread clientThread;
    @Inject ScheduledExecutorService worker;
    private final Session session = new Session();
    private final HotkeyListener feedback = new HotkeyListener(() -> config.feedbackKey())
    {
        @Override public void hotkeyPressed()
        {
            AdvisorOverlay.Frame frame = session.reportFrame(overlay.frame);
            SwingUtilities.invokeLater(() -> Feedback.open(frame));
        }
    };
    private int missingTicks;
    private int selectedItem = -1;
    private final OptimizerChat debug = new OptimizerChat();

    @Provides AdvisorConfig provideConfig(ConfigManager manager)
    {
        return manager.getConfig(AdvisorConfig.class);
    }
    @Override protected void startUp()
    {
        overlays.add(overlay);
        keys.registerKeyListener(feedback);
    }

    private void clear()
    {
        missingTicks = 0;
        selectedItem = -1;
        session.clear();
        debug.clear();
        overlay.frame = null;
    }
    @Override protected synchronized void shutDown()
    {
        clear();
        keys.unregisterKeyListener(feedback);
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

    @Subscribe public synchronized void onMenuOptionClicked(MenuOptionClicked event)
    {
        if (overlay.frame == null || !overlay.frame.live.held || event.isConsumed())
            return;
        MenuAction action = event.getMenuAction();
        if (action == MenuAction.WIDGET_TARGET)
        {
            selectedItem = itemId(event);
            return;
        }
        if (action == MenuAction.WIDGET_TARGET_ON_WIDGET || action == MenuAction.ITEM_USE_ON_ITEM)
        {
            Widget source = client.getSelectedWidget();
            int id = source == null ? -1 : source.getItemId();
            session.enhancements.used(id > 0 ? id : selectedItem, itemId(event));
        }
        selectedItem = -1;
    }

    private static int itemId(MenuOptionClicked event)
    {
        int item = event.getItemId();
        if (item > 0)
            return item;
        Widget widget = event.getWidget();
        return widget != null ? widget.getItemId() : -1;
    }

    @Subscribe public synchronized void onGameTick(GameTick event)
    {
        Live live = Live.read(client);
        if (live == null)
        {
            // Order varbits can briefly clear between deliveries. Hide stale
            // advice immediately, but allow two ticks for the new board.
            overlay.frame = null;
            if (client.getGameState() != GameState.LOGGED_IN || ++missingTicks > 2)
                clear();
            return;
        }
        missingTicks = 0;
        if (!live.held)
            selectedItem = -1;
        if (config.followReward())
        {
            boolean active = plugins.getPlugins().stream().anyMatch(p ->
                "Mastering Mixology".equals(p.getName()) && plugins.isPluginActive(p));
            live.companion = CompanionGoal.read(active, profiles::getConfiguration);
        }
        overlay.frame = session.update(live, config, worker, client.getTickCount());
        debug.update(client, config.debug(), overlay.frame, config.debugOptions());
    }

    static final class Session
    {
        private final ForecastWorker forecastWorker = new ForecastWorker();
        private AdvisorOverlay.Job job;
        private int failedUpdates;
        private boolean retried;
        final Enhancements enhancements = new Enhancements();
        // Retain the original inputs while the same advice stays on screen.
        private volatile AdvisorOverlay.Frame original;
        AdvisorOverlay.Frame reportFrame(AdvisorOverlay.Frame current)
        {
            AdvisorOverlay.Frame start = original;
            return current != null && start != null && start.job == current.job ? start : null;
        }

        private Planner.ForecastCache forecasts = new Planner.ForecastCache();
        private Pace pace = new Pace();
        private Live previous;
        private Planner.Settings settings;
        private int done;
        private boolean spent;

        void clear()
        {
            if (job != null)
                job.cancel(false);
            forecastWorker.clear();
            failedUpdates = 0;
            retried = false;
            original = null;
            job = null;
            enhancements.clear();
            forecasts = new Planner.ForecastCache();
            pace = new Pace();
            previous = null;
            done = 0;
            spent = false;
        }

        AdvisorOverlay.Frame update(Live live, AdvisorConfig config, Executor worker)
        {
            return update(live, config, worker, 0);
        }

        AdvisorOverlay.Frame update(Live live, AdvisorConfig config, Executor worker, long tick)
        {
            Planner.Settings options = Planner.Settings.read(config, live.companion);
            if (config.autoPace())
            {
                options = options.startingPace(live.level);
                pace.observe(previous, live, done, tick, options);
                options = pace.apply(options);
            }
            else
                pace = new Pace();
            enhancements.update(previous, live);
            boolean same = live.sameBoard(previous);
            boolean reset = !same || !options.equals(settings);
            int wasDone = done;
            done = live.done(previous, same ? done : 0);
            if (same && wasDone != done && job != null)
            {
                // Replan if the player finished a skipped order or the plan is still pending.
                Planner.Result result = job.recommendation;
                if (job.isDone() && !job.isCompletedExceptionally())
                    result = job.join();
                if (result == null || (result.action != null && (done & ~result.action.mask) != 0))
                    reset = true;
            }
            if (!same)
                spent = false;
            // Keep the advice stable during brewing. Hopper deductions are already
            // included in the plan. A fresh digweed or a refill can change it.
            if (same)
            {
                // Credit existing potions revealed by a late inventory snapshot.
                // A normal first pull already paid from the hopper in the original plan.
                if (previous.inventoryMissing && !live.inventoryMissing
                    && (done != 0 || (Arrays.equals(previous.hopper, live.hopper) && live.mixed(done, 7) != 0)))
                    reset = true;
                if (previous.held != live.held)
                    spent = previous.held;
                if (previous.held != live.held || !Arrays.equals(previous.boostedBases, live.boostedBases)
                    || !Arrays.equals(previous.boostedFinished, live.boostedFinished)
                    || live.held && (live.plainMal() != previous.plainMal() || live.room != previous.room))
                    reset = true;
                for (int j = 0; j < 3; j++)
                    if (live.stock[j] > previous.stock[j])
                        reset = true;
            }
            if (reset || job == null)
            {
                if (job != null)
                    job.cancel(false);
                failedUpdates = 0;
                retried = false;
                startForecast(live, options, done, worker, null);
            }
            else if (!retried && job.isCompletedExceptionally() && !job.isCancelled() && ++failedUpdates >= 2)
            {
                // Retry the original delivery once. Brewing may already have consumed its paste.
                retried = true;
                AdvisorOverlay.Frame start = original;
                startForecast(start.live, start.settings, start.done, worker, job.recommendation);
                original = new AdvisorOverlay.Frame(start.live, start.settings, job, start.done,
                    start.spent, start.details, start.metric);
            }
            previous = live;
            settings = options;
            AdvisorOverlay.Frame frame = new AdvisorOverlay.Frame(live, options, job, done, spent,
                config.details(), config.estimate());
            if (original == null || original.job != job)
                original = frame;
            return frame;
        }

        private void startForecast(Live live, Planner.Settings options, int completed, Executor worker,
                                   Planner.Result preview)
        {
            Planner.Input input = live.input(options, completed, live.mixed(completed, 7));
            Planner.ForecastCache cache = forecasts;
            AdvisorOverlay.Job next = new AdvisorOverlay.Job();
            next.recommendation = preview;
            job = next;
            next.whenComplete((result, error) -> {
                if (error != null && !next.isCancelled())
                    LoggerFactory.getLogger(MixologyAdvisorPlugin.class)
                        .warn("Mixology forecast failed", error);
            });
            try
            {
                next.completeAsync(() -> new Planner(input, next::isCancelled).plan(cache,
                    result -> next.recommendation = result), task -> forecastWorker.submit(worker, task));
            }
            catch (RejectedExecutionException rejected)
            {
                next.completeExceptionally(rejected);
            }
        }
    }
}
