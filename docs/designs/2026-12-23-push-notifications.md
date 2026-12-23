# Push notifications (backlog item 13)

Approved 2026-12-23. Covers all three repos, branch `feat/push-notifications`.

**Why:** a coach is not told when a client writes, and clients get no reminder on a workout day.

## What it does

- **Coach alert:** "New message from Priya", once per unread chat, and again only after 24 hours of silence.
- **Workout reminder:** 7 am India time, to clients with a dated workout today that is not done. Push only:
  a WhatsApp message every training day would cost too much.
- **Existing client alerts** (new message, check-in, habit, form): push if the client has it on, otherwise
  WhatsApp as before. A push that no service accepts also falls back to WhatsApp. Portal invites and
  "Share on WhatsApp" stay on WhatsApp.
- **On/off** per device: coach's Profile, portal Profile, Android Settings. Signing out turns it off there.
- Alerts never contain message text: phones are shared.
- The site can be added to the Home Screen, which iPhones require for push.

## Approaches considered

1. **Browser push (VAPID) for web, Firebase for Android.** Chosen. Web needs no account. Two senders to maintain.
2. Firebase for everything. One sender, but nothing works until Firebase is set up.
3. WhatsApp only. Least code, but paid per message and more templates to get approved.

## Decisions

- `push_devices`: one row per browser or phone. No `client_id` means it is the coach's own.
- The address a browser gives us is a URL the server then calls, so only the known push services are accepted.
- Both senders use the JDK and the JWT library already in the project. No new backend dependencies.
- The coach app and the portal register the same `sw.js` under different scopes, so one browser can hold both.
- Without VAPID keys or Firebase files the switch is hidden and everything behaves as before.
