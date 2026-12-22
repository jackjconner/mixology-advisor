package com.mixologyadvisor;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup("mixologyadvisor")
public interface AdvisorConfig extends Config {
    enum Mode
    {
        ROUNDS,
        TIME,
        HERBS
    }

    @ConfigItem(position = 0, keyName = "mode", name = "Optimize for",
                description = "Time favors requested orders when a refresh saves 2 seconds or less overall. Rounds and Herbs minimize deliveries or additional herbs.")
    default Mode
    mode()
    {
        return Mode.ROUNDS;
    }

    @ConfigItem(position = 1, keyName = "reward", name = "Goal",
                description = "Choose a shop reward or set custom final resin balances")
    default Reward
    reward()
    {
        return Reward.REAGENT_POUCH;
    }

    @Range(max = 100000)
    @ConfigItem(position = 2, keyName = "mox", name = "Custom Mox",
                description = "Final Mox resin target for Custom totals")
    default int
    mox()
    {
        return 0;
    }

    @Range(max = 100000)
    @ConfigItem(position = 3, keyName = "aga", name = "Custom Aga",
                description = "Final Aga resin target for Custom totals")
    default int
    aga()
    {
        return 0;
    }

    @Range(max = 100000)
    @ConfigItem(position = 4, keyName = "lye", name = "Custom Lye",
                description = "Final Lye resin target for Custom totals")
    default int
    lye()
    {
        return 0;
    }

    @ConfigItem(position = 5, keyName = "sourceM", name = "Mox herb",
                description = "Herb you plan to refine for more Mox")
    default Mox
    sourceM()
    {
        return Mox.HARRALANDER;
    }
    @ConfigItem(position = 6, keyName = "sourceA", name = "Aga herb",
                description = "Herb you plan to refine for more Aga")
    default Aga
    sourceA()
    {
        return Aga.TORSTOL;
    }
    @ConfigItem(position = 7, keyName = "sourceL", name = "Lye herb",
                description = "Herb you plan to refine for more Lye")
    default Lye
    sourceL()
    {
        return Lye.SNAPDRAGON;
    }

    @Range(min = 1, max = 120)
    @ConfigItem(position = 8, keyName = "seconds", name = "Seconds per potion",
                description = "Average mixing and processing time")
    default int
    seconds()
    {
        return 16;
    }
    @Range(max = 120)
    @ConfigItem(position = 9, keyName = "delivery", name = "Seconds per delivery",
                description = "Additional time per board")
    default int
    delivery()
    {
        return 5;
    }
    @Range(min = 1, max = 60)
    @ConfigItem(position = 10, keyName = "interval", name = "Digweed minutes",
                description = "Estimated average time between spawns during active play")
    default int
    interval()
    {
        return 7;
    }
    @Range(max = 100)
    @ConfigItem(position = 11, keyName = "catchRate", name = "Digweed catch %",
                description = "Fraction of future spawns you expect to pick up")
    default int
    catchRate()
    {
        return 100;
    }

    @ConfigItem(position = 12, keyName = "details", name = "Balances on hover",
                description = "Hover over the time estimate for balances, forecast and batch rewards")
    default boolean
    details()
    {
        return true;
    }

    @ConfigItem(position = 13, keyName = "debug", name = "Optimizer debug",
                description = "Show resin gains and estimated differences between deliveries in your local game chat")
    default boolean debug()
    {
        return false;
    }
}
