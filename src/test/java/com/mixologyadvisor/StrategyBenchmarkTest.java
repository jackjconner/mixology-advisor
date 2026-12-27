package com.mixologyadvisor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static com.mixologyadvisor.Data.CODE;
import static org.junit.Assert.*;

public class StrategyBenchmarkTest
{
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private Path fixtures() throws Exception
    {
        Path dir = temp.newFolder().toPath();
        for (int t = 0; t < 5; t++)
        {
            List<String> lines = new ArrayList<>();
            lines.add("draw,choice");
            for (int i = 0; i < 10; i++)
                for (int j = i; j < 10; j++)
                    for (int k = j; k < 10; k++)
                    {
                        String board = CODE[i] + "-" + CODE[j] + "-" + CODE[k];
                        String choice = t == 2 ? CODE[j] + "-" + CODE[k] : board;
                        lines.add(board + "," + choice);
                    }
            Files.write(dir.resolve(StrategyBenchmark.FILES[t]), lines);
        }
        return dir;
    }

    @Test public void lookupIsOrderIndependentAndSpendsEachSavedCopyOnce() throws Exception
    {
        StrategyBenchmark.load(fixtures());
        for (int board : new int[]{499,949,994})
        {
            Planner.Action[] pair = StrategyBenchmark.TABLES[2][board];
            assertArrayEquals(new int[]{48,48,48}, pair[0].gain);
            assertArrayEquals(new int[]{72,72,72}, pair[1].gain);
            assertArrayEquals(new int[]{10,10,10}, pair[1].cost);
            assertArrayEquals(new int[]{96,96,96}, pair[3].gain);
            assertArrayEquals(new int[3], pair[3].cost);
        }
    }

    @Test public void equalRulesHaveIdenticalBoardsBloomsAndOutcomesAcrossThreadSplits() throws Exception
    {
        StrategyBenchmark.load(fixtures());
        StrategyBenchmark.Scenario s = new StrategyBenchmark.Scenario("test", new int[]{120,50,170}, true, false);
        StrategyBenchmark.Stats all = StrategyBenchmark.play(s, 0, 16);
        StrategyBenchmark.Stats split = StrategyBenchmark.play(s, 0, 7);
        split.merge(StrategyBenchmark.play(s, 7, 16));
        assertEquals(16, split.n);
        assertEquals(5 + AdvisorConfig.Mode.values().length, all.totals.length);
        assertEquals(2, all.paired.length);
        assertTrue(Arrays.deepEquals(all.totals, split.totals));
        assertTrue(Arrays.deepEquals(all.paired, split.paired));
        assertArrayEquals(all.totals[0], all.totals[1]);
        assertArrayEquals(all.totals[0], all.totals[4]);
        for (long[][][] mode : all.paired)
            for (long[][] reference : mode)
                for (long[] metric : reference)
                    assertTrue(metric[2] + metric[3] <= all.n);
    }

    @Test public void rejectsUnavailableDuplicate() throws Exception
    {
        Path dir = fixtures();
        Path table = dir.resolve(StrategyBenchmark.FILES[1]);
        Files.writeString(table, Files.readString(table).replace("MMM-MMM-AAA,MMM-MMM-AAA", "MMM-MMM-AAA,AAA-AAA"));
        assertThrows(IllegalArgumentException.class, () -> StrategyBenchmark.load(dir));
    }
}
