package com.mixologyadvisor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.concurrent.CompletableFuture;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import static com.mixologyadvisor.Data.CODE;
import static com.mixologyadvisor.AdvisorConfig.Mode;

/** Local game messages, emitted on the client thread once per completed plan. */
final class OptimizerChat
{
    private CompletableFuture<Planner.Result> shown;

    void clear()
    {
        shown = null;
    }

    void update(Client client, boolean enabled, AdvisorOverlay.Frame frame)
    {
        if (!enabled)
        {
            clear();
            return;
        }
        if (shown == frame.job || !frame.job.isDone() || frame.job.isCompletedExceptionally())
            return;
        Planner.Result result = frame.job.getNow(null);
        shown = frame.job;
        for (String message : lines(frame, result))
            client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", message, "");
    }

    static List<String> lines(AdvisorOverlay.Frame frame, Planner.Result result)
    {
        List<String> lines = new ArrayList<>();
        Planner.Action pick = result.action;
        if (pick == null)
        {
            lines.add(frame.settings.reward + " resin goal reached.");
            return lines;
        }

        Planner.Settings settings = frame.settings;
        int[] board = frame.live.board;
        int[] need = frame.live.remaining(settings);
        // Keep pipes out of game messages. The client can strip the entire
        // prefix through the first pipe, including the recipe names.
        lines.add("Mixology " + settings.mode + " - Need " + need[0] + " Mox, " + need[1]
            + " Aga, " + need[2] + " Lye" + (frame.live.held ? " (* digweed)" : ""));
        boolean finishes = true;
        for (int i = 0; i < 3; i++)
            finishes &= pick.gain[i] >= need[i];
        String reason = finishes ? " - Reaches goal"
            : result.preferredOrder ? " - Requested order within " + Planner.REQUEST_TOLERANCE_SECONDS + "s"
            : result.comparisons.isEmpty() && settings.mode == Mode.ROUNDS ? " - Most progress this round"
            : "";
        String instruction = pick.off >= 0 ? "REFRESH with " : "MAKE ";
        lines.add(instruction + describe(board, pick, settings) + " - " + gains(pick) + reason);

        // Show different batch sizes before similar variants of the same one.
        // A refresh is its own category even though it uses one potion.
        List<Planner.Comparison> selected = new ArrayList<>();
        int seen = category(pick);
        for (Planner.Comparison comparison : result.comparisons)
        {
            int category = category(comparison.alternative);
            if ((seen & category) == 0)
            {
                selected.add(comparison);
                seen |= category;
            }
        }
        if (!result.comparisons.isEmpty() && !selected.contains(result.comparisons.get(0)))
            selected.add(0, result.comparisons.get(0));
        for (Planner.Comparison comparison : selected.subList(0, Math.min(3, selected.size())))
        {
            Planner.Action other = comparison.alternative;
            lines.add((other.off >= 0 ? "Refresh with " : "") + describe(board, other, settings)
                + " - " + difference(settings.mode, comparison.delta) + " - " + gains(other));
        }
        return lines;
    }

    private static int category(Planner.Action a)
    {
        return a.off >= 0 ? 1 : 1 << a.n;
    }

    private static String describe(int[] board, Planner.Action a, Planner.Settings settings)
    {
        StringJoiner names = new StringJoiner("+");
        if (a.off >= 0)
            names.add(CODE[a.off]);
        for (int i = 0; i < 3; i++)
            if ((a.mask & (1 << i)) != 0)
                names.add(CODE[board[i]] + (a.weed == i ? "*" : ""));
        String cost = settings.mode == Mode.TIME ? " (" + (a.n * settings.seconds + settings.delivery) + "s now)" : "";
        return names + cost;
    }

    private static String difference(Mode mode, double delta)
    {
        String amount = String.format(Locale.ROOT, "%.2f", Math.abs(delta));
        if (amount.equals("0.00"))
            return mode == Mode.TIME ? "same ETA" : mode == Mode.HERBS ? "same herbs" : "same rounds";
        if (mode == Mode.TIME)
            return "finish " + amount + "s " + (delta > 0 ? "later" : "sooner");
        String unit = mode == Mode.HERBS ? "herb" : "round";
        return amount + (delta > 0 ? " more " : " fewer ") + unit + (amount.equals("1.00") ? "" : "s");
    }

    private static String gains(Planner.Action action)
    {
        StringJoiner result = new StringJoiner(" ");
        for (int i = 0; i < 3; i++)
            if (action.gain[i] > 0)
                result.add("+" + action.gain[i] + "MAL".charAt(i));
        return result.toString();
    }
}
