# Check-in review (#36)

Approved 2026-12-25. A coach works through the check-ins their clients sent, one after another, and the client
is told about a reply. Before this, a check-in from a client never showed up as something to do.

## What it does

- **Dashboard:** a "To review" tile and queue entry. Both open `/check-ins`, longest waiting first.
- **Review screen:** plan followed, weight and workouts next to the previous check-in, the client's note and answers,
  and photos beside the previous set. "Send and open next", "Done, no reply" or "Skip".
- **Notifications (push only):** the coach when a check-in arrives, the client when the coach replies. Correcting a
  reply does not notify again. Neither says what was written.
- **Client:** the reply opens in the portal's check-ins, and on Android in a new "Your check-ins" screen that has all
  of them. The Coaching tab only has the last 7 days.

## Rules

- `check_ins.sent_by_client` and `reviewed_at` (changeset 051). A check-in is waiting when the client sent it and
  `reviewed_at` is empty. Replying from the Progress screen counts as reviewing too.
- Check-ins from before this change count as reviewed. Who sent them was never recorded, except where the client
  answered questions, so a late reply to an older one may not notify.
- The period runs from the day after the previous check-in to the day of this one; 7 days for the first.
- A workout planned for today that is still open is not counted. One done on a day it was not planned for is "extra".
- A second, different reply from another device is refused (409) so it can't replace one the client has read.

## Approaches

1. **Two columns (chosen).** "Done, no reply" can be saved, and what a coach types in stays off the list.
2. **No reply yet means not reviewed.** No database change, but it does neither of those.

## Not included

- WhatsApp for replies: needs a template approved by Meta. A client without push sees the reply when they open the app.
- AI summary and draft reply (#40).
