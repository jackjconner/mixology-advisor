package com.mixologyadvisor;

import java.util.EnumSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.mixologyadvisor.Reward.*;

public class GoalsTest
{
    private static final class Config implements AdvisorConfig
    {
        final Set<Reward> extras = EnumSet.noneOf(Reward.class);
        public Set<Reward> additionalGoals() { return extras; }
        public int mox() { return 100000; }
        public int aga() { return 50; }
        public int lye() { return 20; }
    }

    @Test public void combinedBalanceAndPurchases()
    {
        Config c = new Config();
        Live live = new Live();
        live.points[0] = 16000;
        live.points[1] = 18000;
        live.points[2] = 15100;
        c.extras.add(REAGENT_POUCH);
        assertArrayEquals(REAGENT_POUCH.value, Planner.Settings.read(c).target());
        c.extras.add(POTION_STORAGE);
        Planner.Settings both = Planner.Settings.read(c);
        assertArrayEquals(new int[]{21550,17500,24050}, both.target());
        int[] need = live.remaining(both);
        assertArrayEquals(new int[]{5550,0,8950}, need);
        c.extras.clear();
        for (int i=0;i<3;i++) live.points[i] -= POTION_STORAGE.value[i];
        assertArrayEquals(need, live.remaining(Planner.Settings.read(c)));
        assertNotEquals(both, Planner.Settings.read(c));
    }

    @Test public void outfitAndReserve()
    {
        Config c = new Config();
        c.extras.addAll(EnumSet.of(FULL_ALCHEMIST_OUTFIT, ALCHEMIST_GLOVES, CUSTOM_TOTALS));
        assertArrayEquals(new int[]{120550,19650,26220}, Planner.Settings.read(c).target());
    }

    @Test public void combinedAdviceReplaysInBothModes()
    {
        for (AdvisorConfig.Mode mode : AdvisorConfig.Mode.values())
        {
            AdvisorConfig c = new AdvisorConfig() {
                public Mode mode() { return mode; }
                public Set<Reward> additionalGoals() { return EnumSet.of(POTION_STORAGE); }
            };
            Live live = new Live();
            live.level = 90;
            live.board[2] = 2;
            System.arraycopy(Planner.Settings.read(c).target(),0,live.points,0,3);
            live.points[2] -= 20;
            MixologyAdvisorPlugin.Session session = new MixologyAdvisorPlugin.Session();
            AdvisorOverlay.Frame f = session.update(live,c,Runnable::run);
            String draft = Feedback.draft(f);
            assertTrue(draft.contains("Potion storage + Reagent pouch"));
            RecommendationReplay r = new RecommendationReplay(draft.substring(draft.lastIndexOf('\n')+1));
            assertArrayEquals(new int[]{0,0,20}, r.input.need);
            assertEquals(r.reported, Feedback.decision(r.solve()));
        }
    }
}
