package com.mixologyadvisor;

import java.util.function.BiFunction;
import static com.mixologyadvisor.Reward.*;

/** Read-only bridge to the optional Mastering Mixology profile settings. */
final class CompanionGoal
{
    private static final String GROUP = "masteringmixology";
    final Reward reward;
    final int quantity;
    final String prompt;

    private CompanionGoal(Reward reward, int quantity, String prompt)
    {
        this.reward = reward;
        this.quantity = quantity;
        this.prompt = prompt;
    }

    private static CompanionGoal unavailable(String prompt)
    {
        return new CompanionGoal(null, 0, prompt);
    }

    static CompanionGoal read(boolean active, BiFunction<String, String, String> get)
    {
        if (!active)
            return unavailable("Enable Mastering Mixology");
        String name = get.apply(GROUP, "selectedReward");
        if (name == null || name.equals("NONE"))
            return unavailable("Select a reward in Mastering Mixology");
        Reward reward;
        try
        {
            reward = Reward.valueOf(name);
        }
        catch (IllegalArgumentException ex)
        {
            return unavailable("Unsupported reward in Mastering Mixology");
        }
        if (reward == CUSTOM_TOTALS || reward == FULL_ALCHEMIST_OUTFIT)
            return unavailable("Unsupported reward in Mastering Mixology");

        int quantity = 1;
        if (reward == ALDARIUM || reward == APPRENTICE_POTION_PACK ||
            reward == ADEPT_POTION_PACK || reward == EXPERT_POTION_PACK)
        {
            String raw = get.apply(GROUP, "rewardQuantity");
            try
            {
                quantity = raw == null ? 1 : Integer.parseInt(raw);
            }
            catch (NumberFormatException ex)
            {
                quantity = 0;
            }
            if (quantity < 1)
                return unavailable("Check quantity in Mastering Mixology");
            // Keep each colour within the same limit as manual custom goals.
            int max = 100000 / Math.max(reward.value[0], Math.max(reward.value[1], reward.value[2]));
            if (quantity > max)
                return unavailable("Set quantity to " + max + " or less in Mastering Mixology");
        }
        return new CompanionGoal(reward, quantity, null);
    }
}
