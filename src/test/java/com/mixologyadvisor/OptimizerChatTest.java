package com.mixologyadvisor;

import java.util.ArrayList;
import java.util.List;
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
        List<String> lines = OptimizerChat.lines(f, r);
        lines.forEach(System.out::println);
        assertEquals(4, r.action.mask);
        assertEquals("Mixology TIME - Need 3200 Mox, 700 Aga, 4700 Lye", lines.get(0));
        assertEquals("MAKE MLL (21s now) - +10M +20L", lines.get(1));
        assertTrue(lines.stream().anyMatch(s -> s.startsWith("MMM+MLL (37s now) - finish ") && s.endsWith("later - +36M +24L")));
        assertTrue(lines.stream().anyMatch(s -> s.startsWith("MMM+MMM+MLL (53s now) - finish ") && s.endsWith("later - +70M +28L")));
        assertTrue(lines.size() <= 5);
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
        new OptimizerChat().update(client, true, f);
        assertEquals(List.of(
            "Mixology TIME - Need 100 Mox, 200 Aga, 300 Lye",
            "MAKE MMA+MLL (37s now) - +36M +12A +24L",
            "MLL (21s now) - finish 5.71s later - +10M +20L",
            "MMM+MMA+MLL (53s now) - finish 10.71s later - +70M +14A +28L"), received);
    }

    @Test public void showsTiesAndRoundDifferencesWithoutSignedZero()
    {
        int[] board = {0, 3, 7};
        AdvisorOverlay.Frame f = frame(Mode.ROUNDS, board, 100, 200, 300);
        Planner.Action pick = new Planner.Action(board, 7, -1, -1, 0);
        Planner.Action pair = new Planner.Action(board, 6, -1, -1, 0);
        Planner.Action single = new Planner.Action(board, 4, -1, -1, 0);
        Planner.Result r = new Planner.Result(pick, 10, 370, 0, new int[3], List.of(
            new Planner.Comparison(pair, -0.001, 1000), new Planner.Comparison(single, 1, 480)), false);
        List<String> lines = OptimizerChat.lines(f, r);
        assertEquals("MMA+MLL - same rounds - +36M +12A +24L", lines.get(2));
        assertEquals("MLL - 1.00 more round - +10M +20L", lines.get(3));
    }

    @Test public void explainsTiebreakWithSameSeedComparison()
    {
        AdvisorOverlay.Frame f = frame(Mode.TIME, new int[]{3, 3, 1}, 100, 20, 200);
        Planner.Result r = solve(f);
        assertTrue(r.preferredOrder);
        List<String> lines = OptimizerChat.lines(f, r);
        lines.forEach(System.out::println);
        assertTrue(lines.get(1).contains("Requested order within 2s"));
        assertTrue(lines.stream().anyMatch(s -> s.startsWith("Refresh with LLL") && s.contains("finish 0.64s sooner")));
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
        AdvisorOverlay.Frame f = frame(Mode.ROUNDS, new int[]{0, 0, 7}, 10, 0, 20);
        chat.update(client, true, f);
        f.job.complete(solve(f));
        chat.update(client, false, f);
        assertTrue(received.isEmpty());
        chat.update(client, true, f);
        assertEquals(2, received.size());
        assertTrue(received.get(1).contains("Reaches goal"));
        chat.update(client, true, f);
        assertEquals(2, received.size());
        chat.update(client, false, f);
        chat.update(client, true, f);
        assertEquals(4, received.size());
        AdvisorOverlay.Frame other = frame(Mode.HERBS, new int[]{0, 1, 2}, 1, 2, 3);
        other.job.cancel(false);
        chat.update(client, true, other);
        assertEquals(4, received.size());
        AdvisorOverlay.Frame finished = frame(Mode.TIME, new int[]{1, 1, 1}, 0, 0, 0);
        finished.job.complete(solve(finished));
        chat.update(client, true, finished);
        assertEquals(5, received.size());
        assertTrue(received.get(4).contains("goal reached"));
    }

    @Test public void usesHerbUnitsAndLabelsDigweed()
    {
        AdvisorOverlay.Frame f = frame(Mode.HERBS, new int[]{0, 1, 9}, 40, 40, 40);
        f.live.held = true;
        List<String> lines = OptimizerChat.lines(f, solve(f));
        assertTrue(lines.get(0).contains("* digweed"));
        assertTrue(lines.get(1).contains("MAL*"));
        assertTrue(lines.stream().skip(2).anyMatch(s -> s.contains("more herb") || s.contains("same herbs")));
    }
}
