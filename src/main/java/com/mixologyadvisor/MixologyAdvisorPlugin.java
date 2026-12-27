package com.mixologyadvisor;

import com.google.inject.Provides;
import java.util.Arrays;
import java.util.concurrent.*;
import javax.inject.Inject;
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
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import org.slf4j.LoggerFactory;

@PluginDescriptor(name = "Mixology Advisor",
                  description = "Choose Mastering Mixology orders for your reward to save time or herbs",
                  tags = {"mastering", "mixology", "herblore", "resin", "digweed", "reagent", "pouch", "aldarium"})
public final class MixologyAdvisorPlugin extends Plugin
{
    @Inject Client client;
    @Inject ClientToolbar toolbar;
    private NavigationButton feedbackButton;
    @Inject AdvisorConfig config;
    @Inject OverlayManager overlays;
    @Inject AdvisorOverlay overlay;
    @Inject ClientThread clientThread;
    @Inject ScheduledExecutorService worker;
    private final Session session = new Session();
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
        updateFeedbackButton(config.feedbackButton());
    }

    @Subscribe public void onConfigChanged(ConfigChanged event)
    {
        if ("mixologyadvisor".equals(event.getGroup()) && "feedbackButton".equals(event.getKey()))
            updateFeedbackButton(config.feedbackButton());
    }

    private synchronized void updateFeedbackButton(boolean visible)
    {
        if (visible && feedbackButton == null)
        {
            feedbackButton = NavigationButton.builder()
                .tooltip("Mixology Advisor feedback")
                .icon(ImageUtil.loadImageResource(getClass(), "feedback.png"))
                .onClick(() -> Feedback.open(session.reportFrame(overlay.frame)))
                .build();
            toolbar.addNavigation(feedbackButton);
        }
        else if (!visible && feedbackButton != null)
        {
            toolbar.removeNavigation(feedbackButton);
            feedbackButton = null;
        }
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
        updateFeedbackButton(false);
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
        overlay.frame = session.update(live, config, worker);
        debug.update(client, config.debug(), overlay.frame, config.debugOptions());
    }

    static final class Session
    {
        private CompletableFuture<Planner.Result> job;
        final Enhancements enhancements = new Enhancements();
        // Retain the original inputs while the same advice stays on screen.
        private volatile AdvisorOverlay.Frame original;
        AdvisorOverlay.Frame reportFrame(AdvisorOverlay.Frame current)
        {
            AdvisorOverlay.Frame start = original;
            return current != null && start != null && start.job == current.job ? start : null;
        }

        private Live previous;
        private Planner.Settings settings;
        private int done;
        private boolean spent;

        void clear()
        {
            if (job != null)
                job.cancel(false);
            original = null;
            job = null;
            enhancements.clear();
            previous = null;
            done = 0;
            spent = false;
        }

        AdvisorOverlay.Frame update(Live live, AdvisorConfig config, Executor worker)
        {
            Planner.Settings options = Planner.Settings.read(config);
            enhancements.update(previous, live);
            boolean same = live.sameBoard(previous);
            boolean reset = !same || !options.equals(settings);
            int wasDone = done;
            done = live.done(previous, same ? done : 0);
            if (same && wasDone != done && job != null)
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
            AdvisorOverlay.Frame frame = new AdvisorOverlay.Frame(live, options, job, done, spent,
                config.details(), config.estimate());
            if (original == null || original.job != job)
                original = frame;
            return frame;
        }
    }
}
