# Client import and groups (backlog item 27)

2026-12-24. Backend and web, branch `feat/groups-automation-pdf-food`. The Android app is for clients and is unchanged.

**Why:** a coach who tries the product already has twenty clients in a spreadsheet. Typing them in one by one
uses up the trial. And coaches think in batches ("Morning", "Online"), not in single clients.

## What it does

- **Import** (Clients, Import): paste cells from Excel or Google Sheets, or pick a CSV file. The columns are
  guessed from the headings and the contents, and can be changed.
- Every row is shown before anything is saved: ready to add, or left out and why. Importing the same list
  again adds nobody twice.
- **Groups:** a filter on the client list, a card in a client's Settings, and one tap to pick a whole group for
  a message, a form or a habit. Clients never see them.
- A new client becomes active by themselves: on first sign-in, or when given a workout, program or meal plan.

## Decisions

- The server checks and imports with the same rules and words as adding a client by hand.
- No `.xlsx` files: reading them needs another library, and copy and paste covers it. The screen says so.
- At most 500 rows at a time. Rows beyond the plan's client limit are left out and the screen links to the plans.
- A cell is cleaned of what copying brings along unseen, and a mobile number is read however a sheet or a phone
  writes it. Anything that is not one Indian mobile number is left out and shown as it was written.
- A deleted client can be added again. A leftover rule in the database (changeset 050) used to refuse the number.
- Nobody is messaged by an import. WhatsApp requires that people agreed to be messaged first.

## Not included

- Sending the sign-in link to everyone imported in one go. It is one client at a time, from their Settings.
- Birth date, height, weight and health conditions from the sheet.
- Correcting a row on the check screen. "Change the list" goes back to the pasted text.
