# LocalNote phase progress

## Phase 0 · Setup

- [x] Existing Android scaffold and Compose theme
- [x] Room configuration, lint configuration, and local verification script
- [x] Architecture, decisions, progress, schemas, and testing documents
- [x] Confirm debug build, JVM test task, and lint
- [ ] Install and launch the debug app on Android

Verification: `./gradlew assembleDebug test lintDebug` passed. The initial scaffold has no JVM test sources. The source, merged manifests, and debug APK declare no internet permission.

Known issue: AGP reports deprecation warnings for the retained Kotlin Android plugin configuration.

## Remaining phases

- [ ] Phase 1 · Data model and storage
- [ ] Phase 2 · Ink vertical slice and real-device pen check
- [ ] Phase 3 · Drawing tools
- [ ] Phase 4 · Pages and PDF
- [ ] Phase 5 · Page objects
- [ ] Phase 6 · Audio
- [ ] Phase 7 · Study and backup
- [ ] Phase 8 · Polish
