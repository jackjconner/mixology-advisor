package com.mixologyadvisor;

import java.util.EnumSet;
import java.util.Set;
import org.junit.Test;
import static com.mixologyadvisor.Reward.*;
import static org.junit.Assert.*;

public class CompanionGoalTest
{
    private static CompanionGoal read(String reward, String quantity)
    {
        return CompanionGoal.read(true, (group, key) -> {
            assertEquals("masteringmixology", group);
            if ("selectedReward".equals(key))
                return reward;
            assertEquals("rewardQuantity", key);
            return quantity;
        });
    }

    @Test public void allTwelveCompanionRewardsMatchAndOnlyRepeatablesMultiply()
    {
        for (Reward item : EnumSet.complementOf(EnumSet.of(CUSTOM_TOTALS, FULL_ALCHEMIST_OUTFIT)))
        {
            CompanionGoal linked = read(item.name(), "3");
            assertEquals(item, linked.reward);
            int copies = item == ALDARIUM || item.name().endsWith("_POTION_PACK") ? 3 : 1;
            int[] target = Planner.Settings.read(AdvisorTest.defaults, linked).target();
            for (int j = 0; j < 3; j++)
                assertEquals(item.value[j] * copies, target[j]);
        }
        assertEquals(1, read("ALDARIUM", null).quantity);
        assertFalse(AdvisorTest.defaults.followReward());
    }

    @Test public void inactiveOrInvalidSelectionNeverUsesStaleProfileOrManualGoal()
    {
        assertNotNull(CompanionGoal.read(false, (group, key) -> {
            throw new AssertionError("Inactive plugin settings read");
        }).prompt);
        for (String key : new String[]{null, "NONE", "UNKNOWN", "CUSTOM_TOTALS", "FULL_ALCHEMIST_OUTFIT"})
            assertNotNull(read(key, null).prompt);
        for (String quantity : new String[]{"0", "-1", "bad", "1112", "2147483647"})
            assertNotNull(read("ALDARIUM", quantity).prompt);
        assertEquals(1111, read("ALDARIUM", "1111").quantity);
    }

    @Test public void linkedGoalReplacesOnlyPrimaryAndDeduplicatesExtras()
    {
        AdvisorConfig config = new AdvisorConfig() {
            public Set<Reward> additionalGoals() { return EnumSet.of(ALDARIUM, POTION_STORAGE); }
        };
        Planner.Settings linked = Planner.Settings.read(config, read("ALDARIUM", "5"));
        assertEquals("Potion storage + 5 x Aldarium", linked.goalLabel);
        assertArrayEquals(new int[]{8150,6600,9400}, linked.target());
        assertArrayEquals(new int[]{21630,17560,24140}, Planner.Settings.read(config).target());
    }

    private static Live board(CompanionGoal goal)
    {
        Live live = new Live();
        live.companion = goal;
        live.level = 90;
        live.board[2] = 2;
        live.points[0] = 160;
        live.points[1] = 120;
        live.points[2] = 160;
        return live;
    }

    @Test public void changesOnSameBoardReplanAndClearingSelectionStopsAdvice()
    {
        MixologyAdvisorPlugin.Session session = new MixologyAdvisorPlugin.Session();
        AdvisorConfig config = new AdvisorConfig() {
            public boolean followReward() { return true; }
        };
        AdvisorOverlay.Frame first = session.update(board(read("ALDARIUM", "1")), config, Runnable::run);
        assertNull(first.job.join().action);
        AdvisorOverlay.Frame next = session.update(board(read("ALDARIUM", "2")), config, Runnable::run);
        assertEquals(4, next.job.join().action.mask);
        assertTrue(AdvisorOverlay.details(next, next.job.join()).contains("Following Mastering Mixology</br>2 x Aldarium"));
        assertSame(next.job, session.update(board(read("ALDARIUM", "2")), config, Runnable::run).job);
        AdvisorOverlay.Frame empty = session.update(board(read("NONE", null)), config, Runnable::run);
        assertNull(empty.job.join().action);
        assertNull(Feedback.draft(empty));
        assertEquals("Select a reward in Mastering Mixology", OptimizerChat.lines(empty, empty.job.join(), false).get(0));
        AdvisorOverlay.Frame changed = session.update(board(read("REAGENT_POUCH", "2")), config, Runnable::run);
        assertArrayEquals(REAGENT_POUCH.value, changed.settings.target());
        assertNotNull(changed.job.join().action);
    }
}
