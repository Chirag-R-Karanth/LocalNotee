# TESTING

## 1. Levels

| Level | Who runs | What | Command |
|---|---|---|---|
| L1 JVM unit tests | agent + human | pure logic (model, commands, input math, store on temp dirs) | `./gradlew :app:testDebugUnitTest` |
| L2 build + lint + manifest | agent + human | compiles, lint clean, no INTERNET | `bash tools/verify.sh` |
| L3 device checklist | HUMAN ONLY | anything with a screen, pen, PDF, process kill | checklists below |

The agent MUST NOT claim an L3 item passed. It only copies the checklist into its report.

## 2. Rules

1. Every pure-logic class has tests written in the same task that creates it.
2. Tests use `kotlin.test` or JUnit 4 assertions already available in the template (JUnit 4 is). Do not add test libraries other than the `org.json` line in DEPENDENCIES.
3. File-system tests use `java.nio.file.Files.createTempDirectory` and delete it afterwards.
4. Tests are deterministic: no sleeps, no randomness (inject ids and time where needed), no network.
5. Names are backtick sentences describing behavior.
6. A test is never modified to make it pass. See AGENT_RULES.
7. Coverage expectation per pure class: every public function has at least one normal-case test and one edge-case test (empty, single element, boundary).

## 3. Required test cases by component (the task files reference these)

**ProjectJson**: round trip of a project with a PDF page and a blank page; stroke points preserve all four fields; negative ARGB color survives; unknown page op ignored.
**ProjectStore**: create then load equals original; load replays journal ops; torn last line ignored; snapshot write leaves no `.tmp` behind; list returns newest first; corrupt `project.json` throws `ProjectCorruptException`.
**ProjectWriter / journal**: append then load replays ops; torn last line ignored; duplicate `add_stroke` ignored; compaction empties journal and load still returns same project; compaction every 50 ops.
**ViewTransform**: `screenToPage(pageToScreen(p)) == p`; zoomAround keeps focus point fixed; clamp centers small pages; clamp prevents gaps on large pages; zoom limits respected.
**StrokeBuilder**: decimation drops near points; first and last always kept; single tap yields 1-point stroke; pressure copied.
**EraserHitTest**: hit on segment interior; miss beyond radius; single-point stroke; width counted.
**Commands/UndoStack**: apply then inverse equals original project (for AddStroke and RemoveElements, including multi-element removal with indices); redo after undo; push clears redo; undo on empty returns false from `canUndo`.

## 4. Device checklists (HUMAN)

Run the listed ones after the matching task. Write results in the PR/commit message or PROGRESS LOG.

### After T005-T006 (import and library)
- H1: Tap + > Import PDF, choose a 10+ page PDF. A card appears with the right title and page count.
- H2: Kill the app from recents, reopen: the card is still there.
- H3: Long-press card > Delete > the card disappears.
- H4: Choose a non-PDF/corrupt file: Snackbar `Couldn't import that PDF.`, no crash.

### After T007-T009 (viewer)
- H5: Open the PDF: page 1 is visible, sharp, white background, fits width.
- H6: Pinch zoom: the point between your fingers stays put. Max zoom is reasonable, min stops at fit-to-width.
- H7: Drag with one finger pans. Page cannot be dragged out of sight.
- H8: Next/prev buttons work. Page indicator is correct. Go-to-page dialog jumps correctly. Page 1 prev is disabled; last page next is disabled.
- H9: Open a 300+ page PDF, flip 50 pages quickly: no crash, no blank page lasting more than 1 s.
- H10: Rotate the device: same page and zoom stay, no restart.

### After T011-T014 (ink)
- H11: With stylus, draw: ink appears under the tip, no visible lag.
- H12: Pressure changes line width (if the stylus supports it).
- H13: Finger never draws; finger pans and pinches.
- H14: Switch color and width: new strokes use them; old strokes unchanged.
- H15: Highlighter is translucent and does not hide text underneath.
- H16: Eraser removes whole strokes it touches, nothing else. Undo restores them in the original stacking order.
- H17: Undo/redo buttons enable/disable correctly. 20 undos then 20 redos returns the exact drawing.
- H18: Zoom in and draw: strokes land exactly where the pen is. Zoom out: they stay on the same page spot.

### After T015-T016 (persistence)
- H19: Draw 10 strokes, immediately run `adb shell am kill com.localnote.app`, reopen: all 10 strokes present.
- H20: Draw, press Home, reopen after a minute: intact.
- H21: Draw on page 1 and page 3, reopen: each stroke on the right page.
- H22: "Saved" label appears after drawing and fades.

## 5. Bug report template (human fills when a check fails)
```
Task: Txxx   Check: Hnn
Device/OS:
Steps:
Expected:
Actual:
logcat (adb logcat -s LocalNote):
```
Then edit the task file to remove the cause and retry.

## Pivot Phase 0 manual checklist

- [x] Install the APK from `./gradlew assembleDebug`.
- [x] Start LocalNote from the launcher and confirm the starter screen appears.
- [x] Background and reopen the app. Confirm the starter screen remains visible and the process stays running.

## Pivot Phase 1 manual checklist

- [x] Launch the library with empty local storage.
- [x] Create a notebook and confirm its name appears in the library.
- [x] Rename the notebook. Force-stop and reopen the app to verify the new title persists.
- [x] Cancel deletion and confirm the notebook stays. Confirm deletion and verify the library becomes empty.

## Pivot Phase 2 checklist

- [x] Open a blank notebook page and draw a ballpoint stroke.
- [x] Undo and redo the stroke. Confirm two-finger zoom and pan do not create ink.
- [x] Turn off finger drawing and confirm finger strokes are ignored.
- [x] Force-stop the app, reopen the notebook, and verify the committed stroke appears.
- [ ] On a physical stylus device, verify palm rejection while the pen hovers or draws.
- [ ] On that device, draw long continuous strokes and verify that ink follows the tip without noticeable lag or frame drops.

## Pivot Phase 3 checklist

- [x] Open a notebook, draw with the standard and custom pen renderers, and undo and redo.
- [x] Draw an explicit arrow and reopen the notebook to verify its persistence alongside the ink.
- [x] Lasso the drawing, duplicate the selection, and undo the duplication.
- [ ] On physical hardware, check front-buffer pencil and calligraphy behavior, palm rejection, and frame pacing.

## Pivot Phase 4 checklist

- [x] Upgrade an existing notebook database and verify older ink and shapes still open.
- [x] Import a two-page PDF using the Android picker and confirm the original page artwork appears.
- [x] Draw on the PDF. Insert, duplicate, reorder, and delete a blank page.
- [x] Export a flattened copy through the picker. Verify the page count and confirm the source file is byte-for-byte unchanged.

## Pivot Phase 5 checklist

- [x] Add a sticky note and text box on a notebook page.
- [x] Bookmark the page, open the comments and bookmarks panels, and collapse a sticky note.
- [x] Insert an image through the Android file picker, place it at center, and verify it appears when the notebook reopens.
- [x] Restart the app and confirm the image, comment, and bookmark reopen.
- [ ] Take a photo on a physical Android device and verify the saved photo reopens.

## Pivot Phase 6 checklist

- [x] Grant microphone access, record a clip, and draw on the page during recording.
- [x] Stop and confirm the clip and linked stroke are saved.
- [x] Open Play from a stroke and tap the linked stroke. Confirm playback starts from the linked stroke.
- [ ] Confirm the moving highlight follows recent linked strokes.
- [ ] Use the notification to stop a background recording. Verify the clip reopens.
- [ ] Attach a local audio file from the system picker and play it.
- [ ] On physical hardware, check microphone access, audible playback, and interruption handling.

## Pivot Phase 7 checklist

- [x] Search for an object on a page and open the matching notebook.
- [x] Import study JSON and review a flashcard, answer a quiz question, and open the mind map.
- [x] Export a notebook backup and restore it as a separate notebook. Reopen the embedded image and comment.
- [ ] Restore a backup that contains ink, a PDF, and an audio clip.
- [ ] Create manual study items, attach a selected page region to a flashcard, and export the study prompt.
- [ ] Verify invalid study JSON and malformed archives show an error and preserve existing notes.

## Pivot Phase 8 checklist

- [ ] Open settings, change theme and paper color, and verify they survive a restart.
- [ ] Add a notebook to favorites and move it into a named folder. Reopen it from the filtered library.
- [ ] Export a PNG of the current page and a PDF with text annotations for sticky notes.
- [ ] Import one or more images from the system picker as pages.
- [ ] Build an optimized release APK and verify it declares no Internet permission.
- [ ] Check tablet layouts, TalkBack, and frame pacing on physical hardware.
