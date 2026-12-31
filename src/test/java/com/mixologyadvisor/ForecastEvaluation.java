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
        evaluate(false);
    }

    static void evaluate(boolean enforce)
    {
        List<String> failures = new ArrayList<>();
        for (Mode mode : Mode.values())
        {
            check(failures, "duplicates", mode, 90, new int[]{2,2,3}, new int[]{1200,480,1680}, new int[]{300,300,600}, false, 1673.548, 52.246);
            check(failures, "lye-heavy", mode, 85, new int[]{0,0,7}, new int[]{3200,700,4700}, new int[]{500,500,500}, false, 4527.994, 188.781);
            check(failures, "digweed", mode, 81, new int[]{9,3,7}, new int[]{400,650,750}, new int[]{200,300,100}, true, 795.550, 19.383);
            check(failures, "pre-mix", mode, 90, new int[]{4,6,7}, new int[]{1200,0,1700}, new int[]{300,300,600}, true, 1646.204, 51.459);
            check(failures, "refresh", mode, 78, new int[]{3,3,1}, new int[]{100,20,200}, new int[]{30,80,10}, false, 235.680, 9.207);
            check(failures, "low-level", mode, 60, new int[]{0,1,2}, new int[]{180,350,200}, new int[]{90,200,300}, true, 508.118, 10.462);
            check(failures, "stocked", mode, 75, new int[]{4,5,6}, new int[]{100,150,210}, new int[]{500,500,500}, false, 283.897, 0.000);
        }
        if (enforce && !failures.isEmpty())
            throw new AssertionError(String.join("\n", failures));
    }

    private static void check(List<String> failures, String name, Mode mode, int level, int[] board,
                              int[] need, int[] stock, boolean held, double seconds, double herbs)
    {
        // Keep the pace fixed across revisions. Exercise the same session and
        // early recommendation that drive the overlay before scoring alternatives.
        AdvisorConfig config = new AdvisorConfig() {
            public Mode mode() { return mode; }
            public boolean autoPace() { return false; }
        };
        Live live = new Live();
        live.level = level;
        live.held = held;
        int[] target = Planner.Settings.read(config).target();
        for (int j = 0; j < 3; j++)
        {
            live.points[j] = target[j] - need[j];
            live.stock[j] = live.hopper[j] = stock[j];
            live.board[j] = board[j];
        }
        long start = System.nanoTime();
        AdvisorOverlay.Frame frame = new MixologyAdvisorPlugin.Session().update(live, config, Runnable::run);
        Planner.Result result = frame.job.join();
        double elapsedMs = (System.nanoTime() - start) / 1e6;
        Planner.Action pick = result.action;
        Planner.Result preview = ((AdvisorOverlay.Job) frame.job).recommendation;
        if (pick == null || preview == null || preview.action != pick || result.rounds <= 0)
            throw new AssertionError("Missing or inconsistent advice for " + mode + " " + name);

        Planner.Input input = new Planner.Input(AdvisorTest.options(mode), level, need, stock, board, held, 0, 0);
        Planner planner = new Planner(input);
        int policy = planner.trainPolicy();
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
        System.out.printf(Locale.ROOT, "%-6s %-11s pick %-13s mean %8.3f  best %-13s gap %6.3f  (%d alternatives)  forecast %.1f ms%n",
            mode, name, label(board, pick), chosen, label(board, winner), chosen - best, actions.size() - 1, elapsedMs);

        // A shared slowdown in all continuations would be invisible in the gap.
        double baseline = mode == Mode.TIME ? seconds : herbs;
        double tolerance = mode == Mode.TIME ? 2.0 : 0.05;
        double previousGap = mode == Mode.HERBS && name.equals("duplicates") ? 0.148 : 0;
        if (chosen > baseline + tolerance || chosen - best > previousGap + tolerance)
            failures.add(String.format(Locale.ROOT,
                "%s %s (%s): mean %.3f (limit %.3f), gap %.3f (limit %.3f)",
                mode, name, label(board, pick), chosen, baseline + tolerance, chosen - best, previousGap + tolerance));
    }

    private static String label(int[] board, Planner.Action a)
    {
        return (a.off < 0 ? "" : "refresh ") + OptimizerChat.recipes(board, a);
    }
}
