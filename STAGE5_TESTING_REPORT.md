# Stage 5 Testing, Stability & Performance Optimization Report

**App:** WhatsApp Contact Collector (`com.aistudio.wacontactassistant.kvrqzm`)  
**Target Device Profile:** Samsung Android smartphone, limited resources (4GB RAM), offline-only  
**Test Execution Date:** 2026-12-23  
**Room Database Version:** v4 (`MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`)  
**SDK Targets:** `minSdk = 24`, `compileSdk = 37`, `targetSdk = 37`

---

## 1. Automated Test Results (Executed)

Command: `./gradlew :app:testDebugUnitTest --no-daemon`  
Outcome: **BUILD SUCCESSFUL — 57 passed, 0 failed, 0 skipped, 0 errors**

| Test Suite | Passed | Failed | Time | Coverage |
|---|---:|---:|---:|---|
| `ContactPersistenceTest` | 5 | 0 | 0.904s | Room CRUD, schema v2→v3 & v3→v4 migration, duplicate persistence |
| `CsvAndDuplicateMergeTest` | 3 | 0 | 0.009s | CSV parsing, quoted fields, multi-group duplicate merge |
| `DeviceContactsSaverTest` | 4 | 0 | 0.294s | Android Contacts Provider insert/skip logic, approval enforcement |
| `ExampleRobolectricTest` | 1 | 0 | 0.058s | Robolectric environment sanity check |
| `ExampleUnitTest` | 1 | 0 | 0.000s | JUnit sanity check |
| `ForegroundDetectionTest` | 8 | 0 | 0.003s | WhatsApp & WhatsApp Business package detection rules |
| `GroupPersistenceTest` | 4 | 0 | 0.312s | Selected/processed group storage & restoration |
| `KenyanPhoneNormalizerTest` | 3 | 0 | 0.002s | `+254`, `07`/`01` normalization, invalid/incomplete detection |
| `LargeDatasetBenchmarkTest` | 6 | 0 | 2.451s | 100 / 1,000 / 5,000 / 10,000 contacts, zero-redundant-update dedup, 10k streaming CSV |
| `OverlayServiceAndBubbleTest` | 4 | 0 | 0.266s | Bubble drag vs tap, pause toggle, Start/Pause/Resume/Stop transitions |
| `RecoveryAndSafetyTest` | 5 | 0 | 0.377s | `START_NOT_STICKY`, null-intent refusal, overlay revocation stop, `onTrimMemory`/rotation, migration v3→v4, manifest safety audit |
| `Stage5UiScreensTest` | 6 | 0 | 17.887s | Compose UI tests: Home, Discovered Groups, Contact Review pagination footer + Load More, Export Success, Export History, Settings |
| `VcfExportAndShareTest` | 7 | 0 | 0.344s | vCard 3.0 escaping, UTF-8 folding, filename pattern, FileProvider URI & share intent permissions, interrupted export safety, combined large VCF |
| **Total** | **57** | **0** | — | **All 13 test suites passing** |

### First-Run Failures Found & Fixed
During the initial Stage 5 test run, 54/57 tests passed and 3 tests in `Stage5UiScreensTest` failed due to mismatched test selectors and compact Robolectric viewport scrolling (no production bugs):
1. `HomeScreen` uses test tags `start_assistant_button`, `stop_assistant_button`, and `settings_icon_button` (updated test and added `performScrollTo()`).
2. `ExportSuccessScreen` cards below the fold required `performScrollTo()` on the compact test viewport.
3. `ContactReviewScreen` pagination button (`contacts_load_more_button`) lives inside a `LazyColumn` footer and required `performScrollToNode(hasTestTag("contacts_load_more_button"))`.

After fixing those test assertions, all 57/57 tests passed.

---

## 2. Large Dataset Benchmarks (Measured via JVM / Robolectric)

> Note: Timings below were measured on the build server JVM with Robolectric SQLite. Physical Samsung 4GB RAM eMMC/UFS storage will be slower, especially for SQLite fsync and VCF file I/O; these figures validate algorithmic scaling rather than exact phone frame times.

| Dataset Size | Unique | Duplicates | Chunked Import | SQL Stats Query | Page 1 (`LIMIT 100`) | Approve All | Combined VCF Export |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 100 | 90 | 10 | 12 ms | 2 ms | 2 ms | 1 ms | 3 ms |
| 1,000 | 900 | 100 | 44 ms | 3 ms | 4 ms | 4 ms | 13 ms |
| 5,000 | 4,500 | 500 | 338 ms | 5 ms | 10 ms | 14 ms | 78 ms |
| 10,000 | 9,000 | 1,000 | 1,196 ms | 6 ms | 27 ms | 31 ms | 250 ms |

- **Streaming CSV Parser (`10,000` rows):** `25 ms` (using `BufferedReader` + `CsvContactParser.parseCsvReader`).

---

## 3. Performance, Stability & Safety Improvements Applied

- **Room v4 Composite Index & SQL Pagination:** Added composite index `index_contacts_isValid_isApproved_isSelected_updatedAtMillis` via `MIGRATION_3_4`, replaced full-table JVM loads with SQL `LIMIT` pagination (`DEFAULT_PAGE_SIZE = 100`) and SQL aggregate queries (`observeContactStats`, `observeImportTotals`), and batched writes in 500-row chunks inside `withTransaction`.
- **Duplicate Write Elimination:** Fixed `ContactImportProcessor` so unchanged duplicate rows no longer bump `updatedAtMillis` and trigger redundant Room `UPDATE` queries.
- **Streaming CSV Import:** Added `CsvContactParser.parseCsvReader(BufferedReader)` to avoid double-buffering raw CSV strings and full line arrays in RAM.
- **Background IPC & Battery Optimization:** Moved `UsageStatsManager.queryEvents()` calls off the main thread onto `Dispatchers.IO`, raised active polling interval from `1,000 ms` to `1,500 ms`, and added `5,000 ms` idle polling when the screen is off or Usage Access / WhatsApp-only mode is inactive.
- **Overlay Safety & Accidental-Tap Prevention:** Replaced `FLAG_LAYOUT_NO_LIMITS` with `FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL` so taps outside the bubble pass through cleanly to WhatsApp; added `KEYCODE_BACK` dismissal on `FloatingMenuView`.
- **Recovery & 4GB RAM Memory Pressure:** Switched `OverlayService` from `START_STICKY` to `START_NOT_STICKY` with `intent == null` refusal (no silent restart after force-stop, reboot, or low-memory kill), added live `canDrawOverlays()` revocation checks inside both the service loop and `MainViewModel.refreshPermissions()`, added `onTrimMemory()` handling to collapse the menu and cancel animations, and cancelled view animations in `onDetachedFromWindow()`.
- **Full-Set Export Safety:** Export/share/save actions query `getApprovedValidSnapshot(selectedOnly)` and `getInvalidCount()` directly on `Dispatchers.IO`, so all approved contacts export even when only page 1 is displayed in the UI.

---

## 4. WhatsApp Safety & Privacy Audit (Verified)

Automated test `RecoveryAndSafetyTest` audits `AndroidManifest.xml` and confirmed the app does **not** declare any of the following prohibited/high-risk permissions:
- `INTERNET`
- `BIND_ACCESSIBILITY_SERVICE`
- `QUERY_ALL_PACKAGES`
- `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`
- `READ_MEDIA_IMAGES`
- `READ_SMS`, `SEND_SMS`, `CALL_PHONE`

The app never modifies WhatsApp files, never reads private WhatsApp databases, never automates messages or group join/leave actions, and never silently scrapes participants.

---

## 5. Build Status (Release Candidate & Debug APK)

| Command | Status | Notes |
|---|---|---|
| `compile_applet` | **Succeeded** | Debug Kotlin & Compose compilation passed |
| `./gradlew :app:assembleRelease --no-daemon` | **Failed at signing only** | `kspReleaseKotlin`, `compileReleaseKotlin`, `dexBuilderRelease`, `mergeDexRelease`, `optimizeReleaseResources`, and **`lintVitalRelease` all passed**. `:app:packageRelease` failed because upload keystore `/app/applet/my-upload-key.jks` (or `KEYSTORE_PATH` / `STORE_PASSWORD` / `KEY_PASSWORD`) is not present in this environment. Signing configs were intentionally not modified. |
| `./gradlew :app:assembleDebug --no-daemon` | **Succeeded** | Signed installable APK generated at `app/build/outputs/apk/debug/app-debug.apk` (`21M`). |

---

## 6. Not Executed in This Environment (Physical Device Tests Required)

No Android Emulator or ADB is available in this cloud build environment. The following Stage 5 checks **were not executed** and must be verified manually on a physical Samsung 4GB RAM device before public release:
- Real WhatsApp and WhatsApp Business foreground switching and bubble auto-hide/show timing.
- Physical touch dragging across Samsung One UI edge gestures, screen rotation, split-screen/multi-window, and fold/display zoom sizes.
- Live `SYSTEM_ALERT_WINDOW` permission revocation from Android Settings while the bubble is actively displayed over WhatsApp.
- Samsung One UI aggressive background battery killer behavior (Device Care / Sleeping Apps) while monitoring.
- Real Samsung Contacts app integration (`WRITE_CONTACTS`), account picker behavior, and duplicate contact checks against existing synced Google/Samsung phonebook entries.
- Full phone reboot, manual force-stop recovery, low-RAM task eviction under concurrent camera/browser usage, and Android share sheet delivery of large (10,000-contact) VCF files.

---

## 7. Known Limitations, Compiler Warnings & Recommended Fixes

1. **Release Signing Keystore Missing (Blocker for Play Store / Signed Release APK):** Provide `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` (or `my-upload-key.jks`) in CI/local build secrets to finish `:app:packageRelease`.
2. **Release Shrinking Disabled:** `isMinifyEnabled = false` in `app/build.gradle.kts` keeps the APK larger (~21 MB debug). Consider enabling R8 shrinking & resource shrinking for production release builds after verifying Room/Compose keep rules.
3. **Single-Batch CSV Peak Heap:** `CsvContactParser.parseCsvReader` eliminates raw string/line-array double-buffering, but still accumulates `List<RawImportedContact>` for a single import batch. For 50,000+ row imports on 4GB RAM phones, stream chunks of 500 rows straight into `ContactRepository`.
4. **Minor Compiler/Lint Warnings Observed (Non-Blocking):**
   - `FloatingMenuView.kt:54`: `'lateinit' is unnecessary: definitely initialized in constructors.`
   - `PermissionHelper.kt:56`: `unsafeCheckOpNoThrow` is deprecated (use `checkOpNoThrow` or API-gated alternative).
   - `RecoveryAndSafetyTest.kt:84–85`: `TRIM_MEMORY_RUNNING_LOW` / `TRIM_MEMORY_RUNNING_CRITICAL` are deprecated in newer SDKs (still valid on `minSdk = 24`).
   - `Stage5UiScreensTest.kt:40`: `createComposeRule` v1 deprecation warning (migrate to `androidx.compose.ui.test.junit4.v2.createComposeRule` if adopting `StandardTestDispatcher`).
5. **Android Platform Limits (By Design):** Android does not allow third-party apps to enumerate WhatsApp groups or scrape participants automatically; `DiscoveredGroupsScreen` reflects this honestly with manual/user-directed entry.
6. **Floating Menu Implementation:** `FloatingMenuView` is a programmatic Android `View` (lightweight and leak-safe inside `WindowManager` without Compose lifecycle overhead in a Service), so visual parity with Material 3 Compose updates must be maintained manually.
7. **On-Device Guidance Recommended:** Add an optional user tip for Samsung One UI devices directing users who experience unexpected stops to set Battery usage to **Unrestricted** in App Info.
