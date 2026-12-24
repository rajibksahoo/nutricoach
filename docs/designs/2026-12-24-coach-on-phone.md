# The coach app on a phone, group messages and saved replies (backlog items 14, 15 and 21)

2026-12-24. Backend and web, branch `feat/coach-on-phone`. The Android app is for clients and is unchanged.

**Why:** trainers are on the gym floor, not at a desk. Every coach screen assumed a wide window with a
sidebar. And telling twenty clients that Friday's class is off meant twenty separate messages.

## What it does

- Below 1024 px the sidebar becomes a bar at the bottom: Dashboard, Clients, Messaging, Library and More.
- List and detail take turns (clients, messages, progress). The phone's Back button returns to the list.
- An open chat, the workout builder and the meal planner use the whole screen.
- iPhones: room for the notch and the home bar, and fields no longer zoom the page. Also in the client portal.
- **Message several:** one text to many clients, each in their own chat. `{name}` becomes their first name.
- **Saved replies:** in the message box. Picking one fills in the box; the coach still presses send.

## Approaches considered

1. **The same web app, made to fit.** Chosen. One codebase, and it can already be added to the Home Screen.
2. A separate coach app for Android and iPhone. Better touch handling, but two more apps to maintain and an
   app store account, before any coach has asked for one.
3. Separate phone pages in the web app. Freer layouts, but every later change has to be made twice.

## Decisions

- The switch is at 1024 px, so upright tablets and phones held sideways get the phone layout too.
- Most styles in the web app are inline, so phone rules are important classes (`max-lg:p-4!`).
- `data-phone-full` on a screen hides the bottom bar; anything with `phone-full-hidden` goes with it.
- On a phone a chat is loaded only when it is opened, because loading it marks it as read.
- A group message goes to everyone chosen or to no one. It uses the same alerts as a single message: push
  where it is on, otherwise WhatsApp, with the existing quiet rule.

## Not included

- Dragging does not work by touch. The workout builder has up and down arrows on a phone instead. In the
  program planner, a workout is moved to another day with Copy, Paste and Delete.
- Attachments in group messages, sending later, and saved groups of clients.
- A native coach app.
