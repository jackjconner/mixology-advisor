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
        final String goalLabel;
        final int m;
        final int a;
        final int l;
        final Mox mox;
        final Aga aga;
        final Lye lye;
        final int[] stationSeconds = new int[3];
        private boolean learned;
        private int[] initialTicks;

        Settings startingPace(int level)
        {
            // Fast observed splits at 89 (Belt Runner, docs/the-maths.md).
            // Lower levels and 99 use reported Retort/Alembic anchors.
            int[] process = level == 99 ? new int[]{5,7,8} :
                level <= 83 ? new int[]{5,10,12} : new int[]{5,8,10};
            // Overhead: 3 extra ticks for first base + 2 to load + 4 to belt
            // minus one reload, since each per-potion price includes a reload.
            int[] prior = {5,0,0,0,1,5};
            for (int i = 0; i < 3; i++)
                prior[i + 1] = (int) Math.round(.6 * (8 + process[i] + 1));
            Settings result = withPace(prior);
            result.initialTicks = process;
            return result;
        }

        int switchSeconds;
        Settings withPace(int[] fit)
        {
            Settings result = new Settings(mode, reward, m, a, l, mox, aga, lye,
                (fit[1] + fit[2] + fit[3] + 1) / 3, fit[0], interval, catchRate, fit[5], goalLabel);
            result.switchSeconds = fit[4];
            System.arraycopy(fit, 1, result.stationSeconds, 0, 3);
            result.learned = true;
            return result;
        }
        String paceLabel()
        {
            if (initialTicks != null)
                return "Starting estimate · ticks</br>Mix 8 · Reload 1 · Switch 2</br>Agitator " +
                    initialTicks[0] + " · Retort " + initialTicks[1] + " · Alembic " + initialTicks[2];
            return learned ? "Mix " + mixSeconds + "s · Switch " + switchSeconds + "s · Deliver " + delivery +
                "s</br>Process: Agitator " + (stationSeconds[0] - mixSeconds) + "s · Retort " +
                (stationSeconds[1] - mixSeconds) + "s · Alembic " + (stationSeconds[2] - mixSeconds) + "s" : "";
        }
        final int seconds;
        final int delivery, mixSeconds;
        final int interval;
        final int catchRate;
        Settings(Mode mode, Reward reward, int m, int a, int l, Mox mox, Aga aga, Lye lye, int seconds,
                 int delivery, int interval, int catchRate, int mixSeconds)
        {
            this(mode, reward, m, a, l, mox, aga, lye, seconds, delivery, interval, catchRate, mixSeconds,
                reward.toString());
        }
        private Settings(Mode mode, Reward reward, int m, int a, int l, Mox mox, Aga aga, Lye lye, int seconds,
                         int delivery, int interval, int catchRate, int mixSeconds, String goalLabel)
        {
            this.mode = mode;
            this.reward = reward;
            this.goalLabel = goalLabel;
            this.m = m;
            this.a = a;
            this.l = l;
            this.mox = mox;
            this.aga = aga;
            this.lye = lye;
            this.seconds = seconds;
            Arrays.fill(stationSeconds, seconds);
            this.delivery = delivery;
            this.mixSeconds = Math.min(seconds, mixSeconds);
            this.interval = interval;
            this.catchRate = catchRate;
        }
        @Override public boolean equals(Object obj)
        {
            if (!(obj instanceof Settings))
                return false;
            Settings other = (Settings)obj;
            return mode == other.mode && reward == other.reward && goalLabel.equals(other.goalLabel) && m == other.m && a == other.a &&
                l == other.l && mox == other.mox && aga == other.aga && lye == other.lye &&
                Arrays.equals(initialTicks, other.initialTicks) && switchSeconds == other.switchSeconds && learned == other.learned && Arrays.equals(stationSeconds, other.stationSeconds) &&
                seconds == other.seconds && delivery == other.delivery && interval == other.interval &&
                catchRate == other.catchRate && mixSeconds == other.mixSeconds;
        }
        @Override public int hashCode()
        {
            return Objects.hash(mode, reward, goalLabel, m, a, l, mox, aga, lye, seconds, delivery, interval, catchRate, mixSeconds);
        }
        static Settings read(AdvisorConfig c)
        {
            return read(c, null);
        }

        static Settings read(AdvisorConfig c, CompanionGoal linked)
        {
            // A missing selection has no target. Leave all orders unshaded
            // while continuing to track inventory and enhanced potions.
            if (linked != null && linked.prompt != null)
                return new Settings(c.mode(), Reward.CUSTOM_TOTALS, 0, 0, 0, c.sourceM(), c.sourceA(),
                    c.sourceL(), c.seconds(), c.delivery(), c.interval(), c.catchRate(), c.mixSeconds(), linked.prompt);
            Reward primary = linked == null ? c.reward() : linked.reward;
            int quantity = linked == null ? 1 : linked.quantity;
            EnumSet<Reward> goals = EnumSet.of(primary);
            goals.addAll(c.additionalGoals());
            if (goals.contains(Reward.FULL_ALCHEMIST_OUTFIT))
                goals.removeAll(EnumSet.of(Reward.ALCHEMIST_LABCOAT, Reward.ALCHEMIST_PANTS, Reward.ALCHEMIST_GLOVES));
            Reward first = goals.iterator().next();
            if (goals.size() == 1 && quantity == 1)
                return new Settings(c.mode(), first, c.mox(), c.aga(), c.lye(), c.sourceM(), c.sourceA(),
                    c.sourceL(), c.seconds(), c.delivery(), c.interval(), c.catchRate(), c.mixSeconds());

            // A combined balance is also a valid custom target for existing replay readers.
            int[] target = new int[3];
            StringJoiner names = new StringJoiner(" + ");
            for (Reward goal : goals)
            {
                int copies = goal == primary ? quantity : 1;
                names.add(copies == 1 ? goal.toString() : copies + " x " + goal);
                int[] cost = goal == Reward.CUSTOM_TOTALS ? new int[]{c.mox(), c.aga(), c.lye()} : goal.value;
                for (int i = 0; i < target.length; i++)
                    target[i] += copies * cost[i];
            }
            return new Settings(c.mode(), Reward.CUSTOM_TOTALS, target[0], target[1], target[2],
                c.sourceM(), c.sourceA(), c.sourceL(), c.seconds(), c.delivery(), c.interval(),
                c.catchRate(), c.mixSeconds(), names.toString());
        }
        String shortGoal()
        {
            return goalLabel.length() <= 48 ? goalLabel : "Combined rewards";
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
        final int[] stations = new int[3];
        final boolean held;
        final int mixedMask;
        final int finishedMask, enhancedDone, plainMal;
        final int[] saved;
        final boolean room;
        Input(Settings settings, int level, int[] need, int[] stock, int[] board, boolean held, int mixedMask,
              int finishedMask)
        {
            this(settings, level, need, stock, board, held, mixedMask, finishedMask, new int[CODE.length], 0, 0, true);
        }

        Input(Settings settings, int level, int[] need, int[] stock, int[] board, boolean held, int mixedMask,
              int finishedMask, int[] saved, int enhancedDone, int plainMal, boolean room)
        {
            this.saved = saved.clone();
            this.enhancedDone = enhancedDone;
            this.plainMal = plainMal;
            this.room = room;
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
        final int enhanced, prepared;
        final boolean premix, needsBase;
        final int[] cost = new int[3], gain = new int[3];
        Action(int[] board, int mask, int weed, int off, int paid)
        {
            this(board, mask, weed, off, paid, 0, 0, false, false);
        }

        Action(int[] board, int mask, int weed, int off, int paid, int enhanced, int done,
               boolean premix, boolean needsBase)
        {
            this.enhanced = enhanced;
            this.prepared = paid & mask & ~done;
            this.premix = premix;
            this.needsBase = needsBase;
            this.mask = mask;
            this.weed = weed;
            this.off = off;
            n = off >= 0 ? 1 : Integer.bitCount(mask);
            if (off >= 0)
            {
                System.arraycopy(COST[off], 0, cost, 0, 3);
                gain[cost[2] > 0 ? 2 : cost[1] > 0 ? 1 : 0] = 10;
            }
            if (needsBase)
                for (int j = 0; j < 3; j++)
                    cost[j] += COST[MAL][j];
            for (int i = 0; i < 3; i++)
                if ((mask & 1 << i) != 0)
                {
                    for (int j = 0; j < 3; j++)
                    {
                        if ((paid & 1 << i) == 0)
                            cost[j] += COST[board[i]][j];
                        gain[j] += POINTS[board[i]][j] * (i == weed || (enhanced & 1 << i) != 0 ? 2 : 1) * (8 + 2 * n) / 10;
                    }
                }
        }

        int seconds(Settings settings, int done)
        {
            int remaining = n - Integer.bitCount(mask & done);
            int prep = (needsBase ? 1 : 0) - Integer.bitCount(prepared & ~done);
            return settings.delivery + remaining * settings.seconds + prep * settings.mixSeconds;
        }
    }
    private final Input in;
    private final Settings settings;
    private final Mode mode;
    private final int[] yields, bag;
    private final double efficiency;
    private double[] spawn;
    private Action[][] cache;
    // Worker-local scratch. Only the returned Run and its additional counts escape.
    private final int[] deficit = new int[3], stockLeft = new int[3], pasteUsed = new int[3];
    private final int[] inventory = new int[CODE.length], nextBoard = new int[3];
    private final Map<Integer, Action[]> otherSaved = new HashMap<>();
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
        live = deliveries(in.board, in.held, in.mixedMask, in.finishedMask,
            available(in.board, in.saved, in.finishedMask), in.enhancedDone, in.plainMal, in.room, reserved(in.saved));
    }

    private void prepareSpawns()
    {
        spawn = new double[120 * 4 + 2 * settings.switchSeconds + settings.delivery + 1];
        for (int t = 0; t < spawn.length; t++)
            spawn[t] = -Math.expm1(-t * settings.catchRate / (6000.0 * settings.interval));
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
    private static boolean oneRefreshAway(int[] need, int[] gain)
    {
        boolean missing = false;
        for (int i = 0; i < 3; i++)
        {
            int left = need[i] - gain[i];
            if (left <= 0)
                continue;
            if (missing || left > 10)
                return false;
            missing = true;
        }
        return missing;
    }

    // Use one bit per available copy, not per recipe. A subset may select
    // the second copy of a duplicate even when the first slot was matched.
    static int available(int[] board, int[] counts, int exclude)
    {
        int bits = 0;
        for (int i = 0; i < 3; i++)
        {
            if ((exclude & 1 << i) != 0 || counts[board[i]] == 0)
                continue;
            int left = counts[board[i]];
            for (int k = 0; k < i; k++)
                if ((bits & 1 << k) != 0 && board[k] == board[i])
                    left--;
            if (left > 0)
                bits |= 1 << i;
        }
        return bits;
    }

    private static int allocate(int[] board, int bits, int selected)
    {
        int used = bits & selected;
        for (int i = 0; i < 3; i++)
            if ((bits & ~selected & 1 << i) != 0)
                for (int k = 0; k < 3; k++)
                    if ((selected & ~used & 1 << k) != 0 && board[i] == board[k])
                    {
                        used |= 1 << k;
                        break;
                    }
        return used;
    }

    Action[] options(int[] board, boolean weed, int paid, int required)
    {
        return deliveries(board, weed, paid, required, 0, 0, 0, true, 0);
    }

    private Action[] deliveries(int[] board, boolean weed, int mixed, int required, int saved,
                                int enhancedDone, int plainMal, boolean room, int reserved)
    {
        List<Action> out = new ArrayList<>();
        int locked = 0, mal = 0;
        for (int i = 0; i < 3; i++)
        {
            if (LEVEL[board[i]] > in.level)
                locked |= 1 << i;
            if (board[i] == MAL)
                mal |= 1 << i;
        }
        for (int mask = 1; mask <= 7; mask++)
        {
            if ((mask & required) != required)
                continue;
            int unfinished = mask & ~required;
            int boosted = allocate(board, saved, unfinished);
            int paid = required | boosted | allocate(board, mixed & ~saved, unfinished & ~boosted);
            if ((mask & locked & ~paid) != 0)
                continue;
            int enhanced = boosted | enhancedDone;
            out.add(new Action(board, mask, -1, -1, paid, enhanced, required, false, false));
            if (!weed)
                continue;
            for (int i = 0; i < 3; i++)
                if ((mask & ~enhanced & 1 << i) != 0)
                    out.add(new Action(board, mask, i, -1, paid, enhanced, required, false, false));
            if ((mal & mask & ~enhanced) == 0 && in.level >= LEVEL[MAL] && (room || plainMal > 0))
                out.add(new Action(board, mask, -1, -1, paid, enhanced, required, true, plainMal == 0));
        }
        if (required == 0)
            for (int id = 0; id < CODE.length && LEVEL[id] <= in.level; id++)
                if ((reserved & 1 << id) == 0 && id != board[0] && id != board[1] && id != board[2])
                {
                    out.add(new Action(board, 0, -1, id, 0));
                    if (weed && id != MAL && in.level >= LEVEL[MAL] && (room || plainMal > 0))
                        out.add(new Action(board, 0, -1, id, 0, 0, 0, true, plainMal == 0));
                }
        return out.toArray(new Action[0]);
    }

    private static int reserved(int[] saved)
    {
        int mask = 0;
        for (int id = 0; id < saved.length; id++)
            if (saved[id] > 0)
                mask |= 1 << id;
        return mask;
    }

    Action[] future(int[] board, boolean held, int[] saved)
    {
        int bits = available(board, saved, 0);
        int key = board[0] * 100 + board[1] * 10 + board[2] + 1000 * (bits + (held ? 8 : 0));
        int reserved = reserved(saved);
        if ((reserved & ~(1 << MAL)) != 0)
            return otherSaved.computeIfAbsent(key + 16000 * reserved,
                ignored -> deliveries(board, held, 0, 0, bits, 0, 0, true, reserved));
        if (reserved != 0)
            key += 16000;
        if (cache == null)
            cache = new Action[32000][];
        if (cache[key] == null)
            cache[key] = deliveries(board, held, 0, 0, bits, 0, 0, true, reserved);
        return cache[key];
    }

    // Mixalot has the maximum component-wise reward of every recipe.
    // When unlocked it sets the entire reserve price on its own.
    private double reserve(int[] d, int largest, double factor)
    {
        double best = 0;
        for (int id = in.level >= LEVEL[MAL] ? MAL : 0; id < CODE.length && LEVEL[id] <= in.level; id++)
        {
            double value = 0;
            for (int j = 0; j < 3; j++)
                value += Math.min(d[j], POINTS[id][j] * 1.4) * weights[j];
            best = Math.max(best, value * factor * Math.min(1, largest / 100.0));
        }
        return best;
    }

    Action choose(Action[] choices, int[] d, int[] stock, int policy, boolean held)
    {
        double[] p = POLICIES[policy % POLICIES.length];
        boolean pricePaste = mode == Mode.HERBS && policy < POLICIES.length;
        int largest = Math.max(d[0], Math.max(d[1], d[2]));
        double total = 0;
        for (int i = 0; i < 3; i++)
        {
            weights[i] = d[i] == 0 ? 0 : d[i] == largest ? 1 : .09 + .91 * Math.pow((double)d[i] / largest, p[2]);
            if (pricePaste)
            {
                double pressure = d[i] == 0 ? 0 : Math.max(0, 1 - stock[i] * efficiency / d[i]);
                prices[i] = (.22 + .78 * pressure) * 30 / yields[i];
                weights[i] *= 1 + Math.min(2, p[1]) * prices[i];
            }
            total += weights[i];
        }
        double marginal = pricePaste ? p[0] * efficiency * total / 3
            : settings.seconds / (settings.seconds + settings.delivery / 2.4) * p[0] * efficiency * total * 10;
        double reserve = held ? reserve(d, largest, p[3]) : 0;
        // Even a doubled triple yields at most 112 of a colour. Far from
        // every cap, all choices progress and no choice can finish.
        if (mode == Mode.TIME && d[0] > 112 && d[1] > 112 && d[2] > 112)
        {
            Action pick = null;
            double score = Double.NEGATIVE_INFINITY;
            for (Action a : choices)
            {
                if (a.premix)
                    continue;
                double value = a.gain[0] * weights[0] + a.gain[1] * weights[1] + a.gain[2] * weights[2]
                    - (marginal * a.n + (a.weed >= 0 ? reserve : 0));
                if (a.off >= 0)
                    value -= 3;
                if (value > score)
                {
                    score = value;
                    pick = a;
                }
            }
            if (held && pick.weed < 0 && in.level >= LEVEL[MAL])
                for (Action a : choices)
                    if (a.premix && a.mask == pick.mask && a.off == pick.off)
                        return a;
            return pick;
        }
        Action best = null;
        int bestRank = -1;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (Action a : choices)
        {
            // Score pre-mixing against all other actions on the live board.
            // On later boards, reserve it for longer goals with multiple deficits.
            if (a.premix)
                continue;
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
            if (a.off >= 0)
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
        // Finishing with three potions can be slower than two singles. Every
        // future board offers at least 10 of any one resin via order or refresh.
        if (mode == Mode.TIME && bestRank == 3 && best.n == 3 && settings.seconds > settings.delivery)
        {
            Action single = null;
            for (Action a : choices)
            {
                if (a.n != 1 || !oneRefreshAway(d, a.gain))
                    continue;
                if (a.off < 0)
                    return a;
                single = a;
            }
            if (single != null)
                return single;
        }
        if (held && bestRank != 3 && best.weed < 0 && in.level >= LEVEL[MAL]
            && largest > 100 && sum(d) - largest > 40)
            for (Action a : choices)
                if (a.premix && a.mask == best.mask && a.off == best.off)
                    return a;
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
    static final class Run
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
    static void consume(Action a, int[] board, int done, int[] saved)
    {
        for (int i = 0; i < 3; i++)
            if ((a.enhanced & ~done & 1 << i) != 0)
                saved[board[i]]--;
        if (a.premix)
            saved[MAL]++;
    }

    int boardSeconds(Action a)
    {
        return boardSeconds(a, settings, in.finishedMask, in.stations);
    }

    static int boardSeconds(Action a, Settings settings, int done, int[] stations)
    {
        int left = a.mask & ~done;
        if (a.off >= 0)
            return a.seconds(settings, done);
        int bases = Integer.bitCount(left & ~a.prepared) + (a.needsBase ? 1 : 0);
        int seconds = settings.delivery + bases * settings.mixSeconds;
        int ticks = 8 + 8 * bases;
        int machines = 0;
        for (int i = 0; i < 3; i++)
            if ((left & 1 << i) != 0)
            {
                int station = stations[i];
                machines |= 1 << station;
                if (settings.initialTicks != null)
                    ticks += settings.initialTicks[station] + 1;
                seconds += settings.stationSeconds[station] - settings.mixSeconds;
            }
        int switches = Math.max(0, Integer.bitCount(machines) - 1);
        return settings.initialTicks == null ? seconds + switches * settings.switchSeconds
            : (int) Math.round(.6 * (ticks + switches));
    }

    Run run(int policy, int start, Action first)
    {
        return simulate(policy, start, first, true);
    }

    private Run simulate(int policy, int start, Action first, boolean collect)
    {
        seed = start;
        if (spawn == null)
            prepareSpawns();
        int[] d = deficit, stock = stockLeft, used = pasteUsed;
        System.arraycopy(in.need, 0, d, 0, 3);
        System.arraycopy(in.stock, 0, stock, 0, 3);
        Arrays.fill(used, 0);
        boolean held = in.held;
        int[] saved = inventory, drawn = nextBoard;
        System.arraycopy(in.saved, 0, saved, 0, saved.length);
        int rounds = 0, brews = 0, elapsed = 0;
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
                for (int i = 0; i < 3; i++)
                    drawn[i] = draw();
                a = choose(future(drawn, held, saved), d, stock, policy, held);
            }
            int done = rounds == 0 ? in.finishedMask : 0;
            if (a.enhanced != 0 || a.premix)
                consume(a, rounds == 0 ? in.board : drawn, done, saved);
            for (int j = 0; j < 3; j++)
            {
                d[j] = Math.max(0, d[j] - a.gain[j]);
                if (collect)
                {
                    if (mode == Mode.HERBS)
                        stock[j] = Math.max(0, stock[j] - a.cost[j]);
                    used[j] += a.cost[j];
                }
            }
            int newBrews = a.n - (rounds == 0 ? Integer.bitCount(in.finishedMask) : 0);
            rounds++;
            brews += newBrews;
            int seconds = rounds == 1 ? boardSeconds(a) : a.seconds(settings, done);
            // Expected distinct machines beyond the first for uniform future stations.
            if (rounds > 1 && a.n > 1)
                seconds += (int) Math.round(settings.switchSeconds * (a.n == 2 ? 2.0 / 3 : 10.0 / 9));
            elapsed += seconds;
            if (a.weed >= 0 || a.premix)
                held = false;
            if (random() < spawn[seconds])
                held = true;
            if (rounds > 2000 + size * 2)
                throw new IllegalStateException("No progress");
        }
        if (!collect)
            return new Run(rounds, elapsed, brews, 0, 0, null);
        int[] additional = new int[3];
        double equivalent = 0;
        for (int j = 0; j < 3; j++)
        {
            additional[j] = herbs(used[j] - in.stock[j], yields[j]);
            equivalent += (double)used[j] / yields[j];
        }
        return new Run(rounds, elapsed, brews, sum(additional),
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
                Run r = simulate(policy, 2647 + offset + i, action, mode == Mode.HERBS);
                cost += mode == Mode.TIME ? r.seconds : r.herbs;
                tie += mode == Mode.HERBS ? r.equivalent : r.brews;
            }
        }
        public int compareTo(Score other)
        {
            return cost == other.cost ? Double.compare(tie, other.tie) : Double.compare(cost, other.cost);
        }
    }
    private int forecastSize()
    {
        return Math.max(40, Math.min(500, 12000000 / size));
    }

    int trainPolicy()
    {
        return trainPolicy(Math.max(8, Math.min(60, (forecastSize() + 5) / 6)));
    }

    private int trainPolicy(int n)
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
        if (a.premix != b.premix || a.enhanced != b.enhanced || a.prepared != b.prepared)
            return false;
        if (a.n != b.n || boardSeconds(a) > boardSeconds(b))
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

    private boolean useRate()
    {
        return mode == Mode.TIME && in.level >= LEVEL[MAL] && size > 360 &&
            !in.held && in.mixedMask == 0 && in.finishedMask == 0 && reserved(in.saved) == 0;
    }

    Action decision()
    {
        return best(useRate() ? 0 : trainPolicy());
    }

    private Action rateDecision()
    {
        ResinTime model = ResinTime.forPace(settings.seconds, settings.delivery);
        Map<Action, Double> costs = new LinkedHashMap<>();
        Action fastest = null, requested = null;
        for (Action a : live)
        {
            double cost = boardSeconds(a) + model.remaining(in.need, a.gain);
            costs.put(a, cost);
            if (fastest == null || cost < costs.get(fastest))
                fastest = a;
            if (a.off < 0 && (requested == null || cost < costs.get(requested)))
                requested = a;
        }
        preferredOrder = fastest.off >= 0 && requested != null &&
            costs.get(requested) <= costs.get(fastest) + REQUEST_TOLERANCE_SECONDS;
        Action picked = preferredOrder ? requested : fastest;
        List<Comparison> values = new ArrayList<>();
        for (Action other : live)
            if (other != picked)
                values.add(new Comparison(other, costs.get(other) - costs.get(picked), 0));
        values.sort(Comparator.comparingDouble(value -> value.delta));
        comparisons = Collections.unmodifiableList(values);
        return picked;
    }

    Action best(int policy)
    {
        if (useRate())
            return rateDecision();
        // A single or pair costs no more time than two deliveries. A triple
        // must compete with multi-round paths when delivery is cheaper than brewing.
        if (mode == Mode.TIME && !settings.learned && in.mixedMask == 0 && available(in.board, in.saved, 0) == 0)
            for (Action a : live)
                if (covers(a.gain, in.need) && (a.n <= 2 || settings.seconds <= settings.delivery))
                    return choose(live, in.need, in.stock, policy, in.held);
        List<Score> moves = new ArrayList<>();
    outer:
        for (int i = 0; i < live.length; i++)
        {
            if (live[i].premix && covers(live[i].gain, in.need))
                continue;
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
        double threshold = moves.get(0).cost + n * (mode == Mode.HERBS ? .15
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
    // The policy only estimates the ETA on rate boards. Never reuse it
    // for an order decision, even when the next board looks identical.
    static final class ForecastCache
    {
        private Settings settings;
        private int level, policy, uses;
        private int tableLevel;
        private Action[][] tables;

        // Lease the lazy board table to one worker. A cancelled job can
        // overlap its replacement but never writes to the same table.
        synchronized Action[][] take(int level)
        {
            Action[][] result = tableLevel == level ? tables : null;
            tables = null;
            return result;
        }

        synchronized void release(int level, Action[][] actions)
        {
            tableLevel = level;
            tables = actions;
        }

        private int[] need;

        synchronized int lookup(Input input)
        {
            if (uses >= 12 || level != input.level || !input.settings.equals(settings))
                return -1;
            for (int j = 0; j < 3; j++)
                if (input.need[j] > need[j] || need[j] - input.need[j] > need[j] / 10)
                    return -1;
            uses++;
            return policy;
        }

        synchronized void remember(Input input, int trained)
        {
            settings = input.settings;
            level = input.level;
            need = input.need.clone();
            uses = 0;
            policy = trained;
        }
    }

    Result plan()
    {
        return plan(null, ignored -> {});
    }

    Result plan(ForecastCache session, java.util.function.Consumer<Result> publish)
    {
        if (size == 0)
            return new Result(null, 0, 0, 0, new int[3]);
        int n = forecastSize();
        if (session != null)
            cache = session.take(in.level);
        boolean rate = useRate();
        int policy = rate ? -1 : trainPolicy();
        Action first = best(rate ? 0 : policy);
        publish.accept(new Result(first, 0, 0, 0, new int[3], comparisons, preferredOrder));
        if (rate)
        {
            if (session != null)
                policy = session.lookup(in);
            if (policy < 0)
            {
                // This shortlist only affects the displayed forecast. Keep
                // the full trial budget whenever the policy selects an action.
                policy = trainPolicy(Math.min(10, Math.max(8, (n + 5) / 6)));
                if (session != null && !cancelled.getAsBoolean())
                    session.remember(in, policy);
            }
        }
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
        if (session != null && !cancelled.getAsBoolean())
            session.release(in.level, cache);
        int mid = (n - 1) / 2;
        for (int[] sample : samples)
            Arrays.sort(sample);
        return new Result(first, samples[0][mid], samples[1][mid], samples[2][mid],
                          new int[] {samples[3][mid], samples[4][mid], samples[5][mid]}, comparisons, preferredOrder);
    }
}
