package com.mixologyadvisor;

import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import static com.mixologyadvisor.AdvisorConfig.Mode;
import static com.mixologyadvisor.Data.CODE;
import static com.mixologyadvisor.OptimizerChat.recipes;

/** Describe the scored tradeoff without changing the planner or running another forecast. */
final class DecisionExplanation
{
    private static final String[] RESIN = {"Mox", "Aga", "Lye"};

    static String targets(int[] need)
    {
        StringJoiner missing = new StringJoiner(", ");
        StringJoiner done = new StringJoiner(" and ");
        for (int i = 0; i < 3; i++)
            if (need[i] > 0)
                missing.add(need[i] + " " + RESIN[i]);
            else
                done.add(RESIN[i]);
        return "Need " + missing + (done.length() == 0 ? "" : ". " + done + " done.");
    }

    static void append(List<String> lines, AdvisorOverlay.Frame frame, Planner.Result result, int[] need)
    {
        Planner.Action pick = result.action;
        Mode mode = frame.settings.mode;
        int[] board = frame.live.board;
        boolean finishes = true;
        for (int j = 0; j < 3; j++)
            finishes &= pick.gain[j] >= need[j];
        if (finishes)
        {
            lines.add("This delivery reaches your " + frame.settings.shortGoal() + " goal.");
            return;
        }
        if (result.comparisons.isEmpty())
        {
            if (pick.n > 1)
                lines.add("One delivery earns a " + bonus(pick) + " bonus on all " + pick.n + " orders.");
            else if (pick.off >= 0)
                lines.add("Refresh the board and earn 10 " + RESIN[resinIndex(pick)] + ".");
            else if (pick.weed >= 0)
                lines.add("Digweed doubles the reward from " + CODE[board[pick.weed]] + ".");
            return;
        }

        Planner.Comparison next = result.comparisons.get(0);
        if (result.preferredOrder)
        {
            // The preference compares finalists. A pruned option may have a
            // lower preliminary score from fewer samples.
            Planner.Comparison refresh = null;
            for (Planner.Comparison c : result.comparisons)
                if (c.alternative.off >= 0 && (refresh == null || c.samples > refresh.samples))
                    refresh = c;
            if (refresh != null)
            {
                lines.add("Orders win when a refresh saves at most " + Planner.REQUEST_TOLERANCE_SECONDS + "s.");
                String name = recipes(board, refresh.alternative);
                lines.add("A refresh with " + name + (Math.abs(refresh.delta) < .005
                    ? " has the same estimated time." : " would save only " + amount(refresh.delta) + "s overall."));
                return;
            }
        }
        Planner.Action other = next.alternative;
        String rival = (other.off >= 0 ? "a refresh with " : "") + recipes(board, other);

        if (mode == Mode.HERBS)
        {
            int now = refills(frame, pick), instead = refills(frame, other);
            lines.add("Extra herbs this batch - " + now + " vs " + instead + " for " + rival + ".");
        }
        else
            lines.add(tradeoff(board, pick, other, need));

        if (mode == Mode.TIME)
        {
            // Both alternatives pay for one delivery and include the same finished slots.
            // Total cost difference = current difference + future difference.
            int extra = Planner.boardSeconds(pick, frame.settings, frame.done, frame.live.station) - Planner.boardSeconds(other, frame.settings, frame.done, frame.live.station);
            double futureSaved = extra + next.delta;
            if (extra != 0)
            {
                String now = extra > 0 ? "Spend " + extra + "s more now" : "Save " + -extra + "s now";
                String later = Math.abs(futureSaved) < .005 ? "future time is the same"
                    : (futureSaved > 0 ? "save ~" : "spend ~") + amount(futureSaved) + "s later";
                lines.add(now + ", " + later + ".");
            }
        }
        if (Math.abs(next.delta) < .005)
        {
            lines.add("Overall - " + rival + " would tie at this precision.");
            return;
        }
        boolean close = mode == Mode.TIME && Math.abs(next.delta) <= Planner.REQUEST_TOLERANCE_SECONDS;
        String prefix = close ? "Close call - " : "Overall - ";
        String verb = mode == Mode.HERBS ? "use " : "";
        lines.add(prefix + rival + " would " + verb + OptimizerChat.difference(mode, next.delta) + ".");
    }

    private static String tradeoff(int[] board, Planner.Action pick, Planner.Action other, int[] need)
    {
        if (pick.premix && !other.premix)
            return "Saving boosted MAL leaves you free to pick up more digweed.";
        if (other.premix && !pick.premix && pick.weed < 0)
            return "Keeping digweed loose lets you choose a different recipe later.";
        Planner.Action big = pick.n >= other.n ? pick : other;
        Planner.Action small = big == pick ? other : pick;
        int added = big.mask & ~small.mask;
        if (small.off < 0 && (small.mask & big.mask) == small.mask && big.weed == small.weed
            && added != 0)
        {
            StringJoiner extra = new StringJoiner("+");
            for (int i = 0; i < 3; i++)
                if ((added & 1 << i) != 0)
                    extra.add(CODE[board[i]]);
            String useful = changes(big, small, need);
            if (useful.isEmpty())
                return "Adding " + extra + " gives no extra resin toward your goal.";
            return "Adding " + extra + " (" + bonus(small) + " to " + bonus(big) + " bonus) gives " + useful + ".";
        }
        if (pick.mask == other.mask && pick.weed != other.weed)
            return pick.weed < 0 ? "Save digweed for a future board."
                : "Digweed doubles the reward from " + CODE[board[pick.weed]] + ".";
        String gains = changes(pick, other, need);
        return gains.isEmpty() ? "Both give the same progress toward your goal."
            : "Goal progress vs " + recipes(board, other) + " - " + gains + ".";
    }

    // Cap both gains before subtracting. Surplus resin cannot shorten this goal.
    private static String changes(Planner.Action a, Planner.Action b, int[] need)
    {
        StringJoiner values = new StringJoiner(", ");
        for (int i = 0; i < 3; i++)
        {
            int delta = Math.min(need[i], a.gain[i]) - Math.min(need[i], b.gain[i]);
            if (delta != 0)
                values.add((delta > 0 ? "+" : "") + delta + " " + RESIN[i]);
        }
        return values.toString();
    }

    private static String bonus(Planner.Action a)
    {
        return (a.n - 1) * 20 + "%";
    }

    private static int resinIndex(Planner.Action a)
    {
        return a.gain[2] > 0 ? 2 : a.gain[1] > 0 ? 1 : 0;
    }

    private static int refills(AdvisorOverlay.Frame frame, Planner.Action a)
    {
        int[] yields = frame.settings.yields();
        int extra = 0;
        for (int i = 0; i < 3; i++)
            extra += Math.max(0, a.cost[i] - frame.live.stock[i] + yields[i] - 1) / yields[i];
        return extra;
    }

    private static String amount(double value)
    {
        return String.format(Locale.ROOT, "%.2f", Math.abs(value));
    }
}
