<picture>
  <source media="(prefers-color-scheme: dark)" srcset="./docs/brand/mixology-advisor-on-dark.svg">
  <img alt="Mixology Advisor" width="420" src="./docs/brand/mixology-advisor-on-light.svg">
</picture>

A [CrucibleRS](https://github.com/CrucibleRS) plugin for RuneLite.

# Mixology Advisor

**Mastering Mixology shows you how to make potions. Mixology Advisor helps you choose which ones to make.** It greys out orders you can skip, estimates the time or extra herbs needed for your reward and suggests when to use digweed.

![Two grey Mammoth-might mix orders and one bright Megalite liquid order](https://raw.githubusercontent.com/CrucibleRS/mixology-advisor/main/docs/order-board.png)

**On this board, make Megalite liquid (MLL) and skip both Mammoth-might mixes (MMM).** The advice depends on your remaining resin. The same board can call for a different batch later.

## Your first delivery

1. Install [Mixology Advisor](https://runelite.net/plugin-hub/show/mixology-advisor) by **jackjconner** from RuneLite’s Plugin Hub. We recommend pairing it with [Mastering Mixology](https://runelite.net/plugin-hub/show/mastering-mixology) by **Hexagon** for recipes, station highlights and reward progress.
2. In **Mastering Mixology → Reward Tracking**, choose **Selected Reward**. For Aldarium or potion packs, set **Reward Quantity** too. In **Mixology Advisor**, turn on **Follow Mastering Mixology**. Hover over the estimate to confirm the active goal.
3. Choose **Time** or **Herbs** under **Optimize for**. Make the bright orders. If all three are grey, follow the hint beside the estimate. **Refresh with LLL** means make and deliver LLL to get a new board.

**Using Advisor on its own?** Leave **Follow Mastering Mixology** off (the default) and choose **Manual goal**. It starts at Reagent pouch. For **Custom totals**, enter the final Mox, Aga and Lye balances you want. Your existing resin already counts.

### How linked goals work

Advisor reads the active RuneLite profile’s reward and quantity on each lab tick. It never changes either plugin’s saved goals. If Mastering Mixology is disabled or no reward is selected, advice pauses and a prompt appears. Turn off following to return to your saved manual goal. Quantities for repeatable rewards support up to 100,000 resin per colour for the linked reward. Above that, the prompt shows the largest supported quantity.

Hover over the estimate below the paste counters to see the batch bonus, how much resin you’ll still need and, when available, the closest alternative.

| Optimize for | What the advisor tries to save | What to set |
| --- | --- | --- |
| **Time** | Active time mixing, processing and delivering. Assumes you can refill paste as needed. | Adjust **Pace and digweed** to match your play. Banking and refining time are excluded. |
| **Herbs** | Whole extra herbs needed after using the paste in your hopper and inventory. | In **Herbs for refills**, choose the herb you’ll refine for each colour. Banked paste is excluded. |

**Display and debug → Show estimate** follows your chosen objective by default. You can display time or time and rounds in either mode. Older profiles set to Rounds now use Time.

### Saving for several rewards

Choose your main reward in Mastering Mixology or **Manual goal**. Select the rest in Advisor’s **Additional goals**. Mastering Mixology’s progress bars track its own selection. Advisor’s estimate covers all selected rewards. For example, Reagent pouch and Potion storage together cost **21,550 Mox, 17,500 Aga and 24,050 Lye**. Both modes plan for the combined cost and subtract your unspent resin once. Hover over the estimate to see your selections.

Selecting your main reward again adds no extra copies. The full outfit includes its three pieces. Add **Custom totals** to keep extra resin after all purchases. **Remove rewards after buying them** so the advisor can account for your lower balance. If you buy the primary goal first, choose your next reward in the plugin that controls your goal.

## Why make a Mox potion when I only need Lye?

Suppose you need **24 more Lye** and have no digweed. Your orders are LLL, MMM and AAA. The bonus applies to the entire delivery, so a second order can finish your goal even if you have plenty of Mox.

| Orders delivered | Batch bonus | Lye earned | Result |
| --- | ---: | ---: | --- |
| LLL | 0% | 20 | 4 short |
| **LLL + MMM** | **20%** | **24** | **Goal reached** |
| LLL + MMM + AAA | 40% | 28 | 4 extra |

LLL + AAA works too. Either pair gets you to the shop without making a third potion.

## Reading the hints

| Hint | What to do |
| --- | --- |
| **Load hopper** | Add paste from your inventory. |
| **More paste needed** | Get more paste before finishing the batch. |
| **Digweed on MLL** | Use digweed on the named potion to double its resin reward. |
| **Save digweed** | Keep it for a later board. |
| **Mix MAL + digweed, keep unfinished** | Mix an extra MixALot at level 81 or higher. Add digweed and keep the base in your inventory for a future order. If you have a plain base already, the hint tells you to use it. |
| **1 MAL saved** | The advisor tracked your enhanced base. You can pick up another digweed. |
| **Use boosted MAL** | Process the saved base at the requested station and deliver it. The batch bonus applies to its doubled reward. |

The advisor tracks digweed use it sees during your lab session. It can’t detect earlier enhancements. Logging out or leaving the lab clears its tracking. Identical potions share an item ID, so it assumes you process enhanced copies first.

## Why did it pick that batch?

Turn on **Display and debug → Optimizer debug** for a private explanation in game chat. **List alternatives** adds up to three comparisons. Both settings start off.

```text
Mixology TIME - Need 900 Mox, 1400 Lye. Aga done.
MAKE MML+ALA+MLL (53s now) - +42M +28A +56L
Adding ALA (20% to 40% bonus) gives +6 Mox, +20 Lye.
Spend 16s more now, save ~16.46s later.
Close call - MML+MLL would finish 0.46s later.
```

Here, making ALA takes 16 seconds. Its Lye and the bigger batch bonus save an estimated 16.46 seconds on later boards. The net advantage is just **0.46 seconds**. The extra Aga doesn’t help this goal.

**MAKE** shows the full reward. The explanation counts only resin you still need. An asterisk marks a potion to enhance, **save MAL\*** means keep it unfinished, and **(boosted)** marks an enhanced potion.

**Close call** flags estimates within two seconds. If an off-order refresh would save two seconds or less overall, Time mode favours a requested order. Herbs mode compares refills for this batch and the average difference over the whole run.

## How reliable is the estimate?

The advisor simulates future orders and digweed spawns at your current Herblore level. For ordinary Time boards at level 81+ with more than 360 resin left, it estimates how long each remaining mix of resin will take based on the available orders and batch bonuses. It adds the time to complete the current board and recalculates after each delivery. Endgames, held digweed, enhanced potions and Herbs mode use paired simulations. The displayed ETA is a separate median forecast, including the current delivery. Actual results vary with your pace and future boards.

**Learn station times** starts with fast observed timings from [three level 89 sessions](https://github.com/Mitchole/mixology-belt-runner/blob/main/docs/the-maths.md). The starting estimate uses 8 ticks to mix, 5 to process at the Agitator, 8 at the Retort and 10 at the Alembic. Allow 1 tick to reload or 2 to change machines. The first base includes 3 extra ticks, loading the first machine takes 2 and reaching the belt takes 4. These are estimates. Higher or lower levels may differ. Lower levels through 83 and level 99 use [player observations](https://www.reddit.com/r/ironscape/comments/1i5qsot) for Retort and Alembic as rough starting points.

After six usable intervals between payouts, hover over the estimate to see your fitted pace. Consecutive unfinished potion pickups estimate creation time. Until four such intervals are available the estimate uses the starting mix time. Processing includes a normal reload, and switching is the extra cost of moving to another machine. The model assumes you group potions by station. The current board uses those station times. Unknown future stations use the average. Learning uses up to 40 recent intervals and skips long pauses, held digweed and unclear hand-ins. Leaving the lab or logging out resets the session. Turn learning off under **Pace and digweed** to keep manual timing.

Manual settings start at 16 seconds per potion, including 5 seconds for the base, plus 5 seconds per delivery. The forecast assumes one digweed spawn every 7 minutes on average and 100% pickup. Pre-mixing spends the base time and 10 of each paste now. Only processing time remains when you use the saved base.

## Feedback and source

**[Send anonymous feedback](https://mixology-advisor-feedback.aquaticgull1024.chatgpt.site/)** about a recommendation, bug or idea. No account or email is required. For a public discussion, [open a GitHub issue](https://github.com/CrucibleRS/mixology-advisor/issues/new).

To attach a board, assign a key under **Display and debug → Feedback shortcut**. Press it while the board is active, choose **Report bad recommendation** and review the draft before sending. The shortcut starts unassigned. You can also use the anonymous form above without setting a shortcut.

The advisor runs locally. A report can include the orders, stations, goal, mode, remaining resin, paste, Herblore level, pace, herbs, digweed, potion state and the advisor’s reasoning. The draft opens in your browser and the form saves it only when you press **Send anonymous feedback**. The attachment excludes player names and chat. Please leave personal details out of your message. The maintainer can replay reported boards and use sanitized examples in public regression tests.

[Source code](https://github.com/CrucibleRS/mixology-advisor) · [Build and test guide](https://github.com/CrucibleRS/mixology-advisor/blob/main/CONTRIBUTING.md) · [Strategy comparisons](https://github.com/CrucibleRS/mixology-advisor/blob/main/BENCHMARK.md) · [OSRS Wiki](https://oldschool.runescape.wiki/w/Mastering_Mixology)

Thanks to the [Mastering Mixology plugin](https://github.com/hex-agon/mastering-mixology) for the reference on order and station identifiers.

