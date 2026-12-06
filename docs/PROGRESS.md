# LocalNote phase progress

## Phase 0 · Setup

- [x] Existing Android scaffold and Compose theme
- [x] Room configuration, lint configuration, and local verification script
- [x] Architecture, decisions, progress, schemas, and testing documents
- [x] Confirm debug build, JVM test task, and lint
- [x] Install and launch the debug app on Android

Verification: `./gradlew assembleDebug test lintDebug` passed. The initial scaffold has no JVM test sources. The source, merged manifests, and debug APK declare no internet permission. The API 30 emulator rendered the LocalNote starter screen.

Known issue: AGP reports deprecation warnings for the retained Kotlin Android plugin configuration. Software emulation triggered Android System UI timeouts during first boot.

## Phase 1 · Data model and storage

- [x] Implement Room entities, DAOs, and notebook repository
- [x] Implement versioned stroke blobs, transactional publication, and debounced autosave
- [x] Implement notebook creation, rename, and confirmed deletion
- [x] Verify debug build, JVM tests, and lint
- [x] Verify the notebook library and persistence on Android

Verification: `./gradlew assembleDebug test lintDebug` passed with five stroke codec tests. The first Room schema is checked in. An Android API 30 UI smoke test passed for the empty library, create, rename, restart, cancel deletion, and confirmed deletion. A database integrity check confirmed persistence and page cascade deletion.

Known issue: The software emulator showed system-level timeouts, so the final UI check used Android instrumentation.

## Phase 2 · Ink vertical slice

- [x] Blank-page editor with stable AndroidX Ink ballpoint rendering
- [x] Stylus priority, finger-draw toggle, pinch zoom, two-finger pan, and stroke undo/redo
- [x] Connect ink to binary autosave and restore
- [x] Verify debug build, JVM tests, lint, and emulator smoke test
- [ ] Verify physical stylus palm rejection, pen latency, and frame pacing

Verification: `./gradlew assembleDebug test lintDebug` passed with eight JVM tests. The packaged APK has no Internet permission. The Android API 30 smoke test exercised stylus input, undo, redo, two-finger zoom and pan, process restart, and the finger-draw toggle. The reopened editor displayed the stored stroke, and its binary checksum matched.

The user authorized Phase 3. Physical stylus palm rejection, pen latency, and frame pacing remain unverified.

## Phase 3 · Drawing tools

- [x] Implement pen presets, highlighting, stroke erasing, partial erasing, and scratch erasing
- [x] Implement explicit vector shapes, arrows, and draw-and-hold recognition
- [x] Implement lasso editing and command history
- [x] Verify the debug build, unit tests, and app launch

Verification: The latest debug APK passed `assembleDebug`, `test` (17 tests), `lintDebug`, and the Internet-permission check. Android API 30 instrumentation exercised pen drawing, arrow creation, undo and redo, reopening, lasso duplication, and undoing the duplicate. The reopened page contained three original pen strokes and one vector arrow, with a clean SQLite integrity check.

Known issue: The emulator generated Android system ANR dialogs during startup. Physical-device pen latency and frame pacing remain unverified.

## Phase 4 · Pages and PDF

- [x] PDF picker, lazy page rendering, adjacent prefetch, and separate annotations
- [x] Page insertion, duplication, reordering, deletion, copying, thumbnails, and templates
- [x] Native flattened PDF export to a new document
- [x] Verify build, tests, launch, and PDF workflow on Android

Verification: Debug build, lint, 18 JVM tests, and the Internet-permission check passed. Android API 30 reopened a migrated notebook and exercised picking and rendering an original two-page PDF, adding ink, inserting and duplicating a Grid page, reordering and deletion, and exporting. The flattened file has three pages and the original PDF was byte-for-byte unchanged. A SQLite check confirmed the final page order.

Known limitation: Continuous mode browses rendered pages. Tap a page to open its editable canvas. Export rasterizes imported PDF backgrounds.

## Phase 5 · Page objects

- [x] Implement sticky notes, text boxes, and images with durable storage
- [x] Implement comments, bookmarks, and PDF outline navigation
- [x] Integrate editable objects into selection and undo history
- [x] Verify build, tests, launch, and object workflow on Android

Verification: The debug build, lint, 20 JVM tests, and Internet-permission check passed. Android API 30 launched the app, opened an upgraded database, and saved a sticky note, text box, and bookmark. The system picker returned an image, which was placed and committed. A process restart displayed the saved image and reopened the comment and bookmark panels. SQLite integrity passed.

Known limitations: The outline reader handles common PDF outline structures. Physical camera capture remains unverified. The software emulator rejected the immediate canvas tap after picker dismissal. Center placement worked and the image rendered after restart.

## Phase 6 · Audio

- [x] Implement capture in a microphone foreground service and audio file attachment
- [x] Link ink to a recording and add playback from a stroke with a moving highlight
- [x] Verify build, tests, launch, recording, and playback on Android

Verification: Debug build, lint, 20 JVM tests, and the Internet-permission check passed. Android API 30 recorded a private M4A, saved a stroke with a 9,348 ms offset into the 19,696 ms clip, then started playback by tapping the linked stroke. SQLite integrity and foreign-key checks passed.

Pending device checks: Audio audibility, the visual playback highlight, notification stop, audio attachment playback, and interruption handling.

## Phase 7 · Study and backup

- [x] Implement notebook flashcards and FSRS review, quiz, and mind maps
- [x] Implement study JSON import, study prompt export, and notebook search
- [x] Implement notebook backup and restore with embedded media
- [x] Verify build, tests, launch, and the study and backup workflows

Verification: Debug build, lint, 22 JVM tests, and the Internet-permission check passed. Android API 30 upgraded the existing database, found a notebook via a comment, imported study JSON, reviewed a flashcard, answered a quiz question, and opened the mind map. Export and restore produced separate page and notebook IDs. Reopening the restored notebook displayed the embedded image and its comment, and SQLite integrity and foreign-key checks passed.

Pending checks: Manual study creation, crop and study prompt export, malformed JSON, and restore of backups containing ink, PDF, or audio.

## Phase 8 · Polish

- [x] Add app and paper appearance, palm rejection, finger drawing, and gesture settings
- [x] Add folder grouping, favorites, and recent notebooks
- [x] Add image-page import, page PNG export, and PDF comment export
- [x] Configure local release signing and code/resource shrinking
- [ ] Verify debug and release builds, unit tests, launch, and the polish workflow
