package com.mixologyadvisor;

import java.util.ArrayList;
import java.util.List;

import static com.mixologyadvisor.Data.*;

/** Long-run time lower bound for unboosted orders. Each price vector
 * converts resin to seconds at the best sustainable weighted earning rate. */
final class ResinTime
{
    private static final int GRID = 36;
    private static volatile ResinTime last;
    private final int seconds, delivery;
    private final double[][] prices = new double[(GRID + 1) * (GRID + 2) / 2][3];

    static ResinTime forPace(int seconds, int delivery)
    {
        ResinTime model = last;
        if (model == null || model.seconds != seconds || model.delivery != delivery)
            last = model = new ResinTime(seconds, delivery);
        return model;
    }

    private ResinTime(int seconds, int delivery)
    {
        this.seconds = seconds;
        this.delivery = delivery;
        List<Planner.Action[]> boards = new ArrayList<>();
        int[] frequency = new int[220];
        int total = 0;
        for (int i = 0; i < CODE.length; i++)
            for (int j = i; j < CODE.length; j++)
                for (int k = j; k < CODE.length; k++)
                {
                    int[] board = {i,j,k};
                    int count = WEIGHT[i] * WEIGHT[j] * WEIGHT[k] * (i == k ? 1 : i == j || j == k ? 3 : 6);
                    frequency[boards.size()] = count;
                    total += count;
                    Planner.Action[] choices = new Planner.Action[7];
                    for (int m = 1; m <= 7; m++)
                        choices[m - 1] = new Planner.Action(board, m, -1, -1, 0);
                    boards.add(choices);
                }

        int index = 0;
        double[][] gain = new double[boards.size()][3];
        for (int x = 0; x <= GRID; x++)
            for (int y = 0; y <= GRID - x; y++)
            {
                int z = GRID - x - y;
                for (int b = 0; b < boards.size(); b++)
                {
                    // A one-potion refresh can secure 10 of the most valuable resin.
                    gain[b][0] = 10 * Math.max(x, Math.max(y, z));
                    gain[b][1] = gain[b][2] = 0;
                    for (Planner.Action a : boards.get(b))
                        gain[b][a.n - 1] = Math.max(gain[b][a.n - 1],
                            x * a.gain[0] + y * a.gain[1] + z * a.gain[2]);
                }
                // Fractional programming: maximize expected gain / expected time.
                double rate = 0;
                for (int step = 0; step < 12; step++)
                {
                    double earned = 0, time = (double) total * delivery;
                    for (int b = 0; b < boards.size(); b++)
                    {
                        int pick = 0;
                        for (int m = 1; m < 3; m++)
                            if (gain[b][m] - gain[b][pick] > (m - pick) * seconds * rate)
                                pick = m;
                        earned += frequency[b] * gain[b][pick];
                        time += frequency[b] * (pick + 1) * seconds;
                    }
                    double next = earned / time;
                    if (next == rate)
                        break;
                    rate = next;
                }
                prices[index++] = new double[]{x / rate, y / rate, z / rate};
            }
    }

    double remaining(int[] need, int[] gain)
    {
        int m = Math.max(0, need[0] - gain[0]);
        int a = Math.max(0, need[1] - gain[1]);
        int l = Math.max(0, need[2] - gain[2]);
        double bound = 0;
        for (double[] price : prices)
            bound = Math.max(bound, m * price[0] + a * price[1] + l * price[2]);
        return bound;
    }
}
