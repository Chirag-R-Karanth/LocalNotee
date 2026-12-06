# DECISIONS (locked)

Every row is final. The agent must not reopen any of them. A human changes a row only by editing this file.

## Platform and build

| ID | Decision |
|---|---|
| D01 | Language Kotlin. UI Jetpack Compose + Material 3, except the page canvas (D10). |
| D02 | Single Gradle module `:app`. Package root `com.localnote.app`. No feature modules. |
| D03 | minSdk, compileSdk, targetSdk, AGP, Kotlin, Compose BOM versions: whatever the baseline template has. Never change them. |
| D04 | No DI framework, no Room, no Navigation library, no kotlinx.serialization, no Coil, no Hilt, no androidx.ink in Phases 1-6. |
| D05 | No INTERNET permission, ever. `tools/check_no_internet.sh` enforces it. |
| D06 | `android:allowBackup="false"`. |
| D07 | Activity handles config changes itself: `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode"`. The Activity is never recreated on rotation. |
| D08 | Orientation: unlocked. |

## Architecture

| ID | Decision |
|---|---|
| D09 | State holders are plain Kotlin classes using Compose `mutableStateOf`, held in `AppState` created in `LocalNoteApp : Application` and accessed via `(application as LocalNoteApp).appState`. No ViewModel library. |
| D10 | The page canvas is a custom Android `View` (`PageCanvasView`) embedded with `AndroidView`. Reason: raw `MotionEvent` access (tool type, pressure, cancel flags). |
| D11 | MVP editor shows ONE page at a time with prev/next navigation. Continuous scroll is out of scope. |
| D12 | PDF rendering: `android.graphics.pdf.PdfRenderer`. One page open at a time, accessed only from one single-thread executor. |
| D13 | On PDF import, the file is COPIED to `projects/<id>/source.pdf` in app-private storage. The original URI is not retained in Phases 1-6. |
| D14 | Serialization: `org.json` (Android built-in). JVM tests use `testImplementation("org.json:json:20240303")`. |
| D15 | Coordinates: PDF points (1 pt = 1/72 inch), origin top-left of the page, x right, y down. Stored coordinates are NEVER screen pixels. |
| D16 | All IDs are `UUID.randomUUID().toString()`. |
| D17 | Models are immutable Kotlin `data class`es. Edits produce copies. |
| D18 | Every project mutation is a `Command`. Undo/redo stacks are in memory only (cleared when a project is closed). |
| D19 | Every state change, including undo and redo, is journaled as a FORWARD op (`add_stroke` or `remove_elements` in Phase 2). Ops are idempotent. |
| D20 | Disk I/O only on `Services.io` or the `ProjectWriter`/`PageRenderer` executors. Never on main (sole exception: `flushBlocking` in `saveNow` and `shutdown`). App logic uses executors + `Handler`, NOT coroutines. The only coroutine use allowed is `rememberCoroutineScope` for Snackbars and `LaunchedEffect`. |
| D21 | Errors never crash the app. Show a Snackbar with the text from DESIGN_SPEC strings and log with `Log.e`. |
| D22 | Blank page default size 595 x 842 pt (A4). |
| D23 | Zoom limits: min = fit-to-width scale, max = 8 x fit-to-width scale. |
| D24 | Input mapping (Phase 2): `TOOL_TYPE_STYLUS` and `TOOL_TYPE_MOUSE` draw/erase. `TOOL_TYPE_FINGER` pans (1 finger) and pinch-zooms (2 fingers). The "finger draws" toggle arrives in Phase 3. |
| D25 | Pressure to width: `width = baseWidth * (0.4 + 0.6 * pressure)`. If the device reports pressure of exactly 1.0 for every event, that yields constant width. Correct. |
| D26 | Stroke smoothing: none at capture; renderer draws segment by segment with round caps. |
| D27 | Point decimation: drop a point if it is closer than 0.5 pt (page space) to the previous kept point. Always keep the first and last point. |
| D28 | Compaction (snapshot rewrite + journal truncate): every 50 journaled ops, on `onStop`, and when closing a project. |
| D29 | PDF export design (Phase 7, not before): working state stays in app storage. Export writes a temp file, verifies, then copies to the user-chosen destination. Standard PDF annotations plus a private data stream. |

| D30 | Icons: only icons from `androidx.compose.material.icons` CORE set (e.g. `Icons.Default.Add`, `Icons.AutoMirrored.Filled.ArrowBack`). No `material-icons-extended` dependency. Where no core icon exists use these text glyphs: pen `✎`, highlighter `▮`, eraser `⌫`, undo `↶`, redo `↷`, prev `‹`, next `›`. |

## Code style

- Files: one top-level public class per file, file named after it.
- Classes `PascalCase`, functions/properties `camelCase`, constants `SCREAMING_SNAKE_CASE`, packages lowercase.
- Max function length ~40 lines. Max file ~300 lines. If a task needs more, STOP.
- 4-space indent, no wildcard imports, no unused imports.
- Log tag is always the constant `LocalNote`.
- Strings shown to users go in `res/values/strings.xml`; keys listed in DESIGN_SPEC.
- Test classes: `<ClassName>Test` in the same package under `app/src/test/java/...`. Test names: backtick sentences, e.g. `` `erase removes only intersected strokes` ``.

## Pivot phase setup

- Keep the existing native Compose application and Gradle wrapper on the new branch.
- Use Room with KSP for generated database code. KSP is a build-time plugin and does not ship in the app.
- Keep Android SDK and Gradle caches outside the checkout.
- Target Android API 37, the latest stable major SDK. Update AGP and Gradle for API 37 support and retain the existing Kotlin Android plugin configuration.

## Pivot data and library

- Create each notebook with a blank A4 page in the same Room transaction. A single library screen orders notebooks by most recent update, with explicit Rename and Delete actions.
- Save notebook actions immediately on confirmation. Stroke editing uses a 400 ms autosave window with a lifecycle flush on pause and stop.
- Give each stroke blob an immutable UUID. Sync its contents and directory before Room commits the reference. Room uses a rollback journal and fully synchronous commits. After a successful transaction, reclaim obsolete files. The next file mutation also collects unreferenced files left by earlier interruptions.
- Encode interleaved x, y, pressure, and elapsed milliseconds as exact IEEE-754 float bit patterns. Use per-component deltas, ZigZag varints, a versioned header, and a checksum.

## Pivot ink slice

- Use stable AndroidX Ink 1.0.0 for native stroke authoring and rendering. AndroidX Ink selects its supported rendering backend for the device. The ballpoint uses a constant-width stock marker brush.
- Open the first page of a notebook. Fit the page initially, then apply two-finger zoom between 0.5× and 8× relative to the fit and pan within the page bounds.
- Finger drawing starts enabled. A stylus gets priority during hover or contact. The finger-draw control affects the current app session.
- Keep undo and redo per open editor session. Replay stroke commands through the same autosave pipeline used for new ink.

## Pivot drawing tools

- Use stock AndroidX Ink for ballpoint, fountain, and highlighter. Draw committed highlights with multiply blending before the other annotations. PDF background composition belongs to Phase 4.
- Use Canvas paths and grain for calligraphy and pencil because stable AndroidX Ink exposes stock brush families but restricts custom family construction. Use Graphics Core's front buffer on Android 10 and newer and the regular Canvas on Android 8 and 9.
- Store explicit and recognized shapes as vector outlines in the existing Room shape table. Persist shape edits and stroke edits in the same autosave transaction.
- Use a 500 ms hold for shape recognition. Lasso movement uses drag and its toolbar applies discrete scale and rotation steps. Pen presets, the internal clipboard, and gesture options live in the current app session.

## Pivot pages and PDF

- Keep the original PDF's persisted read URI. A nullable page-level URI lets copied pages retain the source PDF when moved between notebooks. Room migration 1→2 adds the URI and the extendable-paper flag.
- Render PDF pages through Android PdfRenderer with a 24 MiB bitmap cache. The editor prefetches adjacent pages, and the thumbnail strip and continuous browser request smaller images as they become visible.
- Use native PdfDocument for flattened export through the Storage Access Framework. Rasterize imported PDF backgrounds and draw current annotations over them. The suggested export filename ends in “- annotated.pdf”.
- Extend infinite paper in page-sized increments as the user pans to the bottom. Export extended pages as consecutive PDF sheets.
- Use editable single-page view and a continuous page browser that opens the tapped page for editing.

## Pivot page objects

- Persist sticky notes, text boxes, and images in the same Room transaction as stroke and shape edits. Add text rotation in schema version 3. The drawing command history includes object edits.
- Place objects by tapping the page. Selection supports drag, discrete resize and rotation controls for text and images, and lasso operations. Comments and bookmarks jump to the associated page.
- Keep read access to an image chosen through the Android picker. Capture camera images into app-private storage through FileProvider. Draw objects into the flattened export.
- Parse PDF outlines locally with bounded memory. Recognize page destinations and standard uncompressed or Flate-compressed object streams. The panel is available when the parser resolves outline entries.

## Phase 6 audio

The foreground microphone service writes AAC to a private M4A file. It publishes a recording session once Room has the clip row, so ink autosave can reference the clip immediately. Stroke offsets use Android's monotonic clock and the elapsed time in the stroke samples. Imported audio is copied into private storage so playback remains available offline if the source moves. Playback uses platform audio focus and stops when focus is lost.

## Phase 7 study and backup

Study material belongs to one notebook. Room stores one versioned record per notebook and updates it transactionally, including flashcard review state. The FSRS scheduler uses 17 fixed weights, 90% target retention, and a 10-minute relearning interval. A flashcard can attach the bounding region of elements selected on the page. Mind map positions and colors live in the node tree. External study JSON describes content and supplies no private review state.

Restore creates a separate notebook with fresh IDs and imported media in private storage. The archive includes original PDFs so restored notebooks can render independently of the original document permissions.

## Phase 8 settings and export

App theme, paper appearance, and input preferences live in private settings. Dark paper changes the editor presentation and leaves export colors unchanged. Inverting PDF artwork is an independent setting. Folders are named groups of notebooks. The library creates a group when a notebook is moved into it and lists recently opened notebooks by last-opened time.

PNG export uses a 2,400-pixel maximum page dimension to cap bitmap memory. Android's PDF writer flattens ink, shapes, text, and images. The alternate PDF export appends standard text annotations for sticky notes to the generated PDF's cross-reference table.

The release build enables code and resource shrinking. Supply LOCALNOTE_KEYSTORE, LOCALNOTE_STORE_PASSWORD, LOCALNOTE_KEY_ALIAS, and LOCALNOTE_KEY_PASSWORD to sign locally. When those variables are absent, Gradle builds an unsigned release artifact.

The optional Compose-specific symbol map is disabled so the release build can run with the offline Gradle cache. R8's standard obfuscation map remains available.
