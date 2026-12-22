package com.mixologyadvisor;

import org.junit.Test;
import static org.junit.Assert.*;

public class TimePreferenceTest
{
    private Planner.Action pick(int... need)
    {
        Planner.Input input = new Planner.Input(AdvisorTest.options(AdvisorConfig.Mode.TIME),
            90, need, new int[]{500, 500, 500}, new int[]{3, 3, 1}, false, 0, 0);
        return new Planner(input).plan().action;
    }

    @Test public void requestedMmaWinsWhenRefreshSavesLessThanTwoSeconds()
    {
        Planner.Action choice = pick(100, 20, 200);
        assertEquals(-1, choice.off);
        assertEquals(1, choice.n);
        assertArrayEquals(new int[]{20, 10, 0}, choice.gain);
    }

    @Test public void offOrderLyeStillWinsWhenItSavesMoreThanTwoSeconds()
    {
        assertEquals("LLL", Data.CODE[pick(20, 10, 50).off]);
    }

    @Test public void offOrderCanStillFinishImmediately()
    {
        assertEquals("LLL", Data.CODE[pick(0, 0, 10).off]);
    }
}
