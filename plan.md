# Alaga: plan

The single source of truth for this app. If code and this file disagree, this file wins.
To change a decision, edit this file first, then the code.

Status: **version 1.0.1.** Written 2026-12-26. Build order: 5 of 8 (Ipon's utang feature is 3).

## 1. What it is

An Android app that remembers upkeep for the home and vehicles, and what it cost.

**Main loop:** add a thing → choose its upkeep tasks → get reminded → mark done with cost → the next date is set.

**Why it is worth making:** Home and vehicles in one place, with tasks due by date, by distance, or whichever comes first.

## 2. Decisions

"Chosen" = the user picked it. "Proposed" = a default the user can still change.

| Topic | Decision | State |
|---|---|---|
| Name | Alaga | Chosen |
| Icon | House on wheels, yellow and navy (`design/icon.svg`) | Chosen |
| Themes | Light and true black dark, with one accent colour. Follows the phone, can be fixed in Settings | Chosen |
| Account | None. Data stays on the device | Chosen |
| Backup | Export and restore from a file | Chosen |
| Screens | All Android sizes: phones, foldables, tablets, portrait, landscape, split screen | Chosen |
| Updates | From inside the app | Chosen |
| Repo and release | Public `4cesu/Alaga`, APK on GitHub Releases | Chosen |
| Currency | One symbol for the whole app, peso by default | Proposed |
| Distance | Kilometers only. Miles are left for a later version | Proposed |
| Look | B, Wear bars (`design/DESIGN.md`) | Chosen |
| Always free | No ads, no tracking | Proposed |
| App ID | `io.github.x4cesu.alaga`. Cannot change after the first release | Proposed |
| Android version | 8.0 (API 26) and up | Proposed |
| Language | English | Proposed |
| Licence | None, same as Ipon | Proposed |

## 3. Rules

Each rule that can be tested gets a test.

1. Starter intervals are examples to edit. The app says to follow the owner's manual.
2. The next due date counts from the day it was done, or from the fixed date for things like registration. The user picks.
3. With both date and distance, whichever comes first wins.
   A fixed date never moves when care is done early or late. A yearly or monthly date keeps its day, also after a short month.
4. An odometer reading cannot be lower than an earlier one without confirmation.
   After a replaced odometer, the distance that was left goes on from the new number.
5. Distance reminders depend on readings the user enters. The app asks for one monthly.
6. Money is stored in centavos as whole numbers.

## 4. Features in version 1

### 4.1 Things
- Home, appliance, car, motorcycle, bicycle or other. Photo, model, note, purchase date.
- Starter tasks to pick from, such as aircon cleaning, oil change and registration.

### 4.2 Tasks
- Repeat every X days, weeks, months or years, every X km, or both.
- Home shows overdue, due soon and later. Reminders before and on the date.
- Mark done with date, odometer, cost, shop, note and receipt photo.
- Extras: repairs without a task, a weekly reminder while something is late, the expected day guessed from the usual
  distance, shops used before as one-tap choices, undo after every change, and archiving things without losing their history.
- A thing that no longer has an odometer loses its distances. A task that counts only kilometers has to be changed first.

### 4.3 Costs
- Totals per thing, per year and per kind of task.
- After the seven largest amounts, the rest is added up as "others".
- PDF service history for one thing, useful when selling it. CSV export.

### 4.4 Backup and restore
- One file, `Alaga-2026-12-26.alaga`, with all data, pictures and settings. Saved with Android's file picker or shared.
- A password is optional. The app says that a forgotten password cannot be recovered.
- Restore checks the whole file first, shows its date and contents, then replaces everything or nothing.
  A safety copy of the current data is made first.
- A backup from a newer app version is refused with a message to update.
- The app suggests a backup when the last one is over 30 days old. Can be turned off.

### 4.5 In-app updates
- Checks GitHub at most once every 12 hours, and from **Check for updates** in Settings.
- Shows what changed, with **Update** and **Later**. Downloads inside the app with a progress bar.
- Before installing, checks SHA-256, app ID, higher version and same signing key. A mismatch is deleted and explained.
- Android asks the user to confirm. Data is kept. The app works normally without internet.
- Must be in the very first release, or that version can never update itself.

### 4.6 Settings and screen sizes
- Theme, reminders where used, backup, updates, about, and **Delete all data** with confirmation.
- Phone: bottom bar. From 700 dp wide: side bar and two columns.
- Rotating, folding or resizing never loses what is being typed.

## 5. Not in version 1

GPS tracking, fuel log, car computer connection, booking repairs. Also accounts, cloud sync, ads, iOS and Play Store release.

## 6. How it is built

| Part | Choice |
|---|---|
| Language and screens | Kotlin, Jetpack Compose, Material 3 |
| Storage | Room for records, DataStore for settings |
| Reminders | AlarmManager with a restart receiver, where the app has reminders |
| Backup | Versioned JSON. Password: PBKDF2-HMAC-SHA256 and AES-256-GCM, adapted from Ipon |
| Updates | GitHub Releases and PackageInstaller, adapted from Ipon |
| Tests | JUnit, Robolectric, Compose UI tests |
| Versions | Same as MedChime: Gradle 9.4.1, AGP 9.2.1, Kotlin 2.2.10, Compose BOM 2025.10.01, SDK 36 |

**Data**

| Table | Holds |
|---|---|
| `thing` | kind, name, model, photo, note, purchase date, archived |
| `task` | thing, name, time interval, distance interval, fixed or from done, next date, next distance, warning days |
| `service` | task, thing, date, odometer, cost, shop, note, receipt photo |
| `reading` | thing, date, odometer |

- Database upgrades use tested migrations. Never wipe data on update.
- Android's own cloud backup is off, so data does not leave the phone unnoticed.
- Backup files and anything from another app are size-limited and fully checked before use.

**Permissions:** notifications, run after restart, internet and install updates (both only for updates).

## 7. Releases and signing

- Tags like `v1.0.0`, file `Alaga-1.0.0.apk`. The version code goes up every release.
- Own signing key in a private folder outside the project, never in the repo. **If it is lost, installed
  copies can never update.** The user keeps two backups.
- The user approved publishing the repo and `v1.0.0` when the app is complete (2026-12-26).
- Commits use GitHub's private no-reply email.

## 8. Phases

Work in order. A phase is finished only when its "Done when" is true.

- [x] **Phase 0: Plan.** Name, icon and plan.
- [x] **Phase 1: Look.** Phone and tablet mock-ups, light and dark, three looks for the main screen.
      *Done when:* the user picks a look, and colours, fonts and spacing are in `design/DESIGN.md`.
- [x] **Phase 2: Setup.** Project, themes, navigation, tests, public repo with README, About text and topics.
      *Done when:* it opens on phone and tablet emulators in both themes.
- [x] **Phase 3: Schedule rules and data.**
      *Done when:* date, distance, month-end and "whichever first" tests pass.
- [x] **Phase 4: Things, tasks and services.**
      *Done when:* a new user can add a car and an aircon with tasks, and mark one done.
- [x] **Phase 5: Reminders, costs and PDF.**
      *Done when:* reminders survive a restart, and totals match hand-checked data.
- [x] **Phase 6: Backup and updates.**
      *Done when:* a phone backup restores the same on a tablet, damaged files change nothing, an older
      version updates with data kept, and a wrong key or tampered file is refused.
- [x] **Phase 7: Polish and release.** Accessibility, large text, all sizes, code and security review.
      *Done when:* `v1.0.0` is on GitHub Releases with its APK, and the README has real screenshots.

## 9. Quality bar

- Tests before code for rules, backup and updates. At least 80% of that code covered.
- Checked on small phone, normal phone and tablet sizes, in light and dark.
- Tap targets at least 48 dp. Works at 200% text size and with TalkBack. Status never by colour alone.
- Errors in plain words. Nothing fails silently.
- No secrets or real personal data in the repo, tests or screenshots.
- One app at a time: one Gradle build and one emulator running, both stopped before the next app.

## 10. Needs the user

| When | What |
|---|---|
| Before release | Object to any "Proposed" row in section 2 |
| After release | Copy the signing key folder to two safe places, and try the app on a real phone |
