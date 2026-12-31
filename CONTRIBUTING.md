# Working on Mixology Advisor

## Development

Use JDK 11 and Gradle 8.10. Run `gradle clean build` to compile and run the simulated client checks. The plugin uses the standard RuneLite Plugin Hub build and has no additional runtime dependencies. It gives advice locally and never performs game actions. The optional feedback shortcut opens a preview before the browser draft. The player decides whether to submit it.

Game mechanics are documented on the [OSRS Wiki](https://oldschool.runescape.wiki/w/Mastering_Mixology). The [Mastering Mixology plugin](https://github.com/hex-agon/mastering-mixology) was a reference for interpreting the RuneLite order and station identifiers.

Run `gradle run` from the project directory to start a developer client with the plugin and assertions enabled. Use the [Jagex Accounts sidebar](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts) to log in. Verify that the lab overlay tracks your orders, updates after delivery, and clears on exit. Try switching objectives during a forecast and turning the plugin off and back on.

## Replaying a reported board

1. Copy only the single `MA1|...` line from **View replay data** or the private report’s replay field into `build/recommendation.txt`. Create the build directory if needed. Keep the message and original report private.
2. Run `gradle replayRecommendation` before cleaning the build directory. Compare the reported choice and resin with the current planner’s output. A difference alone does not establish a bug. Check the goal, bonus, saved potions and the cost of the extra work. For close calls, compare alternatives on the same future boards.
3. Once you can justify the expected result independently, minimize the case and remove any identifying details. Add one row to [recommendations.txt](src/test/resources/recommendations.txt) with the **expected action**, **expected Mox,Aga,Lye gain** and **sanitized MA1 line**, separated by spaces. Add a comment explaining why the expected result wins. Use a dedicated test for equivalent choices.
4. Run `gradle test`. For a fix, check that the new case fails on the old planner and passes with the fix. Never commit a player's message or treat the reported decision as the expected answer.

The action fields are `orderMask,refreshRecipe,digweedSlot,premix,enhancedMask,needsBase`. The three order bits are 1, 2 and 4 from top to bottom. Recipe and slot indices start at 0, with -1 for none. Flags use 0 or 1. For example, `4,-1,-1,0,0,0 0,0,20` selects the third order alone for 20 Lye.

## Evaluating recommendations

Run `gradle test` for the regression suite. It checks the resin and paste arithmetic for all 1,000 ordered boards and 19,000 requested deliveries with and without digweed. A separate calculation solves 136 single-resin endgames at level 60 using exact board probabilities, two delivery speeds and no future digweed. It checks the expected cost of the chosen first action, allowing equivalent choices.

For example, with MMM, AAA and LLL, earning the last 28 Lye in one round takes 53 seconds at default pace. Time mode can deliver LLL and then earn at least 10 Lye on any next board in 42 seconds total.

### Integration benchmarks

`gradle check` and `gradle test` include [IntegrationBenchmarkTest](src/test/java/com/mixologyadvisor/IntegrationBenchmarkTest.java). Run just this suite with `gradle test --tests '*IntegrationBenchmarkTest' --info`. It follows a combined Potion storage and Reagent pouch goal through two deliveries on identical boards, checks that the estimate matches the selected objective and verifies that advice stops at completion.

Run `gradle evaluate` to print the benchmark without enforcing the thresholds. It tests the session's first recommendation at a fixed pace in seven scenarios per mode. Every possible first delivery, including options the planner pruned, gets the same 1,024 new random seeds. The gap is the chosen mean minus the lowest mean in seconds or whole herbs. Zero includes ties. Small gaps can occur from sampling or the requested-order preference. This checks the first decision using the same future strategy and spawn model. It cannot establish global optimality or validate spawn rates in game.

The integration test checks both the mean cost to finish and the gap against the best tested first delivery. It allows an increase of 2 seconds in Time or 0.05 herbs in Herbs over the recorded values. The baseline gap is zero except for duplicate orders in Herbs (0.148 herbs). Forecast compute times are diagnostic and vary by machine. If a change affects the model, compare both revisions on the same seeds and explain the player impact before updating any baseline in `ForecastEvaluation`.

See the [strategy benchmark](BENCHMARK.md) for paired comparisons with all five Mastering Mixology Strategy tables.

### Digweed comparison

Run `gradle evaluateDigweed` for 20,000 paired trials per scenario. The benchmark starts with one digweed and an MML, ALA, MLL board at level 90. It fixes the recommended batch and compares using this digweed on MLL with [the wiki strategy of pre-mixing MAL](https://oldschool.runescape.wiki/w/Mastering_Mixology/Strategies#Digweed). Both strategies put subsequent pickups into unfinished MALs. Two other runs hold every loose digweed for MAL or use the advisor's usual forecast. Positive savings mean the named alternative beat pre-mixing. W/T/L counts wins, ties and losses. The interval measures simulation sampling error only.

The same random draws determine future boards and spawn opportunities. Each enhanced base boosts one delivered MAL. Pre-mixing permits further pickups. The model charges mixing time when a base is prepared, even for leftovers, and credits that time when it is delivered. Inventory management and banking time are excluded. It uses the same trained policy for later orders in each comparison and does not rerun the entire planner on every board. This comparison measures active seconds in Time mode.
