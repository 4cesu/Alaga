# Alaga

Remembers the upkeep of your home, car and appliances, and what it cost. *Alaga* is Filipino for care.

**[Download the latest version](https://github.com/4cesu/Alaga/releases/latest)**

<p>
  <img src="design/screenshots/due.png" width="250" alt="Bars that fill up as care gets closer. A late one is red">
  <img src="design/screenshots/thing.png" width="250" alt="A car with its odometer, tasks and service history">
  <img src="design/screenshots/due-dark.png" width="250" alt="The same bars in the dark theme">
</p>

## What it does

**Shows what is due next**
- Each task is a bar that fills up as care gets closer
- Due by date, by kilometers, or whichever comes first
- Fixed dates too, such as a car registration that is due on the same day every year
- Guesses when you will reach the kilometers from how far you usually drive

**Easy to start**
- Tasks to pick from for cars, motorcycles, bicycles, homes and appliances
- Reminders before care is due, on the day, and weekly while it is late
- Asks for the odometer once a month, so the kilometers stay right

**Keeps the history**
- Date, odometer, cost, shop, note and a photo of the receipt
- Repairs without a schedule count too
- Costs per year, per thing and per kind of care, with CSV export
- Service history as a PDF, useful when you sell something

**Yours only**
- No account, ads or tracking. It works without internet
- Backup file for switching devices, with an optional password

Light and dark themes, for phones, foldables and tablets.

The intervals in the app are only examples. Follow the owner's manual. The app does not measure how far you drive;
it knows only the numbers you enter.

The app uses the internet only to check GitHub for new versions and download them. Android may deliver a reminder
some minutes late to save battery, and later while the phone is sleeping.

## Install and update

1. On your Android phone or tablet, open the [latest release](https://github.com/4cesu/Alaga/releases/latest)
   and download the `.apk` file.
2. Open it. Android asks you to allow installing from your browser, because Alaga is not on the Play Store.
   Google Play Protect may say it has not seen the app before. Tap **Scan app** and continue when it finds nothing.
3. Later versions install from inside the app: tap **Update** when Alaga says one is ready.

Requires Android 8.0 or newer.

## Switch to a new device

On the old device: **More**, **Back up now**. Move the file to the new device, install Alaga there and
choose **I have a backup**. A forgotten backup password cannot be recovered.

## Built with

Kotlin, Jetpack Compose, Material 3 and Room. See [plan.md](plan.md) for the full design.

## Build it yourself

Needs JDK 21 and the Android SDK.

```
./gradlew testDebugUnitTest assembleDebug
```
