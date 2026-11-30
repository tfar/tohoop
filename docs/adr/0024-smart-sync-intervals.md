# ADR-0024: Smart sync intervals

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (decided in chat on 2026-11-30)

## Context

The sync timer has fixed presets (Often, Normal, Rarely, Only when I ask). Households are
busy at some times (weekday evenings, Saturday mornings) and quiet at others (nights).
A fixed interval either wastes battery and requests in quiet times or delays changes in
busy times. The app already keeps the needed data: the change history of each task
(ADR-0020, newest 50 per task) and the completions, each with a time and a device.

## Decision

1. A new sync frequency **Smart**, chosen in Settings. Off by default. Battery and power
   save rules apply as for every timer (SyncPolicy).
2. **Activity profile.** Count the changes and completions made by **other devices** in
   the last 28 days, in the device's time zone, in 12 buckets: 6 day parts of 4 hours
   (0–4, 4–8, …, 20–24) × weekday or weekend. The rate of a bucket is changes per hour,
   averaged over the days of that kind in the window.
3. **Interval from the rate** `r` (changes per hour; mean gap `1/r` hours):
   - While the app is open: a quarter of the mean gap, between 1 and 15 minutes.
   - In the background: half of the mean gap, between 15 minutes and 4 hours.
   - A bucket without changes uses the upper bound.

   The bounds are the "Often" and "Rarely" presets, so Smart never syncs more often than
   Often or less often than Rarely.
4. **Too little history.** With less than 7 days between the oldest change in the window
   and now, Smart uses the Normal preset.
5. **Android background.** WorkManager's shortest period is 15 minutes, and a period
   cannot change by time of day. With Smart, the worker runs every 15 minutes and syncs
   only when the interval of the current bucket has passed since the last background
   sync (stored on the device). A skipped run does no network request.
6. All folders (ADR-0017) count together; the profile is the same for all of them.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| 24 hourly buckets, no weekday/weekend | Finer | Needs much more history; noisy | Maintainer chose 6 × 2 |
| Day parts only | Learns faster | Misses weekend patterns | Same |
| Push notifications from the server | Instant | Needs a server component; Nextcloud WebDAV has no push for files | Out of scope (ADR-0002) |
| Re-plan WorkManager work per bucket | No 15-minute wake-ups | Many re-plans; periodic work cannot start at a time of day | More moving parts for little gain |

## Consequences

- Busy times sync up to every minute while open; quiet times save battery and requests.
- The Android worker wakes every 15 minutes with Smart. A skipped run only reads local
  data. If this shows up in battery statistics, revisit decision 5.
- Revisit the factors (a quarter and a half of the mean gap) after real use.
