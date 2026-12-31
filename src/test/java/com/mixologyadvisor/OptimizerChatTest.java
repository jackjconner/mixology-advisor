package com.mixologyadvisor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import org.junit.Test;
import static com.mixologyadvisor.AdvisorConfig.Mode;
import static org.junit.Assert.*;

public class OptimizerChatTest
{
    private static AdvisorOverlay.Frame frame(Mode mode, int[] board, int... need)
    {
        Live live = new Live();
        live.level = 85;
        Planner.Settings settings = AdvisorTest.options(mode);
        for (int i = 0; i < 3; i++)
        {
            live.board[i] = board[i];
            live.points[i] = settings.target()[i] - need[i];
            live.stock[i] = 500;
        }
        return new AdvisorOverlay.Frame(live, settings, new CompletableFuture<>(), 0, false, true);
    }

    private static Planner.Result solve(AdvisorOverlay.Frame f)
    {
        return new Planner(f.live.input(f.settings, 0, 0)).plan();
    }

    @Test public void comparesExtraMoxAgainstTimeToFinish()
    {
        AdvisorOverlay.Frame f = frame(Mode.TIME, new int[]{0, 0, 7}, 3200, 700, 4700);
        Planner.Result r = solve(f);
        List<String> lines = OptimizerChat.lines(f, r, true);
        lines.forEach(System.out::println);
        assertEquals(4, r.action.mask);
        assertEquals("Mixology TIME - Need 3200 Mox, 700 Aga, 4700 Lye", lines.get(0));
        assertEquals("MAKE MLL (21s now) - +10M +20L", lines.get(1));
        assertTrue(lines.stream().anyMatch(s -> s.startsWith("MMM+MLL (37s now) - finish ") && s.endsWith("later - +36M +24L")));
        assertTrue(lines.stream().anyMatch(s -> s.startsWith("MMM+MMM+MLL (53s now) - finish ") && s.endsWith("later - +70M +28L")));
        assertTrue(lines.contains("Adding MMM+MMM (0% to 40% bonus) gives +60 Mox, +8 Lye."));
        assertTrue(lines.get(3).startsWith("Save 32s now, spend ~"));
        assertTrue(lines.size() <= 8);
    }

    @Test public void keepsRecipesAndFinishTimesTogetherInGameChat()
    {
        int[] board = {0, 3, 7};
        AdvisorOverlay.Frame f = frame(Mode.TIME, board, 100, 200, 300);
        Planner.Action pair = new Planner.Action(board, 6, -1, -1, 0);
        Planner.Action single = new Planner.Action(board, 4, -1, -1, 0);
        Planner.Action triple = new Planner.Action(board, 7, -1, -1, 0);
        f.job.complete(new Planner.Result(pair, 10, 370, 0, new int[3], List.of(
            new Planner.Comparison(single, 5.71, 480), new Planner.Comparison(triple, 10.71, 480)), false));
        List<String> received = new ArrayList<>();
        Client client = AdvisorTest.stub(Client.class, (method, args) -> {
            String message = (String)args[2];
            assertFalse(message.contains("|"));
            received.add(message);
            return null;
        });
        new OptimizerChat().update(client, true, f, false);
        assertEquals(List.of(
            "Mixology TIME - Need 100 Mox, 200 Aga, 300 Lye",
            "MAKE MMA+MLL (37s now) - +36M +12A +24L",
            "Adding MMA (0% to 20% bonus) gives +26 Mox, +12 Aga, +4 Lye.",
            "Spend 16s more now, save ~21.71s later.",
            "Overall - MLL would finish 5.71s later."), received);
    }

    @Test public void showsTiesAndHerbDifferencesWithoutSignedZero()
    {
        int[] board = {0, 3, 7};
        AdvisorOverlay.Frame f = frame(Mode.HERBS, board, 100, 200, 300);
        Planner.Action pick = new Planner.Action(board, 7, -1, -1, 0);
        Planner.Action pair = new Planner.Action(board, 6, -1, -1, 0);
        Planner.Action single = new Planner.Action(board, 4, -1, -1, 0);
        Planner.Result r = new Planner.Result(pick, 10, 370, 0, new int[3], List.of(
            new Planner.Comparison(pair, -0.001, 1000), new Planner.Comparison(single, 1, 480)), false);
        List<String> lines = OptimizerChat.lines(f, r, true);
        assertTrue(lines.get(3).contains("tie at this precision"));
        assertEquals("MMA+MLL - same herbs - +36M +12A +24L", lines.get(4));
        assertEquals("MLL - 1.00 more herb - +10M +20L", lines.get(5));
    }

    @Test public void explainsTiebreakWithSameSeedComparison()
    {
        AdvisorOverlay.Frame f = frame(Mode.TIME, new int[]{3, 3, 1}, 100, 20, 200);
        Planner.Result r = solve(f);
        assertTrue(r.preferredOrder);
        List<String> lines = OptimizerChat.lines(f, r, true);
        lines.forEach(System.out::println);
        assertTrue(lines.get(2).contains("at most 2s"));
        assertTrue(lines.get(3).contains("refresh with LLL would save only"));
        double saving = -r.comparisons.get(0).delta;
        assertTrue(saving > 0 && saving <= 2);
        String gap = String.format(Locale.ROOT, "finish %.2fs sooner", saving);
        assertTrue(lines.stream().anyMatch(s -> s.startsWith("Refresh with LLL") && s.contains(gap)));
        assertEquals(2280, r.comparisons.get(0).samples);
    }

    @Test public void onlyPostsCompletedCurrentPlansOnceAndOnlyLocally()
    {
        OptimizerChat chat = new OptimizerChat();
        assertFalse(new AdvisorConfig() {}.debug());
        List<String> received = new ArrayList<>();
        Client client = AdvisorTest.stub(Client.class, (method, args) -> {
            assertEquals("addChatMessage", method);
            assertEquals(ChatMessageType.GAMEMESSAGE, args[0]);
            received.add((String)args[2]);
            return null;
        });
        AdvisorOverlay.Frame f = frame(Mode.TIME, new int[]{0, 0, 7}, 10, 0, 20);
        chat.update(client, true, f, false);
        f.job.complete(solve(f));
        chat.update(client, false, f, false);
        assertTrue(received.isEmpty());
        chat.update(client, true, f, false);
        assertEquals(3, received.size());
        assertTrue(received.get(2).contains("reaches your Reagent pouch goal"));
        chat.update(client, true, f, false);
        assertEquals(3, received.size());
        chat.update(client, false, f, false);
        chat.update(client, true, f, false);
        assertEquals(6, received.size());
        AdvisorOverlay.Frame other = frame(Mode.HERBS, new int[]{0, 1, 2}, 1, 2, 3);
        other.job.cancel(false);
        chat.update(client, true, other, false);
        assertEquals(6, received.size());
        AdvisorOverlay.Frame finished = frame(Mode.TIME, new int[]{1, 1, 1}, 0, 0, 0);
        finished.job.complete(solve(finished));
        chat.update(client, true, finished, false);
        assertEquals(7, received.size());
        assertTrue(received.get(6).contains("goal reached"));
    }

    @Test public void usesHerbUnitsAndLabelsDigweed()
    {
        AdvisorOverlay.Frame f = frame(Mode.HERBS, new int[]{0, 1, 9}, 40, 40, 40);
        f.live.held = true;
        List<String> lines = OptimizerChat.lines(f, solve(f), true);
        assertTrue(lines.get(0).contains("* digweed"));
        assertTrue(lines.get(1).contains("MAL*"));
        assertTrue(lines.stream().skip(2).anyMatch(s -> s.contains("more herb") || s.contains("same herbs")));
    }

    @Test public void explainsTheUsefulPartOfAnExtraPotionAndFlagsCloseCalls()
    {
        int[] board = {4, 6, 7};
        AdvisorOverlay.Frame f = frame(Mode.TIME, board, 900, 0, 1400);
        Planner.Action all = new Planner.Action(board, 7, -1, -1, 0);
        Planner.Action pair = new Planner.Action(board, 5, -1, -1, 0);
        Planner.Result result = new Planner.Result(all, 20, 900, 0, new int[3], List.of(
            new Planner.Comparison(pair, 0.46, 480)), false);
        List<String> report = OptimizerChat.lines(f, result, false);
        report.forEach(System.out::println);
        assertEquals(List.of(
            "Mixology TIME - Need 900 Mox, 1400 Lye. Aga done.",
            "MAKE MML+ALA+MLL (53s now) - +42M +28A +56L",
            "Adding ALA (20% to 40% bonus) gives +6 Mox, +20 Lye.",
            "Spend 16s more now, save ~16.46s later.",
            "Close call - MML+MLL would finish 0.46s later."), report);
        f.live.points[0] = f.settings.target()[0] - 38;
        assertTrue(OptimizerChat.lines(f, result, false).get(2).contains("+2 Mox, +20 Lye"));
    }

    @Test public void extraRowsAreOptionalAndDoNotTriggerAnotherForecast()
    {
        AdvisorOverlay.Frame f = frame(Mode.TIME, new int[]{0,1,2}, 0,0,28);
        f.job.complete(solve(f));
        OptimizerChat chat = new OptimizerChat();
        List<String> messages = new ArrayList<>();
        Client client = AdvisorTest.stub(Client.class, (method, args) -> {
            messages.add((String)args[2]);
            return null;
        });
        assertFalse(new AdvisorConfig() {}.debugOptions());
        chat.update(client, true, f, false);
        assertEquals(5, messages.size());
        messages.clear();
        chat.update(client, true, f, true);
        assertTrue(messages.size() > 5);
        assertTrue(messages.stream().anyMatch(line -> line.contains("11.00s later")));
        messages.clear();
        chat.update(client, true, f, true);
        assertTrue(messages.isEmpty());
    }

    @Test public void explainsWholeHerbRefillsAndAverageCostSeparately()
    {
        int[] board = {0,1,2};
        AdvisorOverlay.Frame f = frame(Mode.HERBS, board, 100, 200, 300);
        f.live.stock[0] = 9;
        Planner.Action pick = new Planner.Action(board, 4, -1, -1, 0);
        Planner.Action pair = new Planner.Action(board, 5, -1, -1, 0);
        Planner.Result r = new Planner.Result(pick, 12, 400, 4, new int[3],
            List.of(new Planner.Comparison(pair, 0.65, 480)), false);
        List<String> report = OptimizerChat.lines(f, r, false);
        assertEquals("Extra herbs this batch - 0 vs 2 for MMM+LLL.", report.get(2));
        assertEquals("Overall - MMM+LLL would use 0.65 more herbs.", report.get(3));
    }

    @Test public void preferenceExplainsActualRefreshEvenIfAnotherEstimateRanksFirst()
    {
        int[] board = {3,3,1};
        AdvisorOverlay.Frame f = frame(Mode.TIME, board, 100, 20, 200);
        Planner.Action pick = new Planner.Action(board, 1, -1, -1, 0);
        Planner.Action refresh = new Planner.Action(board, 0, -1, 2, 0);
        Planner.Action eliminated = new Planner.Action(board, 0, -1, 0, 0);
        Planner.Result r = new Planner.Result(pick, 10, 370, 0, new int[3], List.of(
            new Planner.Comparison(eliminated, -3, 480), new Planner.Comparison(refresh, -1.5, 2280)), true);
        assertEquals("A refresh with LLL would save only 1.50s overall.", OptimizerChat.lines(f, r, false).get(3));
    }
}
