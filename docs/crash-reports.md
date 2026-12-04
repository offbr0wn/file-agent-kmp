# Crash reports (Sentry)

The app and the server send crash reports to Sentry once a DSN is set. Until then nothing is sent.

## What a report holds

- The error type, a cleaned-up message and the stack trace (which line of code failed).
- App version, store (`play` or `github`), phone model, Android version and a random install ID.
- For the server: the route (for example `POST /v1/messages`).

Never sent: files, file or folder names, paths, chat text, emails, account IDs, IP addresses,
screenshots, breadcrumbs or request bodies. Messages are cleaned by `CrashScrub`
(app, tested in `CrashScrubTest`) and `scrub` (server) before they leave.
Debug builds never send reports.

## Setup

1. Sign up at sentry.io (the free Developer plan is enough).
2. Create a project with platform **Android**, named `file-agent-android`. Copy its DSN
   (Project settings > Client Keys (DSN)).
3. Create a second project with platform **Cloudflare Workers** (or **Node.js**), named
   `file-agent-server`, and copy its DSN.
4. In both projects: Settings > Security & Privacy, turn on **Prevent storing of IP addresses**
   and keep **Data scrubber** on.
5. GitHub repo > Settings > Secrets and variables > Actions:
   - **Variables** tab: `SENTRY_DSN` = the Android DSN.
   - **Secrets** tab: `SENTRY_SERVER_DSN` = the server DSN.
6. The next app build and server deploy pick them up. The build summary shows "Crash reports: on".

The Android DSN is also in `gradle.properties` (`sentryDsn`), so release builds send reports
even without the `SENTRY_DSN` variable. Debug builds never do.

R8 is on (PR #25), so stack traces in Sentry show renamed classes until the R8 mapping file is
uploaded to Sentry. To do that, add the Sentry Gradle plugin and a `SENTRY_AUTH_TOKEN` secret.
Play Console already gets the mapping file with every upload, so its crash page is readable.

## Google Play Data safety

Update Play Console > App content > Data safety:

- Data collected: **App info and performance > Crash logs** and **Diagnostics**.
- Shared with third parties: **No** (Sentry is a service provider processing data for us).
- Processed ephemerally: No. Required (users can't turn it off): Yes.
- Purpose: **App functionality** and **Analytics**.
- Encrypted in transit: Yes. Users can ask for deletion: Yes (existing deletion page).
- Linked to the user's identity: No.

The privacy policy (`/privacy` on the server) has a "Crash reports" section.
