# Platform weight per side

## Why

On a machine whose weight counts per side, the platform weight has two meanings. On a barbell it
is the weight of the whole bar. On a low row with two handles it is the weight of each handle.
Users write it in both ways, so the app cannot compare or convert these weights correctly.

## Goals

- Each machine tells if its platform weight is for each side.
- Comparisons and conversions use the correct total weight.
- Existing machines get the correct value from the first start of the new version.

Non-goals: no general mechanism for user-data migrations. A second case can bring one.

## Approaches

1. **Per-account setting.** Rejected: two friends on one machine can write it differently.
2. **Per-machine setting with a migration that runs once on each device.** Rejected: it needs a
   synced "done" mark, it runs again on each device and on the web, and it does not see machines
   that an old app version adds later.
3. **Per-machine nullable setting and a question at start (chosen).** Null means "not answered".
   The question is a query, so it works on Android and on the web and stops when all machines
   have an answer.

## Design

- `machine.platform_per_side`, nullable boolean, in SQLDelight and in Supabase. A new machine and
  each save of the machine form write true or false. Null counts as "for the whole machine".
- The machine form has a "Per side" check box next to the platform weight. It shows only when the
  weight counts per side. A change to it over recorded sets asks "Recalculate the history?", as
  each other platform change does.
- The total of a set: the weight, two times when it counts per side, plus the platform weight
  when it is not part of the recorded weight, two times when the platform is per side.
- `platformShift(from, to)` gives the change of a recorded weight on `to` for the difference of
  the two platform totals, so it is divided by two when `to` counts per side. With this, the
  existing order "unit, sides, platform" gives the correct weight for the machine form, the merge
  and a friend's record.
- A friend's record on the set screen is converted to the unit of the own machine and shown with
  it.
- At start, for an account that can edit its machines, the app finds the own live machines that
  count per side, have a platform weight above zero that is not part of the recorded weight, and
  have no answer. One dialog lists them with a "Per side" check box each. "Save" writes the
  answers; it does not change recorded sets, because the answer tells how they were meant.
- A local migration pulls all rows again, so a value that another device wrote before this
  version arrives.

## Left to the builder

The texts of the dialog, and where the dialog sits among the other start prompts.
