# Working on Mixology Advisor

## Development

Use JDK 11 and Gradle 8.10. Run `gradle clean build` to compile and run the simulated client checks. The plugin uses the standard RuneLite Plugin Hub build and has no additional runtime dependencies. It displays advice only. It does not perform actions or transmit game data.

Game mechanics are documented on the [OSRS Wiki](https://oldschool.runescape.wiki/w/Mastering_Mixology). The [Mastering Mixology plugin](https://github.com/hex-agon/mastering-mixology) was a reference for interpreting the RuneLite order and station identifiers.

Run `gradle run` from the project directory to start a developer client with the plugin and assertions enabled. Use the [Jagex Accounts sidebar](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts) to log in. Verify that the lab overlay tracks your orders, updates after delivery, and clears on exit. Try switching objectives during a forecast and turning the plugin off and back on.

## Evaluating recommendations

Run `gradle test` for the regression suite. It checks the resin and paste arithmetic for all 1,000 ordered boards and 19,000 requested deliveries with and without digweed. A separate calculation solves 136 single-resin endgames at level 60 using exact board probabilities, two delivery speeds and no future digweed. It checks the expected cost of the chosen first action, allowing equivalent choices.

For example, with MMM, AAA and LLL, earning the last 28 Lye in one round takes 53 seconds at default pace. Time mode can deliver LLL and then earn at least 10 Lye on any next board in 42 seconds total.

Run `gradle evaluate` for a longer benchmark. It tests seven scenarios in each mode. Every possible first delivery, including options the planner pruned, gets the same 1,024 new random seeds. The gap is the chosen mean minus the lowest mean in seconds or whole herbs. Zero includes ties. Small gaps can occur from sampling or the requested-order preference. This checks the first decision using the same future strategy and spawn model. It cannot establish global optimality or validate spawn rates in game.

See the [strategy benchmark](BENCHMARK.md) for paired comparisons with all five Mastering Mixology Strategy tables.

### Digweed comparison

Run `gradle evaluateDigweed` for 20,000 paired trials per scenario. The benchmark starts with one digweed and an MML, ALA, MLL board at level 90. It fixes the recommended batch and compares using this digweed on MLL with [the wiki strategy of pre-mixing MAL](https://oldschool.runescape.wiki/w/Mastering_Mixology/Strategies#Digweed). Both strategies put subsequent pickups into unfinished MALs. Two other runs hold every loose digweed for MAL or use the advisor's usual forecast. Positive savings mean the named alternative beat pre-mixing. W/T/L counts wins, ties and losses. The interval measures simulation sampling error only.

The same random draws determine future boards and spawn opportunities. Each enhanced base boosts one delivered MAL. Pre-mixing permits further pickups. The model charges mixing time when a base is prepared, even for leftovers, and credits that time when it is delivered. Inventory management and banking time are excluded. It uses the same trained policy for later orders in each comparison and does not rerun the entire planner on every board. This comparison measures active seconds in Time mode.
