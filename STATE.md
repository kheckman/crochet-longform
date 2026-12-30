# Crochet Longform: STATE

## Status
- Milestone 1 (build + hello world): done, confirmed on the phone 2026-12-30.
- Milestone 2 (share targets and in-app inputs): pasted links work on the phone. 0.2.3 fixes Chrome links arriving as the site's icon. Waiting for Kyle to try a Chrome link, a PDF and photos.
- Repo: https://github.com/kheckman/crochet-longform (public). Kyle approved pushes to `main` when he asks for changes.
- Until `setup-cloud.ps1` has run on the PC there is no permanent key. Pushes publish pre-release `v<version>-test` with the debug app. Its key lives in the Actions cache, which GitHub can drop after 7 unused days; then the debug app must be uninstalled once.
- Next: Milestone 3 (parser, glossary, Paste > Review > Output), only after Milestone 2 works on the phone.

## How updates reach the phone
1. Claude (or you) pushes to `main` with a higher `versionCode` in `version.properties`.
2. GitHub Actions runs `build.ps1` (doctor, test, debug), then `release -NoBump`, and publishes a GitHub Release `v<versionName>` with the APK and its `.sha256`.
3. The phone updates through Obtainium, or by opening the repo's `releases/latest` page. Milestone 7 adds the in-app updater.

A push without a new `versionCode` is built and tested but not released.
Other branches are built and tested only; that job cannot read the signing key.

## Decisions
- Plain Java (`--release 11`), framework APIs only, no Gradle, no third-party libraries yet.
- App id `com.kheckman.crochetlongform` (permanent). Debug builds add `.debug`, so both can be installed.
- minSdk 26, targetSdk 35. The newest installed stable platform and build-tools are used.
- versionName is `versionBase.versionCode`.
- Default terminology: US, with confirmation when ambiguous.
- Release key: `~/.crochet-longform/release.p12` on the PC, plus encrypted GitHub Actions secrets `CROCHET_KEYSTORE_BASE64` and `CROCHET_KEYSTORE_PASSWORD`. Never in the repo. Losing it means uninstalling before any future update.
- `core/` compiles without `android.jar`, so an `android.*` import there fails the tests.
- Google's developer verification expands globally in 2027. Before Milestone 7, choose a limited distribution account or the "advanced flow"; adb installs keep working.

- `MainActivity` is `singleTask` and handles SEND, SEND_MULTIPLE and VIEW. Only `content://` files are accepted.
- Received files are copied at once to `noBackupFilesDir/inbox` (100 MB per file, 30 images) and identified by their first bytes, not their label. The latest item survives a restart.
- When a share's type is `text/*` and it has text, attached files are ignored (Chrome attaches the site icon).
- Text counts as a link when only a short title surrounds the address (`SharedText.asLink`).

## Files
- `build.ps1`: doctor, clean, test, debug, release, install
- `setup-cloud.ps1`: one-time permanent key and secrets setup, run by Kyle on the PC
- `.github/workflows/release.yml`: cloud build and release
- `version.properties`: version numbers
- `app/src/main`: manifest, resources, `MainActivity` (screen), `IncomingShare` (reads intents), `Inbox` (stores the item), `Received`, `Previews`
- `app/src/debug/res`: debug app name
- `core`: `SharedText`, `FileKind`, `VersionLabel`
- `core/src/main`, `core/src/test`: pure-JVM code, tests, and the small test runner

## Commands (PC, optional)
    powershell -ExecutionPolicy Bypass -File .\build.ps1 doctor
    powershell -ExecutionPolicy Bypass -File .\build.ps1 install
