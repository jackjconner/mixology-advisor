package com.mixologyadvisor;

import java.util.Arrays;

// One observation is the interval between two confirmed resin payouts.
// Fit delivery overhead and three station-specific potion times together.
final class Pace
{
    private final int[][] rows = new int[40][5];
    private final double[] times = new double[rows.length];
    private int next, count;
    private long start = -1;
    private boolean dirty;
    private int[] fit;
    private long lastBase = -1;
    private final double[] creation = new double[24];
    private int created;
    private int mix;

    // Consecutive unfinished potions isolate creation from conveyor travel.
    private void observeBases(Live previous, Live live, long tick)
    {
        int added = 0;
        for (int i = 0; i < live.bases.length; i++)
        {
            int delta = live.bases[i] - previous.bases[i];
            if (delta < 0)
            {
                lastBase = -1;
                return;
            }
            added += delta;
        }
        if (added != 1)
            return;
        double seconds = (tick - lastBase) * .6;
        if (lastBase >= 0 && seconds >= 1.8 && seconds <= 12)
            creation[created++ % creation.length] = seconds;
        lastBase = tick;
    }

    void observe(Live previous, Live live, int done, long tick, Planner.Settings defaults)
    {
        if (previous == null)
            return;
        dirty |= previous.held || live.held || previous.inventoryMissing || live.inventoryMissing;
        if (Arrays.equals(previous.points, live.points))
        {
            if (!dirty && live.sameBoard(previous))
                observeBases(previous, live, tick);
            if (!live.sameBoard(previous))
                dirty = true;
            return;
        }
        lastBase = -1;
        long elapsed = tick - start;
        boolean skip = dirty || start < 0;
        dirty = false;
        start = tick;
        for (int j = 0; j < 3; j++)
            if (live.points[j] < previous.points[j])
            {
                start = -1;
                return;
            }
        int n = Integer.bitCount(done);
        if (skip || n == 0 || elapsed <= 0)
            return;
        int[] removed = previous.finished.clone();
        for (int i = 0; i < removed.length; i++)
            removed[i] -= live.finished[i];
        int[] row = {1,0,0,0,0};
        for (int i = 0; i < 3; i++)
            if ((done & 1 << i) != 0)
            {
                removed[previous.board[i]]--;
                row[1 + previous.station[i]]++;
            }
        // Group all potions at one machine before moving to the next.
        row[4] = -1;
        for (int i = 1; i <= 3; i++)
            if (row[i] > 0)
                row[4]++;
        for (int left : removed)
            if (left != 0)
                return;
        double seconds = elapsed * .6;
        double expected = fit == null ? defaults.delivery + defaults.seconds * n : predict(row, fit);
        if (seconds < 4 * n || seconds > 2 * expected + 5)
            return;
        rows[next] = row;
        times[next] = seconds;
        next = (next + 1) % rows.length;
        count = Math.min(rows.length, count + 1);
        if (count >= 6)
            learn(defaults);
    }

    private static double predict(int[] row, int[] values)
    {
        double sum = 0;
        for (int i = 0; i < 5; i++)
            sum += row[i] * values[i];
        return sum;
    }

    private void learn(Planner.Settings defaults)
    {
        // Ridge prior keeps sparse or identical batch sizes from producing extreme estimates.
        double[] prior = {defaults.delivery, defaults.stationSeconds[0], defaults.stationSeconds[1],
            defaults.stationSeconds[2], defaults.switchSeconds};
        mix = defaults.mixSeconds;
        if (created >= 4)
        {
            double[] sample = Arrays.copyOf(creation, Math.min(created, creation.length));
            Arrays.sort(sample);
            mix = (int) Math.round(sample[sample.length / 2]);
        }
        double[] weights = prior.clone();
        for (int pass = 0; pass < 24; pass++)
            for (int j = 0; j < 5; j++)
            {
                double numerator = 2 * prior[j], denominator = 2;
                for (int k = 0; k < count; k++)
                {
                    double residual = times[k];
                    for (int i = 0; i < 5; i++)
                        if (i != j)
                            residual -= rows[k][i] * weights[i];
                    numerator += rows[k][j] * residual;
                    denominator += rows[k][j] * rows[k][j];
                }
                weights[j] = Math.max(j == 0 || j == 4 ? 0 : mix + 1,
                    Math.min(j == 4 ? 15 : 120, numerator / denominator));
            }
        fit = new int[6];
        fit[5] = mix;
        for (int i = 0; i < 5; i++)
            fit[i] = (int) Math.round(weights[i]);
    }

    Planner.Settings apply(Planner.Settings defaults)
    {
        return fit == null ? defaults : defaults.withPace(fit);
    }
}
