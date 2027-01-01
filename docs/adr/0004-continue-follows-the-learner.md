# 0004. "Continue" follows the lessons that the learner finishes

- Status: accepted
- Date: 2027-01-01

## Context

"Continue", the START bubble, the jump button and the open unit all pointed at the first unfinished lesson of the path.
The first unit of each section is always open, so a learner can start at B1. That learner was sent back to Unit 1 on
every visit.

## Options

- First unfinished lesson in order: what the app did. It ignores where the learner works.
- The lesson that was completed most recently, by day: a repeat would move the place, and lessons of one day tie.
- The first checked answer in an unfinished lesson: one question of a B2 lesson, tried out of curiosity, would move the
  place to B2, and only a new lesson would bring it back.
- The lesson that was most recently finished for the first time.

## Decision

The app stores the lesson that the learner most recently finished for the first time, in `user_stats.lastNewLessonId`,
in the same transaction as the lesson itself. One rule, `currentLesson` in `:core:domain`, turns it into the place:

1. The first unfinished lesson in the unit of that lesson.
2. Otherwise the first unfinished lesson in the open units after it.
3. Otherwise the first unfinished lesson of the open units, from the start of the path.

Without a stored lesson, or when its pack was removed, only the third step applies.

## Consequences

- Repeating a lesson never moves the place, and neither does opening one and leaving it.
- A learner who goes back to an earlier unit and finishes a new lesson there continues there.
- Gaps before the place are offered only when nothing is left after it.
- Older data has no stored lesson. The update of an installed app and the import of an older backup take the completed
  lesson with the latest day, and among lessons of that day the one furthest along the path. That day can come from a
  repeat, so the first guess can be off until the next new lesson is finished.

## Confirmation

`CurrentLessonTest` covers the rule, `MigrationTest` the update of an installed app, `DataContractsTest` the repeat, the
backup and the reset, and `PathAndNavigationTest` the cues on the path.
