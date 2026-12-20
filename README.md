# Mailspring Mobile

A small Android companion, written in Flutter, for a self-hosted [Mailspring](https://github.com/ssevban/Mailspring)
setup with [Mailspring-API](https://github.com/ssevban/Mailspring-API). It does two things:

- **Push notifications** when a tracked email is opened or one of its links is clicked.
- **Send tracked email from the phone** (Gmail), with open and link tracking, photos and
  files. Opens and clicks of these messages show up on every desktop too, exactly like a
  message sent from the desktop.

It is not a mail client: there is no inbox, reading or replying. Use Gmail for that.

There is no published APK. You build it yourself with your own server URL, Firebase project
and keys, which stay on your machine (see [Secrets](#secrets)).

## How it works

Sending follows what the desktop's sync engine does in `performRemoteSendDraft`
(Mailspring-Sync, `TaskProcessor.cpp`), so the server and the desktops cannot tell the
difference:

1. The message gets a `Message-ID` in the desktop's format (`<UUID>@getmailspring.com`).
2. The app computes the id the sync engine will give the message (`MailUtils::idForMessage`:
   account id, date, subject, recipients, Message-ID) and the Mailspring account id
   (`idForAccount` in the desktop's onboarding). It posts `open-tracking` and `link-tracking`
   metadata under those ids to `POST /metadata/...`, like the desktop.
3. With tracking on, it sends one SMTP submission per recipient, each with that recipient's
   pixel (`/o/<token>.png`) and link redirects (`/link/...`). Bcc never reaches recipients.
4. Gmail files a copy of each submission in Sent. Like the desktop, the app deletes those
   copies over IMAP (from Sent and All Mail) and appends one clean copy without tracking to
   Sent. When a desktop syncs that copy it derives the same id and attaches the metadata it
   already received over `/deltas`.
5. Opens and clicks are counted by Mailspring-API, which pushes a data message to the phone
   over FCM.

The ids are checked against reference values from the Mailspring-Sync C++ code and the
desktop's JavaScript (`test/core/mailspring_ids_test.dart`, `tracking_test.dart`).

The MIME text is written by the app itself (`lib/core/outgoing_message.dart`): the subject
has to decode to exactly what was typed, or the desktop derives a different id. IMAP and
SMTP go through [enough_mail](https://pub.dev/packages/enough_mail).

## Requirements

- Mailspring-API with push support (`push.js`, any build after the commit that added it) on
  your server.
- A Gmail account. Other providers are not supported (folder handling is Gmail's).
- Android 8.0 or newer.
- To build: Flutter 3.50.3 (pinned in `.fvmrc`), JDK 17+ and the Android SDK (Android Studio installs both; `flutter doctor` checks them).
  The Android SDK needs platform 37 (`sdkmanager "platforms;android-37"`, or Android
  Studio's SDK Manager).

With [FVM](https://fvm.app/) run `fvm install` once in the repository, then prefix every
`flutter` command below with `fvm` (`fvm flutter build apk ...`). Without FVM, install that
version of the [Flutter SDK](https://docs.flutter.dev/get-started/install) yourself; an older
one fails at `pub get` with "requires SDK version".

## Setup

### 1. Firebase (push notifications)

Push is optional: without it the app builds and works, it just doesn't notify.

1. Create a project in the [Firebase console](https://console.firebase.google.com/).
2. Add an Android app with package name `com.ssevban.mailspringmobile` and download its
   `google-services.json` into `android/app/` (it is gitignored).
3. Project settings > Service accounts > **Generate new private key**. This JSON is for the
   server only: follow "Push notifications (Android app)" in the
   [Mailspring-API README](https://github.com/ssevban/Mailspring-API#push-notifications-android-app)
   to install it and set `FCM_SERVICE_ACCOUNT_FILE`.

### 2. Google sign-in (optional)

"Sign in with Google" uses the same installed-app OAuth flow as the desktop: a browser tab,
then a redirect to `http://127.0.0.1:12141` that the app listens on. It needs a Google OAuth
client of type **Desktop app**:

- **Your own client** (Google Cloud console > APIs & Services > Credentials > Create
  credentials > OAuth client ID > Desktop app). The scope `https://mail.google.com/` is a
  restricted scope: while the consent screen is in *Testing* you must add your address as a
  test user, Google shows an "unverified app" warning, and the refresh token expires after
  7 days, so you sign in again weekly. Publishing it needs Google's verification and a
  security assessment.
- **The desktop's client**: the client id and secret your Mailspring desktop build uses.
  For a client you do not own this is your own decision and risk; it belongs to whoever
  registered it, and they can rotate or revoke it at any time.

Without a client, use an **app password** instead (Google Account > Security > 2-Step
Verification > App passwords). It works the same way for sending and never expires.

### 3. `.env`

```bash
cp .env.example .env
```

Fill in `MAILSPRING_SERVER_URL` (same as in the desktop's `.env`) and, for Google sign-in,
`GMAIL_CLIENT_ID` and `GMAIL_CLIENT_SECRET`.

### 4. Release signing

Create a keystore once, **outside the repository**:

```bash
keytool -genkeypair -v -keystore ~/keys/mailspring-mobile.jks -alias release -keyalg RSA -keysize 4096 -validity 10000
```

```bash
cp keystore.properties.example keystore.properties
```

Fill in the path and passwords. **Back up the `.jks` and its passwords** (password manager
and a second disk): an update must be signed with the same key, otherwise Android refuses to
install it over the old version and you have to uninstall (losing the app's sign-ins).

### 5. Build

```bash
flutter build apk --release --split-per-abi
```

Install `build/app/outputs/flutter-apk/app-arm64-v8a-release.apk` (about 16 MB; every phone
from the last years is arm64). Without `--split-per-abi` you get one `app-release.apk` for all
CPU types, about 57 MB. Without `keystore.properties` it
is signed with the debug key: fine for trying it out, but it will not install over a
release-signed copy (and the other way round).

Install it with `adb install -r <apk>` or by copying it to the phone.

### 6. First run

1. Sign in with your Mailspring-API account (the one the desktop uses).
2. Add your Gmail accounts, each with Google sign-in or an app password. This step can be
   skipped: notifications and the activity list work without it, sending does not.
3. Allow notifications. Each notification names the account the mail was sent from.
4. Settings > an account shows the Mailspring account id the app derived and how many
   tracking records the server has for it. If the desktop has sent tracked mail from this
   account and it says 0, the ids differ; copy the desktop's account id there (it is the
   `aid` of that account's metadata on the server).

The activity list covers the Gmail accounts added on the phone. Mail sent from a desktop
shows without a subject: the server's tracking records do not carry one.

## Secrets

Nothing secret is in this repository, and nothing secret is compiled into the APK.

| What | Where it lives |
|------|----------------|
| `.env` (server URL, OAuth client) | your machine; compiled into **your** APK, so do not share that APK |
| `android/app/google-services.json` | your machine; compiled into your APK (identifies your Firebase project, not a credential) |
| `keystore.properties`, `*.jks` | your machine only |
| Firebase service account JSON | your server only |
| Mailspring-API session, Gmail refresh tokens or app passwords | on the phone, encrypted with an Android Keystore key (flutter_secure_storage) |

`.gitignore` covers all of the above and CI runs [gitleaks](https://github.com/gitleaks/gitleaks)
on every push.

## Limitations

- Tracked sending is one SMTP submission per recipient (that is how per-recipient tracking
  works on the desktop too). Keep the app open until it says "Sent".
- Messages sent from the desktop show in the activity list without a subject: the server
  only stores the tracking data, not the message.
- Open tracking is approximate everywhere: Gmail's image proxy and Apple Mail Privacy
  Protection can report opens that did not happen, and clients that block images report none.

## Development

```bash
flutter test
```

Tests cover the id algorithms, tracking URLs and metadata, the MIME text, and sending over
real SMTP and IMAP against [GreenMail](https://greenmail-mail-test.github.io/greenmail/)
(per-recipient bodies, Bcc handling, attachments, Sent copy cleanup, and the id a desktop
derives from the clean Sent copy). GreenMail runs as a separate Java process: `java` has to be
on `PATH`, and the jar is downloaded once into `.dart_tool/` (or set `GREENMAIL_JAR`).

`test/core/end_to_end_test.dart` also runs the whole path against a real Mailspring-API
checkout: send, open the pixel and click a link as the recipient, then check the app's
activity view and what a desktop receives over `/deltas`. It is skipped unless you point it
at the API:

```bash
MAILSPRING_API_DIR=/path/to/Mailspring-API flutter test
```

(run `npm ci` in that checkout first).

Layout: `lib/core/` is plain Dart with no Flutter or platform code (ids, tracking, MIME,
IMAP/SMTP, the API client), `lib/app/` the state, storage and notifications, `lib/ui/` the
screens, `lib/l10n/` English and Turkish strings.

## iOS

This repository builds and is tested for Android only; there is no `ios/` folder. The Dart
code has nothing Android-specific apart from what is listed here, so a fork can add iOS:

1. `flutter create --platforms ios .` and set the bundle id.
2. Push: the app shows notifications itself from FCM **data** messages, which iOS does not
   deliver reliably to an app in the background or at all after it was swiped away. The
   server has to send an alert payload (`apns.payload.aps.alert` in the FCM v1 message,
   see `push.js` in Mailspring-API). The account name in the notification then needs a
   Notification Service Extension, since the server does not know which address an account
   id belongs to. Upload an APNs key to the Firebase project and add
   `GoogleService-Info.plist`.
3. Build-time settings: `lib/app/platform.dart` reads `.env` values and the device proxy
   from a method channel implemented in `android/.../MainActivity.kt`; the same channel is
   needed in `ios/Runner/AppDelegate.swift`.
4. Google sign-in uses a loopback redirect to `127.0.0.1:12141` while a browser is in front;
   check that iOS keeps the app's listener alive during the sign-in (the app password path
   does not need it).
5. Sending a tracked message takes a few seconds per recipient; iOS suspends an app soon after
   it leaves the screen, so keep it in front or wrap the send in a background task.

## License

GPL-3.0, like Mailspring and Mailspring-API.
