# Mixology Advisor

**Pick a reward. See which orders to make.** Mixology Advisor reads your Mastering Mixology orders and resin balances in RuneLite. It greys out orders you can skip and recalculates after each delivery.

![Two grey Mammoth-might mix orders and one bright Megalite liquid order](https://raw.githubusercontent.com/jackjconner/mixology-advisor/main/docs/order-board.png)

**On this board, make Megalite liquid (MLL) and skip both Mammoth-might mixes (MMM).** The advice depends on your remaining resin. The same board can call for a different batch later.

## Your first delivery

1. Open RuneLite’s [Plugin Hub](https://runelite.net/plugin-hub/show/mixology-advisor), search for **Mixology Advisor** by **jackjconner** and install it.
2. In the plugin settings, pick a **Goal** and choose what to **Optimize for**. The defaults are **Reagent pouch** and **Time**. For **Custom totals**, enter the final Mox, Aga and Lye balances you want. Your existing resin already counts.
3. In the lab, make the bright orders and process each at its shown station. **If all three are grey**, follow the hint beside the estimate. For example, **Refresh with LLL** means make and deliver the LLL potion to get a new board.

Hover over the estimate below the paste counters to see the batch bonus, how much resin you’ll still need and, when available, the closest alternative.

| Optimize for | What the advisor tries to save | What to set |
| --- | --- | --- |
| **Time** | Active time mixing, processing and delivering. Assumes you can refill paste as needed. | Adjust **Pace and digweed** to match your play. Banking and refining time are excluded. |
| **Herbs** | Whole extra herbs needed after using the paste in your hopper and inventory. | In **Herbs for refills**, choose the herb you’ll refine for each colour. Banked paste is excluded. |

**Show estimate** follows your chosen objective by default. You can display time or time and rounds in either mode. Older profiles set to Rounds now use Time.

### Saving for several rewards

Keep one reward in **Goal** and select the rest in **Additional goals**. For example, Reagent pouch and Potion storage together cost **21,550 Mox, 17,500 Aga and 24,050 Lye**. Both modes plan for the combined cost and subtract your unspent resin once. Hover over the estimate to see your selections.

Each reward counts once. The full outfit includes its three pieces. Add **Custom totals** to keep extra resin after all purchases. **Remove rewards after buying them** so the advisor can account for your lower balance. If you buy the primary goal first, move another selection into Goal and clear its duplicate.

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

The advisor simulates future orders and digweed spawns at your current Herblore level. It compares options using the same random draws and gives close decisions more trials. It ranks choices by average cost and displays the median forecast, including the current delivery. Actual results vary with your pace and future boards.

The defaults allow 16 seconds per potion, including 5 seconds for the base, plus 5 seconds per delivery. The forecast assumes one digweed spawn every 7 minutes on average and 100% pickup. Pre-mixing spends the base time and 10 of each paste now. Only processing time remains when you use the saved base.

## Feedback and source

**[Send anonymous feedback](https://mixology-advisor-feedback.aquaticgull1024.chatgpt.site/)** about a recommendation, bug or idea. No account or email is required. For a public discussion, [open a GitHub issue](https://github.com/jackjconner/mixology-advisor/issues/new).

If a recommendation looks wrong, click the **flask** in RuneLite’s toolbar while the board is still active. Choose **Report bad recommendation**, explain what you would make instead and review the draft before sending. You can remove the board or choose **General feedback** to start without one. Hide the flask under **Display and debug → Feedback button**.

The advisor runs locally. A report can include the orders, stations, goal, mode, remaining resin, paste, Herblore level, pace, herbs, digweed, potion state and the advisor’s reasoning. The draft opens in your browser and the form saves it only when you press **Send anonymous feedback**. The attachment excludes player names and chat. Please leave personal details out of your message. The maintainer can replay reported boards and use sanitized examples in public regression tests.

[Source code](https://github.com/jackjconner/mixology-advisor) · [Build and test guide](https://github.com/jackjconner/mixology-advisor/blob/main/CONTRIBUTING.md) · [Strategy comparisons](https://github.com/jackjconner/mixology-advisor/blob/main/BENCHMARK.md) · [OSRS Wiki](https://oldschool.runescape.wiki/w/Mastering_Mixology)

Thanks to the [Mastering Mixology plugin](https://github.com/hex-agon/mastering-mixology) for the reference on order and station identifiers.
