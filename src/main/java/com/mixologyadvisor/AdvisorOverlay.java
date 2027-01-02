package com.mixologyadvisor;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.concurrent.CompletableFuture;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.ImageUtil;
import static com.mixologyadvisor.Data.*;
import static com.mixologyadvisor.AdvisorConfig.Estimate;
import static com.mixologyadvisor.AdvisorConfig.Mode;

final class AdvisorOverlay extends Overlay
{
    static final class Job extends CompletableFuture<Planner.Result>
    {
        volatile Planner.Result recommendation;
    }

    static final class Frame
    {
        final Live live;
        final Planner.Settings settings;
        final CompletableFuture<Planner.Result> job;
        final int done;
        final boolean spent;
        final boolean details;
        final Estimate metric;
        Frame(Live live, Planner.Settings settings, CompletableFuture<Planner.Result> job, int done, boolean spent,
              boolean details)
        {
            this(live, settings, job, done, spent, details, Estimate.OBJECTIVE);
        }

        Frame(Live live, Planner.Settings settings, CompletableFuture<Planner.Result> job, int done, boolean spent,
              boolean details, Estimate metric)
        {
            this.live = live;
            this.settings = settings;
            this.job = job;
            this.done = done;
            this.spent = spent;
            this.details = details;
            this.metric = metric;
        }
    }

    private static final BufferedImage FLASK = ImageUtil.loadImageResource(AdvisorOverlay.class, "mixology-advisor-16.png");
    private static final Color BACKGROUND = new Color(23, 24, 31, 226);
    private static final Color SAGE = new Color(0xB8E986);
    private static final Color LAVENDER = new Color(0xADA6FF);
    private static final Color AMBER = new Color(0xE8BC86);
    private static final Color OUTLINE = new Color(0x454151);
    private static final String LAVENDER_TAG = ColorUtil.colorTag(LAVENDER);
    private static final String SAGE_TAG = ColorUtil.colorTag(SAGE);
    private static final String AMBER_TAG = ColorUtil.colorTag(AMBER);
    private static final int PAD = 4;
    private static final int GAP = 4;
    private final Client client;
    private final TooltipManager tooltips;
    private final OrderRows rows = new OrderRows();
    volatile Frame frame;
    private Frame displayed;
    private Widget content;
    private String estimate, hint, tooltip;
    private Color hintColor;
    private int skip;
    private boolean pending;
    private Planner.Result preview;

    @Inject
    AdvisorOverlay(Client client, TooltipManager tooltips)
    {
        this.client = client;
        this.tooltips = tooltips;
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_WIDGETS);
    }

    // All widget reads and changes happen on the client thread.
    void refresh()
    {
        Frame current = frame;
        if (current == null)
        {
            if (displayed != null)
                reset();
            return;
        }
        Widget panel = client.getWidget(InterfaceID.MmOverlay.CONTENT);
        if (panel == null || panel.isHidden() || current.job.isCancelled())
        {
            reset();
            return;
        }
        Planner.Result ready = current.job instanceof Job ? ((Job) current.job).recommendation : null;
        if (current != displayed || (pending && (current.job.isDone() || ready != preview)))
        {
            displayed = current;
            preview = ready;
            pending = !current.job.isDone();
            skip = 0;
            tooltip = null;
            hint = null;
            if (pending)
            {
                if (ready != null)
                    describe(current, ready);
                estimate = "Estimating...";
                tooltip = null;
            }
            else if (current.job.isCompletedExceptionally())
                estimate = "Estimate unavailable";
            else
                describe(current, current.job.getNow(null));
        }
        content = panel;
        rows.update(panel, skip);
    }

    void reset()
    {
        rows.clear();
        content = null;
        displayed = null;
    }

    private void describe(Frame f, Planner.Result result)
    {
        Planner.Action a = result.action;
        if (a == null)
        {
            estimate = f.live.companion != null && f.live.companion.prompt != null
                ? f.live.companion.prompt : "Resin goal reached";
            return;
        }
        skip = 7 & ~a.mask;
        estimate = estimate(f.metric, f.settings.mode, result);
        Live s = f.live;
        hintColor = SAGE;
        if (a.off >= 0)
            hint = (s.finished[a.off] > 0 ? "Deliver " : s.bases[a.off] > 0 ? "Process " : "Refresh with ") + CODE[a.off];
        else if (s.held)
            hint = a.weed < 0 ? "Save digweed" : "Digweed on " + CODE[s.board[a.weed]];
        else if (s.spawn >= 0)
            hint = "Digweed " + Live.CORNERS[s.spawn];
        else
        {
            hint = supplyHint(s, a, f.done);
            if (hint != null)
                hintColor = AMBER;
        }

        if (a.premix)
            hint = (a.needsBase ? "Mix MAL + digweed" : "Add digweed to MAL") + ", keep unfinished"
                + (a.off >= 0 ? " · " + hint : "");
        else if ((a.enhanced & ~f.done) != 0)
            hint = appendHint(hint, "Use boosted " + CODE[s.board[Integer.numberOfTrailingZeros(a.enhanced & ~f.done)]]);
        else if (s.boostedBases[MAL] > 0)
            hint = appendHint(hint, s.boostedBases[MAL] + " MAL saved");

        if (a.off >= 0)
            hintColor = AMBER;

        if (f.details && result.rounds > 0)
            tooltip = details(f, result);
    }

    private static String appendHint(String hint, String text)
    {
        return hint == null ? text : hint + " · " + text;
    }

    static String estimate(Estimate metric, Mode mode, Planner.Result result)
    {
        if (metric == Estimate.TIME_AND_ROUNDS)
            return duration(result.seconds) + " · " + count(result.rounds, "round");
        if (metric == Estimate.OBJECTIVE && mode == Mode.HERBS)
            return "~" + count(result.herbs, "extra herb");
        return duration(result.seconds);
    }

    private static String count(int n, String unit)
    {
        return n + " " + unit + (n == 1 ? "" : "s");
    }

    static String details(Frame f, Planner.Result r)
    {
        Live s = f.live;
        Planner.Action a = r.action;
        int[] need = s.remaining(f.settings);
        StringBuilder text = new StringBuilder(SAGE_TAG + "Mixology Advisor</col> · ")
            .append(f.settings.mode == Mode.TIME ? "Time" : "Herbs").append("</br>");
        if (s.companion != null)
            text.append("Following Mastering Mixology</br>");
        text.append(f.settings.goalLabel.replace(" + ", "</br>+ "))
            .append("</br>" + LAVENDER_TAG).append(duration(r.seconds)).append(" · ")
            .append(count(r.rounds, "round")).append(" · ").append(count(r.herbs, "extra herb"))
            .append("</col></br>" + SAGE_TAG).append(a.off >= 0 ? "Refresh with " : "Deliver ")
            .append(OptimizerChat.recipes(s.board, a));
        if (a.n > 1)
            text.append(" (+").append((a.n - 1) * 20).append("% batch)");
        if (a.premix)
            text.append("</br>").append(OptimizerChat.storage(a));
        if (a.weed >= 0)
            text.append("</br>* Digweed on ").append(CODE[s.board[a.weed]]);
        text.append("</col>");
        if (r.preferredOrder)
            text.append("</br>Requested order within ").append(Planner.REQUEST_TOLERANCE_SECONDS).append("s");

        String[] labels = {"Mox", "Aga", "Lye"};
        for (int j = 0; j < 3; j++)
            text.append("</br>").append(labels[j]).append("  ").append(s.points[j])
                .append(SAGE_TAG + " + ").append(a.gain[j]).append("    ")
                .append(Math.max(0, need[j] - a.gain[j])).append(" left</col>");
        text.append("</br>Paste (M/A/L)  ").append(amounts(s.stock));
        if (!r.comparisons.isEmpty())
        {
            Planner.Comparison next = r.comparisons.get(0);
            text.append("</br>" + AMBER_TAG + "Alternative</col>  ");
            if (next.alternative.off >= 0)
                text.append("Refresh with ");
            text.append(OptimizerChat.recipes(s.board, next.alternative)).append(" · ")
                .append(OptimizerChat.difference(f.settings.mode, next.delta));
        }
        String pace = f.settings.paceLabel();
        if (!pace.isEmpty())
            text.append("</br><col=babfc9>").append(pace).append("</col>");
        return text.toString();
    }

    private static String supplyHint(Live s, Planner.Action a, int done)
    {
        int remaining = a.mask & ~(done | s.mixed(done, a.mask));
        int[] cost = new int[3];
        for (int i = 0; i < 3; i++)
        {
            if ((remaining & (1 << i)) == 0)
                continue;
            if (LEVEL[s.board[i]] > s.level)
                return "Boost required";
            for (int j = 0; j < 3; j++)
                cost[j] += COST[s.board[i]][j];
        }
        for (int j = 0; j < 3; j++)
            if (cost[j] > s.stock[j])
                return "More paste needed";
        for (int j = 0; j < 3; j++)
            if (cost[j] > s.hopper[j])
                return "Load hopper";
        return null;
    }

    private static String amounts(int[] v)
    {
        return v[0] + " / " + v[1] + " / " + v[2];
    }

    static String duration(int seconds)
    {
        int minutes = Math.round(seconds / 60f);
        if (seconds < 60)
            return "~" + seconds + "s left";
        if (minutes < 60)
            return "~" + minutes + "m left";
        return "~" + minutes / 60 + "h" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + "m") + " left";
    }

    private static void badge(Graphics2D g, int x, int y, int width, int height, Color border)
    {
        g.setColor(BACKGROUND);
        g.fillRoundRect(x, y, width, height, 5, 5);
        g.setColor(border);
        g.drawRoundRect(x, y, width - 1, height - 1, 5, 5);
    }

    @Override public Dimension render(Graphics2D graphics)
    {
        if (frame == null || displayed != frame || content == null || content.isHidden())
            return null;
        Rectangle bounds = content.getBounds();
        if (bounds.width <= 0 || bounds.height <= 0)
            return null;
        if (paintBadges(graphics, bounds, estimate, hint, hintColor,
            tooltip == null ? null : client.getMouseCanvasPosition()))
            tooltips.add(new Tooltip(tooltip));
        return null;
    }

    static boolean paintBadges(Graphics2D graphics, Rectangle bounds, String estimate,
        String hint, Color hintColor, net.runelite.api.Point mouse)
    {
        Graphics2D g = (Graphics2D)graphics.create();
        try
        {
            g.setFont(FontManager.getRunescapeSmallFont());
            int x = bounds.x + GAP;
            int y = bounds.y + bounds.height + GAP;
            int width = PAD * 2 + FLASK.getWidth() + GAP + g.getFontMetrics().stringWidth(estimate);
            int height = Math.max(FLASK.getHeight(), g.getFontMetrics().getHeight()) + PAD * 2;
            int baseline = y + (height + g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2;
            boolean hovered = false;
            if (mouse != null)
            {
                hovered = mouse.getX() >= x && mouse.getX() < x + width
                    && mouse.getY() >= y && mouse.getY() < y + height;
            }
            badge(g, x, y, width, height, hovered ? LAVENDER : OUTLINE);
            g.drawImage(FLASK, x + PAD, y + (height - FLASK.getHeight()) / 2, null);
            g.setColor(LAVENDER);
            g.drawString(estimate, x + PAD + FLASK.getWidth() + GAP, baseline);
            if (hint != null)
            {
                int w = g.getFontMetrics().stringWidth(hint) + PAD * 2;
                boolean inline = width + GAP + w <= bounds.width - GAP;
                int dx = inline ? width + GAP : 0;
                int dy = inline ? 0 : height + GAP;
                badge(g, x + dx, y + dy, w, height, OUTLINE);
                g.setColor(hintColor);
                g.drawString(hint, x + dx + PAD, baseline + dy);
            }
            return hovered;
        }
        finally
        {
            g.dispose();
        }
    }
}
