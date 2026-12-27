package com.mixologyadvisor;

import java.util.Arrays;
import org.junit.Test;
import static com.mixologyadvisor.AdvisorConfig.Mode;
import static org.junit.Assert.*;

/** Independent checks. The expected values never use Planner.choose or its rollout code. */
public class OptimizerEvaluationTest
{
    private static final int[] ZERO = new int[3];

    private static Planner.Settings settings(Mode mode, int delivery)
    {
        return Planner.Settings.read(new AdvisorConfig() {
            public Mode mode() { return mode; }
            public int delivery() { return delivery; }
            public int catchRate() { return 0; }
        });
    }

    @Test public void allBoardsAndDigweedAssignmentsConservePasteAndResin()
    {
        String[] codes = {"MMM","AAA","LLL","MMA","MML","AAM","ALA","MLL","ALL","MAL"};
        assertArrayEquals(codes, Data.CODE);
        assertArrayEquals(new int[]{60,60,60,63,66,69,72,75,78,81}, Data.LEVEL);
        assertArrayEquals(new int[]{5,5,5,4,4,4,4,4,4,3}, Data.WEIGHT);
        int checks = 0;
        for (int key = 0; key < 1000; key++)
        {
            int[] board = {key / 100, key / 10 % 10, key % 10};
            for (int mask = 1; mask <= 7; mask++)
                for (int weed = -1; weed < 3; weed++)
                {
                    if (weed >= 0 && (mask & (1 << weed)) == 0)
                        continue;
                    int[] gain = new int[3], cost = new int[3];
                    for (int slot = 0; slot < 3; slot++)
                    {
                        if ((mask & (1 << slot)) == 0)
                            continue;
                        String code = codes[board[slot]];
                        for (int j = 0; j < 3; j++)
                        {
                            int count = 3 - code.replace("MAL".substring(j, j + 1), "").length();
                            cost[j] += count * 10;
                            int base = code.equals("MAL") ? 20 : Math.min(20, count * 10);
                            gain[j] += base * (slot == weed ? 2 : 1);
                        }
                    }
                    int percent = new int[]{0,100,120,140}[Integer.bitCount(mask)];
                    for (int j = 0; j < 3; j++)
                        gain[j] = gain[j] * percent / 100;
                    Planner.Action a = new Planner.Action(board, mask, weed, -1, 0);
                    assertArrayEquals(cost, a.cost);
                    assertArrayEquals(gain, a.gain);
                    assertArrayEquals(ZERO, new Planner.Action(board, mask, weed, -1, mask).cost);
                    checks++;
                }
        }
        assertEquals(19000, checks);
        for (int id = 0; id < codes.length; id++)
        {
            Planner.Action refresh = new Planner.Action(ZERO, 0, -1, id, 0);
            int[] expected = new int[3];
            expected[codes[id].contains("L") ? 2 : codes[id].contains("A") ? 1 : 0] = 10;
            assertArrayEquals(expected, refresh.gain);
        }
    }

    // At level 60 there are three equally likely potions. With one resin left
    // to earn, a board is fully described by the number of matching orders.
    // Its probabilities are 8,12,6,1 out of 27. A zero-match board can be
    // refreshed for 10. With matches, adding fillers increases the batch bonus.
    // A zero-progress move can never beat an equally cheap positive one.
    private static double exact(int need, int matches, int delivery, double[] future)
    {
        if (matches == 0)
            return 16 + delivery + future[Math.max(0, need - 10)];
        double best = Double.POSITIVE_INFINITY;
        for (int n = 1; n <= 3; n++)
        {
            int earned = Math.min(matches, n) * (n == 1 ? 20 : n == 2 ? 24 : 28);
            best = Math.min(best, 16 * n + delivery
                + future[Math.max(0, need - earned)]);
        }
        return best;
    }

    @Test public void compareAgainstExactLevel60Endgames()
    {
        int[] frequency = {8,12,6,1};
        int cases = 0, misses = 0;
        double worst = 0;
        String example = "";
        for (int delivery : new int[]{5, 24})
        {
            Planner.Settings config = settings(Mode.TIME, delivery);
            double[] future = new double[61];
            for (int need = 1; need <= 60; need++)
                for (int matches = 0; matches <= 3; matches++)
                    future[need] += frequency[matches] * exact(need, matches, delivery, future) / 27;
            for (int need : new int[]{1,10,11,20,21,24,25,28,29,30,31,40,41,48,49,56,60})
                for (int matches = 0; matches <= 3; matches++)
                {
                    int[] board = {0,1,0};
                    Arrays.fill(board, 0, matches, 2);
                    Planner.Input input = new Planner.Input(config, 60, new int[]{0,0,need}, ZERO, board, false, 0, 0);
                    Planner.Action a = new Planner(input).plan().action;
                    int earned = a.off >= 0 ? (a.off == 2 ? 10 : 0)
                        : Integer.bitCount(a.mask & ((1 << matches) - 1)) * (a.n == 1 ? 20 : a.n == 2 ? 24 : 28);
                    double cost = a.n * 16 + delivery + future[Math.max(0, need - earned)];
                    double gap = cost - exact(need, matches, delivery, future);
                    cases++;
                    assertTrue(gap >= -1e-8);
                    if (gap > 1e-8)
                    {
                        misses++;
                        if (gap > worst)
                        {
                            worst = gap;
                            example = "delivery=" + delivery + " need=" + need + " matches=" + matches + " n=" + a.n;
                        }
                    }
                }
        }
        System.out.println(cases + " exact decisions, " + misses + " misses. Worst gap " + worst + " " + example);
        assertEquals(example, 0, misses);
    }

    @Test public void twoSinglesCanBeatFinishingImmediately()
    {
        for (int level : new int[]{60, 81, 99})
        {
            int[] need = {0,0,28}, board = {0,1,2};
            Planner.Result fast = new Planner(new Planner.Input(AdvisorTest.options(Mode.TIME), level, need,
                ZERO, board, false, 0, 0)).plan();
            assertEquals(4, fast.action.mask);
            assertEquals(42, fast.seconds);
            assertEquals(2, fast.rounds);
            assertTrue(fast.comparisons.stream().anyMatch(c -> c.alternative.n == 3 && c.delta == 11));
            Planner.Result slowDelivery = new Planner(new Planner.Input(settings(Mode.TIME, 24), level, need,
                ZERO, board, false, 0, 0)).plan();
            assertEquals(7, slowDelivery.action.mask);
            assertEquals(1, slowDelivery.rounds);
            assertEquals(72, slowDelivery.seconds);
        }
    }

    @Test public void expiredBoostAndPaidPotionsAreRespected()
    {
        int[] board = {9,0,1}, need = {20,20,20};
        for (Mode mode : Mode.values())
        {
            Planner.Settings config = AdvisorTest.options(mode);
            Planner.Result locked = new Planner(new Planner.Input(config, 60, need, ZERO, board, false, 0, 0)).plan();
            assertEquals(0, locked.action.mask & 1);
            assertTrue(locked.action.off < 3);
            Planner.Result paid = new Planner(new Planner.Input(config, 60, need, ZERO, board, false, 0, 1)).plan();
            assertEquals(1, paid.action.mask);
            assertEquals(5, paid.seconds);
            assertArrayEquals(ZERO, paid.action.cost);
            assertEquals(0, paid.herbs);
        }
    }

    @Test public void herbsCountWholeRefillsAndDeductOnlyUnpaidPaste()
    {
        Planner.Settings config = settings(Mode.HERBS, 5);
        int[] board = {0,1,2}, need = {28,28,28};
        // Requiring two finished orders leaves only LLL to pay for. No way
        // to earn the missing Lye with zero Lye paste and no digweed.
        for (int stock : new int[]{0, 1, 29, 30, 90})
        {
            Planner.Result r = new Planner(new Planner.Input(config, 60, need, new int[]{0,0,stock},
                board, false, 0, 3)).plan();
            assertEquals(7, r.action.mask);
            assertArrayEquals(new int[]{0,0,30}, r.action.cost);
            assertEquals(stock < 30 ? 1 : 0, r.herbs);
            assertArrayEquals(new int[]{0,0,r.herbs}, r.additional);
        }
    }

    @Test public void futureDigweedUsesTheConfiguredPickupRateAndDoesNotEraseHeldDigweed()
    {
        int[] board = {0,1,2}, need = {0,0,60};
        Planner.Settings none = settings(Mode.TIME, 5);
        Planner.Settings full = Planner.Settings.read(new AdvisorConfig() {
            public int interval() { return 1; }
        });
        Planner disabled = new Planner(new Planner.Input(none, 60, need, ZERO, board, false, 0, 0));
        Planner enabled = new Planner(new Planner.Input(full, 60, need, ZERO, board, false, 0, 0));
        Planner saved = new Planner(new Planner.Input(none, 60, need, ZERO, board, true, 0, 0));
        Planner.Action first = new Planner.Action(board, 4, -1, -1, 0);
        int improved = 0, heldImproved = 0;
        for (int seed = 0; seed < 512; seed++)
        {
            int baseline = disabled.run(0, seed, first).rounds;
            int random = enabled.run(0, seed, first).rounds;
            int held = saved.run(0, seed, first).rounds;
            assertTrue(random <= baseline);
            assertTrue(held <= baseline);
            if (random < baseline)
                improved++;
            if (held < baseline)
                heldImproved++;
        }
        assertTrue(improved > 0 && improved < heldImproved);
    }
}
