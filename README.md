# FocusLock

A free, offline Android app blocker (Android 10 and newer). No ads or accounts. The internet is only used to fetch updates from GitHub releases.

## Run it
1. Unzip, then open the `FocusLock` folder in Android Studio and wait for Gradle sync (needs internet the first time).
2. On your phone, turn on Developer options and USB debugging, then connect it.
3. Press Run.
4. In the app, grant **Usage access** and **Display over other apps**.
   If Android says a setting is restricted (common for APKs installed by hand), open
   Settings > Apps > FocusLock > menu > Allow restricted settings.

To share an APK: Build > Build App Bundle(s) / APK(s) > Build APK(s).

## First test
1. Apps tab: tick YouTube.
2. Focus tab: start 5 minutes with strict mode off.
3. Open YouTube. The block screen should appear within about a second.

## Files (app/src/main/java/com/suraj/focuslock)
| File | Job |
|---|---|
| BlockerService.kt | Watches the open app and decides whether to block |
| BlockScreen.kt | The "Stay focused" overlay |
| Usage.kt | Current app, today's usage, permission checks |
| Store.kt | Saved rules, schedules, stats |
| Apps.kt | App list and never-blocked apps |
| Ui.kt | Navigation and the Today screen |
| Insights.kt, AppsScreen.kt, YouScreen.kt | The other screens |
| Rules.kt, History.kt | Blocking and analytics logic (tested) |
| Tracker.kt | Saves daily usage of watched apps |
| Widget.kt, Backup.kt | Home screen widget, backup file |

## Extras
- Profiles (Study, Work, Sleep), each with its own app list.
- Emergency unlock on the block screen: ends the timer, opens that app until the block ends or you lock it again, and resets the streak.
- Quick Settings tile: starts a session with your last profile and length.
- Block screen with your name, message, countdown and sound.

- Insights for apps you choose to watch: daily average, trends, weak hours, before and after a lock.
- Focus rounds with breaks, session task, daily goal, focus garden, earned screen time, bedtime mode, exam countdown.
- Home screen widget and backup/restore.

## Limits
- Android keeps detailed usage for only about a week, so longer trends build up from the day you start watching an app.
- Strict mode locks the controls inside the app. Someone can still force stop or uninstall it from Settings.
- Some phones (Xiaomi, Oppo, Vivo, Samsung) stop background apps. Set FocusLock's battery use to Unrestricted.
- Changing the phone's clock affects timers.
- Publishing on Google Play needs a declaration for the `specialUse` foreground service.
