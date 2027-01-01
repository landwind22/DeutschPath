# 0001. Keep SM-2 for review scheduling

- Status: accepted
- Date: 2026-12-31

## Context

FSRS-6 predicts recall better than SM-2. A public benchmark puts its log loss at about 0.35 and SM-2 at about 0.62
([Expertium's benchmark](https://expertium.github.io/Benchmark.html)). That benchmark uses Anki review logs only. We
found no result for a guided language app with a small deck.

DeutschPath has about 430 cards and does not store a log of past reviews. FSRS fits its parameters to such a log, so
here it could only run on default parameters. The larger learning gaps were elsewhere: mistakes made in lessons never
reached the review queue, and a finished lesson made the whole unit's words due at once.

## Options

- FSRS-6: more accurate in the benchmark, but it needs a review log that the app does not store.
- SM-2: already in place, and existing cards keep their schedule.

## Decision

Keep the SM-2 scheduler and fix what feeds it:

- A word missed in a lesson is due for review the same day.
- A finished lesson adds only its own words, first due the next day. A lesson without linked words, such as `u19_l3`,
  adds the words of its unit instead.
- "Again" keeps a card due today. Several "Again" ratings in a row count as one lapse, because the card comes back in the
  same session. "Easy" starts with a longer interval than "Good".
- A card counts as mastered at an interval of 21 days, not 6.

## Consequences

- Stored cards keep working without a migration.
- Mastered counts and the CEFR estimate drop for existing learners, because 6 days was too generous.
- Moving to FSRS later needs a review log table first. Look at this again once there is one.

## Confirmation

`Sm2SchedulerTest`, `SrsCardPlannerTest` and `CompleteLessonUseCaseTest` check the intervals, the single lapse and what a
lesson adds to the queue.
