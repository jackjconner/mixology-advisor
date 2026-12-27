package com.mixologyadvisor;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import org.junit.Test;
import static org.junit.Assert.*;

public class FeedbackTest
{
    private static Live board()
    {
        Live live = new Live();
        live.level = 90;
        live.board[0] = 2;
        live.board[1] = 2;
        live.board[2] = 3;
        live.station[1] = 1;
        live.station[2] = 2;
        Arrays.fill(live.stock, 90);
        int[] goal = Reward.REAGENT_POUCH.value;
        for (int i = 0; i < 3; i++)
            live.points[i] = goal[i] - (i == 2 ? 40 : 0);
        return live;
    }

    private static RecommendationReplay decode(String draft)
    {
        assertTrue(draft.startsWith("Orders  "));
        assertTrue(draft.matches("[ -~\\n]+"));
        URI link = URI.create(Feedback.url(draft));
        assertNull(link.getQuery());
        assertEquals(Feedback.FORM, link.toString().split("#")[0]);
        assertTrue(link.toString().length() < 2000);
        String decoded = URLDecoder.decode(link.getRawFragment().substring("report=".length()), StandardCharsets.UTF_8);
        assertEquals(draft, decoded);
        return new RecommendationReplay(decoded.substring(decoded.lastIndexOf('\n') + 1));
    }

    @Test public void originalInputsSurviveBrewingAndClearOnBoardChange()
    {
        Live live = board();
        MixologyAdvisorPlugin.Session session = new MixologyAdvisorPlugin.Session();
        AdvisorOverlay.Frame first = session.update(live, AdvisorTest.defaults, Runnable::run);
        String draft = Feedback.draft(first);
        assertTrue(draft.contains("LLL (Agitator), LLL (Retort), MMA (Alembic)"));
        assertTrue(draft.contains("Need 40 Lye"));
        assertTrue(draft.contains("MAKE LLL+LLL"));
        assertFalse(draft.contains("15060"));
        Live paid = board();
        paid.stock[2] -= 30;
        paid.bases[2] = 1;
        AdvisorOverlay.Frame later = session.update(paid, AdvisorTest.defaults, Runnable::run);
        assertEquals(draft, Feedback.draft(session.reportFrame(later)));
        RecommendationReplay replay = decode(draft);
        assertEquals(90, replay.input.stock[2]);
        assertArrayEquals(live.station, replay.stations);
        assertEquals(Feedback.decision(first.job.join().action), Feedback.decision(replay.solve()));
        Live changed = board();
        changed.board[2] = 9;
        session.update(changed, AdvisorTest.defaults, Runnable::run);
        assertNull(session.reportFrame(later));
        session.clear();
        assertNull(session.reportFrame(first));
    }

    @Test public void replayPreservesEnhancedCopiesCustomSettingsAndMode()
    {
        Live live = board();
        live.board[0] = Data.MAL;
        live.bases[Data.MAL] = 2;
        live.boostedBases[Data.MAL] = 1;
        live.held = true;
        live.room = false;
        live.finished[2] = 1;
        live.boostedFinished[2] = 1;
        Planner.Settings s = new Planner.Settings(AdvisorConfig.Mode.HERBS, Reward.CUSTOM_TOTALS,
            13840,11260,15101,Mox.GUAM_LEAF,Aga.HUASCA,Lye.KWUARM,13,7,2,80,4);
        Planner.Input in = live.input(s, 2, live.mixed(2,7));
        Planner.Result result = new Planner(in).plan();
        String draft = Feedback.draft(new AdvisorOverlay.Frame(live,s,CompletableFuture.completedFuture(result),2,false,true));
        assertTrue(draft.contains("Custom totals (M/A/L) 13840,11260,15101"));
        assertTrue(draft.contains("Guam leaf, Huasca, Kwuarm"));
        RecommendationReplay replay = decode(draft);
        assertEquals(s, replay.input.settings);
        assertArrayEquals(in.saved, replay.input.saved);
        assertEquals(2, replay.input.enhancedDone);
        assertEquals(1, replay.input.plainMal);
        assertFalse(replay.input.room);
        assertTrue(replay.input.held);
        assertEquals(Feedback.decision(result.action), Feedback.decision(replay.solve()));
        assertArrayEquals(result.action.gain, replay.reportedGain);
    }

    @Test public void noReportingOfStaleOrIncompleteResults()
    {
        assertEquals(Feedback.FORM + "#general", Feedback.url(null));
        assertNull(Feedback.draft(null));
        CompletableFuture<Planner.Result> job = new CompletableFuture<>();
        AdvisorOverlay.Frame f = new AdvisorOverlay.Frame(board(), AdvisorTest.options(AdvisorConfig.Mode.TIME),
            job,0,false,true);
        assertNull(Feedback.draft(f));
        job.cancel(false);
        assertNull(Feedback.draft(f));
        Live finished = board();
        finished.points[2] += 40;
        assertNull(Feedback.draft(new MixologyAdvisorPlugin.Session().update(finished, AdvisorTest.defaults, Runnable::run)));
    }

    @Test public void flaskIsPackagedWithThePlugin() throws Exception
    {
        assertNotNull(Feedback.class.getResource("feedback.png"));
        assertNotNull(javax.imageio.ImageIO.read(Feedback.class.getResource("feedback.png")));
    }

    @Test public void reviewedRecommendations()
        throws Exception
    {
        int count = 0;
        for (String row : Files.readAllLines(Path.of("src/test/resources/recommendations.txt")))
        {
            if (row.isBlank() || row.startsWith("#"))
                continue;
            String[] fields = row.split(" ", 3);
            RecommendationReplay replay = new RecommendationReplay(fields[2]);
            Planner.Action actual = replay.solve();
            assertEquals(fields[0], Feedback.decision(actual));
            assertEquals(fields[1], Arrays.toString(actual.gain).replaceAll("[ \\[\\]]", ""));
            count++;
        }
        assertTrue(count > 0);
    }

    @Test public void rejectsUntrustedOrUnsupportedCases()
    {
        String draft = Feedback.draft(new MixologyAdvisorPlugin.Session().update(board(), AdvisorTest.defaults, Runnable::run));
        String token = draft.substring(draft.lastIndexOf('\n') + 1);
        for (String bad : new String[]{token.replace("MA1", "MA2"), token.replace("90|", "200|"),
            token.replace("|2,2,3|", "|10,2,3|"), token + "|EXTRA", token + "\n", "MA1|TIME"})
            assertThrows(IllegalArgumentException.class, () -> new RecommendationReplay(bad));
    }
}
