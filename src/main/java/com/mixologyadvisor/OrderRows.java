package com.mixologyadvisor;

import java.util.regex.Pattern;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;

/** Apply reversible styling to the existing lab rows without moving any widgets. */
final class OrderRows
{
    private static final int GREY = 0x777777;
    private static final int FADED = 158;
    private static final Pattern COLOUR_TAG = Pattern.compile("</?col(?:=[0-9a-f]+)?>", Pattern.CASE_INSENSITIVE);
    private final Shade[] shades = new Shade[3];
    private final Widget[] parts = new Widget[7];

    // The game creates the title and three icon/text pairs in server slot order.
    // Sorting helpers change Y positions, so never sort the pairs by screen coordinates.
    void update(Widget content, int skip)
    {
        Widget[] children = skip == 0 || content == null ? null : content.getChildren();
        int count = 0;
        if (children != null)
        {
            for (Widget child : children)
            {
                if (child == null || (child.getType() != WidgetType.TEXT && child.getType() != WidgetType.GRAPHIC))
                    continue;
                parts[count++] = child;
                if (count == parts.length)
                    break;
            }
        }
        if (count != parts.length || parts[0].getType() != WidgetType.TEXT)
        {
            clear();
            return;
        }
        for (int i = 0; i < 3; ++i)
        {
            if (parts[1 + 2 * i].getType() != WidgetType.GRAPHIC || parts[2 + 2 * i].getType() != WidgetType.TEXT)
            {
                clear();
                return;
            }
        }
        for (int i = 0; i < 3; ++i)
        {
            Widget icon = parts[1 + 2 * i];
            Widget label = parts[2 + 2 * i];
            boolean dim = (skip & (1 << i)) != 0;
            if (shades[i] != null && (!dim || !shades[i].matches(icon, label)))
                restore(i);
            if (dim && shades[i] == null)
                shades[i] = new Shade(icon, label);
        }
    }

    void clear()
    {
        for (int i = 0; i < shades.length; ++i)
            restore(i);
        java.util.Arrays.fill(parts, null);
    }

    private void restore(int i)
    {
        if (shades[i] != null)
        {
            shades[i].restore();
            shades[i] = null;
        }
    }

    private static final class Shade
    {
        private final Widget icon, label;
        private final String original, muted;
        private final int colour, opacity, appliedOpacity;

        Shade(Widget icon, Widget label)
        {
            this.icon = icon;
            this.label = label;
            original = label.getText();
            // Remove only inline colour overrides. Preserve recipe letters, strike-throughs and icons.
            muted = COLOUR_TAG.matcher(original).replaceAll("");
            colour = label.getTextColor();
            opacity = icon.getOpacity();
            appliedOpacity = Math.max(opacity, FADED);
            if (!muted.equals(original))
                label.setText(muted);
            label.setTextColor(GREY);
            icon.setOpacity(appliedOpacity);
        }

        boolean matches(Widget currentIcon, Widget currentLabel)
        {
            return currentIcon == icon && currentLabel == label && label.getTextColor() == GREY
                && icon.getOpacity() == appliedOpacity && muted.equals(label.getText());
        }

        void restore()
        {
            // Another plugin or the game may have rebuilt the order while it was dimmed.
            if (label.getTextColor() == GREY)
            {
                if (!muted.equals(original) && muted.equals(label.getText()))
                    label.setText(original);
                label.setTextColor(colour);
            }
            if (icon.getOpacity() == appliedOpacity)
                icon.setOpacity(opacity);
        }
    }
}
