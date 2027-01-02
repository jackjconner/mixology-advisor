# Mixology Advisor

Keep gameplay manual. Use synthetic boards and offline replay for testing. Check both Time and Herbs objectives and held digweed when changing recommendations. Keep planning off the client thread and clear stale advice when the session ends.

## CrucibleRS engineering

Follow the [principles](https://github.com/CrucibleRS/engineering#readme), [review checklist](https://github.com/CrucibleRS/engineering/blob/main/REVIEW.md) and [performance standard](https://github.com/CrucibleRS/engineering/blob/main/PERFORMANCE.md).

Run from this plugin's root with ENGINEERING set to the local CrucibleRS/engineering checkout. Run the offline suite before handoff. For planner, session, worker or overlay changes, also run the smoke profile.

```sh
gradle --offline test
python3 "$ENGINEERING/profiling/run.py" --mix "$PWD" --mode smoke
```

Use the [profiling guide](https://github.com/CrucibleRS/engineering/blob/main/profiling/README.md) to add missing scenarios and compare base and candidate in profile mode for performance claims. Report failures and investigate regressions of 20% or more. Keep traces, local reports and player data out of Git.
