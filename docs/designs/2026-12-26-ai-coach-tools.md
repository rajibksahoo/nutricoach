# Clients who are slipping, AI program builder, AI check-in reply (37, 33, 40)

Approved 2026-12-26, built together on `feat/ai-coach-tools` in the backend and web repos. Coach screens only, so the
Android app does not change.

## What it does

- **Slipping (37).** A dashboard tile and queue entry for active clients who miss workouts or go quiet. "Message" opens
  the chat with a short draft to edit. No AI.
- **Program builder (33).** The coach types a request or pastes a plan. AI turns it into a draft: weeks, workouts,
  exercises. The coach corrects it, and only then does "Create program" save anything.
- **Check-in reply (40).** "Suggest a reply" in check-in review shows what stands out and writes a draft in the reply
  box. Only when asked, and never sent by itself.

## Rules

- **Missing workouts:** at least 2 planned workouts missed in the 7 days before today, and at least half of what was
  planned. A workout put on a day before the coach added it does not count.
- **Gone quiet:** nothing for 7 days: no workout, food, habit, measurement, check-in, form or message. Steps and sleep
  arrive by themselves, so they don't count. A client who joined less than 7 days ago is not quiet.
- **Any message from the coach hides the client for 3 days**, a group or automatic message too.
- **Exercises are matched by name** to the coach's own first, then the built-in ones: "DB bench press" is "Dumbbell bench
  press". Word order, plurals and common abbreviations don't matter, but nothing is guessed: "Squat" is left for the
  coach to pick, with suggestions.
- **Up to 12 weeks, 40 workouts and one workout a day.** A plan too long for one answer is refused with a clear message.
- **What OpenAI gets.** For a program: the coach's text and the names of the built-in exercises. For a reply: plan
  followed, weight, workouts, the client's note and answers. Not the name, phone, photos or goal.
- **Nothing sent is stored.** `ai_jobs` keeps the program draft, and for a reply only that one was asked for.
- **Limits per coach a day:** 10 programs and 50 replies, on every plan while the coach has access. AI meal plans keep
  their own rule until the pricing change (23).

## Approaches

- **Preview, then save.** Saving at once is less work, but wrong guesses would fill the library with stray workouts.
- **Slipping is worked out on each load**, not stored by a nightly job, so it is never out of date.
- **Match exercises ourselves** instead of letting AI choose ids: it can't invent one that way.

## Not included

- Plans from a photo, PDF or Excel file.
- Whether a client opened the app without doing anything: that is not recorded.
