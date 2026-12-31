# YouTube Jam

Your phone hosts a jam: guests scan a QR code, search YouTube, and fill a shared queue. Songs play
through your own YouTube (or YouTube Music) app, so your Premium applies: no ads, background play.

## How it works

- **Guest page:** the app runs a small web server on your phone. The QR code points to it, so guests
  must be on the same Wi-Fi as your phone or connected to its hotspot. No account, no server.
- **Playback:** each song is opened in the YouTube app via a deep link. With notification access the
  app reads YouTube's media session, sees when a song is about to end (or when YouTube's autoplay
  takes over) and opens the next queued song. With an empty queue, YouTube's own autoplay continues.
- **Search:** works without a key: the phone queries YouTube's own web search endpoint (the one
  youtube.com uses; unofficial, so it can break if YouTube changes it). An optional YouTube Data API
  v3 key (free, ~100 searches/day) takes over as a fallback. Pasted links always work.

## Setup on the phone

1. Install the APK from the latest *Build APK* workflow run (artifact `YouTubeJam-apk`).
2. Open Jam and grant the three permissions on the setup card: notification access ("Wiedergabe
   mitlesen"), display over other apps, notifications.
3. Optional: Settings → paste a YouTube Data API key as a search fallback.
4. Start the jam, show the QR code, open YouTube once and keep it in front while the party runs.

## Limits

- Party mode (on by default) keeps the screen awake over YouTube via an invisible overlay window,
  optionally dimmed, so the phone never locks during the jam. If it does get locked, the next song
  can't start until you unlock (Android doesn't let an app open YouTube over the lock screen).
- If you pick a different video in YouTube by hand, Jam treats it as "song over" and plays the next
  queued song.

## Build

CI builds on every push to `main` (`.github/workflows/build.yml`). Set the repository variable
`CI_RUNNER` to use self-hosted runners, e.g. `["self-hosted"]`; it defaults to `ubuntu-latest`.
Locally: Android Studio, or `gradle :app:assembleRelease` with Gradle 8.11 and JDK 17.
