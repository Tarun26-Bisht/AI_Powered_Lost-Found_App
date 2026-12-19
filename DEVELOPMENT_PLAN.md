# Development Plan

## Project inventory

- **Application:** `LostFoundAI`, Android application ID `com.example.lostfoundai`.
- **Android code:** Java only, in `app/src/main/java/com/example/lostfoundai/`.
- **Build configuration:** Gradle Kotlin DSL; Android Gradle Plugin 9.3.3, Gradle wrapper 9.5.0, Java source/target compatibility 11, Android `compileSdk` 37, `targetSdk` 37, and `minSdk` 24. The Gradle daemon is configured for JDK 25.
- **Android structure:** One `app` module, with 12 Activities, one XML layout per screen, shared drawable/value resources, focused matching unit tests, and an existing example instrumentation test. There are no Fragments, navigation graph, adapters, or separate data/repository layer.
- **Firebase configuration:** Google Services plugin and `app/google-services.json` are present. The app uses Firebase Authentication, Cloud Firestore, and unsigned Cloudinary uploads. Firestore rules and indexes, including claim-chat, notification, and private FCM-token rules, are deployed. Matching and notification sender Functions, plus the optional signed-upload Functions, are not deployed. The user confirms Google sign-in works with their current Firebase setup.
- **Backend folder:** `backend/` contains only a Python virtual environment; it has no first-party backend implementation. The Firebase Functions backend lives in `functions/`.
- **Other project files:** `README.md`, `DEVELOPMENT_PLAN.md`, `firebase.json`, `firestore.rules`, and `firestore.indexes.json` are present. `local.properties`, IDE state, Gradle caches, and build outputs are environment/generated files and are not application source.
- **Archive:** The supplied ZIP contains 26,472 entries, including extensive Gradle/build/cache content. The working project already exists in the configured workspace, so the archive was inspected by listing metadata only and was not extracted.

## Existing structure

```text
.
├── app/
│   ├── build.gradle.kts
│   ├── google-services.json
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/example/lostfoundai/  # Activities
│       │   └── res/                           # layouts, drawables, values
│       ├── test/                              # placeholder unit test
│       └── androidTest/                       # placeholder app-context test
├── backend/
│   └── .venv/                                 # no project backend source
├── functions/                                 # Firebase callable functions and tests
├── firestore.rules
├── firestore.indexes.json
├── firebase.json
├── README.md
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
└── *.gradle.kts
```

### Screens and current responsibilities

- `MainActivity`: splash screen and authentication-aware routing to login or home.
- `LoginActivity`: Firebase email/password and Google Credential Manager sign-in, plus password-reset email.
- `SignupActivity`: Firebase email/password account creation and Google sign-in with `users/{uid}` profile creation.
- `HomeActivity`: displays active community report counts and a recent-report feed; opens lost/found forms, community search, My Reports, and profile.
- `ReportLostActivity` / `ReportFoundActivity`: collect report fields, select/preview multiple images and videos, upload media to Cloudinary, fill an approximate area from foreground location, or choose report locations in the in-app OpenStreetMap picker.
- `SearchActivity`: searches active and the signed-in user's reports with text/category/location/status/date filters.
- `ItemDetailsActivity`: displays report fields and media, opens report locations in an installed map app/OpenStreetMap, shows user-facing status/match stages, and provides candidate matches, claim submission/review, and private report-flag controls.
- `MyReportsActivity`: reads the signed-in user's reports, filters by type, edits report fields, and deletes owned reports. With the optional signed backend enabled, deletion also removes report media and related claim subcollections; the default free-demo mode retains the direct Firestore delete.
- `MyClaimsActivity`: displays the signed-in user's claims and their current status.
- `ProfileActivity`: reads and edits the user's profile, uploads a profile photo, logs out, and clears Credential Manager state.
- `CurrentLocationHelper` / `GoogleAuthHelper`: shared, user-initiated location and Google authentication flows.
- `ReportsActivity` / `ReportMapActivity`: displays live community counts, filtered search links, and an OpenStreetMap map of active reports with approximate reported-location pins.
- `AdminDashboardActivity`: custom-claim-protected moderation overview with active-report/pending-claim/open-flag counts, flag review, safe listing hiding, and a link to the existing claims-review screen.

## Existing Firestore shape inferred from client code

The app's current writes and user-provided live examples show:

- `users/{uid}`: `name`, `email`, `phone`, `createdAt`, and `updatedAt`; inspected live profiles also contain a `role` string. The profile role is immutable and is not used for authorization.
- Existing reports use `userId`, `type` (`lost` or `found`), `itemName`, `category`, `description`, `location`, `date` (a display string), `status`, and `createdAt`; found reports may include `currentLocation`. Inspected live examples also contain legacy `mediaUrls` and `mediaPublicIds` arrays. New submissions use `draft` during uploads, then `active`.
- `claims/{claimId}` references a found report and claimant; new claims also keep the verified report-owner UID. Private verification remains in `private/verification`. Each participant may create `contacts/{uid}` with a phone number only after approval and only by explicit opt-in.
- `matches/{matchId}` stores report IDs, an explainable score, and reasons. Only trusted Functions write matches; signed-in clients may read suggestions.
- `moderation_reports/{reportId}/reporters/{uid}` stores one bounded flag per reporter/report pair. Only the reporter and trusted admins can read it; only an admin can dismiss a flag or mark it removed.

The implementation preserves this existing `reports` collection and its `type` discriminator rather than creating parallel `lost_items` and `found_items` datasets. Readers tolerate legacy media URL arrays and rules allow legacy fields to remain unchanged during edits. Do not perform a destructive migration without inspecting the actual project data and obtaining approval.

## Features already present

- Firebase email/password account creation and login, including basic input validation.
- Credential Manager Google sign-in on login and signup, with Firebase ID-token authentication, first-login profile creation, and credential-state clearing on logout. The user confirms sign-in works in their current Firebase project.
- Profile photo selection/upload with Cloudinary and owner-only Firestore `photoUrl`/`photoPublicId` fields. An optional signed upload path is wired for the photo; the default unsigned setup does not delete the previous Cloudinary asset when a photo is replaced.
- Foreground approximate-location autofill, in-app OpenStreetMap location selection, and external map opening without a Maps SDK key or billing account.
- Firebase password-reset request.
- User profile document creation/display and name/phone editing.
- Draft-first lost/found reporting, direct camera photo capture, multiple image/video selection, unsigned Cloudinary uploads with client-side type/size checks, and remote media display. An optional signed Functions upload/finalization path is wired but disabled until backend configuration and deployment.
- User-specific report retrieval, text editing, and Firestore report deletion; optional signed-backend deletion also cleans up Cloudinary report media and claim subcollections.
- Recent-first report search with text, category, location, status, and exact-date filters.
- A live community dashboard and report-category landing screen with counts, recent reports, image previews, and browse navigation.
- A community report map with All/Lost/Found filters, custom report pins, OpenStreetMap attribution, and privacy-limited approximate coordinates.
- A refreshed home dashboard with a blue welcome header, profile avatar, lost/found action cards, active-report filters, image-led feed cards, and icon-based bottom navigation.
- A tested explainable matching heuristic with candidate review links, plus a Functions trigger that persists match suggestions in `matches`. The trigger is implemented but requires a billing-enabled Firebase deployment.
- Private claim verification submission, status viewing, report-owner review transitions, and approval-gated phone sharing. Local numbers can be called; WhatsApp requires an international number with country code.
- Found-report owners can open pending claims from My Reports; the claim review dialog exposes explicit Approve and Reject actions.
- Submitted claims include Firestore-backed in-app messaging for the claimant and finder, with participant-only read/create rules and immutable, bounded messages. Rejected claims cannot chat. FCM token registration, a notification inbox, claim/chat notification Functions, and recipient-specific match notification source are implemented; push delivery awaits Functions deployment.
- A custom-claim-protected admin dashboard reviews one-time user flags, displays activity counts, and can hide a listing from active community queries without destroying report history.
- Claimants can delete pending claims, including orphaned claims left after a found report is deleted; the private verification document is removed first.
- Lost/found reports accept an optional color, which is searchable and displayed in report details. Both client and Functions matching heuristics use color only when both reports provide it, preserving scores for legacy records.
- Firestore rules for contact exchange, match reads, claim chat, recipient-only notifications, and private FCM tokens are tested locally and deployed.

## Incomplete or unverified features

- Live end-to-end authentication, report visibility, Cloudinary upload, FCM delivery, and admin-account tests remain outstanding. Unsigned presets are configured for the local free-demo path. Signed report and profile-photo upload/finalization/deletion callables are wired but disabled pending Cloudinary secret/preset configuration and a billing-enabled Functions deployment.
- Google sign-in has been confirmed working by the user; this environment has not independently verified it against a live device.
- Location permission, reverse-geocoding, OpenStreetMap tile loading, and external map launching still need a device/emulator smoke test. Selected coordinates are rounded and embedded in the report's existing location text field; no separate raw-coordinate fields are stored.
- Dashboard and Search show active public reports; Search also loads the signed-in user's reports. Pagination and large-dataset scaling remain future work.
- Matching is a deterministic heuristic, not machine learning; server-side generation is implemented but not deployed, and the Android app retains an on-device fallback.
- FCM token registration and notification inbox UI are implemented. The Functions source creates notifications and sends FCM messages for match/claim/chat activity; delivery needs deployed Functions and live project configuration.
- The new moderation rules and collection-group index pass emulator tests and are deployed to the existing Firebase project. Cloudinary asset deletion on an admin hide action is intentionally not attempted from the Android client.
- The admin dashboard and claims-review screen are custom-claim-protected. A trusted operator still needs to grant the Firebase Auth `admin` claim.
- Existing media is preserved during text edits; individual media replacement/deletion UI is not implemented. In the default free configuration, deleting a report leaves Cloudinary assets behind; the optional callable handles report-level cleanup when enabled.
- Unsigned upload format and size checks run in the Android client and can be bypassed; this setup is for a limited demo only.
- Firestore rules restrict report media to owner-edited drafts and at most eight entries, but do not validate each media entry because Firestore rules cannot safely iterate the array within the expression budget.
- The notification inbox and administrator claim-review screen are implemented. Push delivery still needs the sender Functions deployed, and administrator access still needs a trusted operator to assign the custom claim.
- No live Firebase/Cloudinary integration tests have been run.
- No end-to-end UI test suite exists; matching unit tests and Firestore emulator rules tests cover selected behavior only.

## Backend and data requirements

1. Keep Firebase Authentication as the identity source; use the authenticated UID as `userId`.
2. Keep `users/{uid}` for public profile fields. Never permit a user to write or alter their own role/admin status.
3. Extend `reports/{reportId}` with validated `color` (optional), `media` (array of `{secureUrl, publicId, mediaType, uploadedAt}`), and `updatedAt`; retain `type`, `date`, `currentLocation`, and other existing fields for compatibility.
4. Add `claims/{claimId}` with report reference, claimant UID, status (`Pending`, `Under Review`, `Approved`, `Rejected`, `Returned`), timestamps, and verification details stored so only the claimant and authorized reviewers can read them.
5. Add `matches/{matchId}` only for explainable candidate pairs/scores and review state; never treat a match as proof of ownership.
6. Store claim messages under `claims/{claimId}/messages/{messageId}` with participant-only access after claim submission, an authenticated sender UID, bounded text, and server timestamps. Add notifications only when delivery is implemented; keep FCM tokens private to their owner.
7. Enforce authentication, ownership, field validation, private claim access, and admin roles in Firestore rules. Rules must not be unrestricted.
8. The free configuration uses unsigned direct Cloudinary uploads. Never place the Cloudinary API secret in Android code. Move to signed uploads through a trusted backend before production use.
9. Keep media exclusively in Cloudinary. Validate type and size in the client for prototype usability, save only HTTPS Cloudinary URLs and public IDs in Firestore, and understand that these checks are not authoritative without a trusted backend.
10. Query only the fields needed for search and matching. `firestore.indexes.json` contains the claims lookup composite index; report any required Firebase-console/deployment steps.

## Files expected to change

- **Android build/config:** `app/build.gradle.kts`, `gradle/libs.versions.toml`, and, only if required, `app/src/main/AndroidManifest.xml`.
- **Existing screens:** `MainActivity`, `LoginActivity`, `SignupActivity`, `HomeActivity`, `ReportLostActivity`, `ReportFoundActivity`, `SearchActivity`, `ItemDetailsActivity`, `MyReportsActivity`, and `ProfileActivity`; preserve the existing XML design and change layouts only where a missing control/state is needed.
- **Shared app logic:** add focused Java model/repository/service classes under `app/src/main/java/com/example/lostfoundai/` for report persistence, Cloudinary uploads, and explainable matching rather than duplicating Firestore logic across Activities.
- **Focused tests:** replace/add tests under `app/src/test/java/com/example/lostfoundai/` for new pure matching/validation behavior; add emulator/device checks only where Firebase or Android APIs require them.
- **Firebase backend/config:** `firebase.json`, `firestore.rules`, `firestore.indexes.json`, and the `functions/` package are present as local, undeployed templates.
- **Documentation:** `README.md` documents the current Firebase, Cloudinary, Functions, security, and test setup.

## Implementation sequence

1. **Baseline and environment:** validate the Android build, verify the existing Firebase project/configuration and current live data/rules before any schema deployment, and request the Cloudinary cloud name/upload preset choice when media integration begins.
2. **Foundation and authentication:** introduce shared data access/model helpers, authentication-aware launch routing, retain the signup session after successful profile creation, and implement profile editing without changing the existing screen design.
3. **Reports and security:** harden create/read/update/delete for lost and found reports, preserve legacy documents, define Firestore ownership/privacy rules and required indexes, and make “My Reports” actions operate only on the current user's reports.
4. **Media:** direct unsigned Cloudinary Android uploads with client-side format/size checks, multiple selection, progress, previews, Firestore media references, and remote gallery are implemented for the free demo path. Server-enforced restrictions and automatic asset cleanup require a paid/trusted backend.
5. **Search and matching:** text/category/location/date/status filters and recent reports are implemented; deterministic explainable candidate scoring and review links have unit coverage.
6. **Claims, moderation, and contact exchange:** private claim submission/review, approval-gated participant contact sharing, Firestore-backed in-app messaging, match notifications in Functions source, user flags, and admin review UI are implemented. The tested moderation rules/indexes are deployed to the existing project; notification delivery requires deploying Functions.
7. **Verification and delivery:** Android build/unit tests, Functions tests, and Firestore rules emulator tests pass. Deploy server-side matching, notification, or signed-upload Functions only after reviewing the Firebase billing and Cloudinary configuration; live device tests remain outstanding.

## Baseline verification

An earlier `:app:testDebugUnitTest :app:assembleDebug` attempt failed during Gradle's Android JDK image transform because the configured daemon runtime pointed to a VS Code JRE without `bin\\jlink.exe`. Gradle daemon criteria now select the installed Oracle JDK; the latest build and unit-test run completed successfully in the workspace.

## Work completed after inspection

- Updated `MainActivity` to route an existing authenticated user to the existing home screen and remove its splash callback when destroyed.
- Updated successful registration to keep the new Firebase session active and open the existing home screen.
- Replaced the profile-edit placeholder with a Firestore-backed name/phone editor using the existing `users/{uid}` document.
- Configured Gradle daemon criteria to select the installed Oracle JDK rather than the VS Code runtime without `jlink`; the normal workspace `:app:testDebugUnitTest :app:assembleDebug` build now succeeds.
- Added authenticated Cloudinary signature, asset-finalization, media-deletion, and owned-report deletion Functions with starter Firestore rules. These are local templates only.
- Wired both report forms to draft-first multi-media upload flows and added remote media playback/gallery in item details.
- Added report editing/deletion, category/location/status/exact-date search filters, and a unit-tested explainable matching heuristic.
- Replaced static community report samples with live Firestore counts and lost/found-filtered navigation; connected profile report/claim shortcuts and privacy information.
- Fixed found-report editing so existing media need not be reselected, and made the lost-report match action scroll to its suggestions.
- Made signup retry profile persistence when Auth account creation succeeded but the initial Firestore profile write failed.
- Added Google Credential Manager login/signup and Firestore profile creation, plus logout credential-state clearing. The existing Firebase OAuth configuration still needs the console steps documented in `README.md`.
- Added one-tap approximate location autofill, an in-app OpenStreetMap picker for lost and found locations, and no-key external map links; the app does not use Google Maps Platform or require billing for these features.
- Added claim submission with private verification text and report-owner status review; notification and admin flows were subsequently added.
- Added opt-in phone sharing and WhatsApp/dialer actions for both participants after claim approval, with claim-scoped Firestore rules.
- Added a server-side Functions trigger that persists explainable lost/found match scores and removes stale matches. The trigger requires deployment on a billing-enabled Firebase plan; it is not a trained AI model.
- Reworked the home dashboard to show live lost/found counts, recent active community reports with Cloudinary image previews, and direct Browse/See all navigation.
- Deployed Firestore rules and indexes, including approved-claim contacts, report-match reads, private FCM tokens, and recipient-only notifications, to the existing Firebase project.
- Added an FCM-backed notification inbox and admin claim-review screen, plus a trusted custom-claim management script. The Functions sender and signed Cloudinary functions are not deployed.
- Added the approximate community report map, report flag submission, custom-claim-protected moderation dashboard, status labels, and idempotent recipient-bound match notifications in Functions source.
- Deployed the tested Firestore moderation rules and collection-group index to `lostfoundai-25922`. Android unit tests/debug build, Functions tests/checks, and Firestore emulator rules tests pass; live device and Functions delivery checks remain outstanding.
- Android build/unit tests, Functions tests, and all 15 Firestore emulator rule tests passed. Live authentication, Firestore report browsing, notifications, and Cloudinary uploads have not yet been tested end-to-end on a device.
