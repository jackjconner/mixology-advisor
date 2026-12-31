package com.mixologyadvisor;

import java.util.Collections;
import java.util.Set;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.Range;
import net.runelite.client.config.ConfigSection;

@ConfigGroup("mixologyadvisor")
public interface AdvisorConfig extends Config {
    enum Mode
    {
        TIME,
        HERBS
    }

    enum Estimate
    {
        TIME,
        OBJECTIVE,
        TIME_AND_ROUNDS
    }

    @ConfigSection(name = "Custom resin targets", position = 4, closedByDefault = true,
        description = "Select Custom totals to include these balances on top of your selected rewards.")
    String CUSTOM = "custom";

    @ConfigSection(name = "Herbs for refills", position = 7, closedByDefault = true,
        description = "Choose the herbs to refine when your paste runs out. These affect Herbs mode and herb estimates.")
    String REFILLS = "refills";

    @ConfigSection(name = "Pace and digweed", position = 11, closedByDefault = true,
        description = "Match the simulation to your timing and how often you collect digweed.")
    String PACE = "pace";

    @ConfigSection(name = "Display and debug", position = 17, closedByDefault = true,
        description = "Change the overlay and see a local comparison of deliveries.")
    String DISPLAY = "display";

    @ConfigItem(position = 0, keyName = "mode", name = "Optimize for",
                description = "Minimize active time or extra herbs. Time favors orders within 2 seconds of a refresh.")
    default Mode
    mode()
    {
        return Mode.TIME;
    }

    @ConfigItem(position = 1, keyName = "followReward", name = "Follow Mastering Mixology",
                description = "Use its Selected Reward and quantity instead of Manual goal. Additional goals still count.")
    default boolean followReward()
    {
        return false;
    }

    @ConfigItem(position = 2, keyName = "reward", name = "Manual goal",
                description = "Used when Follow Mastering Mixology is off. Choose a reward or custom resin balances.")
    default Reward
    reward()
    {
        return Reward.REAGENT_POUCH;
    }

    @ConfigItem(position = 3, keyName = "additionalGoals", name = "Additional goals",
                description = "Add these costs to the linked or manual goal. Duplicates count once. Remove rewards after buying them.")
    default Set<Reward> additionalGoals()
    {
        return Collections.emptySet();
    }

    @ConfigItem(position = 18, section = DISPLAY, keyName = "estimate", name = "Show estimate",
                description = "Objective shows the selected goal metric. Changing this display does not change the strategy.")
    default Estimate estimate()
    {
        return Estimate.OBJECTIVE;
    }

    @Range(max = 100000)
    @ConfigItem(position = 5, section = CUSTOM, keyName = "mox", name = "Mox target",
                description = "Final Mox resin target for Custom totals")
    default int
    mox()
    {
        return 0;
    }

    @Range(max = 100000)
    @ConfigItem(position = 6, section = CUSTOM, keyName = "aga", name = "Aga target",
                description = "Final Aga resin target for Custom totals")
    default int
    aga()
    {
        return 0;
    }

    @Range(max = 100000)
    @ConfigItem(position = 7, section = CUSTOM, keyName = "lye", name = "Lye target",
                description = "Final Lye resin target for Custom totals")
    default int
    lye()
    {
        return 0;
    }

    @ConfigItem(position = 9, section = REFILLS, keyName = "sourceM", name = "Mox herb",
                description = "Herb you plan to refine for more Mox")
    default Mox
    sourceM()
    {
        return Mox.HARRALANDER;
    }
    @ConfigItem(position = 10, section = REFILLS, keyName = "sourceA", name = "Aga herb",
                description = "Herb you plan to refine for more Aga")
    default Aga
    sourceA()
    {
        return Aga.TORSTOL;
    }
    @ConfigItem(position = 11, section = REFILLS, keyName = "sourceL", name = "Lye herb",
                description = "Herb you plan to refine for more Lye")
    default Lye
    sourceL()
    {
        return Lye.SNAPDRAGON;
    }

    @ConfigItem(position = 12, section = PACE, keyName = "autoPace", name = "Learn station times",
                description = "Start with fast tick estimates, then learn from six clean deliveries. Turn off for manual timing.")
    default boolean autoPace()
    {
        return true;
    }

    @Range(min = 1, max = 120)
    @ConfigItem(position = 13, section = PACE, keyName = "seconds", name = "Seconds per potion",
                description = "Average mixing and processing time")
    default int
    seconds()
    {
        return 16;
    }
    @Range(max = 120)
    @ConfigItem(position = 14, section = PACE, keyName = "mixSeconds", name = "Seconds to mix base",
                description = "Part of potion time spent on the unfinished base. Pre-mixing pays this portion early.")
    default int mixSeconds()
    {
        return 5;
    }

    @Range(max = 120)
    @ConfigItem(position = 15, section = PACE, keyName = "delivery", name = "Seconds per delivery",
                description = "Additional time per board")
    default int
    delivery()
    {
        return 5;
    }
    @Range(min = 1, max = 60)
    @ConfigItem(position = 16, section = PACE, keyName = "interval", name = "Minutes per spawn",
                description = "Estimated average time between spawns during active play")
    default int
    interval()
    {
        return 7;
    }
    @Range(max = 100)
    @ConfigItem(position = 17, section = PACE, keyName = "catchRate", name = "Digweed pickup %",
                description = "Set to 0 to ignore future spawns. Held digweed still counts.")
    default int
    catchRate()
    {
        return 100;
    }

    @ConfigItem(position = 19, section = DISPLAY, keyName = "details", name = "Details on hover",
                description = "Hover over the estimate for the recommended batch, remaining resin and alternatives")
    default boolean
    details()
    {
        return true;
    }

    @ConfigItem(position = 20, section = DISPLAY, keyName = "debug", name = "Optimizer debug",
                description = "Explain the recommended delivery and the closest alternative in local chat")
    default boolean debug()
    {
        return false;
    }

    @ConfigItem(position = 21, section = DISPLAY, keyName = "debugOptions", name = "List alternatives",
                description = "Append up to three detailed comparisons when Optimizer debug is on")
    default boolean debugOptions()
    {
        return false;
    }

    @ConfigItem(position = 22, section = DISPLAY, keyName = "feedbackKey", name = "Feedback shortcut",
                description = "Optional shortcut to review a recommendation report or send general feedback")
    default Keybind feedbackKey()
    {
        return Keybind.NOT_SET;
    }
}
