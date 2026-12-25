# Food log, strength targets and automation (17, 18, 19, 20, 24, 25, 28, 34)

Approved 2026-12-25, built together on `feat/food-strength-automation` in all three repos.

## What it does

- **AI model.** GPT-4o is shut down on 2027-01-14, so AI moves to GPT-6 Luna (`OPENAI_MODEL` can override it).
  The client's name is no longer sent.
- **Food log (17).** Clients tick off today's planned food and add anything else by search. The coach sees each day
  next to the plan in the client's Food Journal tab.
- **Swaps (18).** For a planned food: similar foods from the same group, with the amount that gives the same calories.
  For that day only.
- **Photo and barcode (34).** AI suggests foods and amounts for the client to correct. Barcodes are looked up in Open
  Food Facts.
- **Strength targets (25).** A line in a workout can say "75% of max", or start at a weight and go up by a step each
  time every set was done.
- **Streaks, badges, ratings (24).** Weekly workout streaks, so rest days don't break them.
- **Automation (20).** A welcome series counted from the first sign-in, and messages sent later.
- **Steps and sleep (19).** The Android app reads Health Connect when it is opened.
- **PDF (28).** A print page for meal plans, workouts and programs.

## Rules

- **Food is a snapshot.** A log entry keeps its own name and numbers, so editing a food or plan later changes nothing
  that was eaten. Saving a plan gives every item a new id, so a tick is matched by id first and then by name and meal.
- **Diet.** Built-in foods are marked vegan, veg, egg or non-veg, and whether Jains eat them. The marks are drafted and
  need checking. A food without a mark is only offered to clients who eat everything. Without a recorded diet, a swap
  is never less strict than the planned food. Allergies are free text and are not filtered, only pointed out.
- **Photos.** Clients agree before the first one. The photo is sent to OpenAI and not stored. 10 a day per client, on
  every plan, while the coach has access.
- **Open Food Facts** is under the ODbL. It is credited, and its data is only copied into the entry the client logs,
  never into our foods.
- **Max.** The best estimate from sets of 1 to 10 reps in the last 90 days (weight x (1 + reps / 30)), or a max typed in
  by the coach or client until a later set beats it.
- **Going up.** Looks at the last time the client did the exercise for about the same reps. All planned sets done at
  the working weight: add the step. Otherwise the same weight again.
- **Welcome series.** Goes to clients who first sign in while it is on. Editing it does not change what is already
  waiting; turning it off cancels that.

## Approaches

- **PDF:** the browser's print, not a library on the server. No new dependency, and Hindi names work. It is not a file
  that can be sent with one tap.
- **Food log:** one table for ticks, swaps and extras, not one for each. Totals and history come from one place.
- **Badges:** worked out from what was logged, not stored. Correcting a log corrects the badges.

## Not included

- Steps and sleep on an iPhone: a website cannot read Apple Health.
- Reading health data while the app is closed.
- Filtering swaps by allergy.
