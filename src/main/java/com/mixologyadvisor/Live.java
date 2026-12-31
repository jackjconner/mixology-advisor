package com.mixologyadvisor;

import java.util.Arrays;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ItemContainer;
import net.runelite.api.Skill;
import net.runelite.api.widgets.Widget;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import static net.runelite.api.gameval.VarbitID.*;
import static net.runelite.api.gameval.VarPlayerID.*;
import static net.runelite.api.gameval.ItemID.*;

// Index order for every balance is Mox, Aga, Lye. The IDs for finished potions
// do not follow the order varbit enum, especially AAM/ALA and MLL/ALL.
final class Live
{
    static final int[] RECIPES = {-1, 0, 3, 4, 1, 5, 6, 2, 7, 8, 9};
    static final int[] TYPES = {MM_LAB_ORDER_1_TYPE, MM_LAB_ORDER_2_TYPE, MM_LAB_ORDER_3_TYPE};
    static final int[] MODIFIERS = {MM_LAB_ORDER_1_MODIFIER, MM_LAB_ORDER_2_MODIFIER,
                                    MM_LAB_ORDER_3_MODIFIER};
    static final int[] MACHINES = {MM_LAB_AGITATOR_POTION, MM_LAB_RETORT_POTION, MM_LAB_ALEMBIC_POTION};
    static final int[] PLANTS = {MM_HERB_READY_1, MM_HERB_READY_2, MM_HERB_READY_3, MM_HERB_READY_4};
    static final int[] BASES = {MM_POTION_MMM_UNFINISHED, MM_POTION_AAA_UNFINISHED, MM_POTION_LLL_UNFINISHED,
                                MM_POTION_MMA_UNFINISHED, MM_POTION_MML_UNFINISHED, MM_POTION_AAM_UNFINISHED,
                                MM_POTION_AAL_UNFINISHED, MM_POTION_LLM_UNFINISHED, MM_POTION_LLA_UNFINISHED,
                                MM_POTION_MAL_UNFINISHED};
    static final int[] FINISHED = {MM_POTION_MMM_FINISHED, MM_POTION_AAA_FINISHED, MM_POTION_LLL_FINISHED,
                                   MM_POTION_MMA_FINISHED, MM_POTION_MML_FINISHED, MM_POTION_AAM_FINISHED,
                                   MM_POTION_AAL_FINISHED, MM_POTION_LLM_FINISHED, MM_POTION_LLA_FINISHED,
                                   MM_POTION_MAL_FINISHED};
    static final String[] STATIONS = {"Agitator", "Retort", "Alembic"};
    static final String[] CORNERS = {"NE", "SE", "SW", "NW"};
    static final int[] HOPPER = {MM_AVAILABLE_MOX, MM_AVAILABLE_AGA, MM_AVAILABLE_LYE};
    static final int[] RESIN = {MIXOLOGY_MOX_POINTS, MIXOLOGY_AGA_POINTS, MIXOLOGY_LYE_POINTS};
    static final int[] PASTE = {MM_MOX_PASTE, MM_AGA_PASTE, MM_LYE_PASTE};
    final int[] board = new int[3], station = new int[3], points = new int[3], hopper = new int[3],
                stock = new int[3];
    final int[] bases = new int[10], finished = new int[10], processing = {-1, -1, -1};
    final int[] boostedBases = new int[10], boostedFinished = new int[10];
    CompanionGoal companion;
    boolean room = true;
    int level, spawn = -1;
    boolean held, inventoryMissing;

    static int recipe(int raw)
    {
        return raw > 0 && raw < RECIPES.length ? RECIPES[raw] : -1;
    }

    static Live read(Client client)
    {
        if (client.getGameState() != GameState.LOGGED_IN)
            return null;
        Widget hud = client.getWidget(InterfaceID.MM_OVERLAY, 0);
        if (hud == null || hud.isSelfHidden())
            return null;
        Live s = new Live();
        s.level = Math.min(99, client.getBoostedSkillLevel(Skill.HERBLORE));
        if (s.level < 60)
            return null;
        for (int j = 0; j < 3; j++)
        {
            s.board[j] = recipe(client.getVarbitValue(TYPES[j]));
            s.station[j] = client.getVarbitValue(MODIFIERS[j]) - 1;
            if (s.board[j] < 0 || s.station[j] < 0 || s.station[j] >= 3)
                return null;
            s.points[j] = client.getVarpValue(RESIN[j]);
            s.hopper[j] = client.getVarbitValue(HOPPER[j]);
            s.stock[j] = s.hopper[j];
            s.processing[j] = recipe(client.getVarbitValue(MACHINES[j]));
        }
        for (int j = 0; j < 4; j++)
            if (client.getVarbitValue(PLANTS[j]) == 1)
                s.spawn = j;
        // An empty inventory can have no container until the first item arrives.
        // The order board, resin and hopper are already usable on their own.
        ItemContainer bag = client.getItemContainer(InventoryID.INV);
        s.inventoryMissing = bag == null;
        if (bag == null)
            return s;
        for (int j = 0; j < 3; j++)
            s.stock[j] += bag.count(PASTE[j]);
        s.room = bag.count() < 28;
        s.held = bag.contains(MM_LAB_SPECIAL_HERB);
        for (int i = 0; i < 10; i++)
        {
            s.bases[i] = bag.count(BASES[i]);
            s.finished[i] = bag.count(FINISHED[i]);
        }
        return s;
    }
    boolean sameBoard(Live b)
    {
        return b != null && level == b.level && Arrays.equals(board, b.board) &&
            Arrays.equals(station, b.station) && Arrays.equals(points, b.points);
    }
    int[] remaining(Planner.Settings settings)
    {
        int[] target = settings.target(), need = new int[3];
        for (int j = 0; j < 3; j++)
            need[j] = Math.max(0, target[j] - points[j]);
        return need;
    }
    // Prefer stations actually observed finishing, then match unassigned copies in
    // board order if the plugin was enabled in the middle of a delivery.
    int match(int[] counts, int prefer, int exclude)
    {
        int[] left = counts.clone();
        int mask = 0;
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < 3; i++)
            {
                int bit = 1 << i;
                if ((bit & (mask | exclude)) != 0 || pass == 0 && (prefer & bit) == 0)
                    continue;
                if (left[board[i]] > 0)
                {
                    mask |= bit;
                    left[board[i]]--;
                }
            }
        return mask;
    }
    int done(Live previous, int known)
    {
        int prefer = known;
        if (sameBoard(previous))
            for (int j = 0; j < 3; j++)
            {
                int id = previous.processing[j];
                if (id < 0 || processing[j] == id || finished[id] <= previous.finished[id])
                    continue;
                for (int i = 0; i < 3; i++)
                    if (board[i] == id && station[i] == j && (prefer & 1 << i) == 0)
                    {
                        prefer |= 1 << i;
                        break;
                    }
            }
        return match(finished, prefer, 0);
    }
    int unfinished(int id)
    {
        int count = bases[id];
        for (int machine : processing)
            if (machine == id)
                count++;
        return count;
    }
    int plainMal()
    {
        return Math.max(0, bases[Data.MAL] - boostedBases[Data.MAL]);
    }
    int mixed(int done, int preferred)
    {
        int[] counts = bases.clone();
        for (int machine : processing)
            if (machine >= 0)
                counts[machine]++;
        return match(counts, preferred, done);
    }
    Planner.Input input(Planner.Settings settings, int done, int mixed)
    {
        Planner.Input input = new Planner.Input(settings, level, remaining(settings), stock, board, held, mixed, done,
            boostedBases, match(boostedFinished, done, 7 & ~done), plainMal(), room);
        System.arraycopy(station, 0, input.stations, 0, 3);
        return input;
    }
}
