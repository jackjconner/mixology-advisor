package com.mixologyadvisor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import static com.mixologyadvisor.AdvisorConfig.Mode;

/** Out-of-sample first-delivery benchmark. No client, account or network required. */
public final class ForecastEvaluation
{
    private static final int TRIALS = 1024;

    public static void main(String[] args)
    {
        for (Mode mode : Mode.values())
        {
            check("duplicates", mode, 90, new int[]{2,2,3}, new int[]{1200,480,1680}, new int[]{300,300,600}, false);
            check("lye-heavy", mode, 85, new int[]{0,0,7}, new int[]{3200,700,4700}, new int[]{500,500,500}, false);
            check("digweed", mode, 81, new int[]{9,3,7}, new int[]{400,650,750}, new int[]{200,300,100}, true);
            check("pre-mix", mode, 90, new int[]{4,6,7}, new int[]{1200,0,1700}, new int[]{300,300,600}, true);
            check("refresh", mode, 78, new int[]{3,3,1}, new int[]{100,20,200}, new int[]{30,80,10}, false);
            check("low-level", mode, 60, new int[]{0,1,2}, new int[]{180,350,200}, new int[]{90,200,300}, true);
            check("stocked", mode, 75, new int[]{4,5,6}, new int[]{100,150,210}, new int[]{500,500,500}, false);
        }
    }

    private static void check(String name, Mode mode, int level, int[] board, int[] need, int[] stock, boolean held)
    {
        Planner.Input input = new Planner.Input(AdvisorTest.options(mode), level, need, stock, board, held, 0, 0);
        Planner planner = new Planner(input);
        int policy = planner.trainPolicy();
        Planner.Action pick = planner.best(policy);
        // Enumerate again, including actions pruned before the planner scored them.
        List<Planner.Action> actions = new ArrayList<>();
        for (int mask = 1; mask <= 7; mask++)
        {
            actions.add(new Planner.Action(board, mask, -1, -1, 0));
            if (held && level >= Data.LEVEL[Data.MAL] && (mask & DigweedEvaluation.malSlots(board)) == 0)
                actions.add(new Planner.Action(board, mask, -1, -1, 0, 0, 0, true, true));
            if (held)
                for (int i = 0; i < 3; i++)
                    if ((mask & (1 << i)) != 0)
                        actions.add(new Planner.Action(board, mask, i, -1, 0));
        }
        for (int id = 0; id < Data.LEVEL.length; id++)
            if (Data.LEVEL[id] <= level && id != board[0] && id != board[1] && id != board[2])
            {
                actions.add(new Planner.Action(board, 0, -1, id, 0));
                if (held && level >= Data.LEVEL[Data.MAL] && id != Data.MAL)
                    actions.add(new Planner.Action(board, 0, -1, id, 0, 0, 0, true, true));
            }

        double best = Double.POSITIVE_INFINITY, chosen = Double.NaN;
        Planner.Action winner = null;
        for (Planner.Action action : actions)
        {
            long sum = 0;
            for (int i = 0; i < TRIALS; i++)
            {
                Planner.Run run = planner.run(policy, 9000000 + i, action);
                sum += mode == Mode.TIME ? run.seconds : run.herbs;
            }
            double mean = sum / (double)TRIALS;
            if (pick.mask == action.mask && pick.off == action.off && pick.weed == action.weed && pick.premix == action.premix)
                chosen = mean;
            if (mean < best)
            {
                winner = action;
                best = mean;
            }
        }
        if (!Double.isFinite(chosen))
            throw new AssertionError("Illegal first action for " + name);
        System.out.printf(Locale.ROOT, "%-6s %-11s pick %-13s mean %8.3f  best %-13s gap %6.3f  (%d alternatives)%n",
            mode, name, label(board, pick), chosen, label(board, winner), chosen - best, actions.size() - 1);
    }

    private static String label(int[] board, Planner.Action a)
    {
        return (a.off < 0 ? "" : "refresh ") + OptimizerChat.recipes(board, a);
    }
}
