package com.mixologyadvisor;

import static net.runelite.api.gameval.ItemID.MM_LAB_SPECIAL_HERB;

/** Digweed does not change the item ID. Match an observed use to inventory
 * consumption, then follow counts through the machine and back into the bag.
 * Identical copies are assigned enhanced-first. Never infer a use from advice. */
final class Enhancements
{
    private int pending = -1, ticks;
    private boolean finished;

    void clear()
    {
        pending = -1;
    }

    void used(int source, int target)
    {
        if (source != MM_LAB_SPECIAL_HERB && target != MM_LAB_SPECIAL_HERB)
            return;
        clear();
        int item = source == MM_LAB_SPECIAL_HERB ? target : source;
        for (int id = 0; id < Live.BASES.length; id++)
            if (item == Live.BASES[id] || item == Live.FINISHED[id])
            {
                pending = id;
                finished = item == Live.FINISHED[id];
                ticks = 4;
                return;
            }
    }

    void update(Live prev, Live now)
    {
        if (prev == null || now.inventoryMissing || prev.inventoryMissing)
        {
            clear();
            return;
        }
        boolean spent = prev.held && !now.held;
        for (int id = 0; id < Live.BASES.length; id++)
        {
            int base = prev.boostedBases[id], done = prev.boostedFinished[id];
            if (spent && id == pending)
            {
                if (finished && Math.max(prev.finished[id], now.finished[id]) > done)
                    done++;
                if (!finished && Math.max(prev.bases[id], now.bases[id]) > base)
                    base++;
            }
            int made = Math.max(0, now.finished[id] - prev.finished[id]);
            int removed = Math.max(0, prev.finished[id] - now.finished[id]);
            int moved = Math.min(base, Math.min(made, Math.max(0, prev.unfinished(id) - now.unfinished(id))));
            now.boostedBases[id] = Math.min(now.unfinished(id), base - moved);
            now.boostedFinished[id] = Math.min(now.finished[id], Math.max(0, done - removed) + moved);
        }
        if (spent || (pending >= 0 && --ticks <= 0))
            clear();
    }
}
