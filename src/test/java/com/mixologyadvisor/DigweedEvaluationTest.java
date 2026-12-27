package com.mixologyadvisor;

import org.junit.Test;
import static com.mixologyadvisor.AdvisorConfig.Mode;
import static com.mixologyadvisor.DigweedEvaluation.Strategy;
import static org.junit.Assert.*;

public class DigweedEvaluationTest
{
    @Test public void eachStoredBaseBoostsOneMatchingSlot()
    {
        int[] board = {9,7,9};
        int slots = DigweedEvaluation.malSlots(board);
        assertEquals(5, slots);
        Planner.Action pair = new Planner.Action(board, 3, -1, -1, 0);
        assertEquals(1, DigweedEvaluation.applyStored(pair, slots, 2));
        assertArrayEquals(new int[]{60,48,72}, pair.gain);
        Planner.Action triple = new Planner.Action(board, 7, -1, -1, 0);
        assertEquals(2, DigweedEvaluation.applyStored(triple, slots, 3));
        assertArrayEquals(new int[]{126,112,140}, triple.gain);
        Planner.Action mll = new Planner.Action(board, 2, -1, -1, 0);
        assertEquals(0, DigweedEvaluation.applyStored(mll, slots, 3));
        assertArrayEquals(new int[]{10,0,20}, mll.gain);
    }

    @Test public void unusedBaseCostsPrepAndCannotBeatANowFinish()
    {
        int[] board = {4,6,7};
        Planner.Settings config = Planner.Settings.read(new AdvisorConfig() {
            public Mode mode() { return Mode.TIME; }
            public int catchRate() { return 0; }
        });
        DigweedEvaluation eval = new DigweedEvaluation(new Planner.Input(config, 90,
            new int[]{0,0,40}, new int[3], board, true, 0, 0));
        Planner.Action boosted = new Planner.Action(board, 4, 2, -1, 0);
        Planner.Action plain = new Planner.Action(board, 4, -1, -1, 0);
        for (int seed = 0; seed < 256; seed++)
        {
            assertEquals(21, eval.simulate(seed, Strategy.USE_NOW, boosted).score);
            DigweedEvaluation.Outcome saved = eval.simulate(seed, Strategy.PREMIX_MAL, plain);
            assertTrue(saved.score >= 42);
            assertEquals(saved.score, eval.simulate(seed, Strategy.HOLD_LOOSE, plain).score
                + saved.unused * config.mixSeconds);
        }
    }
}
