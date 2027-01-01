# Google Play listing (draft)

Kyle reviews and submits all of this. Check each form answer against the question as Google words it on the day.

## Store page
- App name: Crochet Longform
- Short description (80 max): Turn crochet shorthand into clear steps, and keep your place as you work.
- Category: Art & Design. Free, no ads, no in-app purchases.
- Privacy policy: https://crochet.heckman.party/privacy.html
- Website: https://crochet.heckman.party
- Icon: `icon-512.png`. Banner: `banner-1024x500.png`.
- Screenshots: at least 4, taken on a phone with a pattern written for this purpose, never a bought one: the first screen, a pattern being checked, reading mode, the light reading mode.
- Contact email: Kyle to choose. It is shown publicly.

### Full description
Crochet patterns are full of shorthand. Crochet Longform writes every row out in plain words, so you can look up, read the next step and keep going.

Bring in a pattern
- Paste it, or share a web page to the app
- Choose a PDF
- Take a photo of a book or printed page

Check it first
- Anything unclear is shown to you. The app asks instead of guessing.
- Choose US or UK terms.
- Definitions written in the pattern are used.

Prefer the shorthand? Follow the pattern as the designer wrote it, with the same counters, and have any single row explained.

Follow along
- Large text, dark or light
- Every step on its own line, with the stitch count as you go
- One big button moves you on, counts your repeats and finishes the row
- Your place is kept when you close the app
- Keep notes on any row, with your hook and yarn
- Have steps read aloud, with your phone's own voice
- See the pattern's photos beside the rows they belong to (PDF and website patterns)
- Print it, in large print if you like, with boxes to tick
- Step with the volume button when your hands are full

Private and free
- No ads, no accounts, no tracking
- Works offline once a pattern is in
- Photos and PDFs are read on your phone
- Keep a backup wherever you like, such as Google Drive

The app follows fixed rules. It does not use AI, so the same pattern always gives the same result. Always compare with the original if something looks wrong.

## App content forms (draft answers)
| Form | Answer |
| --- | --- |
| Privacy policy | The address above |
| Ads | No ads |
| App access | Everything works without signing in |
| Content rating | Reference or utility app. No violence, sexual content, gambling, user chat or location sharing. The app can open web pages that the user chooses. |
| Target audience | 13 and older. Including younger children brings in Google's Families rules. |
| Data safety | No data collected, no data shared. Patterns stay on the phone. Links go straight to the site the user opens. Backups go where the user saves them. |
| Government, financial, health, news | No |

## Steps
1. Kyle creates the developer account and confirms the app id `com.heckinlabs.crochetlongform` (`$StoreAppId` in `build.ps1`). It can't change after the first upload.
2. Create the app in Play Console and upload `CrochetLongform-<version>-google-play.aab` from the newest GitHub release to a closed test. Let Google create the app signing key.
3. New personal accounts: 12 testers for 14 days in a row, then apply for production.

The Play app and the one from the website are separate apps on the phone. To move patterns across, save a backup in one and restore it in the other.
