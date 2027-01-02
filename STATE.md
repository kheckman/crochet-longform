# Crochet Longform: STATE

## Status
- Milestone 1 (build + hello world): done, confirmed on the phone 2026-12-30.
- Milestone 2 (share targets and in-app inputs): done, confirmed on the phone 2026-12-30.
- Milestone 3 (translator and Paste > Review > Output): released, and on the website. Kyle said to go on from here on 2026-12-30.
- Milestone 4 (web links): released, on the phone and the website. Kyle said to go on from here on 2026-12-30.
- Milestone 5 (PDF text): released as 0.5.9, and on the website. 0.5.11 has the new row layout and the row counter, after Kyle's first real PDF (245 rows). A crocheter-persona agent approved the layout on the third review. Kyle moved on to photos on 2026-12-30.
- Milestone 6 (photos and scanned PDFs): released as 0.6.12, and on the website. Tested in a browser with Kyle's two photos (a book page and a decorative graphic with two patterns side by side): every row is right after the suggested changes. Kyle read the book page on his phone on 2026-12-30. 0.6.13 adds repeat counters, and 0.6.14 follows each step.
- Repo: https://github.com/kheckman/crochet-longform (public). Kyle approved pushes to `main` when he asks for changes.
- The permanent key was created 2026-12-30 (`setup-cloud.ps1` has run). Pushes with a new `versionCode` now publish signed releases of the regular app. The debug app is no longer published.
- Milestone 7, part 1 ("My patterns"): released as 0.7.15, and on the website. Waiting for Kyle's try on the phone.
- Milestone 7, part 2 (camera button, backup file, automatic copy to a place such as Google Drive): released as 0.7.16. Kyle said the Drive backup seemed to work on 2026-12-31.
- 0.8.18: import guide, About and privacy, and the Google Play bundle. The new screens and the back gesture have not been tried on a phone.
- 0.9.19: patterns can be followed as written. Not tried on a phone. Still planned, in this order: tracking for knitting and other crafts, a counter with no pattern, following on the original page (charts). Kyle wants to support people who prefer shorthand, and a name that fits every craft (Patternwise suggested, not chosen or checked).
- 0.10.20: new home screen and add pages, reviewed by a UX-expert agent and three crocheter personas. Kyle sent screenshots of it working on his phone.
- 0.11.21: pattern page, reading mode and Backup simplified from those screenshots. Not tried on a phone.
- 0.12.22: notes, hook and yarn card, volume buttons, Backup fixes. Not tried on a phone. The persona panel's other wishes, in order: read aloud, printing from the app, stitch pictures. All of them said no to a social feed.
- 0.13.23: reading aloud. The voice itself has not been heard on a phone or in a real browser, only tested with a stand-in.
- 0.14.24: printing. Checked as PDFs from a browser. Android's print screen has not been tried.
- 0.15.25: repeated rows written out, and fixes from Kyle's blanket PDF ("second ch", "hdc sl st", "1 hdc and 1 dc in first st", "Repeat [ ]", text beside photos). All 153 rows checked against the rows they repeat.
- 0.16.26: pictures from PDFs. All 21 in Kyle's blanket PDF land on the right rows in a browser. The app's side has not been tried on a phone.
- 0.17.27: pictures from web pages. Tested in a browser with a made-up blog page. The app's download has not been tried on a phone.
- 0.18.30: fixes from trying seven real websites through the live site. `WildPhrasesTest` holds the phrasings found, in made-up patterns. Never copy the real ones into the repo.
- 0.18.32: sizes in several brackets (some were dropped without a word), rows that end differently per size, and a question for "*2 dc, dc in next st*". A real sweater in 7 sizes was taken through the live site up to the questions. 
- 0.18.34: a whole sweater (7 sizes) and a whole hat (4 sizes) were read row by row on the live site, and the mistakes fixed. Made-up rows had missed most of them, so read real results in full before calling something done. TeaVM's regex can fail on nested groups such as `(,\s*\d+)*` that work in Java: keep patterns flat and add a golden file (`sizes-sections`) for anything new.
- 0.18.35: three more real patterns read in full (UK granny square, stuffed gnome, blanket with border). Fixed: a stated "UK terms" lost when trimming a page, "3 tr" in a corner spread over 3 stitches, wordy "dec = ..." guides said to use one stitch. A bare "3 dc" next to a chain is written "Work 3 double crochet", because the place isn't stated. Golden files must be written from scratch, not adapted from the real text.
- 0.19.38: paragraphs of steps with no row number ("TOP: ...", "Chain 14, sl st...") count as rows (`Line.unnumbered`, `Translator.stepsName`); `Translation.listed` leaves them out, so older progress carries over. "Alternate rows 6 and 7" is written out row by row when the last row is certain (`References.turns`, also "L, XL: End on row 42" lists); "until row 42" alone is not, because it could mean 41.
- 0.19.40: rows under a size heading that leaves out the chosen size ("XXS (XS) - not your size", up to the next heading, a line like "BACK - make one", or row numbers that start again) are not counted or worked (`Line.otherSize`, `rows` 0). Step by step shows only their names; the whole pattern still shows their steps. `outline` keeps them, so older ticks fit. "Check the rows" can count one again.
- 0.19.43: paragraphs between a row and a line that holds only its stitch count ("Total stitch count = 80") are joined to the row (`Translator.joinParagraphs`). Without that count nothing is joined, because the end of the row is not certain. Joining changes the rows, so ticks in such a pattern are cleared. Also fixed: "top of the starting ch 2" was read as an extra "Chain 2" step. Joined text can raise new questions, so 100 or so everyday short words were added to `BuiltIn.ENGLISH`.
- Name: undecided, Kyle will come back to it. Taken: Patternwise, Stitchuation, Stitchfolk, Patturn, Hooked, Skip Stitch. He dislikes Yarnslator. "Off the Chain" had no craft conflict found. He owns heckinlabs.com.
- Next: Kyle confirms the Play app id, creates the developer account and takes screenshots (see `store/listing.md`). Website sync is on hold.

## Google Play plan (decided by Kyle 2026-12-30)
- Everything is free: no ads, no accounts, no tracking, no limits. Privacy comes first. Paying is optional, through a "Support this app" page that unlocks nothing and asks once, after a finished pattern. Check Google's rules on tips before building it.
- Costs must stay near zero. The website's link helper is on Vercel's free plan, which is for non-commercial use, so drop it or move it before taking money.
- Two builds from one source since 0.8.18. `app/src/direct` has the self-updater (the APK Kyle uses). `app/src/store` replaces it for Google Play, and `New-Bundle` strips the parts of the manifest marked "direct only", then checks the finished bundle for the id, target and no updater. Each release carries the APK and `...-google-play.aab`.
- Play app id: `com.heckinlabs.crochetlongform` (`$StoreAppId`). NOT confirmed by Kyle yet; permanent after the first upload. The Play app and the direct app install side by side; a backup moves patterns between them.
- Privacy policy: `web/site/privacy.html`, linked from About and privacy in the app. Licences: `web/site/licences.txt`, shown in the app too. Update both when a library or data flow changes.
- Listing text, icon, banner and draft form answers: `store/`. Still needed: screenshots, a public contact email, the developer account.
- A new personal developer account needs a closed test with 12 people for 14 days. An app that was free cannot become a paid download later.
- Never include or publicly share anyone's patterns.

## How updates reach the phone
1. Claude (or you) pushes to `main` with a higher `versionCode` in `version.properties`.
2. GitHub Actions runs `build.ps1` (doctor, test, debug), then `release -NoBump`, and publishes a GitHub Release `v<versionName>` with the APK and its `.sha256`.
3. On the phone, tapping the version on the home screen checks GitHub, verifies the SHA-256 and installs through `PackageInstaller.Session` (`Updater`, `InstallReceiver`). First shipped in 0.3.6. Obtainium and the releases page still work.

A push without a new `versionCode` is built and tested but not released.
Other branches are built and tested only; that job cannot read the signing key.

## Website
- `crochet.heckman.party`, on GitHub Pages, published by `.github/workflows/web.yml` on every push to `main`. DNS is a CNAME at GoDaddy: `crochet` > `kheckman.github.io`. Pages source must be "GitHub Actions".
- `build.ps1 web` compiles `core` to JavaScript with TeaVM 0.14.1 (pinned by SHA-256), so the site and app share one translator. `web/test/golden.mjs` checks it against the same golden files.
- The TeaVM bundle lost its plugin list. `web/teavm/META-INF/services` supplies it.
- `web/site` is the page: pasted text, a link or a PDF, same four steps, result and reading mode. Everything stays in the browser's `localStorage`. "Download APK" links look up the newest release.
- Links go to `web/helper`, a Vercel function (project `crochet-fetch`, Hobby plan). It accepts only the site's origin and public https addresses, and returns the page's HTML without scripts. `WebPage` then reads it in the browser. It is NOT deployed by GitHub: redeploy by hand after changing it.
- `web/extension` is a Chrome/Edge extension for pages that block the helper or need a sign-in. It posts the open page (or the selected text) to the site. Built into `crochet-longform-extension.zip` on the site, installed with "Load unpacked".

## Decisions
- Plain Java (`--release 11`), framework APIs only, no Gradle, no third-party libraries in the app.
- Direct app id `com.kheckman.crochetlongform` (permanent). Debug builds add `.debug`, so both can be installed.
- minSdk 26, targetSdk 36. Back handling opts out of predictive back (`enableOnBackInvokedCallback=false`), because several screens override `onBackPressed`. Move to `OnBackInvokedCallback` before the opt-out goes away. The newest installed stable platform and build-tools are used.
- versionName is `versionBase.versionCode`.
- Default terminology: US, with confirmation when ambiguous.
- Release key: `~/.crochet-longform/release.p12` on the PC, plus encrypted GitHub Actions secrets `CROCHET_KEYSTORE_BASE64` and `CROCHET_KEYSTORE_PASSWORD`. Never in the repo. Losing it means uninstalling before any future update.
- `core/` compiles without `android.jar`, so an `android.*` import there fails the tests.
- Google's developer verification expands globally in 2027. Before Milestone 7, choose a limited distribution account or the "advanced flow"; adb installs keep working.

- `MainActivity` is `singleTask` and handles SEND, SEND_MULTIPLE and VIEW. Only `content://` files are accepted.
- Received files are copied at once to `noBackupFilesDir/inbox` (100 MB per file, 30 images) and identified by their first bytes, not their label. The latest item survives a restart.
- When a share's type is `text/*` and it has text, attached files are ignored (Chrome attaches the site icon).
- Text counts as a link when only a short title surrounds the address (`SharedText.asLink`).

### Import from a site
- `ImportActivity` and `#import` on the website give steps for blogs, Ravelry, Etsy and Ribblr. `ImportSite` (core) sends links from those three sites there instead of fetching them, except PDF files. Ribblr patterns can't leave Ribblr, and we don't work around that.

### Web pages
- `PageFetcher` (HttpURLConnection, https only) > `WebPage.read` > `Session.start`, which isolates the pattern as for pasted text.
- `WebPage` (core, tested) compares the article text, plugin cards (WP Recipe Maker, Tasty, Mediavine Create and others) and JSON-LD by `PatternText.score`. A card or data block wins if it has at least 60% of the article's score.
- `Html` and `Json` are small readers written for this, so there is no Jsoup dependency.
- If a site refuses or has no rows in its plain HTML, `PageActivity` shows it in a visible WebView. It reads the page when rows appear, or when the user taps the button after signing in or passing a check.

### PDFs
| Option | Without Gradle | Size | Verdict |
|---|---|---|---|
| Android `PdfRenderer` text (Android 15+, or `PdfRendererPreV` with updates on 12+) | Built in | 0 | Used in the app (`PdfReader`) |
| `pdf.js` 6.4.299, Apache 2.0, pinned by SHA-256 | Two script files | 1.8 MB, loaded only when needed | Used on the website |
| PdfBox-Android | Needs an AAR unpacked, plus Bouncy Castle | Several MB | Not needed |
| Desktop PDFBox | Needs `java.awt` | - | Crashes on Android |

- `PdfText` (core, tested) drops page numbers and running titles, joins wrapped lines, and leaves out pages with no rows, sections or making-up steps. Page order is kept. "Show all the text" brings every page back.
- Links to PDFs are downloaded into the inbox by the app. The website asks for the file instead.

### Photos and scanned PDFs
| Option | Without Gradle | Size | Verdict |
|---|---|---|---|
| Tesseract as WebAssembly (`tesseract.js` 7.0.0, Apache 2.0, with `eng` data, all pinned by SHA-256) | Plain asset files | About 7 MB | Used in the app and on the website |
| Tesseract as a native library | Needs an AAR unpacked and one `.so` per processor | About 10 MB or more | Kept as a fallback |
| ML Kit | Needs many AARs and manifest merging | Several MB | Not used |

- `web/site/photo.js` is the whole photo step: crop, turn, read, compare. The website imports it. The app shows it in `PhotoActivity`, a WebView that answers every request from the phone, so it works offline. `build.ps1` copies it into the APK.
- `PhotoText` (core, tested) rebuilds lines, splits side-by-side patterns into "Left side" and "Right side", joins wrapped notes and sets picture scraps aside. The scraps are listed for the user.
- `PhotoCheck` and `RowMath` (core, tested) flag likely misreadings. Rows are checked by stitch counts: each row must use the stitches of the row before and make its stated count. That often leaves only one number that fits. A suggestion never contradicts the row before it.
- Nothing is changed without a tap, and the user must confirm the comparison before the review starts.
- `tesseract.js` 7.0.0 fails if language data is passed in directly, so its request for the file is answered from memory.
- Handwriting and stitch charts are not read. A PDF with fewer than 200 characters of text and no rows counts as scanned (60 pages at most).

### Translator
- Android's regex engine is ICU, which is stricter than desktop Java. It rejects a repeated `\b`. `AndroidRegexTest` guards against that; check new patterns against ICU too.
- Flow: `PatternText.isolate` > `Translator` (sections, guide, row headers) > `RowParser` (one line) > `Piece` (joins sentences). Same text and options always give the same result.
- Meanings are looked up in this order: this pattern's edits, the pattern's own guide, saved, built-in.
- Anything unclear becomes an `Issue`. Output is blocked until every issue is answered. Answers live in `Options`.
- `inc` and `dec` take the pattern's only plain stitch. With several, the app asks. "sc inc" is explicit.
- "3 dc in next 3 sts" asks: one in each, or three in every one. "MC" asks: main color or magic circle.
- "24 (28) sts" is two sizes. "sc 8 (9), ch 1" is a stitch count in the middle of a row. Anything else asks.
- Stitch names written in full ("single crochet") are read as their abbreviations.
- Unknown words: short words not in `BuiltIn.ENGLISH`, or words without a vowel, are flagged.
- UK patterns keep UK stitch names in the output, with a note.
- `Guide` reads "MB = x", "MB - x", two columns ("MB   x", or keys first and meanings after) and "Name (MB) - long steps". Definitions outside the guide count if the rows use the short form. Extra words after a dash ("main colour") go to the stitch notes, or into the meaning if two abbreviations would read the same.
- "[sc, inc] * 6" means 6 times, and so does "*sc, inc* 6". "Magic ring 6" becomes "Make a magic ring and work 6 stitches into it". Rows in capitals are read as lower case.
- "(sc) x 3" is 3 stitches, not a repeat. `Piece.compress` turns runs that repeat into "Do this N times:".

### Saved patterns
- App: `Session` is one pattern, in `files/patterns/ID.json`, which Android's own backup includes. The current ID is in the `patterns` preferences. `Session.open` goes back to a saved pattern if the same text is added again. `PatternsActivity` lists, renames, restarts and deletes.
- Website: `patterns` (short list), `pattern-ID` (each pattern) and `current` in `localStorage`.
- Both move the single pattern of earlier versions over on first use.
- `PatternName` (core, tested) suggests a name from the first title-like line, then the file name.

### Camera and backup
- `CameraFiles` is a small provider that the phone's camera app writes to, so no camera permission is needed and photos skip the gallery.
- `Backup` writes one JSON file (`format`, `version`, `patterns`, `saved`) through Android's file access. With lasting access to the file, it is rewritten when a screen closes and something has changed. A failure shows on the home screen. The offer appears once, after the first written-out pattern.
- The website saves and restores the same file by hand. `hash` in `app.js` equals Java's `String.hashCode`, so progress carries over both ways.
- Restoring keeps the newer copy of a pattern and never replaces saved abbreviations. IDs are checked because they become file names.

### Home and adding a pattern
- Home only serves three reasons to open the app: continue (up to 5 unfinished patterns, the latest with a button), pick something saved, add something new. Everything about adding is on its own page. Keep new options off the home screen.
- `MainActivity` has four pages (`Page`): HOME, ADD, WEBSITE, TEXT. Shares open ADD with the loading card. Adding or working on a pattern returns to HOME (`Session.stamp`).
- `Progress.here` is the friendly place ("Head: round 12 of 34"), saved as `here`. No progress bar on home: testers couldn't tell what it measured. No icon-only menus, secondary text at least 16sp, backup shown with its last date.
- The pattern page has one main button, "Show as written" and "More" (change, copy, share). "Keep going" on home opens reading mode at the current row once a pattern is started, and closing it goes back home.
- Reading mode has one big button that says what it will do (`Place.action`: "Next step", "Count repeat 5 of 6", "Finish round 4"), with Undo beside it. +1 and -1 are only for corrections, and "Mark round 4 done" skips the rest of a row. Don't add another button that sounds like "done". Scrolling to a row includes the notes above it.
- The counter starts as "Round 4 of 16" and the reading colors start with the device's theme. Both remember a change.
- Notes: `rowNotes` (by line number, kept with the row's name, see `RowNotes`) and `details` (hook, yarn, colors, notes) are in the pattern's file and the backup. When a pattern is edited, a note follows its row. If its row is gone or unclear, it moves to the project notes, so nothing the user wrote is dropped. Starting over keeps notes.
- Volume buttons (app only, off by default, under More on the pattern page): in reading mode, down is the big button and up is Undo.
- Reading aloud: `Speech` (core, tested) decides the words, `Speaker` (app) and the browser's own speech say them. Only voices that work without the internet are used, and the privacy policy says so. Off by default, under More on the pattern page. "Listen" on the row being worked says the step again. Shorthand is said in plain words.
- Printing: `PrintPage` (core, tested) makes the page for paper, in normal or large print, with boxes to tick for rows and repeats, the notes and the hook. The app hands it to Android's print screen, which can save a PDF. The website prints it from a hidden frame.
- Rows that point back ("Same as row 3", "Rows 30-41: Same as rows 2-13", "Repeat rows 2-3 until...") are written out by `References` after everything else is read. A group becomes one row each, under the designer's own line (`covers`), with section headings. Anything it can't place for certain stays as written. `Carry` moves progress kept under the old lines, and can find the place again from what was last shown.
- Pictures in PDFs: `web/site/pictures.js` (pdf.js) cuts them out on the website and, in an unseen WebView (`PicturesActivity`), in the app. `Pictures` (core, tested) reads "Fig A" and captions from the words around each one and puts it beside every row that mentions it, including rows that repeat others. The step being worked shows its own picture under it. Kept apart from patterns: `Album` (app, not backed up) and IndexedDB (website). Backups and printouts leave pictures out. Drawn charts and letters inside a photo are not read.
- Pictures in web pages: `WebPage.addPictures` keeps the first picture, named ones and those after a line of the pattern, with that line. The app downloads them in the background (`WebPictures`, tried again when the pattern is opened). Browsers forbid copying another site's pictures, so the website shows them from their own address each time. The privacy policy says both.
- `Labels` (core) knows picture names in text, so "(b)" is not asked about unless the pattern defines "b".
- `Sample` (core) is a self-written pattern that opens without a review. Checking for updates moved to Help and about (`AboutActivity`).

### Following as written
- `Session.written` (`written` on the website) chooses between the designer's shorthand and the written-out pattern. The choice is on the first review step, can be changed on the pattern's page, and the last one is used for new patterns. Both views draw the same `Translation`, so finished rows are shared. Answering a question or changing terms clears only the place inside a row.
- `Translation.Line` has `mark` ("Rnd 3"), `written` (the rest as typed), `key` and `unclear` (that row's questions). As written skips the questions. "Explain" shows one row in plain words, and first asks only what that row needs, and US or UK if the pattern doesn't show it.
- What counts as a row can be changed: `Options.decisions` holds `row:` plus the line in lower case, with `row`, `text` or `join`. It applies to every identical line and to both views.
- `Translation.outline` leaves out "Row" and "Round", so an answer about "R" keeps finished rows.
- `Repeat.caption` names the counters when a row has several.

### Row layout and counter
- A row is a `Translation.Line`: label, `Step`s (one instruction each, repeats one level deeper) and stitch count. The app and site draw the steps; `plainText()` is for copying.
- If any row has 5 or more counted stitches, all rows use the short form "1 bobble stitch, then 15 single crochet" with numbered steps.
- Running totals ("29 so far") show only if they add up to the row's stated count. After a repeat the total comes last, never beside the heading.
- Numbers are tied to their stitch with a no-break space. `plainText()` puts ordinary spaces back.
- Reading mode has a Light and Dark switch, which is remembered. Light is cream (`#F6EFE2`) with dark brown text. The other light screens use the same cream. Colors are in `Look` (`OutputActivity`) and the variables on `body.reading` (`style.css`).
- `Progress` (core, tested) makes the counter: "3 of 245 rows done", or "Row 4 of 245". Tapping the counter switches and is remembered. Ticking a row scrolls to the next one. The name of a long row stays pinned.
- `Repeat` (core, tested) finds the repeats in a row and counts them: "2 of 6 done", or "2 done" if the pattern gives no number. The +1 button sits after the repeat. A new round of an outer repeat restarts its inner ones. A line such as "Rounds 7 to 8" counts as a repeat of its rounds.
- `Place` (core, tested) is the step being worked. "Next step" moves on, counts a repeat at its end and goes back until it is done. Finishing the last step ticks off the row. Tapping a step moves there, tapping another row works on it, and "Back" takes back any tap. Only the row being worked is split into steps on screen.
- When only the wording changes, finished rows are kept and the place inside a row is lost. If the rows themselves change (`Translation.outline`), all progress is cleared.
- Never commit Kyle's PDFs or other real patterns. Test files are self-written.

## Files
- `build.ps1`: doctor, clean, test, debug, release, install
- `setup-cloud.ps1`: one-time permanent key and secrets setup, run by Kyle on the PC
- `.github/workflows/release.yml`: cloud build and release
- `version.properties`: version numbers
- `app/src/main`: manifest, resources, `MainActivity` (screen), `IncomingShare` (reads intents), `Inbox` (stores the item), `Received`, `Previews`, `ReviewActivity` (4 steps), `OutputActivity` (result and reading mode), `Session` (work in progress), `PatternsActivity`, `BackupActivity`, `Backup`, `CameraFiles`, `SavedGlossary`, `StepMargin` (step numbers and indents), `Screen`, `PageFetcher`, `PageActivity`, `PdfReader`, `PhotoActivity`
- `app/src/debug/res`: debug app name
- `core`: `SharedText`, `FileKind`, `VersionLabel`, `Terms`, `BuiltIn` (glossary and English words), the translator, `Progress`, `Repeat`, `Place`, `PatternName`, `WebPage` with `Html` and `Json`, `PdfText`, `PhotoText`, `PhotoCheck` and `RowMath`
- `core/src/test/golden`: `NAME.in.txt` with `#` option lines, and `NAME.out.txt`. Rewrite with `-Dgolden.update=true`, then review the diff.
- `core/src/main`, `core/src/test`: pure-JVM code, tests, and the small test runner

- `web`: `WebApi` (strings in, JSON out), the page, and its test

## Commands (PC, optional)
    powershell -ExecutionPolicy Bypass -File .\build.ps1 doctor
    powershell -ExecutionPolicy Bypass -File .\build.ps1 install
