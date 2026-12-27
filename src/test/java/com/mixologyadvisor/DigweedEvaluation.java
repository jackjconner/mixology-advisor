package com.mixologyadvisor;

import java.util.Arrays;
import java.util.Locale;
import java.util.SplittableRandom;
import static com.mixologyadvisor.AdvisorConfig.Mode;
import static com.mixologyadvisor.Planner.Action;

/** Isolate the current digweed decision. Both arms use later pickups on unfinished MALs. */
public final class DigweedEvaluation
{
    static final int MAL = 9;
    private static final int TRIALS = 20000;
    private final Planner.Input input;
    private final Planner planner;
    private final int policy;
    private final int[] pool;
    private final double[] chance;
    private final Action[][] cache = new Action[5000][];

    enum Strategy { USE_NOW, PREMIX_MAL, HOLD_LOOSE, ADVISOR }

    DigweedEvaluation(Planner.Input input)
    {
        if (input.level < Data.LEVEL[MAL] || input.settings.mode == Mode.HERBS
            || !input.held || input.mixedMask != 0 || input.finishedMask != 0)
            throw new IllegalArgumentException("Requires MAL unlocked, Time mode, one digweed and a fresh board");
        this.input = input;
        planner = new Planner(input);
        policy = planner.trainPolicy();
        pool = new int[Arrays.stream(Data.WEIGHT).sum()];
        int end = 0;
        for (int i = 0; i < Data.WEIGHT.length; i++)
            for (int j = 0; j < Data.WEIGHT[i]; j++)
                pool[end++] = i;
        chance = new double[4 * input.settings.seconds + input.settings.delivery + 1];
        for (int i = 1; i < chance.length; i++)
            chance[i] = -Math.expm1(-i * input.settings.catchRate / (6000.0 * input.settings.interval));
    }

    static int malSlots(int[] board)
    {
        int slots = 0;
        for (int i = 0; i < 3; i++)
            if (board[i] == MAL)
                slots |= 1 << i;
        return slots;
    }

    // Each pre-mixed base can fill one matching order, including duplicate MAL orders.
    // Keep the already enhanced reward inside choose() so it affects the batch decision.
    static int applyStored(Action a, int slots, int available)
    {
        int used = Math.min(available, Integer.bitCount(a.mask & slots));
        for (int j = 0; j < 3; j++)
            a.gain[j] += used * (a.n == 3 ? 28 : a.n == 2 ? 24 : 20);
        return used;
    }

    static final class Outcome
    {
        final int score;
        final int unused;

        Outcome(int score, int unused)
        {
            this.score = score;
            this.unused = unused;
        }
    }

    Outcome simulate(long seed, Strategy strategy, Action first)
    {
        SplittableRandom rng = new SplittableRandom(seed);
        int[] need = input.need.clone(), stock = input.stock.clone(), board = new int[3];
        boolean advisor = strategy == Strategy.ADVISOR;
        boolean loose = strategy == Strategy.HOLD_LOOSE;
        int supply = strategy == Strategy.PREMIX_MAL || loose ? 1 : 0;
        int prep = strategy == Strategy.PREMIX_MAL ? 1 : 0;
        int[] saved = new int[Data.CODE.length];
        boolean held = true;
        int elapsed = 0, rounds = 0;
        while (Planner.sum(need) > 0)
        {
            Action action = first;
            int used = 0;
            if (rounds > 0)
            {
                for (int j = 0; j < 3; j++)
                    board[j] = pool[rng.nextInt(pool.length)];
                if (advisor)
                    action = planner.choose(planner.future(board, held, saved), need, stock, policy, held);
                else
                {
                    // Independent fixed strategies add the matching bonus without
                    // relying on production storage or inventory bookkeeping.
                    int slots = malSlots(board);
                    int count = Math.min(supply, Integer.bitCount(slots));
                    int key = board[0] * 100 + board[1] * 10 + board[2] + count * 1000;
                    if (cache[key] == null)
                    {
                        Action[] choices = planner.options(board, false, 0, 0);
                        for (Action a : choices)
                            applyStored(a, slots, count);
                        cache[key] = choices;
                    }
                    action = planner.choose(cache[key], need, stock, policy, false);
                    used = Math.min(count, Integer.bitCount(action.mask & slots));
                    supply -= used;
                }
            }
            int seconds = action.seconds(input.settings, 0);
            if (advisor)
            {
                Planner.consume(action, rounds == 0 ? input.board : board, 0, saved);
                held &= action.weed < 0 && !action.premix;
            }
            else if (!loose)
                seconds += (prep - used) * input.settings.mixSeconds;
            for (int j = 0; j < 3; j++)
            {
                need[j] = Math.max(0, need[j] - action.gain[j]);
                stock[j] = Math.max(0, stock[j] - action.cost[j]);
            }
            elapsed += seconds;
            rounds++;
            prep = 0;
            // Draw on every board to pair the arms, even when already holding a herb.
            if (rng.nextDouble() < chance[seconds] && Planner.sum(need) > 0)
            {
                if (advisor)
                    held = true;
                else if (!loose || supply == 0)
                {
                    supply++;
                    prep = 1;
                }
            }
        }
        return new Outcome(elapsed,
            advisor ? saved[MAL] : loose ? 0 : supply);
    }

    private static final class Paired
    {
        double sum, squares;
        int wins, ties;
        void add(int delta)
        {
            sum += delta;
            squares += (double)delta * delta;
            if (delta > 0) wins++;
            if (delta == 0) ties++;
        }
        void print(String label)
        {
            double mean = sum / TRIALS;
            double se = Math.sqrt(Math.max(0, squares - sum * mean) / (TRIALS * (TRIALS - 1.0)));
            System.out.printf(Locale.ROOT, "  %s savings %.3f (95%% MC %.3f to %.3f), W/T/L %d/%d/%d%n",
                label, mean, mean - 1.96 * se, mean + 1.96 * se, wins, ties, TRIALS - wins - ties);
        }
    }

    void compare(int slot)
    {
        Action pick = planner.best(policy);
        if ((pick.mask & (1 << slot)) == 0 || malSlots(input.board) != 0)
            throw new IllegalArgumentException("Choose a delivered slot on a board with no MAL");
        Action plain = new Action(input.board, pick.mask, -1, -1, 0);
        Action now = new Action(input.board, pick.mask, slot, -1, 0);
        Paired nowVsMal = new Paired(), looseVsMal = new Paired(), advisorVsMal = new Paired();
        long[] sums = new long[4];
        long unusedNow = 0, unusedMal = 0;
        for (int i = 0; i < TRIALS; i++)
        {
            long seed = 14500000L + i;
            Outcome spendRun = simulate(seed, Strategy.USE_NOW, now);
            Outcome malRun = simulate(seed, Strategy.PREMIX_MAL, plain);
            unusedNow += spendRun.unused;
            unusedMal += malRun.unused;
            int spend = spendRun.score;
            int mal = malRun.score;
            int hold = simulate(seed, Strategy.HOLD_LOOSE, plain).score;
            int current = simulate(seed, Strategy.ADVISOR, pick).score;
            sums[0] += spend;
            sums[1] += mal;
            sums[2] += hold;
            sums[3] += current;
            nowVsMal.add(mal - spend);
            looseVsMal.add(mal - hold);
            advisorVsMal.add(mal - current);
        }
        System.out.printf(Locale.ROOT, "%s %s pick %s, spend on %s. Means now %.3f, MAL %.3f, loose %.3f, advisor %.3f%n",
            input.settings.mode, Arrays.toString(input.need), OptimizerChat.recipes(input.board, pick),
            Data.CODE[input.board[slot]], sums[0]/(double)TRIALS, sums[1]/(double)TRIALS,
            sums[2]/(double)TRIALS, sums[3]/(double)TRIALS);
        System.out.printf(Locale.ROOT, "  Unused enhanced bases per run: now %.3f, MAL %.3f%n",
            unusedNow / (double)TRIALS, unusedMal / (double)TRIALS);
        nowVsMal.print("now vs MAL");
        looseVsMal.print("loose vs MAL");
        advisorVsMal.print("advisor vs MAL");
    }

    public static void main(String[] args)
    {
        int m = args.length == 0 ? 1200 : Integer.parseInt(args[0]);
        int l = args.length == 0 ? 1700 : Integer.parseInt(args[1]);
        for (int[] need : new int[][]{{m,0,l}, {m,m,m}, {0,0,l}, {0,0,160}, {0,0,40}})
        {
            Planner.Input input = new Planner.Input(AdvisorTest.options(Mode.TIME), 90, need, new int[3],
                new int[]{4,6,7}, true, 0, 0);
            new DigweedEvaluation(input).compare(2);
        }
    }
}
