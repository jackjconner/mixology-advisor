# Mixology Advisor

Mixology Advisor recommends which Mastering Mixology orders to deliver for a specific shop reward or set of resin balances. It reads the current board, processing stations, boosted Herblore level, resin, hopper paste, inventory and digweed from RuneLite.

## Using the overlay

Choose a goal and an objective in the plugin settings. The defaults are Reagent pouch and Rounds. For custom goals, enter the **final balances** you want to reach. Your existing resin counts toward them.

| Objective | What the planner minimizes |
| --- | --- |
| Rounds | Deliveries, with one round per board refresh |
| Time | Active mixing, processing and delivery time |
| Herbs | Whole additional herbs after using available paste |

The overlay appears in the lab. Match each recipe and station to its row, especially if another plugin sorts the board. **Make** means to mix the base. **Process** means a matching base is in your inventory. **Done** marks a finished potion. **Skip** leaves that order out of the recommended delivery. A refresh recommendation calls for one off-order potion.

The overlay shows the projected batch bonus and resin gain. A second or third potion can increase the reward for the entire delivery even if its own resin is surplus. For example, a single LLL gives 20 Lye. Pairing it with MMM gives 24 Lye, and adding AAA gives 28. With 24 Lye left to earn, a pair can finish in one delivery.

**Load** shows paste you can transfer from inventory into the hopper. **Short** shows how much more paste you need beyond inventory and hopper stock. Banked paste is excluded. In Herbs mode, choose the herb you plan to refine for each colour. Rounds and Time assume you can replenish paste as needed.

When digweed blooms, the overlay reports its corner. After it is picked up, the recommendation may use it on one order or save it for another board.

## How estimates work

The planner compares subsets of the live orders, digweed assignments and off-order refreshes. It simulates future boards with level-dependent recipe availability, weighted draws and an estimated spawn rate. Different choices are evaluated with the same random draws. Forecasts run on a background executor. Displayed figures are medians and can vary from actual results. The strategy is an estimate, with no guarantee of a global optimum.

Defaults assume 16 seconds per potion, 5 seconds per delivery, and one digweed spawn every 7 minutes on average during play with 100% collection. Adjust these to your pace. Forecasts hold your level constant, omit banking and refining time, and include the current delivery. The client supplies actual balances after each delivery.

Already enhanced potions cannot be identified reliably from inventory alone. If digweed leaves inventory, the forecast assumes you applied it as advised. Identical finished potions may be assigned in board order if their processing was not observed.

## Development

Use JDK 11 and Gradle 8.10. Run `gradle clean build` to compile and run the simulated client checks. The plugin uses the standard RuneLite Plugin Hub build and has no additional runtime dependencies. It displays advice only. It does not perform actions or transmit game data.

Game mechanics are documented on the [OSRS Wiki](https://oldschool.runescape.wiki/w/Mastering_Mixology). The [Mastering Mixology plugin](https://github.com/hex-agon/mastering-mixology) was a reference for interpreting the RuneLite order and station identifiers.
