package com.mixologyadvisor;

import java.awt.*;
import java.util.concurrent.*;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;
import static com.mixologyadvisor.Data.*;

final class AdvisorOverlay extends Overlay
{
    static final class Frame
    {
        final Live live;
        final Planner.Settings settings;
        final Future<Planner.Result> job;
        final int done;
        final boolean spent;
        final boolean details;
        Frame(Live live, Planner.Settings settings, Future<Planner.Result> job, int done, boolean spent,
              boolean details)
        {
            this.live = live;
            this.settings = settings;
            this.job = job;
            this.done = done;
            this.spent = spent;
            this.details = details;
        }
    }
    volatile Frame frame;
    private static final int WIDTH = 236;
    private static final Color INK = new Color(244, 247, 248), DIM = new Color(173, 187, 197),
                               GREEN = new Color(123, 235, 182), GOLD = new Color(255, 208, 107),
                               SKY = new Color(112, 201, 255), CORAL = new Color(255, 151, 132);
    private static final Color[] COLORS = {SKY, GREEN, CORAL};
    private static final Font BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 12),
                              BOLD = BODY.deriveFont(Font.BOLD),
                              CODE_FONT = new Font(Font.MONOSPACED, Font.BOLD, 15);
    AdvisorOverlay()
    {
        setPosition(OverlayPosition.TOP_RIGHT);
    }

    private static void text(Graphics2D g, String s, int x, int y, Color c, Font f)
    {
        g.setFont(f);
        g.setColor(c);
        g.drawString(s, x, y);
    }
    private static void right(Graphics2D g, String s, int x, int y, Color c, Font f)
    {
        text(g, s, x - g.getFontMetrics(f).stringWidth(s), y, c, f);
    }
    private static void row(Graphics2D g, String title, int[] values, int y, boolean plus)
    {
        text(g, title, 10, y, DIM, BODY);
        for (int j = 0; j < 3; j++)
            right(g, (plus && values[j] > 0 ? "+" : "") + values[j], 118 + 54 * j, y, COLORS[j], BOLD);
    }
    private static void recipe(Graphics2D g, int id, int x, int y, boolean muted)
    {
        for (int j = 0; j < 3; j++)
        {
            char c = CODE[id].charAt(j);
            text(g, String.valueOf(c), x + j * 11, y, muted ? DIM : COLORS["MAL".indexOf(c)], CODE_FONT);
        }
    }
    private static int[] missing(Live live, Planner.Action a, int done, int mixed, int[] stock)
    {
        int[] d = new int[3];
        if (a.off >= 0)
        {
            if (live.bases[a.off] + live.finished[a.off] == 0)
                d = COST[a.off].clone();
        }
        else
            for (int i = 0; i < 3; i++)
                if ((a.mask & ~(done | mixed) & 1 << i) != 0)
                    for (int j = 0; j < 3; j++)
                        d[j] += COST[live.board[i]][j];
        for (int j = 0; j < 3; j++)
            d[j] = Math.max(0, d[j] - stock[j]);
        return d;
    }
    @Override public Dimension render(Graphics2D graphics)
    {
        Frame f = frame;
        if (f == null)
            return null;
        Planner.Result result = null;
        boolean error = false;
        if (f.job.isDone())
        {
            try
            {
                result = f.job.get();
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
                return null;
            }
            catch (CancellationException e)
            {
                return null;
            }
            catch (ExecutionException e)
            {
                error = true;
            }
        }
        Graphics2D g = (Graphics2D)graphics.create();
        try
        {
            return draw(g, f, result, error);
        }
        finally
        {
            g.dispose();
        }
    }
    private Dimension draw(Graphics2D g, Frame f, Planner.Result result, boolean error)
    {
        Live s = f.live;
        Planner.Action a = result == null ? null : result.action;
        int mixed = s.mixed(f.done, a == null ? 7 : a.mask);
        int[] refill = a == null ? new int[3] : missing(s, a, f.done, mixed, s.stock);
        int[] load = a == null ? new int[3] : missing(s, a, f.done, mixed, s.hopper);
        boolean shortfall = Planner.sum(refill) > 0, reload = Planner.sum(load) > 0;
        boolean capped = false;
        for (int id : s.board)
            if (LEVEL[id] > s.level)
                capped = true;
        int[] need = s.remaining(f.settings);
        boolean complete = Planner.sum(need) == 0;
        boolean weedLine = !complete && (s.spawn >= 0 || s.held || f.spent);
        int height = (complete ? 54 : 139) + (weedLine ? 20 : 0) + (reload ? 19 : 0) +
                     (f.details ? (complete ? 54 : 87) : 0) + (capped && !complete ? 19 : 0) +
                     (!complete && f.details && f.settings.mode == AdvisorConfig.Mode.HERBS ? 17 : 0);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(16, 24, 31, 232));
        g.fillRoundRect(0, 0, WIDTH, height, 12, 12);
        g.setColor(new Color(83, 111, 116, 205));
        g.drawRoundRect(0, 0, WIDTH - 1, height - 1, 12, 12);
        text(g, f.settings.reward.toString(), 10, 19, INK, BOLD);
        right(g, f.settings.mode.name(), 226, 19, GREEN, BODY.deriveFont(Font.BOLD, 10f));
        int y = 40;
        if (complete)
        {
            int required = f.settings.reward == Reward.EXPERT_POTION_PACK  ? 85
                           : f.settings.reward == Reward.ADEPT_POTION_PACK ? 70
                                                                           : 60;
            text(g,
                 s.level < required ? "Resin ready · Level " + required + " required" : "Resin goal reached",
                 10, y, GREEN, BOLD);
            y += 20;
        }
        else
        {
            String title = error        ? "Forecast unavailable"
                           : a == null  ? "Planning…"
                           : a.off >= 0 ? (s.finished[a.off] > 0 ? "Deliver "
                                           : s.bases[a.off] > 0  ? "Process "
                                                                 : "Refresh with ") +
                                              CODE[a.off]
                           : (a.mask & f.done) == a.mask
                               ? (s.held && a.weed >= 0 ? "Add digweed" : "Ready to deliver")
                               : "Make " + a.n + " of 3";
            text(g, title, 10, y, GOLD, BOLD);
            if (a != null)
                right(g, a.off >= 0 ? "Off-order" : "+" + ((a.n - 1) * 20) + "% batch", 226, y, GOLD, BOLD);
            y += 20;
            for (int i = 0; i < 3; i++, y += 20)
            {
                boolean skip = a != null && (a.mask & 1 << i) == 0;
                String status = a == null                ? "…"
                                : skip                   ? "Skip"
                                : (f.done & 1 << i) != 0 ? "Done"
                                : (mixed & 1 << i) != 0  ? "Process"
                                                         : "Make";
                text(g, "" + (i + 1), 10, y, DIM, BODY);
                recipe(g, s.board[i], 29, y, skip);
                text(g, Live.STATIONS[s.station[i]], 81, y, skip ? DIM : INK, BODY);
                right(g, status, 226, y, skip ? DIM : GREEN, BOLD);
            }
            if (weedLine)
            {
                String message =
                    s.spawn >= 0 ? "Digweed up · " + Live.CORNERS[s.spawn]
                    : s.held     ? a == null    ? "Digweed held"
                                   : a.weed < 0 ? "Save digweed"
                                                : "Digweed on " + CODE[s.board[a.weed]] + " · row " + (a.weed + 1)
                                 : "Digweed no longer held";
                text(g, message, 10, y, GOLD, BOLD);
                y += 20;
            }
            if (reload)
            {
                row(g, shortfall ? "Short" : "Load", shortfall ? refill : load, y, false);
                y += 19;
            }
            if (capped)
            {
                text(g, "Boost needed for locked orders", 10, y, CORAL, BOLD);
                y += 19;
            }
            g.setColor(new Color(70, 87, 96));
            g.drawLine(10, y - 10, 226, y - 10);
            y += 7;
            if (result != null)
            {
                int minutes = (int)Math.round(result.seconds / 60.0);
                String duration = result.seconds < 60 ? result.seconds + "s"
                                  : minutes < 60      ? minutes + "m"
                                                      : minutes / 60 + "h " + minutes % 60 + "m";
                text(g, "~" + result.rounds + (result.rounds == 1 ? " round" : " rounds"), 10, y, INK, BOLD);
                right(g, duration + " · " + result.herbs + " herbs", 226, y, INK, BODY);
            }
            else
                text(g, error ? "Check the RuneLite client log" : "Simulating future boards…", 10, y, DIM,
                     BODY);
            y += 20;
        }
        if (f.details)
        {
            text(g, "Lvl " + s.level, 10, y, DIM, BODY);
            for (int j = 0; j < 3; j++)
                right(g, new String[] {"Mox", "Aga", "Lye"}[j], 118 + 54 * j, y, COLORS[j], BOLD);
            row(g, "Resin", s.points, y += 17, false);
            row(g, "Paste", s.stock, y += 17, false);
            if (!complete)
            {
                row(g, "Need", need, y += 17, false);
                if (a != null)
                    row(g, "Earn", a.gain, y += 17, true);
                if (result != null && f.settings.mode == AdvisorConfig.Mode.HERBS)
                    row(g, "Herbs", result.additional, y += 17, false);
            }
        }
        return new Dimension(WIDTH, height);
    }
}
