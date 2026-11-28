# ADR-0015: Link codes in the shared folder

- **Status:** Accepted
- **Date:** 2026-11-28
- **Deciders:** Maintainer
- **Amends:** ADR-0004, section "Linking flow"

## Context

ADR-0004 lets a new device join an existing person with a QR code or a typed 6-character
code. There is no server, so a device that types a code needs another way to find the
person the code belongs to.

## Decision

We will:

1. Offer linking **during onboarding only**: after the folder step, "I'm new" (nickname) or
   "I already use Tohoop" (scan a QR code on Android, or type the code on any device).
2. The existing device creates a random 6-character code from an alphabet without look-alike
   characters, and writes it with an expiry 15 minutes ahead to its person as the fields
   `linkCode` and `linkCodeExpires`. These are new fields, so older app versions keep working.
3. The QR code holds `tohoop://link?v=1&repo=<repoId>&user=<userId>&code=<code>`.
4. The new device syncs and joins the person whose code matches and has not expired. It then
   registers itself (ADR-0004) and clears the code.
5. Android asks for the **CAMERA** permission in context, when the user taps "Scan code". A
   denied permission falls back to typing the code.

## Alternatives considered

| Option | Why not chosen |
|---|---|
| Pick the person from a list | No proof the user is that person, not even within the household. |
| Switch person later in settings | Earlier completions stay with the old person; many edge cases. |
| No camera, code only | QR scanning is the main comfort feature on phones. |

## Consequences

- Folder members can read active codes. This fits ADR-0004 (folder members are trusted).
- Codes reach the new device only after both devices synced: the screen shows progress and
  offers "Sync now".
