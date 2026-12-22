package com.mixologyadvisor;

import java.awt.Rectangle;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;

import net.runelite.api.*;
import net.runelite.api.widgets.Widget;
import org.junit.Test;
import static com.mixologyadvisor.AdvisorConfig.Mode;

public class AdvisorTest
{
    static final int[] zero = {0, 0, 0};
    static final AdvisorConfig defaults = new AdvisorConfig() {};
    static final Map<Integer, Integer> bits = new HashMap<>(), vars = new HashMap<>(),
                                       items = new HashMap<>();
    static boolean visible = true;
    static int checks;
    static void check(boolean ok)
    {
        checks++;
        if (!ok)
            throw new AssertionError("Check " + checks);
    }
    static void eq(int[] a, int... b)
    {
        check(Arrays.equals(a, b));
    }
    interface Call
    {
        Object answer(String method, Object[] args);
    }
    static <T> T stub(Class<T> type, Call call)
    {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class[] {type},
                                                (obj, m, args) -> call.answer(m.getName(), args)));
    }
    static Client fakeClient()
    {
        Widget hud = stub(Widget.class, (m, a) -> m.equals("isSelfHidden") && !visible);
        ItemContainer bag =
            stub(ItemContainer.class,
                 (m, a) -> m.equals("contains") ? items.containsKey(a[0]) : items.getOrDefault(a[0], 0));
        return stub(Client.class, (m, a) -> {
            switch (m)
            {
            case "getGameState":
                return GameState.LOGGED_IN;
            case "getWidget":
                return (int)a[0] == 882 && (int)a[1] == 0 ? hud : null;
            case "getItemContainer":
                return (int)a[0] == 93 ? bag : null;
            case "getBoostedSkillLevel":
                return a[0] == Skill.HERBLORE ? 85 : -1;
            case "getVarbitValue":
                return bits.getOrDefault(a[0], 0);
            case "getVarpValue":
                return vars.getOrDefault(a[0], 0);
            default:
                throw new AssertionError(m);
            }
        });
    }
    static Planner.Settings options(Mode mode)
    {
        return Planner.Settings.read(new AdvisorConfig() {
            public Mode mode()
            {
                return mode;
            }
        });
    }
    static Planner.Result solve(Live l, Mode mode)
    {
        long time = System.nanoTime();
        Planner.Result result = new Planner(l.input(options(mode), 0, 0)).plan();
        System.out.printf("%s mask %d, %d rounds, %d seconds, %d herbs (%d ms)%n", mode, result.action.mask,
                          result.rounds, result.seconds, result.herbs, (System.nanoTime() - time) / 1000000);
        return result;
    }
    static Planner.Result small(int[] board, int[] need, boolean weed)
    {
        return new Planner(new Planner.Input(options(Mode.ROUNDS), 85, need, zero, board, weed, 0, 0)).plan();
    }
    static void preview(Live live, Mode mode, Planner.Result result) throws Exception
    {
        Widget content = stub(Widget.class, (m, a) -> {
            if (m.equals("getBounds"))
                return new Rectangle(10, 10, 200, 120);
            if (m.equals("isHidden"))
                return false;
            return null;
        });
        Client client = stub(Client.class, (m, a) -> m.equals("getWidget") ? content : null);
        AdvisorOverlay overlay = new AdvisorOverlay(client, null);
        BufferedImage image = new BufferedImage(260, 340, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        check(overlay.render(g) == null);
        overlay.frame = new AdvisorOverlay.Frame(live, options(mode),
                                                 CompletableFuture.completedFuture(result), 0, false, false);
        overlay.refresh();
        overlay.render(g);
        g.dispose();
        check(image.getRGB(24, 140) != 0);
        check(image.getRGB(180, 40) == 0);
        check(image.getRGB(24, 175) == 0);
    }
    @Test public void simulateLabSession() throws Exception
    {
        check(new MixologyAdvisorPlugin() != null);
        Client client = fakeClient();
        check(Live.read(client) == null);
        for (int i = 0; i < 3; i++)
        {
            bits.put(11315 + i * 2, new int[] {7, 7, 2}[i]);
            bits.put(11316 + i * 2, i + 1);
            bits.put(11431 + i, new int[] {500, 600, 700}[i]);
            vars.put(4416 - i, new int[] {8800, 9200, 7100}[i]);
        }
        Live first = Live.read(client);
        eq(first.board, 2, 2, 3);
        eq(first.station, 0, 1, 2);
        eq(first.stock, 500, 600, 700);
        eq(first.points, 8800, 9200, 7100);
        eq(first.remaining(options(Mode.ROUNDS)), 5000, 2000, 8000);
        check(options(Mode.ROUNDS).reward == Reward.REAGENT_POUCH);
        check(defaults.mode() == Mode.ROUNDS);
        Planner.Result firstTime = solve(first, Mode.TIME);
        check((firstTime.action.mask & 3) != 0);
        bits.put(11340 + 1, 7);
        Live processing = Live.read(client);
        items.put(30027, 1);
        bits.put(11341, 0);
        Live secondDone = Live.read(client);
        check(secondDone.done(processing, 0) == 2);
        items.put(30017, 1);
        Live oneEach = Live.read(client);
        check(oneEach.mixed(2, 7) == 1);
        Planner.Action paid = new Planner.Action(oneEach.board, 7, -1, -1, 3);
        eq(paid.cost, 20, 10, 0);
        items.clear();
        bits.put(11315, 1);
        bits.put(11332, 1);
        for (int j = 0; j < 3; j++)
        {
            bits.put(11431 + j, new int[] {480, 590, 640}[j]);
            vars.put(4416 - j, new int[] {8828, 9214, 7156}[j]);
        }
        Live board = Live.read(client);
        check(board.spawn == 2 && !board.held);
        Planner.Result rounds = solve(board, Mode.ROUNDS);
        check(rounds.action.mask == 7);
        eq(rounds.action.gain, 56, 14, 28);
        eq(rounds.action.cost, 50, 10, 30);
        check(rounds.rounds > 0);
        preview(board, Mode.ROUNDS, rounds);
        Planner.Result time = solve(board, Mode.TIME);
        check(time.action.mask == 2);
        check(time.seconds < rounds.seconds);
        bits.put(11332, 0);
        Live normal = Live.read(client);
        preview(normal, Mode.TIME, time);
        Planner.Result herbs = solve(normal, Mode.HERBS);
        check(herbs.herbs <= rounds.herbs);
        preview(normal, Mode.HERBS, herbs);
        items.put(30031, 1);
        items.put(30005, 27);
        items.put(30007, 6);
        items.put(30009, 19);
        Live held = Live.read(client);
        check(held.held);
        eq(held.stock, 507, 596, 659);
        check(!held.sameBoard(first));
        for (int id = 1; id <= 10; id++)
        {
            bits.put(11315, id);
            check(Data.CODE[Live.read(client).board[0]].equals(
                "MMM MMA MML AAA AAM ALA LLL MLL ALL MAL".split(" ")[id - 1]));
        }
        bits.put(11315, 11);
        check(Live.read(client) == null);
        bits.put(11315, 1);
        visible = false;
        check(Live.read(client) == null);
        int[] trio = {0, 2, 1};
        for (int j = 0; j < 3; j++)
            check(small(trio, new int[] {0, 0, 20 + 4 * j}, false).action.n == j + 1);
        check(small(trio, zero, false).action == null);
        check(small(new int[] {1, 1, 1}, new int[] {0, 0, 10}, false).action.off >= 0);
        Planner.Result dig = small(new int[] {1, 9, 2}, new int[] {40, 40, 40}, true);
        check(dig.action.weed == 1 && dig.action.mask == 2);
        eq(dig.action.gain, 40, 40, 40);
        check(small(new int[] {0, 1, 2}, new int[] {0, 0, 20}, true).action.weed == -1);
        // Simulate consecutive ticks with a stable board, pickup, spend, delivery,
        // a new objective, and a completed goal. Assertions wait only in this test.
        ExecutorService worker = Executors.newSingleThreadExecutor();
        MixologyAdvisorPlugin.Session session = new MixologyAdvisorPlugin.Session();
        try
        {
            AdvisorOverlay.Frame start = session.update(normal, defaults, worker);
            check(start.job.get(10, TimeUnit.SECONDS).action.mask == 7);
            check(session.update(normal, defaults, worker).job == start.job);
            AdvisorOverlay.Frame pickup = session.update(held, defaults, worker);
            check(pickup.job != start.job && pickup.live.held);
            AdvisorOverlay.Frame spent = session.update(normal, defaults, worker);
            check(spent.spent && spent.job == pickup.job);
            AdvisorOverlay.Frame next = session.update(first, defaults, worker);
            check(!next.spent && next.job != spent.job);
            AdvisorConfig fast = new AdvisorConfig() {
                public Mode mode()
                {
                    return Mode.TIME;
                }
            };
            AdvisorOverlay.Frame switched = session.update(first, fast, worker);
            check(switched.job != next.job && switched.settings.mode == Mode.TIME);
            AdvisorConfig reached = new AdvisorConfig() {
                public Reward reward()
                {
                    return Reward.ALDARIUM;
                }
            };
            check(session.update(first, reached, worker).job.get(10, TimeUnit.SECONDS).action == null);
            session.clear();
            check(session.update(first, defaults, worker).done == 0);
        }
        finally
        {
            session.clear();
            worker.shutdownNow();
        }
        System.out.println(checks + " checks passed");
    }
}
