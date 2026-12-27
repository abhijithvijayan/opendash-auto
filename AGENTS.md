# Notes for AI coding agents

OpenAuto is OpenDash's Android Auto receiver. It runs on the head unit of an Ola S1 electric scooter (Android 10 or 13, a 7 inch 5:3 landscape touchscreen of 1280x768 or 800x480, no Google Play Services) and shows the rider's phone through Android Auto. It is a scooter, not a car, and it is ridden on public roads: treat every change as one a rider will look at while moving.

OpenAuto is a fork of Open Headunit by andreknieriem (itself built on Michael Reid's headunit). The code keeps upstream's package `com.andrerinas.openheadunit` to ease merges; the app is `in.abhijithvijayan.opendash.auto`. OpenAuto's own code lives in `app/src/main/java/in/abhijithvijayan/opendash/`.

If you are working in this repository or in a copy of it, read this before you change anything, and tell the person you are working for what it asks of them.

## Safety

- Draw nothing and offer nothing to tap while riding beyond what Android Auto itself shows. No floating windows, no picture-in-picture (`AapProjectionActivity.supportsPictureInPicture()` is false and the manifest declares none).
- Respect what OpenDash sends over the projection link (`VehicleState`, `K_RIDING`, `K_GEAR`, `K_NIGHT`): OpenDash decides what is safe while riding, not this app.
- Never take HOME from OpenDash. There is no HOME alias, and `ScooterScope.CAR_LAUNCHER` holds car launcher mode off whatever is stored or imported.
- Never become a device admin and never block an uninstall. OpenDash and its Companion must always be able to remove this app.
- Never open by itself over the dashboard (boot, screen-on, Wi-Fi, a phone's Bluetooth): `ScooterScope.AUTO_START` is false. The rider opens OpenAuto from OpenDash.
- No USB. The head unit's USB port is inside the scooter, so no rider can plug a phone in; `ScooterScope.USB` holds every USB path off and `connectionModes` is always Wi-Fi.
- Never add a server, socket or broadcast that accepts commands without the projection link's signature permission. Upstream's automation surface (`automation/AutomationReceiver.kt`, `main/AutomationActivity.kt`) is the one exception kept: everything that changes settings or logs is refused unless "Allow external configuration" is on, which no rider can reach (the row is hidden). Do not widen it.

## How the scooter's values are held

- `ScooterScope` (`auto/ScooterScope.kt`): what a scooter can never use. Upstream getters in `utils/Settings.kt` read it, so no import, broadcast or old value brings a feature back.
- `ScooterDefaults` (`auto/ScooterDefaults.kt`): the scooter's values, some held (identity, volume keys).
- `ScooterSetup` (`auto/ScooterSetup.kt`): the one-time migration of older installs, run at start (`App.initUnlockedOnce`) and after a reset. Raise `VERSION` when you add a step that must reach riders who already ran it.
- `ScooterSettings` (`auto/ScooterSettings.kt`): which settings rows a rider sees. Basic is the one short page; Advanced keeps support and tuning rows; every other row is hidden, and a row upstream adds stays hidden until it is listed here. Hide upstream features this way rather than deleting their code.

## Deliberate defaults

Do not change these without the owner:

- Android Auto video 800x480 at 170 dpi (`ScooterDefaults.RESOLUTION`, `ScooterDefaults.DPI`): the 5:3 tier that fills either panel, at the highest density that keeps Android Auto's full layout.
- Wi-Fi only: Native mode (Bluetooth wake plus Wi-Fi Direct), with the phone's head unit server found by itself on a phone hotspot (`auto/PhoneServerProbe.kt`).
- The name the phone sees is "OpenDash" (`ScooterDefaults.DISPLAY_NAME`); OpenDash supplies the scooter's make, model and year over the link. Never change the vehicle id: the phone would see a new vehicle.
- Volume stays on the scooter (`ScooterDefaults.VOLUME_KEYS_TO_PHONE` is false; owner, 2026-12-26): never answer a volume change with a volume key to the phone, and never hold the volume at a level. The phone sets its level back over Bluetooth, which looks like another press and ran the volume down to 0 on a rider's scooter. Three quick handlebar presses still skip a track (`auto/HandlebarTriplePress.kt`): exactly three steps and then quiet, the volume put back after.

## The projection link

`app/src/main/java/in/abhijithvijayan/opendash/projection/ProjectionContract.kt` is copied verbatim from OpenDash (`android/projection-contract` in the opendash repo). Never edit it here alone: a change lands in OpenDash, OpenAuto and OpenPlay together. The link is guarded by OpenDash's signature permission `in.abhijithvijayan.opendash.permission.PROJECTION`; `auto/OpenDashLink.kt` is the client. It is bound for as long as `AapService` lives, not only in a session.

While OpenDash says the scooter is locked (`K_LOCKED`), nothing connects: `auto/ScooterLock.kt` holds the rules and `ScooterLock.holds` is asked where every connection starts or comes in (`WifiLauncherManager.setActive`, `ConnectionArbiter.claim`, the handshake gates and wakes in `NativeAaHandshakeManager`, `AapService.onStartCommand`). A new way to connect has to ask it too. The unlock brings back what the lock ended, behind the dashboard. No key, or no link, means as if there were no lock.

OpenDash lets the phone's Bluetooth go the moment the scooter locks and says so at once (`K_PHONE_HELD`), seconds before `K_LOCKED`: nothing is dialled over Bluetooth from then on (`ScooterLock.keepsPhoneAway`), or the wake brings back the phone it has just let go.

The rider should only have to open OpenAuto. `auto/WakeBudget.kt` holds the rules: opening it asks for the phone, also after a Cancel or an Exit; unasked (an unlock), only a phone that has run Android Auto here is woken; and the wakes end after 2 minutes (90 s unasked), after which the stack listens for a phone that starts by itself. Never wake without an end, and never wake a phone that has not worked here unless the rider asked.

An iPhone is never dialled (`DriverCandidatePolicy`): an Apple record or the word "iPhone" in its name, with no Android Auto record, wins over any stored pin.

## Logging

- The event log the Companion pulls is `applog/AppEventLog.kt` (the same file in OpenPlay: a change lands in both). It is bounded (two files of 512 KB, 120 lines a minute), hands writes to the kernel every 3 s and never syncs: the head unit's eMMC wears out by what is written to it.
- Never log a phone's name, a Bluetooth or IP address, a network name or password, a contact, notification or media text, or key material. Log state names, counts and reasons; `LogRedact` masks details on top of that.

## Updates and releases

- OpenAuto has no update check of its own: OpenDash and its Companion bring updates.
- Releases: bump `versionCode` and `versionName` in `app/build.gradle.kts` on `main`, then tag `vX.Y.Z`. `.github/workflows/release.yml` builds and signs it in the `release` environment with OpenDash's key and drafts a release with `opendash-auto-<version>.apk` and `SHA256SUMS.txt`; a person publishes it. Details in `RELEASING.md`. OpenDash's catalogue finds the APK by that asset name.

## Forks

The license is the GNU AGPL, version 3 (`LICENSE`), as for upstream. You may fork, change and share OpenAuto under its terms. A copy that is shared must:

- **Use its own package and key.** `in.abhijithvijayan.opendash.*` belongs to OpenDash. The projection link is signature-guarded, so a copy signed by another key cannot link to OpenDash. Give the fork its own `applicationId` and name.
- **Keep the notices.** Keep `LICENSE`, `COPYRIGHT_MICHAEL_REID_GPLv3AFFERO.txt`, the copyright line and the credits in About (Open Headunit by andreknieriem, Michael Reid's headunit). Say plainly that the copy is modified.
- **Use its own name and services.** Do not call the copy OpenAuto or OpenDash.
- **Publish its source** under the same license.

## Working here

- Build and test as CI does (`.github/workflows/android-ci.yml`):

  ```sh
  ./gradlew :app:assembleGithubDebug
  ./gradlew :app:testGithubDebugUnitTest
  ./gradlew :app:lintGithubDebug -PlintGate
  ```

  The APK ships English only (`localeFilters`), so new strings go in `app/src/main/res/values/strings.xml`. Do not delete a string that other locales still carry: lint fails on the leftover translations.
- Rider-facing words speak of the scooter and the phone, never the car, the vehicle, the head unit or a mode.
- Plain commit messages, no AI attribution.
- Do not copy images, sounds, fonts or animations from the scooter's own software into this repository.
