# Comparing Mastering Mixology strategies

The test-only `benchmarkStrategies` task compares each of the five strategies in [Mastering Mixology Strategy](https://github.com/saladuit/Mastering_Mixology_Strategy/tree/f5bc535fe5209604d1eceb0d3458f3673e6e1cb2) and both local Advisor objectives. It reads the original CSV lookups, including their duplicate selections. It validates every unordered board and all 1,000 ordered permutations. It never runs third-party code or connects to a game client.

## Results from December 22, 2026

These historical results include the retired Rounds objective. New runs compare Time and Herbs and still report delivery counts for each strategy.

For the green log, **Advisor Herbs used the fewest potions**. It saved 193.7 potions (4.17%) against Optimised Point Distribution but took 560 more deliveries. **Advisor Time** saved 81.5 potions and 82.3 deliveries against that same table. That combination saved 28m 35s at the assumed pace. **Advisor Rounds** saved 7.0 deliveries against Full Orders, the strongest fixed rule for rounds.

These are averages across 100,000 matched green-log runs without digweed, using the forecast policy for Advisor. Every fixed strategy came within two potions of the mean listed in the [plugin README](https://github.com/saladuit/Mastering_Mixology_Strategy/blob/f5bc535fe5209604d1eceb0d3458f3673e6e1cb2/README.md). Herb counts depend on the selected inputs. The green-log numbers are estimates from the local development version.

| Strategy | Potions mixed | Active hours | Deliveries | Herbs |
| --- | ---: | ---: | ---: | ---: |
| Full orders | 5,289.4 | 25.96 | 1,763.1 | 5,170.2 |
| Reduce triples | 5,060.6 | 25.78 | 2,367.1 | 4,962.9 |
| Reduce double Aga | 4,851.3 | 25.03 | 2,500.4 | 4,827.1 |
| Full order if Lye 4+ | 4,676.6 | 23.60 | 2,023.5 | 4,522.7 |
| Optimised point distribution | 4,648.7 | 23.36 | 1,944.4 | 4,568.8 |
| Advisor Time | 4,567.3 | **22.89** | 1,862.1 | 4,472.6 |
| Advisor Rounds | 5,211.2 | 25.60 | **1,756.2** | 5,080.3 |
| Advisor Herbs | **4,455.1** | 23.28 | 2,504.3 | **4,362.8** |

### How much time does goal tracking save?

Each comparison uses the fastest fixed strategy by mean completion time for that scenario. A win means Advisor Time finished sooner on the same trial. Times are rounded to the nearest second.

| Goal | Calculation | Best fixed strategy | Fixed | Advisor Time | Mean saved | Wins / paired runs |
| --- | --- | --- | ---: | ---: | ---: | ---: |
| Pouch, digweed on | Forecast | Optimised point distribution | 4h 47m 08s | 4h 38m 26s | 8m 42s | 18,544 / 20,000 |
| 1,200 Mox and 1,700 Lye | Full | Full order if Lye 4+ | 31m 26s | 27m 34s | 3m 52s | 48 / 48 |
| Last 160 Lye | Full | Full order if Lye 4+ | 3m 31s | 2m 36s | 55s | 1,972 / 2,048 |

On the same 48 mixed-resin trials, the forecast policy averaged 1,665.4 seconds versus 1,654.1 with full decisions. For the last 160 Lye, those means were 157.0 and 156.2 seconds. Both checks support the direction of the effect on these boards. The full green log and pouch remain untested with a fresh live decision on every board. The 48-run result is a small sample.

## Reproduce

Use the project root, JDK and Gradle setup described in [Development](CONTRIBUTING.md#development). The strategy files live in the ignored build directory and must be fetched again after a clean build. This command uses the [Plugin Hub revision](https://github.com/runelite/plugin-hub/blob/master/plugins/mastering-mixology-strategy) checked for this comparison.

```sh
revision=f5bc535fe5209604d1eceb0d3458f3673e6e1cb2
mkdir -p build/strategies
for file in 1_complete_full_orders.csv 2_skip_triples_unless_MAL.csv 3_skip_double_aga_for_less_aga_points.csv 4_full_order_if_lye_4plus.csv 4.1_full_order_if_lye_4plus.csv
do
    curl --fail --silent --show-error --location "https://raw.githubusercontent.com/saladuit/Mastering_Mixology_Strategy/$revision/src/main/resources/strategies/$file" --output "build/strategies/$file" || exit 1
done
gradle test benchmarkStrategies
```

For a short run use `gradle benchmarkStrategies -Ptrials='pouch=1000 live=32'`. Each run replaces that scenario's summary and paired differences in `build/strategy-benchmark/`. The project never packages the input tables in the plugin.

## Scenarios

| Key | Resin still needed (Mox / Aga / Lye) | Digweed | Advisor calculation | Paired trials |
| --- | --- | --- | --- | ---: |
| green | 61,050 / 52,550 / 70,500 | Off | Forecast | 100,000 |
| plain | 13,800 / 11,200 / 15,100 | Off | Forecast | 20,000 |
| pouch | 13,800 / 11,200 / 15,100 | On | Forecast | 20,000 |
| late | 1,200 / 0 / 1,700 | On | Forecast | 20,000 |
| replan | 1,200 / 0 / 1,700 | On | Full | 48 |
| check | 0 / 0 / 160 | On | Forecast | 2,048 |
| live | 0 / 0 / 160 | On | Full | 2,048 |

The green-log target, draw weights and no-digweed setup follow the [other author's simulator](https://github.com/saladuit/Mastering_Mixology_Simulator). The other scenarios use the same order probabilities. A trial ends on the first delivery meeting every target. Each strategy delivers its full selection even on the last board.

**Forecast** runs the local planner's actual future-board policy. Each objective trains once per scenario on a separate seeded opening board. The policy reacts to deficits, digweed and stored bases after each delivery. It omits the extra simulation that compares first moves on every live board, including the live two-second preference for requested orders. Use these results to compare long-run tendencies. They cannot establish the exact savings of the in-game plugin.

**Full** calls the same policy training and first-move comparison used by the plugin on each new board. Identical states reuse the exact decision. This skips only the display forecast. These trials assume the player follows the decision for that delivery, without replanning during brewing. The short scenarios share the same initial trial seeds as their forecast counterparts.

## Controls and interpretation

- Each trial resets a board stream and a separate spawn clock for every strategy. The first seed is `0x4d4958300000`, incremented by trial. The spawn seed is the board seed plus `0x100000000`. All strategies see the same nth board and, where enabled, the same bloom times. Longer deliveries can cross more bloom times. A loose herb blocks stacking. Pickups become available on the next board.
- Level 90 unlocks all recipes. The order draw is three independent weighted samples with replacement. A pair earns 20% extra resin and a triple 40%. The run checks time and paste conservation independently for every completion.
- The five tables specify orders only. With digweed on, each gets a shared rule of enhancing MAL at the first opportunity, saving it unfinished if necessary. Advisor decides whether to spend, save loose, or pre-mix. The arrival model assumes seven minutes on average between spawns and full pickup when possible. Both sides can carry multiple saved bases.
- Time assumes 16 seconds per potion including five for the base, plus five per delivery. It excludes banking, grinding, movement outside the configured pace and missed actions. Counts include unused pre-mixed bases and their up-front paste and mixing time. No initial paste is supplied. Paste can always be replenished. The model prices the total by rounding up separately for Harralander, Torstol and Snapdragon at 20, 44 and 40 paste per herb. It gives no advance credit for partial herb leftovers in order selection.
- Smaller means are better. Paired CSVs show the fixed strategy's result minus Advisor's on each identical trial. Positive values favour Advisor. The 95% intervals use the mean paired difference plus or minus 1.96 standard errors. They measure sampling variation under this model, excluding systematic error in timing, strategy calibration or gameplay assumptions. Best-of-five comparisons are descriptive. Wins, ties and losses are from Advisor's perspective.
