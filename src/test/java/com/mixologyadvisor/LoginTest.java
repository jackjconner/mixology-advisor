package com.mixologyadvisor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import org.junit.Test;
import static com.mixologyadvisor.AdvisorTest.stub;
import static org.junit.Assert.*;

public class LoginTest
{
    private final Map<Integer, Integer> bits = new HashMap<>();
    private final Map<Integer, Integer> items = new HashMap<>();
    private final List<String> chat = new ArrayList<>();
    private final MixologyAdvisorPlugin plugin = new MixologyAdvisorPlugin();
    private ItemContainer inventory;
    private GameState state = GameState.LOGGED_IN;

    public LoginTest()
    {
        Widget hud = stub(Widget.class, (method, args) -> false);
        plugin.client = stub(Client.class, (method, args) -> {
            switch (method)
            {
            case "getGameState": return state;
            case "getLocalPlayer": return null;
            case "getTickCount": return 0;
            case "getWidget": return hud;
            case "getSelectedWidget": return stub(Widget.class, (m, a) -> ItemID.MM_LAB_SPECIAL_HERB);
            case "getBoostedSkillLevel": return 85;
            case "getItemContainer": return inventory;
            case "getVarbitValue": return bits.getOrDefault(args[0], 0);
            case "getVarpValue": return 0;
            case "addChatMessage": chat.add((String)args[2]); return null;
            default: throw new AssertionError(method);
            }
        });
        plugin.worker = stub(ScheduledExecutorService.class, (method, args) -> {
            assertEquals("execute", method);
            ((Runnable)args[0]).run();
            return null;
        });
        plugin.config = new AdvisorConfig() {
            public Reward reward() { return Reward.CUSTOM_TOTALS; }
            public int lye() { return 20; }
            public boolean debug() { return true; }
        };
        plugin.overlay = new AdvisorOverlay(plugin.client, null);
        int[] types = {1,4,7}; // MMM, AAA, LLL
        for (int i = 0; i < 3; i++)
        {
            bits.put(Live.TYPES[i], types[i]);
            bits.put(Live.MODIFIERS[i], i + 1);
            bits.put(Live.HOPPER[i], 100);
        }
    }

    private void loadInventory()
    {
        inventory = stub(ItemContainer.class, (method, args) -> args == null ? items.size() : method.equals("contains")
            ? items.containsKey(args[0]) : items.getOrDefault(args[0], 0));
    }

    @Test public void advisesBeforeAnyInventoryChangeAndDoesNotRepeatOnFirstPull()
    {
        state = GameState.LOADING;
        plugin.onGameTick(null);
        assertNull(plugin.overlay.frame);
        state = GameState.LOGGED_IN;
        bits.put(Live.TYPES[2], 0);
        plugin.onGameTick(null);
        assertNull(plugin.overlay.frame);
        bits.put(Live.TYPES[2], 7);
        plugin.onGameTick(null);
        AdvisorOverlay.Frame first = plugin.overlay.frame;
        assertNotNull("Missing inventory must not hide a valid board", first);
        assertArrayEquals(new int[]{100,100,100}, first.live.stock);
        assertEquals(4, first.job.join().action.mask);
        assertTrue(chat.stream().anyMatch(line -> line.startsWith("MAKE LLL")));
        chat.clear();
        plugin.onGameTick(null);
        loadInventory();
        items.put(Live.BASES[2], 1);
        bits.put(Live.HOPPER[2], 70);
        plugin.onGameTick(null);
        assertSame(first.job, plugin.overlay.frame.job);
        assertTrue(chat.isEmpty());
    }

    @Test public void lateInventoryCreditsExistingPotionsWithoutWaitingForDelivery()
    {
        plugin.onGameTick(null);
        AdvisorOverlay.Frame first = plugin.overlay.frame;
        assertNotNull(first);
        loadInventory();
        items.put(Live.BASES[2], 1);
        plugin.onGameTick(null);
        assertNotSame(first.job, plugin.overlay.frame.job);
        assertArrayEquals(new int[3], plugin.overlay.frame.job.join().action.cost);
    }

    @Test public void idleTicksPublishTheCompletedForecastOnceWithoutAnItemEvent()
    {
        ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        plugin.worker = stub(ScheduledExecutorService.class, (method, args) -> {
            assertEquals("execute", method);
            tasks.add((Runnable)args[0]);
            return null;
        });
        plugin.onGameTick(null);
        plugin.onGameTick(null);
        assertEquals(1, tasks.size());
        assertTrue(chat.isEmpty());
        tasks.remove().run();
        plugin.onGameTick(null);
        assertTrue(chat.stream().anyMatch(line -> line.startsWith("MAKE LLL")));
        chat.clear();
        loadInventory();
        plugin.onGameTick(null);
        assertTrue(tasks.isEmpty());
        assertTrue(chat.isEmpty());
    }

    @Test public void lateFinishedPotionIsIncludedAndNotChargedAgain()
    {
        plugin.onGameTick(null);
        AdvisorOverlay.Frame first = plugin.overlay.frame;
        loadInventory();
        items.put(Live.FINISHED[2], 1);
        plugin.onGameTick(null);
        AdvisorOverlay.Frame ready = plugin.overlay.frame;
        assertNotSame(first.job, ready.job);
        assertEquals(4, ready.done);
        assertEquals(plugin.config.delivery(), ready.job.join().seconds);
        assertArrayEquals(new int[3], ready.job.join().action.cost);
    }

    @Test public void latePasteAndDigweedUpdateThePlanOnce()
    {
        plugin.onGameTick(null);
        AdvisorOverlay.Frame first = plugin.overlay.frame;
        assertNotNull(first);
        loadInventory();
        items.put(Live.PASTE[2], 50);
        items.put(ItemID.MM_LAB_SPECIAL_HERB, 1);
        plugin.onGameTick(null);
        AdvisorOverlay.Frame ready = plugin.overlay.frame;
        assertNotSame(first.job, ready.job);
        assertTrue(ready.live.held);
        assertEquals(150, ready.live.stock[2]);
        plugin.onGameTick(null);
        assertSame(ready.job, plugin.overlay.frame.job);
    }

    @Test public void observesItemUseAndFollowsTheBoostThroughDeliveryAndProcessing()
    {
        loadInventory();
        items.put(Live.BASES[9], 1);
        items.put(ItemID.MM_LAB_SPECIAL_HERB, 1);
        plugin.onGameTick(null);
        MenuEntry use = stub(MenuEntry.class, (method, args) -> {
            switch (method)
            {
            case "getType": return MenuAction.WIDGET_TARGET_ON_WIDGET;
            case "getItemId": return Live.BASES[9];
            default: throw new AssertionError(method);
            }
        });
        plugin.onMenuOptionClicked(new MenuOptionClicked(use));
        plugin.onGameTick(null);
        assertEquals(0, plugin.overlay.frame.live.boostedBases[9]);
        items.remove(ItemID.MM_LAB_SPECIAL_HERB);
        plugin.onGameTick(null);
        assertEquals(1, plugin.overlay.frame.live.boostedBases[9]);

        // The board clears briefly, then a new MAL order arrives.
        bits.put(Live.TYPES[0], 0);
        plugin.onGameTick(null);
        assertNull(plugin.overlay.frame);
        bits.put(Live.TYPES[0], 10);
        bits.put(Live.TYPES[2], 1);
        plugin.onGameTick(null);
        Planner.Action a = plugin.overlay.frame.job.join().action;
        assertEquals(1, a.enhanced);
        assertArrayEquals(new int[]{40,40,40}, a.gain);
        assertArrayEquals(new int[3], a.cost);
        assertTrue(chat.stream().anyMatch(line -> line.contains("MAL (boosted)")));

        items.remove(Live.BASES[9]);
        bits.put(Live.MACHINES[0], 10);
        plugin.onGameTick(null);
        assertEquals(1, plugin.overlay.frame.live.boostedBases[9]);
        bits.put(Live.MACHINES[0], 0);
        items.put(Live.FINISHED[9], 1);
        plugin.onGameTick(null);
        assertEquals(1, plugin.overlay.frame.live.boostedFinished[9]);
        assertEquals(1, plugin.overlay.frame.job.join().action.enhanced);
        assertEquals(plugin.config.delivery(), plugin.overlay.frame.job.join().seconds);
        items.clear();
        bits.put(Live.TYPES[0], 7);
        plugin.onGameTick(null);
        assertEquals(0, plugin.overlay.frame.live.boostedFinished[9]);
        items.put(Live.BASES[9], 1);
        plugin.onGameTick(null);
        assertEquals(0, plugin.overlay.frame.live.boostedBases[9]);
    }
}
