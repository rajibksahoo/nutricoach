# Client payments with the coach's own UPI ID (backlog item 16)

2026-12-24. Covers all three repos, branch `feat/client-payments`.

**Why:** coaches collect fees over WhatsApp and keep track in their head or a spreadsheet. They need to
know who owes what, and clients need a reminder that does not come from the coach in person.

## What it does

- The coach adds their UPI ID, a price list (packages) and asks a client for a payment, once or every
  1 to 12 months.
- The client sees it on Home and under Payments: a link that opens their UPI app with everything filled
  in, a QR code (web), and the UPI ID to copy. After paying they tap "I've paid".
- The coach checks their UPI app and marks it as paid, or says it was not received. A repeating payment
  gets its next one at that moment.
- Reminders go out 3 days before, on the day, and 3, 7 and 14 days after, at 10 am, until the client says
  they paid. Push if they turned it on, otherwise WhatsApp.
- The dashboard lists clients with a payment due or waiting to be confirmed.

## Approaches considered

1. **The coach's own UPI ID.** Chosen by the user. No fees, no KYC, and we never hold anyone's money.
   The price: nothing tells us that a payment arrived, so the coach confirms each one by hand.
2. Each coach's own Razorpay account. Confirms by itself, but every coach needs an account with KYC and
   pays about 2% per payment.
3. Everything through our account (Razorpay Route). Confirms by itself, but we would handle other
   people's money, with the duties that brings.

## Decisions

- **Only the coach can mark a payment as paid.** "I've paid" stops the reminders and tells the coach.
- **No job creates renewals.** The next payment is made when the last one is marked as paid, counted from
  its due date. So someone who stops paying has one open payment, not a growing pile.
- `renewal_day` keeps the original day: due on the 31st goes 28 February, then 31 March.
- Undo opens a payment again and takes back its renewal, unless that one is paid already.
- A payment copies its name and price, so changing a package never changes what someone owes.
- Notifications do not show the amount, because a lock screen can be read by others. WhatsApp does.
- Copying the UPI ID and the QR code are always offered next to the link. People report that some UPI
  apps refuse links to a personal ID. We found no official rule about it and have not tried it with real
  apps.

## Not included

- Automatic confirmation, part payments, refunds, and GST invoices from the coach to the client.
- Blocking a client who has not paid. The coach can set them to inactive.
- A QR code in the Android app: a phone cannot scan its own screen.
