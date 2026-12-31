package com.mixologyadvisor;

import java.util.EnumSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class IntegrationBenchmarkTest
{
    @Test public void recommendationsStayWithinPairedBenchmarks()
    {
        ForecastEvaluation.evaluate(true);
    }

    @Test public void combinedGoalStopsAdviceAfterLastDelivery()
    {
        for (AdvisorConfig.Mode mode : AdvisorConfig.Mode.values())
        {
            AdvisorConfig config = new AdvisorConfig() {
                public Mode mode() { return mode; }
                public Set<Reward> additionalGoals() { return EnumSet.of(Reward.POTION_STORAGE); }
            };
            MixologyAdvisorPlugin.Session session = new MixologyAdvisorPlugin.Session();
            int[] points = {21550, 17500, 24010};
            int[] stock = {300, 300, 300};
            // Two consecutive identical boards. Even a full batch earns only
            // 28 Lye here. Check progress from actual rewards after each turn.
            for (int turn = 0; turn <= 2; turn++)
            {
                Live live = new Live();
                live.level = 90;
                for (int j = 0; j < 3; j++)
                {
                    live.board[j] = live.station[j] = j;
                    live.points[j] = points[j];
                    live.stock[j] = live.hopper[j] = stock[j];
                }
                AdvisorOverlay.Frame frame = session.update(live, config, Runnable::run);
                Planner.Result result = frame.job.join();
                if (turn == 2)
                {
                    assertTrue(points[2] >= 24050);
                    assertNull(result.action);
                    assertEquals(0, result.rounds);
                    continue;
                }
                assertNotNull(result.action);
                assertEquals(4, result.action.mask & 4);
                int reward = 16 + 4 * Integer.bitCount(result.action.mask);
                for (int j = 0; j < 3; j++)
                {
                    if ((result.action.mask & (1 << j)) != 0)
                    {
                        assertEquals(reward, result.action.gain[j]);
                        points[j] += reward;
                        stock[j] -= 30;
                    }
                }
                assertTrue(AdvisorOverlay.estimate(frame.metric, frame.settings.mode, result)
                    .contains(mode == AdvisorConfig.Mode.TIME ? "left" : "extra herb"));
            }
        }
    }
}
