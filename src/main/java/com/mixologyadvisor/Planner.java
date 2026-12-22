package com.mixologyadvisor;

import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import static com.mixologyadvisor.Data.*;
import static com.mixologyadvisor.AdvisorConfig.Mode;

// Worker-only port of the simulator. All inputs are detached from RuneLite.
final class Planner
{
    static final int REQUEST_TOLERANCE_SECONDS = 2;

    static final class Settings
    {
        final Mode mode;
        final Reward reward;
        final int m;
        final int a;
        final int l;
        final Mox mox;
        final Aga aga;
        final Lye lye;
        final int seconds;
        final int delivery;
        final int interval;
        final int catchRate;
        Settings(Mode mode, Reward reward, int m, int a, int l, Mox mox, Aga aga, Lye lye, int seconds,
                 int delivery, int interval, int catchRate)
        {
            this.mode = mode;
            this.reward = reward;
            this.m = m;
            this.a = a;
            this.l = l;
            this.mox = mox;
            this.aga = aga;
            this.lye = lye;
            this.seconds = seconds;
            this.delivery = delivery;
            this.interval = interval;
            this.catchRate = catchRate;
        }
        @Override public boolean equals(Object obj)
        {
            if (!(obj instanceof Settings))
                return false;
            Settings other = (Settings)obj;
            return mode == other.mode && reward == other.reward && m == other.m && a == other.a &&
                l == other.l && mox == other.mox && aga == other.aga && lye == other.lye &&
                seconds == other.seconds && delivery == other.delivery && interval == other.interval &&
                catchRate == other.catchRate;
        }
        @Override public int hashCode()
        {
            return Objects.hash(mode, reward, m, a, l, mox, aga, lye, seconds, delivery, interval, catchRate);
        }
        static Settings read(AdvisorConfig c)
        {
            return new Settings(c.mode(), c.reward(), c.mox(), c.aga(), c.lye(), c.sourceM(), c.sourceA(),
                                c.sourceL(), c.seconds(), c.delivery(), c.interval(), c.catchRate());
        }
        int[] target()
        {
            return reward == Reward.CUSTOM_TOTALS ? new int[] {m, a, l} : reward.value;
        }
        int[] yields()
        {
            return new int[] {mox.value, aga.value, lye.value};
        }
    }
    static final class Input
    {
        final Settings settings;
        final int level;
        final int[] need;
        final int[] stock;
        final int[] board;
        final boolean held;
        final int mixedMask;
        final int finishedMask;
        Input(Settings settings, int level, int[] need, int[] stock, int[] board, boolean held, int mixedMask,
              int finishedMask)
        {
            this.settings = settings;
            this.level = level;
            this.need = need;
            this.stock = stock;
            this.board = board;
            this.held = held;
            this.mixedMask = mixedMask;
            this.finishedMask = finishedMask;
        }
    }
    // A delta compares the two choices over identical future boards. Positive
    // means the alternative would take longer or cost more than the pick.
    static final class Comparison
    {
        final Action alternative;
        final double delta;
        final int samples;

        Comparison(Action alternative, double delta, int samples)
        {
            this.alternative = alternative;
            this.delta = delta;
            this.samples = samples;
        }
    }

    static final class Result
    {
        final Action action;
        final int rounds;
        final int seconds;
        final int herbs;
        final int[] additional;
        final List<Comparison> comparisons;
        final boolean preferredOrder;

        Result(Action action, int rounds, int seconds, int herbs, int[] additional)
        {
            this(action, rounds, seconds, herbs, additional, Collections.emptyList(), false);
        }

        Result(Action action, int rounds, int seconds, int herbs, int[] additional,
               List<Comparison> comparisons, boolean preferredOrder)
        {
            this.comparisons = comparisons;
            this.preferredOrder = preferredOrder;
            this.action = action;
            this.rounds = rounds;
            this.seconds = seconds;
            this.herbs = herbs;
            this.additional = additional;
        }
    }
    static final class Action
    {
        final int mask, weed, off, n;
        final int[] cost = new int[3], gain = new int[3];
        Action(int[] board, int mask, int weed, int off, int paid)
        {
            this.mask = mask;
            this.weed = weed;
            this.off = off;
            n = off >= 0 ? 1 : Integer.bitCount(mask);
            if (off >= 0)
            {
                System.arraycopy(COST[off], 0, cost, 0, 3);
                gain[cost[2] > 0 ? 2 : cost[1] > 0 ? 1 : 0] = 10;
                return;
            }
            for (int i = 0; i < 3; i++)
                if ((mask & 1 << i) != 0)
                {
                    for (int j = 0; j < 3; j++)
                    {
                        if ((paid & 1 << i) == 0)
                            cost[j] += COST[board[i]][j];
                        gain[j] += POINTS[board[i]][j] * (i == weed ? 2 : 1) * (8 + 2 * n) / 10;
                    }
                }
        }
    }
    private final Input in;
    private final Settings settings;
    private final Mode mode;
    private final int[] yields, bag;
    private final double efficiency;
    private final double[] spawn = new double[4];
    private final Action[][] cache = new Action[2000][];
    private final Action[] live;
    private final int size;
    private final double[] weights = new double[3], prices = new double[3];

    private final BooleanSupplier cancelled;

    Planner(Input in)
    {
        this(in, () -> false);
    }

    Planner(Input in, BooleanSupplier cancelled)
    {
        this.cancelled = cancelled;
        this.in = in;
        settings = in.settings;
        mode = settings.mode;
        yields = settings.yields();
        size = sum(in.need);
        efficiency = in.level >= 81 ? 1.4 : in.level >= 69 ? 1.2 : .94;
        int[] pool = new int[42];
        int len = 0;
        for (int i = 0; i < CODE.length && LEVEL[i] <= in.level; i++)
            for (int k = 0; k < WEIGHT[i]; k++)
                pool[len++] = i;
        bag = Arrays.copyOf(pool, len);
        for (int n = 1; n <= 3; n++)
            spawn[n] = -Math.expm1(-(n * settings.seconds + settings.delivery) * settings.catchRate /
                                   (6000.0 * settings.interval));
        live = options(in.board, in.held, in.mixedMask | in.finishedMask, in.finishedMask);
    }
    static int sum(int[] v)
    {
        return v[0] + v[1] + v[2];
    }
    private static int herbs(int amount, int yieldPerHerb)
    {
        return Math.max(0, (amount + yieldPerHerb - 1) / yieldPerHerb);
    }
    private static boolean covers(int[] a, int[] b)
    {
        return a[0] >= b[0] && a[1] >= b[1] && a[2] >= b[2];
    }
    private Action[] options(int[] board, boolean weed, int paid, int required)
    {
        List<Action> out = new ArrayList<>();
        for (int mask = 1; mask <= 7; mask++)
        {
            if ((mask & required) != required)
                continue;
            out.add(new Action(board, mask, -1, -1, paid));
            if (weed)
                for (int i = 0; i < 3; i++)
                    if ((mask & 1 << i) != 0)
                        out.add(new Action(board, mask, i, -1, paid));
        }
        if (required == 0)
            for (int id = 0; id < CODE.length && LEVEL[id] <= in.level; id++)
                if (id != board[0] && id != board[1] && id != board[2])
                    out.add(new Action(board, 0, -1, id, 0));
        return out.toArray(new Action[0]);
    }
    private Action choose(Action[] choices, int[] d, int[] stock, int policy, boolean held)
    {
        double[] p = POLICIES[policy % POLICIES.length];
        boolean pricePaste = mode == Mode.HERBS && policy < POLICIES.length;
        int largest = Math.max(d[0], Math.max(d[1], d[2]));
        double total = 0;
        for (int i = 0; i < 3; i++)
        {
            weights[i] = d[i] == 0 ? 0 : .09 + .91 * Math.pow((double)d[i] / largest, p[2]);
            if (pricePaste)
            {
                double pressure = d[i] == 0 ? 0 : Math.max(0, 1 - stock[i] * efficiency / d[i]);
                prices[i] = (.22 + .78 * pressure) * 30 / yields[i];
                weights[i] *= 1 + Math.min(2, p[1]) * prices[i];
            }
            total += weights[i];
        }
        double marginal = mode == Mode.ROUNDS ? 0
                          : pricePaste        ? p[0] * efficiency * total / 3
                                       : settings.seconds / (settings.seconds + settings.delivery / 2.4) *
                                             p[0] * efficiency * total * 10;
        double reserve = 0;
        if (held)
            for (int id = 0; id < CODE.length && LEVEL[id] <= in.level; id++)
            {
                double value = 0;
                for (int j = 0; j < 3; j++)
                    value += Math.min(d[j], POINTS[id][j] * 1.4) * weights[j];
                reserve = Math.max(reserve, value * p[3] * Math.min(1, largest / 100.0));
            }
        Action best = null;
        int bestRank = -1;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (Action a : choices)
        {
            double value = 0, cost = 0;
            int progress = 0;
            for (int j = 0; j < 3; j++)
            {
                int g = Math.min(d[j], a.gain[j]);
                value += g * weights[j];
                progress += g;
                if (pricePaste)
                    cost += a.cost[j] * prices[j];
            }
            int rank = covers(a.gain, d) ? 3 : progress > 0 ? 2 : 1;
            if (rank < bestRank || (a.weed >= 0 && progress == 0))
                continue;
            value -= marginal * (pricePaste ? cost : a.n) + (a.weed >= 0 ? reserve : 0);
            if (a.off >= 0 && mode != Mode.ROUNDS)
                value -= 3;
            if (progress == 0)
                value -= 50 * (a.n - 1);
            if (rank == 3)
            {
                int extra = 0;
                if (mode == Mode.HERBS)
                    for (int j = 0; j < 3; j++)
                        extra += herbs(a.cost[j] - stock[j], yields[j]);
                value = 10000 - 1000 * extra - 100 * a.n - (a.weed >= 0 ? 1 : 0) - (a.off >= 0 ? .5 : 0);
            }
            if (rank > bestRank || value > bestValue)
            {
                best = a;
                bestRank = rank;
                bestValue = value;
            }
        }
        return best;
    }
    // Same 32-bit random stream as the web planner for paired comparisons.
    private int seed;
    private double random()
    {
        int x = (seed += 0x6D2B79F5);
        int t = (x ^ x >>> 15) * (1 | x);
        t ^= t + (t ^ t >>> 7) * (61 | t);
        return Integer.toUnsignedLong(t ^ t >>> 14) / 4294967296.0;
    }
    private int draw()
    {
        return bag[(int)(random() * bag.length)];
    }
    private static final class Run
    {
        final int rounds;
        final int seconds;
        final int brews;
        final int herbs;
        final double equivalent;
        final int[] additional;
        Run(int rounds, int seconds, int brews, int herbs, double equivalent, int[] additional)
        {
            this.rounds = rounds;
            this.seconds = seconds;
            this.brews = brews;
            this.herbs = herbs;
            this.equivalent = equivalent;
            this.additional = additional;
        }
    }
    private Run run(int policy, int start, Action first)
    {
        seed = start;
        int[] d = in.need.clone(), stock = in.stock.clone(), used = new int[3];
        boolean held = in.held;
        int rounds = 0, brews = 0;
        while (sum(d) > 0)
        {
            // Stop stale work without interrupting RuneLite's shared executor.
            if ((rounds & 63) == 0 && cancelled.getAsBoolean())
                throw new CancellationException();
            Action a;
            if (rounds == 0)
                a = first == null ? choose(live, d, stock, policy, held) : first;
            else
            {
                int x = draw(), y = draw(), z = draw();
                int key = x * 100 + y * 10 + z + (held ? 1000 : 0);
                if (cache[key] == null)
                    cache[key] = options(new int[] {x, y, z}, held, 0, 0);
                a = choose(cache[key], d, stock, policy, held);
            }
            for (int j = 0; j < 3; j++)
            {
                d[j] = Math.max(0, d[j] - a.gain[j]);
                stock[j] = Math.max(0, stock[j] - a.cost[j]);
                used[j] += a.cost[j];
            }
            rounds++;
            brews += a.n;
            if (a.weed >= 0)
                held = false;
            if (random() < spawn[a.n])
                held = true;
            if (rounds > 2000 + size * 2)
                throw new IllegalStateException("No progress");
        }
        int[] additional = new int[3];
        double equivalent = 0;
        for (int j = 0; j < 3; j++)
        {
            additional[j] = herbs(used[j] - in.stock[j], yields[j]);
            equivalent += (double)used[j] / yields[j];
        }
        return new Run(rounds, brews * settings.seconds + rounds * settings.delivery, brews, sum(additional),
                       equivalent, additional);
    }
    private final class Score implements Comparable<Score>
    {
        final int policy;
        final Action action;
        double cost, tie, firstCost;
        Score(int policy, Action action)
        {
            this.policy = policy;
            this.action = action;
        }
        void sample(int n, int offset)
        {
            for (int i = 0; i < n; i++)
            {
                Run r = run(policy, 2647 + offset + i, action);
                cost += mode == Mode.ROUNDS ? r.rounds : mode == Mode.TIME ? r.seconds : r.herbs;
                tie += mode == Mode.HERBS ? r.equivalent : r.brews;
            }
        }
        public int compareTo(Score other)
        {
            return cost == other.cost ? Double.compare(tie, other.tie) : Double.compare(cost, other.cost);
        }
    }
    private int train(int n)
    {
        List<Score> candidates = new ArrayList<>();
        for (int i = 0; i < POLICIES.length * (mode == Mode.HERBS ? 2 : 1); i++)
        {
            Score score = new Score(i, null);
            score.sample(n, 100000);
            candidates.add(score);
        }
        Collections.sort(candidates);
        List<Score> top = candidates.subList(0, 4);
        for (Score s : top)
        {
            s.cost = 0;
            s.tie = 0;
            s.sample(n * 3, 300000);
        }
        return Collections.min(top).policy;
    }
    private boolean dominates(Action a, Action b)
    {
        // Keep a requested alternative for the time comparison even when an
        // off-order potion earns more of the only resin still needed.
        if (mode == Mode.TIME && a.off >= 0 && b.off < 0)
            return false;
        if (a.n != b.n && (mode != Mode.ROUNDS || a.n < b.n))
            return false;
        if (a.weed >= 0 && b.weed < 0 || mode == Mode.HERBS && !covers(b.cost, a.cost))
            return false;
        for (int j = 0; j < 3; j++)
            if (a.gain[j] < Math.min(in.need[j], b.gain[j]))
                return false;
        return true;
    }
    private List<Comparison> comparisons = Collections.emptyList();
    private boolean preferredOrder;

    private Action best(int policy)
    {
        if (mode != Mode.HERBS)
            for (Action a : live)
                if (covers(a.gain, in.need))
                    return choose(live, in.need, in.stock, policy, in.held);
        List<Score> moves = new ArrayList<>();
    outer:
        for (int i = 0; i < live.length; i++)
        {
            for (int j = 0; j < live.length; j++)
                if (dominates(live[j], live[i]) && (j < i || !dominates(live[i], live[j])))
                    continue outer;
            moves.add(new Score(policy, live[i]));
        }
        if (moves.size() == 1)
            return moves.get(0).action;
        int n = Math.max(24, Math.min(480, (int)(4200000.0 / size * (mode == Mode.HERBS ? .35 : 1))));
        int initialCount = n;
        for (Score s : moves)
        {
            s.sample(n, 200000);
            s.firstCost = s.cost;
        }
        Collections.sort(moves);
        List<Score> evaluated = new ArrayList<>(moves);
        double threshold = moves.get(0).cost + n * (mode == Mode.ROUNDS  ? .08
                                                    : mode == Mode.HERBS ? .15
                                                                         : Math.max(REQUEST_TOLERANCE_SECONDS, settings.seconds * .25));
        moves.removeIf(s -> s.cost > threshold);
        if (moves.size() > 1)
        {
            int extra = Math.max(32, Math.min(1800, 42000000 / (size * moves.size())));
            for (Score s : moves)
                s.sample(extra, 200000 + n);
            n += extra;
        }
        Score fastest = Collections.min(moves);
        Score picked = fastest;
        if (mode == Mode.TIME && fastest.action.off >= 0)
        {
            // Scores are totals over the same trials. Compare mean time to
            // the goal once, without changing the forecast for future rounds.
            Score requested = null;
            for (Score s : moves)
                if (s.action.off < 0 && (requested == null || s.compareTo(requested) < 0))
                    requested = s;
            if (requested != null && requested.cost <= fastest.cost + n * REQUEST_TOLERANCE_SECONDS)
                picked = requested;
        }

        // Only finalists received the extra samples. For every other choice
        // compare both initial scores, never means from unrelated seeds.
        preferredOrder = picked != fastest;
        List<Comparison> values = new ArrayList<>();
        for (Score other : evaluated)
        {
            if (other == picked)
                continue;
            boolean finalist = moves.contains(other);
            int count = finalist ? n : initialCount;
            double difference = finalist ? other.cost - picked.cost : other.firstCost - picked.firstCost;
            values.add(new Comparison(other.action, difference / count, count));
        }
        values.sort(Comparator.comparingDouble(value -> value.delta));
        comparisons = Collections.unmodifiableList(values);
        return picked.action;
    }
    Result plan()
    {
        if (size == 0)
            return new Result(null, 0, 0, 0, new int[3]);
        int n = Math.max(40, Math.min(500, 12000000 / size));
        int policy = train(Math.max(8, Math.min(60, (n + 5) / 6)));
        Action first = best(policy);
        int[][] samples = new int[6][n];
        for (int i = 0; i < n; i++)
        {
            Run r = run(policy, 2647 + i, first);
            samples[0][i] = r.rounds;
            samples[1][i] = r.seconds;
            samples[2][i] = r.herbs;
            for (int j = 0; j < 3; j++)
                samples[3 + j][i] = r.additional[j];
        }
        int mid = (n - 1) / 2;
        for (int[] sample : samples)
            Arrays.sort(sample);
        return new Result(first, samples[0][mid], samples[1][mid], samples[2][mid],
                          new int[] {samples[3][mid], samples[4][mid], samples[5][mid]}, comparisons, preferredOrder);
    }
}
