# Ledger Android

The launcher is a Capacitor activity with the full Ledger interface bundled offline.
`LedgerRepository` and the Room database `ledger.db` own the saved records. The widget
and its action receiver use that same repository. Database work runs on its serial IO
executor; application and widget refreshes follow a committed write.

The widget takes one transactional snapshot for its date, progress, and rows.
Android 12+ receives a `RemoteCollectionItems` collection in the same widget update.
Android 7–11 uses a service whose intent carries those immutable rows and whose
identity includes the database revision, day, and palette. Neither path depends on
asynchronous collection invalidation. Completion clicks send the desired state so
repeated taps on a row that has not redrawn cannot toggle it back. The action receiver
keeps its broadcast pending until the launcher update has been submitted.

Widget actions synthesize the click and completion pop from `src/audio.ts` with
native `AudioTrack`, using the same exponential frequency and gain ramps. Only
committed changes make a sound; repeated completion taps are silent, and numeric
habits play the pop only when crossing their target. Playback reads `soundEnabled`
from Room (falling back to imported browser preferences) and uses media volume.
The broadcast remains pending through playback, with a bounded cleanup callback,
so sounds work when the app is closed without keeping an activity or service alive.

The web interface uses Dexie as a view cache on Android. Startup reads Room before
mounting React. Dexie changes are sent as field patches through `LedgerDataPlugin`,
with a persistent pending-operation queue and transaction IDs acknowledged by Room.
Updates from widgets refresh the cache and visible app. Ordinary browser installations
continue using their existing Dexie storage and device pairing.

## Upgrade data

The application ID and signing key remain unchanged. Widget SharedPreferences are
copied into Room transactionally once; the old preferences are retained.

Choose **Import previous Ledger** in the first-run notice or Account to transfer
browser-owned records. `LegacyLedgerActivity` opens the old origin through the existing
verified TWA channel. The browser sends all tables, history, and display preferences in
bounded chunks. Records merge by their original IDs and timestamps, preserving newer
widget entries and deletion markers. The old browser data is not erased. If the browser
does not support the message channel, export a JSON backup in the previous Ledger and
restore it through Account in the Android app.

Website storage is separate after this upgrade. Use the existing device-pairing feature
when browser and Android installations need to share future changes.

## Build

```sh
npm ci
npm run android:sync
cd android
./gradlew :app:assembleRelease
```

Use JDK 21 and an Android SDK with platform 36. Room 2.7 uses Java annotation processing;
committed schemas are under `app/schemas`.

`android:sync` creates `dist-native` and copies it into Android assets, excluding APK
downloads and the browser service worker. To publish an APK, copy the release output
to `public/downloads/ledger.apk`, then run the ordinary website build. The APK must be
rebuilt whenever the bundled Android interface changes.
