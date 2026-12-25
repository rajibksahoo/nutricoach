# Workouts without internet, and swapping an exercise (backlog items 38 and 39)

2026-12-25. Backend, web and Android, branch `feat/offline-workouts-and-swap`. No database change.

**Why:** many gyms are in basements. Sets were already kept on the phone while typing, but the workout did not
open without signal and could not be finished without it. And when a machine is taken, or a movement hurts,
the client had to message the coach or log the wrong exercise.

## What it does

**Without internet** (client portal and Android app)

- Workouts for today, tomorrow, the missed ones and the anytime ones are saved when Home or Workouts opens with
  internet, up to 10. They open, can be logged and can be finished with no signal.
- A finished workout waits on the phone and is sent later. Until then it says "Not sent yet".
- A connection that never answers is given up on after 4 seconds if there is a saved copy.
- If the server refuses a waiting workout, for example because the coach removed it, the client sees why and
  chooses: try again or delete. It is never dropped silently.

**Swap**

- "Swap" in an open exercise lists up to 12 others that train the same muscle in the same way, with different
  equipment first and the client's own last sets. Videos and instructions change with it.
- Only sets still to do change. A ticked set stays with the exercise it was done with.
- The coach's weight is not suggested for the swapped exercise, because it was meant for the planned one.
- History and personal bests go to the exercise that was really done. The coach's log says "Instead of Back squat".

## How it works

- `GET /portal/workouts/{id}/session`: each exercise carries `swaps`, and each logged set its `exerciseId`. The
  options are sent along because they are needed without internet.
- `POST /portal/workouts/complete`: `exerciseId` is now what was done. It must be built in or the coach's own; one
  the coach has since deleted is accepted, or a workout sent late would be refused. Sending twice is safe.
- Anytime workouts are accepted for the last 7 days, like dated ones. It was one day, which lost anything done on
  Friday and sent on Monday.
- Swaps are chosen by muscle, movement and equipment (`ExerciseSwaps`). No AI, and nothing for the coach to set up.
- Web: `lib/offline-workouts.ts` (saved workouts and the waiting list, in localStorage), `lib/offline-pages.ts` (saves
  the pages), `public/sw.js` (serves them). Pages always come from the network first, so a deploy is never held back.
- Android: `core/offline/OfflineWorkouts.kt` with files per client, and WorkManager to send with the app closed.

## Limits

- The web portal can only send while it is open; iPhones do not allow more. The Android app sends by itself.
- The portal must have been opened once with internet on that phone. Videos need internet.
- Only workouts work without internet. Meal plans, chat, check-ins and history do not.
- An exercise the coach saved without a muscle group and a movement has nothing to swap to.
- If the same workout is finished on two devices, the last one sent wins.
- Someone signed out for a long time must sign in again before a waiting workout is sent. It is kept until then.
- Not tried on a real iPhone or a real Android phone.

## Testing the web part

The dev server's pages do not start without internet, so `offline-workouts.spec.ts` skips itself there. Use a
production build: `npm run build && npx next start -p 3001`, then `E2E_BASE_URL=http://localhost:3001 npx playwright test`.
