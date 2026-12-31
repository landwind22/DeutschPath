# 0003. Save a call more than once under one id

- Status: accepted
- Date: 2026-12-31

## Context

A call was saved only when the learner ended it. When Android ended the app in the background, the turns, the XP, the
streak day and the remembered facts were lost. Saving earlier as well was not safe, because every save added the whole
XP of the call to the day.

## Options

No other option is on record.

## Decision

The call screen saves the call each time the app leaves the screen, once the learner has said something, and again when
the call ends. Every save of a call carries the same id. `recordCallSession` reads the stored call inside its write
transaction and adds only what is new.

## Consequences

- A save that is repeated, or that comes after a longer one, changes nothing.
- The day of the first save keeps the whole call, also when the call goes on past midnight.
- The XP of a call never goes down, also when the learner shows the German text after a save that counted the bonus for
  listening without it.
- Each save returns only the achievements that it unlocked itself. The recap adds them up.
- What is said after the last save is still lost when Android ends the app while it is on the screen.
- A call that Android ended cannot be continued. It counts as finished with the turns that were saved.

## Confirmation

`DataContractsTest` covers the repeated, late and longer saves, and `CallReliabilityTest` covers the saves from the call
screen.
