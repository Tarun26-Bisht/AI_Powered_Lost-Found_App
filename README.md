# LostFoundAI

This is the existing Java Android application (`com.example.lostfoundai`) with Firebase Authentication and Cloud Firestore integration. The app uses the existing `reports` collection with a `type` field (`lost` or `found`) to avoid splitting current data into duplicate collections.

## Current implementation status

- Returning authenticated users go to the existing home screen; successful registration keeps the new session active.
- The home dashboard shows live counts and recent active community reports; Browse and See all open the cross-user report search.
- The refreshed home dashboard uses a blue gradient welcome header, profile-photo shortcut, prominent lost/found report cards, live community stats, All/Lost/Found feed filters, image-led report cards, and a floating icon navigation bar.
- Community Reports displays live lost/found/active counts and opens filtered search results.
- Community Reports also opens an OpenStreetMap view with All/Lost/Found filters and active-report pins. Only coordinates explicitly marked approximate in the report's reported-location field are plotted; text-only locations and a found item's current storage location are not shown.
- Profile name and phone editing writes to `users/{uid}`.
- Profile includes a circular photo picker with Cloudinary image upload, progress feedback, and `photoUrl`/`photoPublicId` saved to the owner's Firestore profile.
- Login and signup now offer Google authentication through Android Credential Manager and Firebase Auth. New Google users get a `users/{uid}` profile, and logout clears Credential Manager state.
- Lost/found forms can fill an approximate area after a user taps **MY AREA**, or select a point in the in-app OpenStreetMap picker using map taps or **MY LOCATION**. Found reports have map pickers for both where the item was found and where it is now. Report details can open a selected point in an installed maps app or OpenStreetMap in a browser; no Maps SDK, API key, or billing account is used.
- Profile report counts and My Reports/My Claims shortcuts are live; Privacy & Security explains what is visible and how unsigned media works.
- Lost/found forms support direct still-photo capture through the device camera, multiple image/video selection, local previews, upload progress, draft retries, and unsigned Cloudinary uploads. Camera photos use a private temporary FileProvider URI and follow the same 10 MiB validation/upload path as other images. Found reports require at least one media item.
- Item details display Cloudinary images/videos and show up to three opposite-type matches. A Firebase Functions trigger now computes and stores explainable scores in `matches`; the client uses those records and falls back to the same on-device heuristic while server results are unavailable. The score is not machine learning or proof of ownership.
- Item detail status labels distinguish active, potential match, claim pending, closed, and successfully returned states. Potential matches remain suggestions, not ownership verification.
- My Reports supports editing report text fields and deleting owned reports from Firestore. In the free configuration, deleting a report does not delete its Cloudinary assets.
- Search supports name/description/category text, category, location, status, exact date, and recent-first sorting.
- Found reports can be edited without re-uploading their existing media; the report details match button scrolls to the suggestions.
- Found-item details support claim submission, private verification details, claim status viewing, and report-owner review/status transitions. Found-report owners also have a **Review claims** shortcut in My Reports; pending claims show explicit **Approve claim** and **Reject claim** actions. After approval, both participants can opt in to share local or international phone numbers. Calling works with either format; WhatsApp requires `+` and the country code.
- As soon as a claim is submitted, the claimant and finder can use a Firestore-backed in-app chat while the claim is pending or under review. Messages remain private to those two participants, sender-bound, size-limited, and immutable; rejected claims cannot chat. Reads/writes count toward Firestore usage quotas.
- A notification inbox and FCM token registration are implemented. Claim-created, claim-status, new-chat-message, and potential-match Functions create recipient-only inbox entries and send data-only FCM notifications; notification text never includes private verification text or chat contents. Sender Functions are source-only until deployed.
- The profile exposes Notifications and My Claims separately. Android 13+ notification permission is requested only after the user taps the permission prompt. FCM tokens are private to the signed-in user and removed on logout.
- An administrator dashboard and claims-review screen are guarded by the Firebase Auth custom claim `admin: true`. The dashboard shows active-report, pending-claim, and open-flag counts and supports dismissing flags or hiding listings from active community results. `functions/scripts/manageAdminClaim.js` grants/revokes the claim through trusted local Application Default Credentials; there is no client-side role editor.
- Lost/found forms support an optional item color. Color is searchable, shown in report details, and contributes a small matching signal only when both reports specify it; older reports without color retain their prior score.
- My Reports includes a My Claims view for claimants to review private verification text and claim status, message the finder, or (after approval) share contact details.
- Claimants can cancel/delete pending claims from My Claims; claims whose found report was removed are labeled so they can be cleaned up.
- The Functions source includes server-side match generation, idempotent match notifications, and the optional signed-upload backend. These functions are not deployed in the free app configuration.
- Firestore rules for approved-claim messages, private contacts, reports, claims, profile photos, and moderation flags are tested locally and deployed to the existing Firebase project.
- The two unsigned Cloudinary presets are configured in the Cloudinary account. The app has not yet been tested with a live upload.
- FCM and admin workflows are implemented in app/Functions source, but push delivery requires deploying the sender Functions. Admin access still requires a trusted operator to assign the custom claim.
- Replacing a profile photo does not delete the previous Cloudinary asset in the unsigned free setup. Profile image URLs are publicly accessible if shared.
- The user has confirmed Google sign-in works in their Firebase setup. This workspace has not independently run a live-device authentication test.
- Location permission, reverse-geocoding, and external map launching compile into the app but have not been smoke-tested on a phone/emulator.

## Android build and tests

Open the project root in Android Studio and use a full JDK for Gradle. The project daemon criteria select the installed Oracle JDK because the VS Code Java runtime does not include `jlink.exe`.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

The Android unit suite includes focused matching tests; it does not exercise Firebase runtime flows. The latest `:app:testDebugUnitTest :app:assembleDebug` run succeeded in the workspace. An Android emulator was not available for a device-level smoke test.

To see these UI changes on a phone, open this project in Android Studio, connect an emulator/phone, and press **Run**. A Gradle build alone does not replace an older app already installed on a device. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`; install/run that build rather than an older APK.

## Firebase setup

1. Keep the existing `app/google-services.json`; verify in Firebase Console that its Android app package is `com.example.lostfoundai` and points to the intended existing Firebase project.
2. Enable Email/Password in Firebase Authentication and make sure Cloud Firestore is enabled.
3. Reports visible to other signed-in users must have `status: "active"`; drafts remain private to their owner until submission and media upload finish.
4. The Firebase CLI is authenticated locally and `.firebaserc` selects `lostfoundai-25922`. Do not deploy to a new or guessed project.
5. Inspected live examples showed a `users/{uid}` `role` string and report fields `currentLocation`, `mediaUrls`, and `mediaPublicIds` in addition to the current app's fields. The deployed rules preserve legacy fields during owner edits, allow only `role: "user"` on profile creation, and keep profile roles immutable. The app supports legacy media URLs.
6. The deployed rules protect `users`, reports, claim verification, approved-claim messages and contacts, matches, and notifications.
7. Admin access is based on the Firebase Authentication custom claim `admin: true`. A profile `role` field is not an authorization source. Assign or revoke claims only through a trusted process; never add a client-side role editor. With authorized Application Default Credentials, run from the project root:

   ```powershell
   node functions/scripts/manageAdminClaim.js grant AUTH_UID lostfoundai-25922
   node functions/scripts/manageAdminClaim.js revoke AUTH_UID lostfoundai-25922
   ```

   The script checks the Auth UID and preserves other custom claims. Keep credentials outside the repository. The target user must refresh their ID token or sign in again before the admin entry appears.
8. `firestore.indexes.json` includes claim lookup, notification inbox, and moderation flag review indexes; these are deployed to the existing project.

### Google sign-in setup (for another Firebase app or signing key)

The app uses Credential Manager to obtain a Google ID token and Firebase Auth to validate it. It does not contain an OAuth client secret. The user confirms Google sign-in works in the existing project. If configuring another Firebase app or signing key:

1. In Firebase Console, open **Authentication → Sign-in method** and enable **Google**. Set the project support email.
2. Open **Project settings → General → Your apps → com.example.lostfoundai** and add the Android signing certificate fingerprints. For this workspace's debug build, `.\gradlew.bat signingReport` reports:
   - SHA-1: `D7:66:00:C6:6B:47:20:EE:81:F7:5A:B7:3F:DD:F3:77:B9:E3:62:06`
   - SHA-256: `41:56:D9:39:B1:3B:5C:1F:BE:FE:B7:54:17:76:09:96:67:1C:EA:23:29:D5:A3:2B:16:8E:73:FD:DE:49:A4:8F`
3. Download the updated `google-services.json` for the existing Android app and replace `app/google-services.json`, then sync/rebuild. Keep release-signing fingerprints separate and add them before testing a release build.

The user has confirmed that Google authentication works with the current configuration. See [Firebase Google sign-in for Android](https://firebase.google.com/docs/auth/android/google-signin) and [Credential Manager sign-in](https://developer.android.com/identity/sign-in/credential-manager-siwg-implementation) for setup details.

### Location and maps without a Maps API key

The location buttons request foreground location only after the user taps **MY AREA** or **MY LOCATION**. The in-app picker uses OpenStreetMap tiles with visible attribution; tap anywhere on the map to place the pin. It uses an app-specific tile User-Agent and an app-private writable tile cache so Android scoped storage does not leave the map blank. The app reverse-geocodes to a locality/region when available and stores coordinates rounded to three decimal places in the existing location text field. Raw GPS coordinates are not stored separately. The chosen text is saved as the report's `location` or `currentLocation`, which is visible to signed-in users with an active report. **Do not publish a home address or another sensitive location.**

**VIEW LOCATION IN MAPS** opens an installed maps app through Android's `geo:` intent; if none handles it, the app opens OpenStreetMap at the selected coordinates or searches the typed location. This avoids Maps Platform API keys and billing. Google Maps SDK setup requires a billing-enabled Cloud project even where free monthly usage is available, so it is intentionally not used for this no-cost prototype. The public OpenStreetMap tile service is intended for modest interactive use, requires attribution, and is not an offline or bulk tile service; follow the [OpenStreetMap tile usage policy](https://operations.osmfoundation.org/policies/tiles/).

## Cloudinary setup

The configured Cloudinary cloud name is `dtbcar6yu`. Report media and profile photos use the existing **unsigned** image preset; videos use the video preset:

| Preset | Mode |
| --- | --- |
| `lostfoundai-images-unsigned` | Unsigned |
| `lostfoundai-videos-unsigned` | Unsigned |

The Android client currently permits images `jpg`, `jpeg`, `png`, `webp` up to 10 MiB and videos `mp4`, `mov` up to 50 MiB. Those checks can be bypassed by someone uploading directly to the unsigned preset. If Cloudinary's preset editor offers format or size restrictions for your account, configure them there too. Unsigned presets are public upload capabilities and are for demos only; monitor usage and do not use them for production or sensitive data. Profile image delivery URLs are public; replacing an avatar does not delete its former Cloudinary asset. The Cloudinary API secret is not in Android source code and must never be placed there, committed to the repository, or shared in chat.

## Server-side matching and optional signed-upload Functions

`functions/index.js` includes `rebuildReportMatches`, triggered when a report is created, edited, resolved, or deleted. It compares active lost/found reports, stores scores of 30% or higher in `matches`, and removes stale matches. Scoring is a deterministic text/category/location/date/color heuristic; it is **not a trained AI model**. The app can still show the local heuristic while this trigger is not deployed.

Deploying Cloud Functions requires the Firebase project to use the Blaze billing plan and may incur charges. Do not upgrade or deploy without reviewing billing. The current Android app keeps `use_signed_cloudinary_backend` false in `app/src/main/res/values/backend_config.xml`; this preserves the existing unsigned demo upload path until the backend is deployed and configured. When ready to enable signed report uploads and server-side report deletion:

```powershell
# Store the Cloudinary API secret in Secret Manager; Firebase CLI prompts for the value.
npx --yes firebase-tools@latest functions:secrets:set CLOUDINARY_API_SECRET --project lostfoundai-25922
```

Create `functions/.env.lostfoundai-25922` locally (it is git-ignored) with the Cloudinary API key and the names of restricted signed image/video upload presets:

```dotenv
CLOUDINARY_CLOUD_NAME=dtbcar6yu
CLOUDINARY_API_KEY=your-cloudinary-api-key
CLOUDINARY_IMAGE_UPLOAD_PRESET=your-restricted-signed-image-preset
CLOUDINARY_VIDEO_UPLOAD_PRESET=your-restricted-signed-video-preset
```

Configure each preset to restrict the relevant formats and maximum sizes. Do not put the API secret in this file; use Secret Manager as above. Then, only after reviewing and accepting the Firebase billing implications, deploy the Functions and change the Android resource `use_signed_cloudinary_backend` to `true`:

```powershell
npx --yes firebase-tools@latest deploy --only functions --project lostfoundai-25922
```

When enabled, report and profile-photo uploads call `createCloudinaryUploadSignature` and `finalizeCloudinaryReportMedia`; profile updates are verified server-side and the previous owned profile asset is removed when possible. My Reports uses `deleteOwnedReport`, which removes Cloudinary report assets and related claim subcollections before deleting the report. These signed flows are not active until the required Functions, Cloudinary presets, API key, and Secret Manager secret are configured and deployed.

```powershell
cd functions
npm install
npm test
npm run check
cd ..
```

Security rules tests run against the emulator:

```powershell
npx --yes firebase-tools@latest emulators:exec --only firestore --project demo-lostfoundai --non-interactive "npm --prefix functions run test:rules"
```

The Functions tests and Firestore emulator tests can still be run locally as shown above. A successful emulator test does not verify the live project.

## Live backend status

The Firestore rules and indexes—including moderation flags, claim-chat access, private FCM token registration, and recipient-only notification reads/updates—were deployed to `lostfoundai-25922`. Matching, match notifications, claim/chat push delivery, and signed Cloudinary Functions remain source-only until the project's billing plan and Cloudinary configuration are addressed. The Android signed-upload path is explicitly disabled by default; the current demo path remains unsigned. A successful build or emulator test does not verify live flows.

## Known limitations

- The default Cloudinary demo mode uses unsigned uploads with client-side restrictions that can be bypassed; abuse of a leaked/public preset can consume the Cloudinary allowance.
- Firestore rules allow report owners to write a media list of up to eight entries on their own draft; they cannot authoritatively verify each array entry or that it corresponds to an actual Cloudinary asset without a trusted backend.
- Community browsing intentionally shows active reports only; draft and non-active reports are not public.
- Match scoring is deterministic text/category/location/date/color similarity—not an AI model. The server trigger is implemented but not deployed; the app retains an on-device fallback.
- Contact sharing is limited to the claimant and finder on an approved claim and requires each person to opt in. Calling works with local or international numbers; WhatsApp requires a country code. In-app chat uses Firestore. Push delivery requires deployed Functions and notification permission.
- Admin claim review requires a trusted operator to assign the Firebase Auth custom claim; app users cannot grant themselves admin access.
- The report map displays only approximate coordinates embedded in `location`; reports with text-only locations are intentionally omitted for privacy. Admin hiding removes a report from active Firestore results but cannot erase Cloudinary assets without the trusted signed backend.
- Report editing preserves existing media but does not replace it. In the default demo mode, deleting a report leaves Cloudinary assets behind; the optional signed backend removes report media and related claim subcollections.
- Authentication, Firestore, claim, and upload workflows have not been exercised end-to-end with live accounts. Do not treat a successful build or rules-emulator test as live integration verification.
- No Android device/emulator is connected in this workspace, and push sending cannot be verified until the notification Functions are deployed.
- Node 22 is the configured Cloud Functions runtime. The local environment uses Node 25 and prints an engine warning during dependency operations.
