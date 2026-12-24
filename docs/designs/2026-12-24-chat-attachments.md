# Photos, videos and voice notes in chat (backlog item 12)

2026-12-24. Covers all three repos, branch `feat/chat-attachments` (on top of `feat/push-notifications`).

**Why:** form checks, meal photos and "listen, do it like this" are how a coach already works on
WhatsApp. While our chat is text only, that part of the conversation stays there.

## What it does

- One photo, video or voice note per message, in both directions, with an optional caption.
- **Photos** are shrunk to 1600 px first, which also drops where they were taken.
- **Videos** are sent as they are: MP4, MOV or WebM, up to 100 MB (about a minute from most phones).
- **Voice notes** are recorded in the chat, up to 5 minutes.
- The coach's inbox, dashboard and client Updates say "Photo", "Video" or "Voice note" when there is no caption.
- Notifications are unchanged: they never say what was sent.

## Approaches considered

1. **Upload straight to storage, then send the message.** Chosen. Same as progress photos, big files never
   pass through our server, and a failed upload leaves no message behind.
2. Create the message first, then upload. The other side would see a broken picture until it finished.
3. Upload through our server. Simplest for the apps, but a few videos at once would tie it up.

## Decisions

- Three nullable columns on `messages`, no separate table: one attachment per message is enough.
- `content` stays required in every response and is `""` when there is no caption, so older apps keep working.
- The storage key starts with the coach and client ids. Sending checks that, so nobody can attach, and so
  read, a file from another chat. The key's ending decides the type; the sender cannot claim another.
- The upload link is signed for one file type and one exact size, so storage itself refuses anything else.
- Links to view a file work for an hour. An open chat asks for new ones when they run out.

## Not included

- Location data inside videos sent from a browser is not removed. Photos are clean, and Android blanked it
  out when a video was picked (checked on Android 16).
- Files uploaded but never sent (the app closed in between) stay in storage.
- Making videos smaller before sending, several files at once, deleting a message.
