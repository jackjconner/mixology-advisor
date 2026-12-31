package com.mixologyadvisor;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.StringJoiner;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import net.runelite.client.util.LinkBrowser;

/** A user-initiated browser draft. No client requests or automatic uploads. */
final class Feedback
{
    static final String FORM = "https://mixology-advisor-feedback.aquaticgull1024.chatgpt.site/";
    private Feedback() {}

    static void open(AdvisorOverlay.Frame frame)
    {
        String report = draft(frame);
        String general = "General feedback";
        String attach = "Report bad recommendation";
        String cancel = "Cancel";
        Object[] options = report == null ? new Object[]{general, cancel}
            : new Object[]{attach, general, cancel};
        String preview = report == null ? "No active recommendation. You can still send general feedback."
            : report + "\n\nOnly the recommendation report includes these details.";
        JTextArea text = new JTextArea(preview, report == null ? 2 : 13, 42);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setCaretPosition(0);
        Object[] message = {
            "Open the anonymous feedback form in your browser?",
            new JScrollPane(text),
            "You can remove the board before sending. No player name or chat is included.",
            FORM
        };
        int choice = JOptionPane.showOptionDialog(null, message, "Mixology Advisor feedback",
            JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, cancel);
        if (choice >= 0 && choice < options.length && !cancel.equals(options[choice]))
            LinkBrowser.browse(url(attach.equals(options[choice]) ? report : null));
    }

    static String url(String report)
    {
        // Fragments stay in the browser when it loads the form.
        return FORM + (report == null ? "#general"
            : "#report=" + URLEncoder.encode(report, StandardCharsets.UTF_8));
    }

    static String draft(AdvisorOverlay.Frame frame)
    {
        if (frame == null || !frame.job.isDone() || frame.job.isCompletedExceptionally())
            return null;
        Planner.Result result = frame.job.getNow(null);
        if (result == null || result.action == null)
            return null;
        Live live = frame.live;
        Planner.Settings s = frame.settings;
        Planner.Input in = live.input(s, frame.done, live.mixed(frame.done, 7));
        StringJoiner orders = new StringJoiner(", ");
        for (int i = 0; i < 3; i++)
            orders.add(Data.CODE[in.board[i]] + " (" + Live.STATIONS[live.station[i]] + ")");
        return "Orders  " + orders + "\nGoal  " + s.goalLabel
            + (s.reward == Reward.CUSTOM_TOTALS ? " (M/A/L) " + csv(s.target()) : "")
            + " | Herblore " + in.level
            + "\nPaste (M/A/L)  " + csv(in.stock) + " | Digweed " + (in.held ? "held" : "none")
            + "\nHerbs  " + s.mox + ", " + s.aga + ", " + s.lye
            + (s.paceLabel().isEmpty() ? "" : "\n" + s.paceLabel().replace("</br>", " | ").replace("·", "-"))
            + "\nPace  " + s.seconds + "s per potion (" + s.mixSeconds + "s base), " + s.delivery
            + "s delivery | Digweed " + s.interval + "m, " + s.catchRate + "% pickup"
            + "\n" + String.join("\n", OptimizerChat.lines(frame, result, false))
            + "\n" + replay(in, live.station, result.action);
    }

    // Versioned, allowlisted planner inputs. Pin the exact slots of duplicate orders.
    private static String replay(Planner.Input in, int[] stations, Planner.Action action)
    {
        Planner.Settings s = in.settings;
        return String.join("|", "MA1", s.mode.name(), s.reward.name(), Integer.toString(in.level),
            csv(in.need), csv(in.stock), csv(in.board), csv(stations),
            csv(in.held ? 1 : 0, in.mixedMask, in.finishedMask, in.enhancedDone, in.plainMal, in.room ? 1 : 0),
            csv(in.saved), String.join(",", s.mox.name(), s.aga.name(), s.lye.name()),
            csv(s.seconds, s.delivery, s.interval, s.catchRate, s.mixSeconds), csv(s.target()),
            decision(action), csv(action.gain));
    }

    static String decision(Planner.Action a)
    {
        return csv(a.mask, a.off, a.weed, a.premix ? 1 : 0, a.enhanced, a.needsBase ? 1 : 0);
    }

    private static String csv(int... values)
    {
        StringJoiner out = new StringJoiner(",");
        for (int value : values)
            out.add(Integer.toString(value));
        return out.toString();
    }
}
