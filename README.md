# Command Centre 2.0 — Android productivity hub

A native Android app (Kotlin + Jetpack Compose, Material 3, dark theme) that brings together every productivity feature Android lets a normal app have. It works offline, needs no account, has no INTERNET permission, and keeps all data on the phone unless you export a backup.

Runs on Android 8.0+ (API 26); targets API 35. Scanner tools need Google Play services.

## Screens

| Tab / Tool | What it does |
|---|---|
| **Home** | Greeting with your name; battery, storage, RAM and network; counts of open tasks, tasks due today, focus minutes and habits; 12 quick actions; sound profile chips; next tasks; habit check-ins; notification summary; 7-day calendar; pinned apps; read-aloud daily briefing |
| **Tasks** | Quick add (typed or dictated), priority, due date and time with reminder (Done / Snooze 10 min), **repeat** (daily, weekdays, weekly, monthly), **checklists**, **place reminders** (arrive or leave), filters |
| **Notes** | Write, dictate, search, pin and share; text shared from any app is saved as a note |
| **Apps** | Searchable app drawer; long-press an app to pin it to Home |
| **Tools → Focus** | Pomodoro timer (15–90 min), optional auto Do Not Disturb, **blocks distracting apps** during focus, 7-day focus chart |
| **Tools → Habits** | Daily habits with 7-day tick grid and streak counter |
| **Tools → Calendar** | Next 30 days; **create, edit and delete events**, with repeat, reminder and choice of calendar |
| **Tools → Screen time** | Per-app usage today; **daily time limits** per app (the app closes when its limit is reached) |
| **Tools → Notifications** | **Notification centre**: every notification in one feed, filter by app, search, open, dismiss, turn into a task or note; **missed call → call-back task** |
| **Tools → Contacts** | Favourite and all contacts; one-tap call, SMS, WhatsApp; quick-message templates; "remind me to call" |
| **Tools → Automations** | **Rules**: When (time and days, arrive at or leave a place, charger in or out, headphones in or out, Wi-Fi on or off, battery below X%, focus start or end) → Do (ringer, DND, media/ring volume, brightness, rotation, message, speak text, daily briefing, start focus, open app, apply profile). Starter templates, test run and activity log |
| **Tools → Places** | Save the place where you are now, or type coordinates; set a radius. Used by place reminders and place-based rules |
| **Tools → Sound & display** | Profiles (Meeting, Office, Home, Night); ringer, DND, 4 volume sliders, brightness and auto-brightness, auto-rotate, screen timeout |
| **Tools → Scanner** | **Document scanner → PDF**, **scan → text (OCR)**, **photo → text**, **QR and barcode scanner** (links, Wi-Fi, phone numbers, locations); saved scans with rename, share and delete |
| **Tools → PDF viewer** | Opens any PDF in the app, with zoom |
| **Tools → Recorder** | **Screen recorder**, with optional microphone, saved to Movies/CommandCentre |
| **Tools → Files** | **Files and cleaner**: recent, downloads, documents, large files (over 50 MB), **duplicate finder**, leftover APK files, name search; open, share, delete |
| **Tools → Controls** | System panels (Wi-Fi, internet, Bluetooth, volume, NFC, location, display, battery, data usage), torch, camera, phone details |
| **Tools → Settings** | Your name, **app lock** (fingerprint, face or PIN; also hides the app in Recents), **daily briefing** (time, read aloud), **backup and restore** (one file, which you can save to Google Drive), full permission checklist, widget and Quick Settings tile |
| **Everywhere** | Home-screen widget, "Quick task" Quick Settings tile, launcher shortcuts, saving text shared from other apps; reminders, rules and place triggers survive restarts |

## Build the APK

**Option A: GitHub (no Android Studio needed)**
1. Create a private GitHub repository and upload everything in this folder, including the hidden `.github` folder.
2. Open the repository's **Actions** tab. The *Build APK* workflow runs automatically and takes about 5–8 minutes.
3. Open the finished run, download **CommandCentre-apk**, unzip it, copy `app-debug.apk` to your phone and install it.

**Option B: Android Studio (Windows 10)**
In Android Studio choose **File → Open** this folder, wait for the Gradle sync to finish, then press **Run ▶** or use **Build → Build APK(s)**.

If a build step fails, copy the red error text and send it back to have it fixed.

## First-run setup (Tools → Settings → Permissions)

Each permission switches on one group of features. Allow only the ones you want:

| Permission | Unlocks |
|---|---|
| Notifications | Reminders, daily briefing, focus alerts |
| Exact alarms | Reminders that fire on the exact minute |
| Battery: unrestricted | Reliable automations and reminders (important on Xiaomi, Vivo, Oppo, Realme and Samsung phones) |
| Notification access | Notification centre, missed-call tasks |
| Calendar | Viewing and editing events |
| Contacts (+ optional Phone) | Favourites and one-tap calling |
| Location, "Allow all the time" | Place reminders and place-based rules |
| Do Not Disturb access | Silent ringer, Night profile, DND during focus |
| Modify system settings | Brightness, timeout and rotation (including in rules) |
| Usage access | Screen time and app limits |
| Accessibility: "Command Centre focus guard" | App blocking during focus and daily limits. It only sees which app is open, never screen content |
| All files access | Files and cleaner |
| Microphone | Voice in screen recordings |

## What Android does not allow (for any normal app)

- Switching Wi-Fi, mobile data, Bluetooth, hotspot, airplane mode or NFC directly. Command Centre opens the system panel instead.
- Reading SMS or the call log unless the app is your default SMS or phone app. Missed calls are detected from notifications instead.
- Reading the clipboard in the background.
- Opening other apps from the background. Automation rules post a one-tap notification instead.

## Project layout

```
app/src/main/java/com/commandcentre/app/
  MainActivity.kt            entry point, app lock, shortcut/widget/tile/share intents
  data/                      models, Store (JSON file), Prefs (settings), backup
  system/                    alarms, notifications, focus timer, automation engine & rules,
                             geofences, notification listener, focus guard, screen recorder
  device/                    controls, sound & display, device info, calendar, contacts, files
  widget/ tile/              home-screen widget, Quick Settings tile
  ui/                        Home, Tasks, Notes, Apps + every Tools screen
```
