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
    private boolean expanded;

    void clear()
    {
        shown = null;
    }

    void update(Client client, boolean enabled, AdvisorOverlay.Frame frame, boolean options)
    {
        if (!enabled)
        {
            clear();
            return;
        }
        if ((shown == frame.job && expanded == options) || !frame.job.isDone() || frame.job.isCompletedExceptionally())
            return;
        Planner.Result result = frame.job.getNow(null);
        shown = frame.job;
        expanded = options;
        for (String message : lines(frame, result, options))
            client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", message, "");
    }

    static List<String> lines(AdvisorOverlay.Frame frame, Planner.Result result, boolean options)
    {
        List<String> lines = new ArrayList<>();
        Planner.Action pick = result.action;
        if (pick == null)
        {
            CompanionGoal linked = frame.live.companion;
            lines.add(linked != null && linked.prompt != null ? linked.prompt : frame.settings.shortGoal() + " resin goal reached.");
            return lines;
        }

        Planner.Settings settings = frame.settings;
        int[] need = frame.live.remaining(settings);
        // Keep pipes out of game messages. The client can strip the entire
        // prefix through the first pipe, including the recipe names.
        lines.add("Mixology " + settings.mode + " - " + DecisionExplanation.targets(need)
            + (frame.live.held ? " (* digweed)" : ""));
        String instruction = pick.off >= 0 ? "REFRESH with " : "MAKE ";
        lines.add(instruction + describe(frame, pick) + " - " + gains(pick));
        if (pick.premix)
            lines.add(storage(pick));
        DecisionExplanation.append(lines, frame, result, need);
        if (!options)
            return lines;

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
            lines.add((other.off >= 0 ? "Refresh with " : "") + describe(frame, other)
                + " - " + difference(settings.mode, comparison.delta) + " - " + gains(other));
        }
        return lines;
    }

    private static int category(Planner.Action a)
    {
        return a.off >= 0 ? 1 : 1 << a.n;
    }

    static String storage(Planner.Action a)
    {
        return (a.needsBase ? "Mix MAL and add digweed." : "Add digweed to your existing MAL.")
            + " Keep it unfinished for a later order.";
    }

    static String recipes(int[] board, Planner.Action a)
    {
        StringJoiner names = new StringJoiner("+");
        if (a.off >= 0)
            names.add(CODE[a.off]);
        for (int i = 0; i < 3; i++)
            if ((a.mask & (1 << i)) != 0)
                names.add(CODE[board[i]] + (a.weed == i ? "*" : (a.enhanced & 1 << i) != 0 ? " (boosted)" : ""));
        return names + (a.premix ? " + save MAL*" : "");
    }

    private static String describe(AdvisorOverlay.Frame frame, Planner.Action a)
    {
        Planner.Settings settings = frame.settings;
        String cost = settings.mode == Mode.TIME ? " (" + Planner.boardSeconds(a, settings, frame.done, frame.live.station) + "s now)" : "";
        return recipes(frame.live.board, a) + cost;
    }

    static String difference(Mode mode, double delta)
    {
        String amount = String.format(Locale.ROOT, "%.2f", Math.abs(delta));
        if (amount.equals("0.00"))
            return mode == Mode.TIME ? "same ETA" : "same herbs";
        if (mode == Mode.TIME)
            return "finish " + amount + "s " + (delta > 0 ? "later" : "sooner");
        return amount + (delta > 0 ? " more " : " fewer ") + "herb" + (amount.equals("1.00") ? "" : "s");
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
