# 0005. A video or show counts once it was played

- Status: accepted
- Date: 2027-01-01

## Context

Videos and radio shows had a "Complete" button that paid its XP at any time, also when nothing had been played. The
check on the path did not say that the learner had seen or heard anything.

The clips have no sound of their own. The app reads their subtitles aloud with the German voice of the phone, and it
reads the lines of a show the same way. Some phones fail to decode a clip, and some have no German voice.

## Options

- Complete at any time: what the app did.
- Play everything, with no other way: a learner would be stuck when a clip cannot play.
- Play everything, and offer a way through when the phone cannot play it.

## Decision

- A show counts once every line was read to its end, in any order. A line that was cut off does not count.
- A video counts once at least 90 % of its whole seconds ran on the screen. What a jump skips does not count. The voice
  does not matter, so a learner who follows the subtitles without sound can finish it.
- The rule is the same for a repeat.
- When the clip or the voice of a show really failed, the learner can finish without it, for the full XP, because the
  fault is the phone's. A show that was finished this way does not earn the Blind Listener award.

## Consequences

- Completions from before this change stay as they are.
- A failed voice does not open the way through in a video, because the clip decides.
- Neither does another app that takes the sound during a show. That passes, and the learner can play the line again.
- A voice that never answers counts as failed. The speech engine ends its line after a time limit, and that opens the
  way through a show.
- When a clip fails, nothing has to be heard first, because the voice can be missing as well. The app trusts the learner
  to read the lines.
- What was played is kept for the visit, also when Android ends the app. Leaving the screen starts from nothing again.

## Confirmation

`WatchedSecondsTest` covers which seconds of a clip count. `MediaScreensTest` plays videos and shows and covers jumps,
cut-off lines, failures, rotation and process death.
