package com.mixologyadvisor;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.Test;
import static com.mixologyadvisor.AdvisorConfig.Estimate;
import static com.mixologyadvisor.AdvisorConfig.Mode;
import static org.junit.Assert.*;

public class AdvisorDisplayTest
{
    @Test public void badgesStackWhenTheBoardIsNarrow() throws java.io.IOException
    {
        for (int width : new int[]{120, 320})
        {
            var image = new java.awt.image.BufferedImage(width, 72, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var graphics = image.createGraphics();
            try
            {
                assertTrue(AdvisorOverlay.paintBadges(graphics, new java.awt.Rectangle(0, 0, width, 4),
                    "~1m left", "Save digweed", new java.awt.Color(0xB8E986), new net.runelite.api.Point(10, 15)));
            }
            finally
            {
                graphics.dispose();
            }
            assertEquals(width == 120, image.getRGB(10, 45) != 0);
            javax.imageio.ImageIO.write(image, "png", new java.io.File("build/badges-" + width + ".png"));
        }
    }

    @Test public void onlyTimeAndHerbsAreObjectives()
    {
        assertArrayEquals(new Mode[]{Mode.TIME, Mode.HERBS}, Mode.values());
        assertEquals(Mode.TIME, Planner.Settings.read(AdvisorTest.defaults).mode);
    }

    @Test public void changingDisplayDoesNotRetrainThePlanner()
    {
        Live live = new Live();
        live.level = 85;
        MixologyAdvisorPlugin.Session session = new MixologyAdvisorPlugin.Session();
        AdvisorOverlay.Frame first = session.update(live, AdvisorTest.defaults, task -> {});
        AdvisorConfig changed = new AdvisorConfig() {
            public Estimate estimate() { return Estimate.TIME; }
            public boolean details() { return false; }
        };
        AdvisorOverlay.Frame next = session.update(live, changed, task -> fail("unnecessary forecast"));
        assertSame(first.job, next.job);
        assertEquals(Estimate.OBJECTIVE, first.metric);
        assertEquals(Estimate.TIME, next.metric);
        assertFalse(next.details);
        session.clear();
    }

    @Test public void compactEstimateAndHoverExplainTheSameBatch()
    {
        Live live = new Live();
        live.board[0] = 2;
        live.board[1] = 2;
        live.board[2] = 3;
        Planner.Settings config = AdvisorTest.options(Mode.TIME);
        live.points[0] = config.target()[0];
        live.points[1] = config.target()[1];
        live.points[2] = config.target()[2] - 66;
        Planner.Action a = new Planner.Action(live.board, 7, -1, -1, 0);
        Planner.Action other = new Planner.Action(live.board, 3, -1, -1, 0);
        Planner.Result r = new Planner.Result(a, 2, 74, 1, new int[]{0,0,1},
            List.of(new Planner.Comparison(other, 4.9, 480)), false);
        AdvisorOverlay.Frame f = new AdvisorOverlay.Frame(live, config, CompletableFuture.completedFuture(r), 0, false, true);
        String details = AdvisorOverlay.details(f, r);
        assertTrue(details.contains("<col=b8e986>Deliver LLL+LLL+MMA (+40% batch)</col>"));
        assertTrue(details.contains("<col=ada6ff>~1m left · 2 rounds · 1 extra herb</col>"));
        assertTrue(details.contains("<col=e8bc86>Alternative</col>"));
        assertTrue(details.contains("LLL+LLL+MMA (+40% batch)"));
        assertTrue(details.contains(" + 56    10 left"));
        assertFalse(details.contains("-28 left"));
        assertTrue(details.contains("LLL+LLL · finish 4.90s later"));
        assertEquals("~1m left", AdvisorOverlay.estimate(Estimate.TIME, Mode.HERBS, r));
        assertEquals("~1m left · 2 rounds", AdvisorOverlay.estimate(Estimate.TIME_AND_ROUNDS, Mode.HERBS, r));
        assertEquals("~1m left", AdvisorOverlay.estimate(Estimate.OBJECTIVE, Mode.TIME, r));
        assertEquals("~1 extra herb", AdvisorOverlay.estimate(Estimate.OBJECTIVE, Mode.HERBS, r));
    }
}
