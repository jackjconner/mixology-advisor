package com.mixologyadvisor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import static com.mixologyadvisor.AdvisorConfig.Mode;
import static com.mixologyadvisor.Data.*;
import static com.mixologyadvisor.Planner.Action;

/** Paired strategy comparison. No RuneLite client, game data or network calls. */
public final class StrategyBenchmark
{
    static final String[] FILES = {
        "1_complete_full_orders.csv",
        "2_skip_triples_unless_MAL.csv",
        "3_skip_double_aga_for_less_aga_points.csv",
        "4_full_order_if_lye_4plus.csv",
        "4.1_full_order_if_lye_4plus.csv"
    };
    static final String[] NAMES = {"Full orders", "Reduce triples", "Reduce double Aga",
        "Full order if Lye 4+", "Optimised point distribution", "Advisor Time", "Advisor Herbs"};
    static final Mode[] MODES = Mode.values();
    static final String[] METRICS = {"potions", "seconds", "rounds", "herbs"};
    static final int[][] BOARDS = new int[1000][3];
    static final int[] POOL = new int[Arrays.stream(WEIGHT).sum()];
    static final Action[][][] TABLES = new Action[5][1000][];
    static final long SEED = 0x4d4958300000L;
    static final int[] ZERO = new int[3];
    static final int[] YIELD = Planner.Settings.read(new AdvisorConfig() {}).yields();

    static int code(String name)
    {
        int id = Arrays.asList(CODE).indexOf(name);
        if (id < 0) throw new IllegalArgumentException(name);
        return id;
    }

    static int key(int[] board)
    {
        int[] sorted = board.clone();
        Arrays.sort(sorted);
        return sorted[0] * 100 + sorted[1] * 10 + sorted[2];
    }

    static void load(Path directory) throws IOException
    {
        int at = 0;
        for (int id = 0; id < CODE.length; id++)
            for (int i = 0; i < WEIGHT[id]; i++)
                POOL[at++] = id;
        for (int i = 0; i < 1000; i++)
            BOARDS[i] = new int[]{i / 100, i / 10 % 10, i % 10};
        for (int t = 0; t < FILES.length; t++)
        {
            List<String> lines = Files.readAllLines(directory.resolve(FILES[t]));
            if (lines.size() != 221 || !lines.get(0).equals("draw,choice"))
                throw new IllegalArgumentException(FILES[t]);
            Map<Integer, int[]> choices = new HashMap<>();
            for (String line : lines.subList(1, lines.size()))
            {
                String[] cells = line.split(",", -1);
                int[] draw = Arrays.stream(cells[0].split("-")).mapToInt(StrategyBenchmark::code).toArray();
                int[] choice = Arrays.stream(cells[1].split("-")).mapToInt(StrategyBenchmark::code).toArray();
                if (cells.length != 2 || draw.length != 3 || choices.put(key(draw), choice) != null)
                    throw new IllegalArgumentException(line);
            }
            for (int i = 0; i < 1000; i++)
            {
                int[] b = BOARDS[i], choice = choices.get(key(b));
                int mask = 0;
                for (int id : choice)
                    for (int k = 0; k < 3; k++)
                        if (b[k] == id && (mask & 1 << k) == 0)
                        {
                            mask |= 1 << k;
                            break;
                        }
                if (Integer.bitCount(mask) != choice.length || mask == 0 || (t == 0 && mask != 7))
                    throw new IllegalArgumentException(FILES[t] + " on board " + i);
                Action[] variants = TABLES[t][i] = new Action[4];
                for (int saved = 0; saved < 4; saved++)
                {
                    // Give every fixed strategy the same pre-mix MAL policy.
                    int boosted = 0;
                    for (int k = 0; k < 3 && Integer.bitCount(boosted) < saved; k++)
                        if (b[k] == MAL && (mask & 1 << k) != 0)
                            boosted |= 1 << k;
                    variants[saved] = new Action(b, mask, -1, -1, boosted, boosted, 0, false, false);
                }
            }
        }
    }

    static int draw(SplittableRandom rng)
    {
        return 100 * POOL[rng.nextInt(POOL.length)] + 10 * POOL[rng.nextInt(POOL.length)]
            + POOL[rng.nextInt(POOL.length)];
    }

    static final class Scenario
    {
        final String name;
        final int[] goal;
        final boolean weeds, live;
        final Planner.Settings[] settings = new Planner.Settings[MODES.length];
        final int[] policy = new int[MODES.length];
        final Map<Long, Action> memo = new ConcurrentHashMap<>();

        Scenario(String name, int[] goal, boolean weeds, boolean live)
        {
            this.name = name;
            this.goal = goal;
            this.weeds = weeds;
            this.live = live;
            int[] calibration = BOARDS[draw(new SplittableRandom(746103))];
            for (int i = 0; i < MODES.length; i++)
            {
                Mode objective = MODES[i];
                settings[i] = Planner.Settings.read(new AdvisorConfig() {
                    public Mode mode() { return objective; }
                    public int catchRate() { return weeds ? 100 : 0; }
                });
                if (!live)
                    policy[i] = new Planner(input(i, goal, calibration, false, new int[10])).trainPolicy();
            }
        }

        Planner.Input input(int mode, int[] need, int[] board, boolean held, int[] saved)
        {
            return new Planner.Input(settings[mode], 90, need, ZERO, board, held,
                Planner.available(board, saved, 0), 0, saved, 0, 0, true);
        }

        Action replan(int mode, int[] need, int board, boolean held, int[] saved)
        {
            // Only short scenarios are memoized. Input stock is always zero.
            long key = mode;
            for (int v : need)
            {
                if (v >= 4096) throw new IllegalArgumentException("Goal too large for memo");
                key = key * 4096 + v;
            }
            key = ((key * 1000 + board) * 2 + (held ? 1 : 0)) * 64 + saved[MAL];
            if (saved[MAL] >= 64) throw new AssertionError();
            return memo.computeIfAbsent(key, unused -> {
                Planner p = new Planner(input(mode, need.clone(), BOARDS[board], held, saved));
                return p.best(p.trainPolicy());
            });
        }
    }

    static final class Stats
    {
        long n;
        final long[][] totals = new long[NAMES.length][4];
        final long[][][][] paired = new long[MODES.length][FILES.length][4][4];

        void add(int[][] scores)
        {
            n++;
            for (int m = 0; m < 4; m++)
            {
                for (int k = 0; k < NAMES.length; k++)
                    totals[k][m] += scores[k][m];
                for (int i = 0; i < MODES.length; i++)
                    for (int t = 0; t < FILES.length; t++)
                    {
                        long d = scores[t][m] - scores[FILES.length + i][m];
                        long[] row = paired[i][t][m];
                        row[0] += d;
                        row[1] += d * d;
                        if (d > 0) row[2]++;
                        if (d == 0) row[3]++;
                    }
            }
        }

        void merge(Stats other)
        {
            n += other.n;
            for (int k = 0; k < NAMES.length; k++)
                for (int m = 0; m < 4; m++)
                    totals[k][m] += other.totals[k][m];
            for (int i = 0; i < MODES.length; i++)
                for (int t = 0; t < FILES.length; t++)
                    for (int m = 0; m < 4; m++)
                        for (int j = 0; j < 4; j++)
                            paired[i][t][m][j] += other.paired[i][t][m][j];
        }

        void report(Scenario s, Path out) throws IOException
        {
            List<String> rows = new ArrayList<>();
            rows.add("strategy,potions,seconds,rounds,herbs");
            System.out.println(s.name + " n=" + n + " " + (s.live ? "full replans=" + s.memo.size()
                : "rollout policies=" + Arrays.toString(s.policy)));
            for (int k = 0; k < NAMES.length; k++)
            {
                String row = NAMES[k];
                for (long total : totals[k])
                    row += String.format(Locale.ROOT, ",%.6f", total/(double)n);
                rows.add(row);
                System.out.println(row);
            }
            Files.write(out.resolve(s.name + ".csv"), rows);
            rows.clear();
            rows.add("advisor,reference,metric,mean_saved,ci95_low,ci95_high,wins,ties,losses");
            for (int i = 0; i < MODES.length; i++)
                for (int t = 0; t < FILES.length; t++)
                    for (int m = 0; m < 4; m++)
                    {
                        long[] r = paired[i][t][m];
                        double d = r[0]/(double)n;
                        double margin = 1.96 * Math.sqrt(Math.max(0, r[1] - d*r[0]) / (n*(n-1.0)));
                        rows.add(String.format(Locale.ROOT, "%s,%s,%s,%.6f,%.6f,%.6f,%d,%d,%d",
                            NAMES[i + FILES.length], NAMES[t], METRICS[m], d, d-margin, d+margin, r[2], r[3], n-r[2]-r[3]));
                    }
            Files.write(out.resolve(s.name + "-paired.csv"), rows);
        }
    }

    static Stats play(Scenario s, int start, int end)
    {
        Planner[] planners = new Planner[MODES.length];
        for (int i = 0; i < MODES.length; i++)
            planners[i] = new Planner(s.input(i, s.goal, BOARDS[0], false, new int[10]));
        Planner.Settings pace = s.settings[0];
        Stats stats = new Stats();
        int[][] scores = new int[NAMES.length][4];
        for (int trial = start; trial < end; trial++)
        {
            for (int k = 0; k < NAMES.length; k++)
            {
                // Restart independent board and wall-clock spawn streams for every arm.
                SplittableRandom draws = new SplittableRandom(SEED + trial);
                SplittableRandom plants = new SplittableRandom(SEED + trial + 0x100000000L);
                double bloom = s.weeds ? -60.0 * pace.interval * Math.log1p(-plants.nextDouble()) : Double.POSITIVE_INFINITY;
                int[] need = s.goal.clone(), saved = new int[10], paste = new int[3];
                int seconds = 0, rounds = 0, delivered = 0;
                boolean held = false;
                while (Planner.sum(need) > 0)
                {
                    int draw = draw(draws);
                    int[] board = BOARDS[draw];
                    Action a;
                    int prep = 0;
                    if (k < FILES.length)
                    {
                        if (held)
                        {
                            saved[MAL]++;
                            held = false;
                            prep = pace.mixSeconds;
                            for (int j = 0; j < 3; j++) paste[j] += COST[MAL][j];
                        }
                        a = TABLES[k][draw][Math.min(3, saved[MAL])];
                    }
                    else if (s.live)
                        a = s.replan(k - FILES.length, need, draw, held, saved);
                    else
                    {
                        Planner p = planners[k - FILES.length];
                        a = p.choose(p.future(board, held, saved), need, ZERO, s.policy[k - FILES.length], held);
                    }
                    Planner.consume(a, board, 0, saved);
                    if (a.premix || a.weed >= 0) held = false;
                    for (int j = 0; j < 3; j++)
                    {
                        paste[j] += a.cost[j];
                        need[j] = Math.max(0, need[j] - a.gain[j]);
                    }
                    seconds += a.seconds(pace, 0) + prep;
                    delivered += a.n;
                    rounds++;
                    while (bloom <= seconds)
                    {
                        held = true;
                        bloom -= 60.0 * pace.interval * Math.log1p(-plants.nextDouble());
                    }
                    if (saved[MAL] < 0 || rounds > 50000) throw new AssertionError();
                }
                int herbs = 0;
                for (int j = 0; j < 3; j++)
                    herbs += (paste[j] + YIELD[j] - 1) / YIELD[j];
                int mixed = delivered + saved[MAL];
                if (Planner.sum(paste) != 30 * mixed || seconds != delivered * pace.seconds
                    + rounds * pace.delivery + saved[MAL] * pace.mixSeconds)
                    throw new AssertionError("Non-conserving inventory or time");
                scores[k][0] = mixed;
                scores[k][1] = seconds;
                scores[k][2] = rounds;
                scores[k][3] = herbs;
            }
            stats.add(scores);
        }
        return stats;
    }

    public static void main(String[] args) throws Exception
    {
        Path out = Path.of("build", "strategy-benchmark");
        Files.createDirectories(out);
        load(Path.of("build", "strategies"));
        int workers = Integer.getInteger("workers", 3);
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        try
        {
            for (String spec : args)
            {
                long started = System.nanoTime();
                String[] parts = spec.split("=");
                int n = Integer.parseInt(parts[1]);
                Scenario s;
                switch (parts[0])
                {
                case "green": s = new Scenario("green", new int[]{61050,52550,70500}, false, false); break;
                case "pouch": s = new Scenario("pouch", Reward.REAGENT_POUCH.value, true, false); break;
                case "plain": s = new Scenario("plain", Reward.REAGENT_POUCH.value, false, false); break;
                case "late": s = new Scenario("late", new int[]{1200,0,1700}, true, false); break;
                case "replan": s = new Scenario("replan", new int[]{1200,0,1700}, true, true); break;
                case "live": s = new Scenario("live", new int[]{0,0,160}, true, true); break;
                case "check": s = new Scenario("check", new int[]{0,0,160}, true, false); break;
                default: throw new IllegalArgumentException(spec);
                }
                List<Future<Stats>> tasks = new ArrayList<>();
                for (int i = 0; i < workers; i++)
                {
                    int begin = i*n/workers, end = (i+1)*n/workers;
                    tasks.add(pool.submit(() -> play(s, begin, end)));
                }
                Stats total = new Stats();
                for (Future<Stats> task : tasks) total.merge(task.get());
                total.report(s, out);
                System.out.printf(Locale.ROOT, "Elapsed %.2fs%n", (System.nanoTime()-started)/1e9);
            }
        }
        finally
        {
            pool.shutdown();
        }
    }
}
