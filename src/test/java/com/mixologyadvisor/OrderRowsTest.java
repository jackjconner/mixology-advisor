package com.mixologyadvisor;

import java.awt.Rectangle;
import java.util.concurrent.CompletableFuture;
import net.runelite.api.Client;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import org.junit.Test;
import static org.junit.Assert.*;

public class OrderRowsTest
{
    private static final class Part
    {
        final Widget widget;
        String text;
        int colour = 0xeeeeee;
        int opacity;

        Part(int type, int y, String value)
        {
            text = value;
            widget = AdvisorTest.stub(Widget.class, (method, args) -> {
                switch (method)
                {
                case "getType": return type;
                case "getBounds": return new Rectangle(0, y, 180, 21);
                case "getText": return text;
                case "getTextColor": return colour;
                case "getOpacity": return opacity;
                case "setText": text = (String) args[0]; return null;
                case "setTextColor": colour = (int) args[0]; return null;
                case "setOpacity": opacity = (int) args[0]; return null;
                default: throw new AssertionError(method);
                }
            });
        }
    }

    private final Part title = new Part(WidgetType.TEXT, 0, "Potion Orders");
    private final Part[] icons = {
        new Part(WidgetType.GRAPHIC, 75, ""), new Part(WidgetType.GRAPHIC, 23, ""),
        new Part(WidgetType.GRAPHIC, 49, "")
    };
    private final Part[] labels = {
        new Part(WidgetType.TEXT, 75, "Mixalot (MAL)"),
        new Part(WidgetType.TEXT, 23, "Liplack liquor (LLL)"),
        new Part(WidgetType.TEXT, 49, "Azure aura mix (<col=00e676>AA</col><col=03a9f4>M</col>)")
    };
    private final Part paste = new Part(WidgetType.GRAPHIC, 102, "");
    private final Widget[] children = {title.widget, icons[0].widget, labels[0].widget, null,
        icons[1].widget, labels[1].widget, icons[2].widget, labels[2].widget, paste.widget};
    private final Widget panel = AdvisorTest.stub(Widget.class, (method, args) -> {
        if (method.equals("getChildren"))
            return children;
        if (method.equals("isHidden"))
            return false;
        throw new AssertionError(method);
    });

    @Test public void sortedRowsFollowOriginalSlotAndRestoreInlineColours()
    {
        Client client = AdvisorTest.stub(Client.class, (method, args) -> panel);
        AdvisorOverlay overlay = new AdvisorOverlay(client, null);
        Live live = new Live();
        live.level = 85;
        live.board[0] = 9;
        live.board[1] = 2;
        live.board[2] = 5;
        String coloured = labels[2].text;
        CompletableFuture<Planner.Result> job = new CompletableFuture<>();
        overlay.frame = new AdvisorOverlay.Frame(live, AdvisorTest.options(AdvisorConfig.Mode.TIME),
            job, 0, false, true);
        overlay.refresh();
        assertEquals(coloured, labels[2].text);
        Planner.Action action = new Planner.Action(live.board, 3, -1, -1, 0);
        job.complete(new Planner.Result(action, 120, 4560, 0, new int[3]));
        overlay.refresh();
        overlay.refresh();
        assertEquals(49, labels[2].widget.getBounds().y);
        assertEquals("Azure aura mix (AAM)", labels[2].text);
        assertEquals(0x777777, labels[2].colour);
        assertTrue(icons[2].opacity > 0);
        assertEquals(0, icons[0].opacity);
        assertEquals(0, icons[1].opacity);
        assertEquals(0, paste.opacity);
        assertEquals(0xeeeeee, title.colour);
        overlay.frame = null;
        overlay.refresh();
        assertEquals(coloured, labels[2].text);
        assertEquals(0xeeeeee, labels[2].colour);
        assertEquals(0, icons[2].opacity);
    }

    @Test public void duplicatePotionsAndChangingModesAreIndependent()
    {
        OrderRows rows = new OrderRows();
        labels[0].text = labels[1].text;
        icons[1].opacity = 100;
        rows.update(panel, 2);
        assertEquals(0xeeeeee, labels[0].colour);
        assertEquals(0x777777, labels[1].colour);
        rows.update(panel, 1);
        assertEquals(0x777777, labels[0].colour);
        assertEquals(0xeeeeee, labels[1].colour);
        assertEquals(100, icons[1].opacity);
        rows.update(panel, 0);
        assertEquals(0xeeeeee, labels[0].colour);
    }

    @Test public void rebuiltRowsDoNotRestoreObsoleteText()
    {
        OrderRows rows = new OrderRows();
        rows.update(panel, 7);
        labels[2].text = "<str>New order</str>";
        children[2] = null;
        rows.update(panel, 7);
        assertEquals("<str>New order</str>", labels[2].text);
        for (Part icon : icons)
            assertEquals(0, icon.opacity);
    }

    @Test public void compactEstimate()
    {
        assertEquals("~1h 16m left", AdvisorOverlay.duration(4560));
        assertEquals("~8m left", AdvisorOverlay.duration(480));
        assertEquals("~21s left", AdvisorOverlay.duration(21));
    }
}
