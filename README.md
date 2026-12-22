# Mixology Advisor

Mixology Advisor recommends which Mastering Mixology orders to deliver for a specific shop reward or set of resin balances. It reads the current board, processing stations, boosted Herblore level, resin, hopper paste, inventory and digweed from RuneLite.

## Using the overlay

Choose a goal and an objective in the plugin settings. The defaults are Reagent pouch and Rounds. For custom goals, enter the **final balances** you want to reach. Your existing resin counts toward them.

| Objective | What the planner minimizes |
| --- | --- |
| Rounds | Deliveries, with one round per board refresh |
| Time | Active mixing, processing and delivery time |
| Herbs | Whole additional herbs after using available paste |

For the current board, Time mode prefers the fastest requested delivery when an off-order refresh would save at most two seconds on the estimated time to the goal. A larger saving still warrants a refresh.

In the lab, follow the existing Potion Orders list. Orders to skip turn grey, including their station icon and any recipe letters. The remaining orders stay in their original colours. If all three are grey, follow the off-order refresh hint beside the timer.

A small time estimate appears beneath the paste counters. Hover over the estimate to see the goal, balances, projected batch rewards, rounds and herbs. Turn off **Balances on hover** to hide the tooltip.

A second or third potion can increase the reward for the entire delivery even if its own resin is surplus. For example, a single LLL gives 20 Lye. Pairing it with MMM gives 24 Lye, and adding AAA gives 28. With 24 Lye left to earn, a pair can finish in one delivery.

**Load hopper** means you have the extra paste in inventory. **More paste needed** means your hopper and inventory together fall short. Banked paste is excluded. In Herbs mode, choose the herb you plan to refine for each colour. Rounds and Time assume you can replenish paste as needed.

When digweed blooms, the overlay reports its corner. After it is picked up, the recommendation may use it on one order or save it for another board.

## Optimizer debug

Turn on **Optimizer debug** to see a short local game chat report for each new plan. Turning it on mid-board shows the current decision. It is off by default. The plugin sends no public chat messages.

Look for **MAKE** or **REFRESH** to find the recommendation. M, A and L label the resin you earn from the delivery, including any batch bonus. An asterisk marks the potion to enhance with digweed.

```text
Mixology TIME - Need 3200 Mox, 700 Aga, 4700 Lye
MAKE MLL (21s now) - +10M +20L
MMM+MLL (37s now) - finish 3.24s later - +36M +24L
MMM+MMM+MLL (53s now) - finish 3.94s later - +70M +28L
Refresh with AAA (21s now) - finish 18.45s later - +10A
```

In this example, adding MMM takes 16 extra seconds now. The extra resin saves some time on future boards, so the estimated delay in reaching the goal is only 3.24 seconds. Each alternative compares directly with the recommendation. The finish estimate already includes the current delivery.

**Requested order within 2s** explains why the advisor sometimes picks an order even when a refresh would finish slightly sooner. Rounds and Herbs show the estimated difference in deliveries or additional herbs to reach the goal. Differences are averages, so they can be fractional.

The report prioritizes different batch sizes and shows up to three alternatives that the optimizer actually scored. Each comparison uses matching random draws. Close calls get more trials. Orders ruled out before simulation have no score, and the overlay's median forecast can differ from the mean used for ranking.

## How estimates work

The planner compares subsets of the live orders, digweed assignments and off-order refreshes. It simulates future boards with level-dependent recipe availability, weighted draws and an estimated spawn rate. Different choices are evaluated with the same random draws. Forecasts run on a background executor. Displayed figures are medians and can vary from actual results. The strategy is an estimate, with no guarantee of a global optimum.

Defaults assume 16 seconds per potion, 5 seconds per delivery, and one digweed spawn every 7 minutes on average during play with 100% collection. Adjust these to your pace. Forecasts hold your level constant, omit banking and refining time, and include the current delivery. The client supplies actual balances after each delivery.

Already enhanced potions cannot be identified reliably from inventory alone. If digweed leaves inventory, the forecast assumes you applied it as advised. Identical finished potions may be assigned in board order if their processing was not observed.

## Development

Use JDK 11 and Gradle 8.10. Run `gradle clean build` to compile and run the simulated client checks. The plugin uses the standard RuneLite Plugin Hub build and has no additional runtime dependencies. It displays advice only. It does not perform actions or transmit game data.

Game mechanics are documented on the [OSRS Wiki](https://oldschool.runescape.wiki/w/Mastering_Mixology). The [Mastering Mixology plugin](https://github.com/hex-agon/mastering-mixology) was a reference for interpreting the RuneLite order and station identifiers.

Run `gradle run` from the project directory to start a developer client with the plugin and assertions enabled. Use the [Jagex Accounts sidebar](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts) to log in. Verify that the lab overlay tracks your orders, updates after delivery, and clears on exit. Try switching objectives during a forecast and turning the plugin off and back on.
