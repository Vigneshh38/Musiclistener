# LaRa (repo: Musiclistener)

An Android app where up to 4 friends join one room with a 6-letter code and:

- **Talk** — live voice call (plus a text chat).
- **Listen to music** — open YT Music or Spotify inside the app, then share its sound with the room.
- **Watch together** — share your screen + sound. Friends watch it live, full screen.

Built with Kotlin + Jetpack Compose, WebRTC (direct phone-to-phone audio/video),
and Firebase Realtime Database (free plan, used only so phones can find each other).

---

## How it works (simple version)

| Part | What it does |
|---|---|
| **Shared space** | One space for everyone using the app (no codes). Stored in Firebase under `rooms/lara-space`. |
| **Firebase** ("signaling") | A small online database. Phones leave short "how to reach me" notes for each other there. No voice or video goes through it. |
| **WebRTC** | The technology video-call apps use. Sends voice and screen **directly** between phones. Each person connects to every other person (a "mesh"), which works well for 2–4 people. |
| **STUN / TURN** | Helpers that let phones on different networks find a path to each other. STUN is free and built in. TURN is a relay server, needed only when the direct path fails (often on mobile data). |
| **Screen share** | Uses Android's screen capture (MediaProjection). Shared at 720p, 30 fps. Rotating the phone to landscape also rotates the shared picture. |
| **Sound share** | Android 10+ lets an app record what other apps are playing ("playback capture"). That sound is mixed into your mic, so friends hear your voice + the music. |
| **Music tab** | A built-in browser (WebView) with YT Music, Spotify and YouTube buttons. It keeps playing when you switch to other tabs. |

---

## Step 1: Firebase (one time, about 5 minutes, free)

1. Go to <https://console.firebase.google.com> → **Add project** → any name (e.g. `musiclistener`). Analytics can be off.
2. In the project, click the **Android** icon to add an app.
   Package name: `com.vignesh.musiclistener` → **Register app** → download **google-services.json**. Skip the other steps.
3. Left menu → **Build → Realtime Database** → **Create database** → pick a location (Singapore is closest to India) → **Start in test mode**.
4. Open the **Rules** tab, paste the contents of [`database.rules.json`](database.rules.json), and click **Publish**.
   (Test-mode rules expire after 30 days; these do not.)
5. Copy the database URL shown at the top of the **Data** tab
   (like `https://musiclistener-xxxx-default-rtdb.asia-southeast1.firebasedatabase.app`).
6. Open `app/src/main/java/com/vignesh/musiclistener/Config.kt` and fill in:

| Field in Config.kt | Where to find it |
|---|---|
| `FIREBASE_API_KEY` | google-services.json → `client` → `api_key` → `current_key` |
| `FIREBASE_APP_ID` | google-services.json → `client` → `client_info` → `mobilesdk_app_id` |
| `FIREBASE_PROJECT_ID` | google-services.json → `project_info` → `project_id` |
| `FIREBASE_DB_URL` | the URL from step 5 |

> Note: the rules let anyone who knows a room code read and write that room. That is fine for friends, but do not use it for anything private.

## Step 2: (Optional) TURN server

If friends on **different mobile networks** stay on "connecting" (yellow dot) or "failed" (red dot),
add a TURN relay. Free tiers exist (for example Metered's Open Relay or Cloudflare Calls TURN — both need a free sign-up).
Put the values in `TURN_URLS`, `TURN_USERNAME`, `TURN_PASSWORD` in `Config.kt`.
On the same Wi-Fi you don't need this.

## Step 3: Get the APK

**Option A — GitHub builds it for you**
1. Commit and push your `Config.kt` changes.
2. Open the repo's **Actions** tab → **Build APK** → the latest run → download **MusicListener-apk** at the bottom.
3. Unzip it and install `app-debug.apk` on each phone (allow "install unknown apps").

**Option B — Android Studio**
Open the folder → wait for Gradle sync → **Run** (or Build → Build APK).

Requires Android 10 or newer.

---

## How to use

1. Open LaRa, type your name once, and tap **Join**. There are no room codes: everyone who uses this app meets in the same space.
2. The home card shows who is already there ("AVA IS HERE").
3. **Music:** in the Music tab, play any song on YT Music or YouTube. It plays on everyone's phone, in sync. Anyone can pause, skip or pick another song.
4. **Photos:** tap **+** in Our photos. The photo shows up on everyone's phone (saved in Firebase, shrunk to 1600 px).
5. **Watch other apps:** Watch tab → **Share my screen**.
6. Tap **Leave** when done. Photos and chat stay; the music pauses when the last person leaves.

> **Privacy:** because there are no codes, anyone who installs this APK joins the same space and can see the photos.
> Keep the repo private and send the APK only to the people you want in LaRa.

## Known limits (please read)

- **Google sign-in inside the Music tab is blocked by Google.** Google does not allow signing in to its accounts inside apps' built-in browsers ("This browser or app may not be secure"). YT Music still plays without signing in. Spotify sign-in with email + password should work; "Continue with Google" will not.
- **Spotify** may need **Desktop site** mode (the Spotify button turns it on). If a song does not play, try YT Music.
- **Netflix, Prime Video, Hotstar** etc. block screen recording, so friends see a black screen. YouTube and most browsers work.
- **Some apps block sound capture.** If friends see your screen but hear no sound, play it in the Music tab or in a browser instead.
- **Use earphones** while sharing music, so your mic does not pick up the speaker and play it twice.
- **Bluetooth earbuds** switch to "call mode" during a call, which lowers music quality. Wired earphones or the phone speaker sound better.
- Mesh calls are great for 2–4 people; for bigger rooms you would need a media server (SFU).

## Project layout

| File | Purpose |
|---|---|
| `Config.kt` | Your Firebase + TURN settings |
| `App.kt` | Starts Firebase and WebRTC when the app opens |
| `RoomManager.kt` | Rooms, members, chat, WebRTC connections, sharing |
| `AudioMixer.kt` | Captures phone sound and mixes it into your mic |
| `ProjectionCapturer.kt` | Turns the screen into a video stream |
| `CallService.kt` | Keeps the call running when you leave the app |
| `HomeScreen.kt` | Name, create room, join room |
| `RoomScreen.kt` | Watch / Music / Chat tabs and the call buttons |
