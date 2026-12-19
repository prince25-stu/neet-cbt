# Be Phaedra

Adaptive daily practice for **Physics (60 a day)** and **Physical Chemistry (30 a day)**, built from your own two-column question PDFs. Everything runs in the browser and works offline; nothing is uploaded anywhere.

## Two ways to use it

| File | What it is |
|---|---|
| `daily-test.html` | **Single self-contained file** (pdf.js inlined). Copy it to your phone or laptop and open it — no internet or server needed. |
| `index.html` + the other files | Installable PWA for GitHub Pages (Settings → Pages → deploy from branch, root folder). Install from the browser menu → "Install app" / "Add to Home screen". On a **tablet** it goes **full screen** with the first tap (no status or navigation bar; browsers do not allow it before a tap), and comes back with the next tap if it was left. On a **phone** it stays like any other app, with the status and navigation bars. |

Data (PDFs, crops, keys, test progress, history, bookmarks) is stored in the browser's IndexedDB, separately for each origin, so the PWA and the standalone file each keep their own data.

## PDF format it understands

- Each question sits in its own rounded, bordered box, in one or two columns.
- The question number is at the top-left of the box: `1.`, `2.` … Remedial follow-ups use a Roman suffix: `55i.`, `55ii.`, `55(iii)`.
- Border colour sets difficulty: black / grey / green = Easy · Medium, **red = Hard**.
- A pill on the bottom-right border reads `Answer: (1)` … `Answer: (4)`. It is read from the PDF's text layer and masked out of the question image.
- The PDF must be text-based (not a scan).

After every upload a **Verify & Edit Keys** screen shows each crop so a missed key, wrong number or difficulty can be fixed in one tap (or skipped).

## Question Bank (random top-up) and revision

- **Q. Bank** tab: upload any number of Physics / Physical Chemistry PDFs and ⭐ star the important ones.
- A daily test uses every main question of that day's PDF and tops it up to 60 (Physics) / 30 (Phys. Chem) with random bank questions: per 17 Physics questions 12 come from starred PDFs and 5 from the others; per 10 Chemistry questions 7 + 3. A daily PDF with 60 / 30 questions needs nothing from the bank.
- Unseen questions are picked first (starred first), so every bank PDF gets covered before anything repeats. If one group runs out of new questions, the other group's new ones fill in.
- Daily, bank and revision questions are shuffled together.
- When a test starts you can add **extra** bank questions on top of the target: None, +5, +10, +15 or a custom number (same ⭐ ratio). The last choice is remembered per subject.
- A main question answered wrongly comes back **3, 7 and 25 days** later (up to 10 extra per test); getting it wrong again restarts the schedule.

## Scheduled Test (NEET mock)

The **Scheduled** tab holds full NEET-pattern papers (180 questions, +4 / −1).

- Upload the paper once, check the keys, then pick the **date and time** and the **duration** (200 minutes by default).
- Once saved, a scheduled test **cannot be edited** (time, keys or name), and it can be **deleted only after** its scheduled time.
- The test stays **locked** until that time, with a countdown. It can be started at the scheduled time or any time after it, never before.
- It runs like the real exam:
  - a countdown that keeps going even if the app is closed
  - answers can be changed or cleared, with Prev / Save & Next and a palette
  - nothing is revealed until you submit
  - no remedial drills
  - it is submitted automatically when time is up
- Results, review and retake work like the other tests.
- **OMR option:** when you start, choose **OMR sheet** instead of **Start in app**.
  - You get a full **180-question NEET OMR sheet** (6 columns × 30 rows) to print or save as a PDF, plus the question paper.
  - Write the test on paper, then scan the sheet the same way as in Physics and Phys. Chem.
  - The test stays locked until its scheduled time, so the paper can only be printed once it opens.

## OMR mode (pen and paper, then scan)

In the box that opens before a test, tap **Scan OMR** instead of **Start**.

1. **Print** the NEET-style OMR sheet, or save it as a PDF or an image. It has 60 rows, or 80 rows when the test has more than 60 questions.
2. **Fill the bubbles.**
   - Questions from today's PDF keep their PDF numbers.
   - Extra Question Bank and revision questions take the rows after them. For example, 60 + 10 extra uses rows 61–70 of the 80-row sheet.
   - Print the extra questions (or all of them) from the same screen, or save them as a PDF.
3. **Scan** the filled sheet with the phone camera.
   - The four black corner squares line the photo up, even when it is tilted or upside down.
   - Every row is shown for checking. Green rows were read; orange rows had two bubbles filled or a faint mark.
   - You can type the answers in instead of scanning.
4. **Submit.**
   - Answers are checked against the keys.
   - Remedial sub-questions are never on the sheet. They open in the app afterwards, only for the questions you got wrong.

## Where extra questions come from

In the box that opens before a Physics or Phys. Chem test, choose where the **extra** questions (+5 / +10 / +15 / Custom) come from:

- **Q. Bank:** random Question Bank questions, keeping the ⭐ ratio.
- **Bookmarks:** your bookmarked questions, the ones practised least recently first.
- **Both:** half from each. If one source runs short, the other fills in.

The top-up that brings a short daily PDF up to 60 / 30 (17 / 10 when the PDF has 43 / 20) **always** comes from the Question Bank.

## How the adaptive test works

Main questions are shown in order. Answer a parent question **correctly** and its sub-questions (`55i`, `55ii` …) are skipped; answer it **wrongly** and they are unlocked as a remedial drill straight away. Scoring is +4 / −1 on main questions; remedial questions are reported separately.

Keyboard: `1`–`4` choose, `Enter` lock / next, `B` bookmark, `P` palette, `Z` zoom.

## Android app (APK)

`android/` is a small native Android app: a WebView that opens the hosted app (`https://prince25-stu.github.io/neet-cbt/`).
- **Updates:** changes to the site reach the app by themselves. The site's service worker keeps it working offline.
- **What the app adds** (`android/app/src/main/assets/shim.js` and the `BPApp` bridge), the things a page cannot do there on its own:
  - saving files to **Downloads**;
  - sharing files to **Drive** and other apps;
  - picking PDFs and photos, including the camera for OMR;
  - full screen on tablets;
  - on phones, the page sits between the status bar and the navigation bar. On Android 15 the theme opts out of edge-to-edge for this, with inset padding as a fallback. The bars take the page's light or dark colour;
  - the portrait lock for notes;
  - the back button closing an open dialog.
- **Download:** **📱 Android app** in the footer, or [the latest release](https://github.com/prince25-stu/neet-cbt/releases/latest/download/be-phaedra.apk).
- **Install:** open the downloaded APK and allow installing from that source.
- The footer shows the installed app's version (📱 Android app 1.1.x).
- **Your data:** the app's data is separate from the browser's. Move it with **Backup** in the browser and **Restore** in the app.
- **Version:** each build's version is the number of minutes since 2026-01-01, so every new APK installs over the last.
- **Build:** the APK is built by `.github/workflows/android.yml` when `android/` changes on `main`, or with `cd android && ./gradlew assembleRelease` (Android SDK 35, JDK 17+).
- **Signing:** it is signed with `android/signing/bephaedra.jks`, which is kept in the repository on purpose so every build installs over the last. The repository is public, so only install Be Phaedra APKs from this repository's Releases.

## Focus mode (Android app only)

**Focus** in the header, inside the Android app. It blocks distractions on the whole phone. The Focus screen is in English, with no emojis.

The rules are saved in the app itself (`FocusConfig`), not in the page, so the app's Reset and clearing site data don't switch them off. What it blocks:
1. **Apps:** pick from the apps on the phone. A blocked app goes back to the home screen.
   - **Block newly installed apps** (`blockNew`, `NewApps.kt`): while Focus mode is on, any app installed after the option was turned on joins the block list by itself. The launchable apps on the phone when it is turned on (or when Focus mode is turned on with it) are remembered; anything launchable that is not among them is new. It is checked when Android announces an install (`PACKAGE_ADDED`, not updates), when the blocker starts, and when an unknown app comes to the front, so an install the blocker missed is caught too. System apps, home screens, keyboards, the phone app, Settings and installers are never added.
2. **Keywords:** if any app's screen shows one of the words, Focus leaves that screen. Short words (3 letters or fewer) must stand alone.
3. **Websites:** the browser's address bar is read; the domain and its subdomains are blocked. This works in Chrome, Samsung Internet, Firefox, Edge, Brave, Opera and more.
4. **Settings pages:** Accessibility, Security & privacy, this app's info / uninstall, Notification access, Date & time, Developer options and Reset. **Google Play Protect** too: tapping "Play Protect" (the Play Store's profile menu, Settings → Security) is blocked at once, and a page titled Play Protect in the Play Store, Google services or Settings is left, because Play Protect can turn off or remove a sideloaded app like Be Phaedra. A page is recognised by its screen class and the title at the top. The Focus screen's **Diagnostics** lists the last 8 screens the blocker checked, with the time, package, screen, matched page and what it did. **Block on tap in the Settings list** (`tapBlock`): tapping a Settings item that opens a ticked page blocks it before the page opens. For example, "Security and privacy" for Security, or "Be Phaedra" in the apps list for App info. The check uses the clicked item's name. Every check also looks at **all windows** on screen, including the home screen, system popups and dialogs. A window naming "Be Phaedra Focus" (Android's "Remove access" card, the accessibility pages) is left when Accessibility is protected. A window offering to uninstall Be Phaedra (the home screen's long-press menu, the uninstall dialog) is left when App info / Uninstall is protected. Use it when a page isn't blocked. Settings and the system's permission screens are checked about 20 ms after they change, a newly opened screen of another app after 40 ms, and other changes after 100 ms. A new change never postpones a check already planned, so a screen that keeps changing (a playing video, scrolling) is still read within 0.1 s. This covers Android's **"Review app with full device access → Remove access"** card, recognised by "Be Phaedra Focus" on screen, and counted as both an Accessibility and a Security page. A screen can match several pages and is blocked if any of them is ticked. If the active window is system UI or a keyboard, the top app window is checked instead. With Notification access on, the system's matching warning notification is cleared too; no other app's notifications are read.
5. **YouTube:**
   - Only NEET / JEE study videos. With **Notification access** the app sees the playing video's title and channel. If neither has a study word (`StudyFilter.kt`: subjects, chapters, exams, coaching channels, Hindi words, plus your own words), the video is paused and left. This also covers YouTube Music and youtube.com in a browser.
     - **Whole words only:** words are matched as whole words, in order (a plural "s" is allowed), on NFC-normalised words that keep Hindi vowel signs. So "iconic" no longer matches "conic", and "examine" no longer matches "amine".
     - **Strong words** (exam / study words, coaching channels, Hindi study words, your own words) are enough on their own.
     - **Subject and chapter words** ("chemistry", "vectors"…) are enough only if the title is not clearly music. Music words include concert, song, lyrics, official video, jukebox, remix, lofi, tour, गाना… So a concert or a song called "Chemistry" is paused.
     - **Diagnostics log:** says for each YouTube video whether it was taken as study and the word that decided it. It also says if the music word stopped it, or if the study filter switch is off.
   - Shorts can be blocked as well. Only the Shorts **player** in front is blocked (`shortsShowing`):
     - **Candidates:** visible `reel_…` views of at least 60 % of the window height and 80 % of its width, with the phone upright. The Shorts shelf's cards in the feed are much smaller.
     - **Not covered:** YouTube keeps an opened Shorts player hidden *under* normal pages, and Android still reports it visible. So a candidate counts only if no view drawn over it (a later sibling of it or of one of its parents, by `drawingOrder`) has text in the band 25–45 % down the screen. There a normal video page has its title, channel and views, and the home feed its videos. Empty overlays don't count.
     - **What is playing:** with Notification access, `MediaWatch` knows the length of the video the YouTube app is playing. A video longer than 3 minutes is never a Short, so Shorts is not blocked then, whatever the screen's layout says.
     - **Seen twice:** Shorts must be seen in two checks about 1.2 s apart. A single look can fall in the middle of YouTube's slide from Shorts to a video, when the old Shorts player is still there and the new page is not.
     - **Views line:** a normal video page or the feed in front shows a "1.2M views · 2 years ago" line (also Hindi "लाख व्यूज़"); Shorts never does. Such a line in the middle of the screen (18–62 % down), outside any `reel_…` view, means Shorts is not in front. This also covers the case reported from a phone: after watching Shorts and then a study video, YouTube keeps the Shorts player see-through on top, and it was still blocked.
     - **Copy YouTube report:** a button under Diagnostics copies the last YouTube screen's layout (view ids, places, draw order, hidden / scroll flags, "«views»" marks; no texts) to paste into a problem report.
     - **Comments open:** while the Shorts comments panel is open (it fills that band), Shorts is not blocked.
     - **Browser:** a `youtube.com/shorts/` address is blocked too.
     - **Diagnostics:** the log says what it found, e.g. "Shorts: reel_recycler 88% in front → Shorts player", "Shorts hidden behind: … (covered by: watch_panel) → ok" or "no Shorts player → ok".
     - **Labels:** YouTube's own "Shorts" labels (tab, shelf titles) are ignored by the keyword and adult checks.

6. **WhatsApp** (also WhatsApp Business), three switches; chats and calls keep working:
   - **Block the Updates tab** (`waUpdates`): the Updates tab's button in the bottom bar is selected, or the app bar says "Updates" above Status / Channels. Back goes to Chats.
   - **Block viewing status** (`waStatus`): WhatsApp's status viewer (`StatusPlaybackActivity`), opened from Updates or from a chat.
   - **Block channels** (`waChannels`): a channel screen (WhatsApp's "newsletter" screens), or an app bar showing "… followers". The followers shown in the Updates tab's channel list don't count.
   - The Diagnostics log names the screen class, so a WhatsApp screen that is missed can be reported.

**Adult content** (`ContentFilter.kt`) is always blocked while Focus mode is on. It has no switch and is not shown on the Focus screen.
- It covers explicit words (English, Hinglish, Hindi) and adult site names on any app's screen: searches, pages, chats and AI.
- There is no study exception. Clinical words such as "sex chromosome" or "reproduction" are not on the list.
- The girl-search filter and the photo check ("Block (Private)", NudeNet + genderage on ONNX Runtime) were removed in 1.47. The models they had downloaded are deleted once when the blocker starts, and the APK no longer has native code, so it installs on every phone (not only 64-bit ARM) and is much smaller.

**Cooldown** (`FocusConfig.plan` / `applyDue`):
- While Focus mode is on, anything that makes the rules stricter happens at once, but anything that loosens them waits:
  - every uncheck or removal (an app, a keyword, a website, a settings page, a protected accessibility service, YouTube study filter, Shorts, the three WhatsApp switches, block on tap, block new apps, the USB debugging lock, and Focus mode itself): **24 hours** later;
  - adding an extra study word for YouTube (it lets more videos through): **24 hours** later.
- The waiting change is kept in `pending` with its time and shown on the Focus screen ("Unblocks in 23h 59m", "Turns off in 23h 10m"); checking the item again cancels it. Asking again does not restart the clock.
- Something turned on in the last 2 minutes can be turned off at once, to undo a mis-tap. Apps added by **Block newly installed apps** don't get this.
- When the time comes (checked every time the blocker reads its rules), the change is made. Once Focus mode itself turns off, everything else that was waiting happens too. While Focus mode is off, every change is immediate.
- Starting a lock cancels all waiting changes; during a lock nothing can be loosened at all.
- History: 1.47–1.48 had this cooldown with 7 hours for apps; 1.49–1.52 had none; since 1.53 it is back with 24 hours for everything.
- Covered by `FocusConfigTest` (`./gradlew testReleaseUnitTest`).

**How it works:**
- It runs through an **Accessibility service** (`FocusService`), which reads the text of the screen in front.
- Nothing it reads is stored or sent; it is only compared with the rules.
- **Speed:** a blocked app is caught the moment its window opens. The notice covers the screen at once, in the same moment as the back / home action (it never takes key focus, so that action still reaches the app), with no fade-in. Android sends the blocker changes at most every 40 ms (`notificationTimeout`). Shorts alone still need two looks 1.2 s apart (see above).
- A block shows a full-screen notice (an accessibility overlay). It has a night gradient, a green shield badge, the reason (in English), the lock time left, **Back to study** / **Dismiss** buttons, and a bar showing when it closes by itself (12 s). It has no quote.
- The phone app, home screen, keyboards and system UI are never blocked.

**Start-up and Auto-ON:**
- The blocker (and the YouTube filter) are **direct-boot aware**. After a restart they start before the phone is unlocked, so there is no gap at boot. Their settings are kept in device-protected storage, moved there once from the old place.
- **Auto-ON** (`Keeper`):
  - Grant `WRITE_SECURE_SETTINGS` once from a computer: `adb shell pm grant io.github.prince25stu.bephaedra android.permission.WRITE_SECURE_SETTINGS`.
  - Then, while Focus mode is on, the blocker is switched back on at once if it is turned off in Settings.
  - This is checked when the setting changes (observed by `MediaWatch`), when the blocker stops, after a restart (`LOCKED_BOOT_COMPLETED` / `BOOT_COMPLETED`) and after an app update (`MY_PACKAGE_REPLACED`).
  - Focus mode itself is switched off only inside the app, where the lock applies.
- **Other apps' accessibility** (`keepAcc`):
  - The Focus screen lists every accessibility service on the phone (for example another blocker such as BlockerHero).
  - The ticked ones are kept on the same way while Focus mode is on: if one is switched off, `Keeper` adds it back to `ENABLED_ACCESSIBILITY_SERVICES` within about a second. Only services that are still installed are added.
  - A lock keeps the list from shrinking.
  - The app must be set up once by hand (its accessibility switched on), so its service exists on the phone.
- **USB debugging lock** (`adbLock`):
  - While Focus mode is on, USB debugging (`ADB_ENABLED`) and wireless debugging (`adb_wifi_enabled`) are switched off as soon as they are switched on. So the permission can't be revoked, and the blocker can't be switched off, from a computer.
  - A lock keeps it on.
  - Safe mode and a factory reset from recovery are still ways round it; no app can close them.
- **What is watched:** `Keeper` observes the accessibility and debugging settings from both `FocusService` and `MediaWatch`, so it works if either is running. Saving the Focus rules runs it at once.

**Device admin:**
- **Turn on** next to Device admin makes the app a device admin with no policies (`AdminReceiver`). It then shows under Settings → Security → Device admin apps.
- While admin is on, Android refuses to uninstall the app.
- Admin can only be switched off on a page that names Be Phaedra with "deactivate" / "device admin". `guard()` leaves that page when App info / Uninstall is protected.

**Lock:**
- Lasts until a date and time, at most 180 days (30 until 1.54), so it can run until an exam.
- Until then, Focus can't be switched off and nothing can be removed. Rules can only be added and the lock only extended.
- The Accessibility, app info, Notification access, Date & time and Play Protect pages stay blocked during the lock.
- **Update lock:** during the lock a new Be Phaedra APK can't be installed. Any screen (the system installer or the phone maker's) that shows "Be Phaedra" together with install / update / replace is left at once, so the blocker can't be swapped for a looser build. Right after a restart the blocker reads the screen as soon as it starts (an installer may already be open), checks every window every 250 ms for its first minute during a lock, and also checks on every tap during a lock (an "Install" tap on a screen it had not read yet). The Diagnostics log shows how many seconds after the phone started the blocker began. Realme / OPPO / OnePlus, Xiaomi and vivo installers are read as fast as the system one. `adb install` needs USB debugging, which the USB debugging lock keeps off. After the lock ends, updates work as usual.
- **Turn on** opens a permission page that is still off, and it stays usable for 2 minutes.

**Setting it up:**
- Android 13+ may say **"Restricted setting"** for a sideloaded app. Fix: App info → ⋮ → **Allow restricted settings**, then switch on **Be Phaedra Focus** under Accessibility.

## Backup / Restore

**Backup** and **Restore** are at the bottom of every page, next to *Check for update* and *Reset app*.

**Backup** saves everything on the device into one `.bpbak` file:
- the app's data: PDFs, question images, tests, mistake notes, bookmarks with their notes, revision;
- the Time Lock notes, still encrypted, so a backup cannot open a note early;
- the Notes app's notebooks;
- the settings.

You can **Download** the file, or use **Drive / Share** where the browser supports it. Keep it in Google Drive, email or a pen drive.

**Restore** asks for a backup file, shows what it holds, and asks for confirmation.
- It replaces the app's and the Notes app's data on this device with the backup's.
- Time Lock notes are only added, never removed.
- The app then reloads.

Use it to move to a new phone or to the Android (APK) version, or to recover after the browser's data is cleared.

File format: one line `BEPHAEDRA-BACKUP 1 <header length>`, then a JSON header (each database's stores and records), then the raw bytes of every file and blob.

## Time Lock

The **🔒 Time Lock** button at the top, next to **Notes**, opens a panel that lets you write something, pick a date **and a time** (e.g. 1 May 2027, 6:30 am; 12:00 am if left as it is), and lock it. Until that moment it cannot be read, edited or deleted. Each locked note shows the unlock date and time and the time left, which counts down while the panel is open; once it is open you can read or delete it.

- **The message is time-lock encrypted** with drand's tlock. It is encrypted to the drand *quicknet* round at the unlock date. The key for that round does not exist until the drand network publishes the round's signature at that time. So nothing can read it early: not the app, not a change to the app's code, not the person who wrote it.
  - Only the title stays readable.
  - Locking needs no internet. Opening needs internet once, to fetch the key from `api.drand.sh` (with fallbacks). After that it is stored opened and readable offline.
  - Notes locked before v1.35.0 only had a clock check. They are encrypted automatically the next time the app starts, and their readable text is removed.
  - This depends on the public drand network (League of Entropy) still running on the unlock date.
- **Reset app** does not remove it. Time Lock is stored in its own browser database (`be-phaedra-vault`), separate from the app's data. It is removed only if you clear the browser's site data or uninstall the app.
- `tlock.min.js` is [tlock-js](https://github.com/drand/tlock-js) 0.9.0 bundled for the browser from `tools/tlock-entry.js`:
  ```
  npm i tlock-js esbuild
  npx esbuild tools/tlock-entry.js --bundle --minify --format=iife --target=es2019 --legal-comments=none --outfile=tlock.min.js
  ```

## Notes app (`notes/`)

A separate handwritten-notes app, like GoodNotes. Open it with the **Notes** button (pen icon on phones) at the top of the test app, or open `<your Pages URL>/notes/` and install it from the browser menu ("Add to Home screen"); it works offline and keeps its notebooks on the device.

- **Pages**: grid, big grid, dots, ruled, Cornell or plain, in six paper colours, with 10 page borders (simple, double, rounded, dashed, dotted, corners, washi tape, frame, scallop) in any colour. Pages scroll one below another; pinch to zoom.
- **Pen**: fineliner, fountain (pressure) or ballpoint, any colour, thickness 0.5–14 with a live preview; three quick colours and three quick thicknesses on the toolbar.
- **Heading pen** for titles: *Bubble outline* and *Bubble 3D* (colour inside a white rim and dark outline, like sticker lettering), *Brush lettering* (thin up-strokes, thick down-strokes) and *Calligraphy* (45° nib).
- **Highlighter** that stays under the ink and straightens swipes.
- **Handwriting corrector**: *Smoothing* (0–10) irons out shake while writing; **✨ Neat** tidies writing after a pause (same corrector as the test app's Note: even letter size, straight lines, even spacing), or on just a lasso selection.
- **Neat → typed font** (on by default with Neat): after a pause each written line is read and replaced by text in a neat handwriting font (Aesthetic notes — a rounded, slightly slanted print like aesthetic study notes — or Neat print, Handwriting, Casual, Cursive), sitting on the grid or ruled lines (long lines wrap, big headings shrink to fit); heading-pen writing becomes a heading font (S P A C E D capitals, OUTLINE capitals, Bubbly script, Cursive, Bold, Brush) and keeps its bubble outline. The writing is read by the browser's own handwriting recogniser where there is one, otherwise by Google's handwriting service (needs internet; only the pen lines are sent). Offline, writing is only tidied. Undo brings the handwriting back. Fonts are in `notes/fonts/` (SIL Open Font License).
- **Shapes**: draw and hold the pen still to snap a clean line, circle, ellipse, rectangle, triangle or polygon; the shape button snaps every stroke.
- Eraser (partial or whole stroke), lasso (move, resize, recolour, copy, delete), undo/redo (two-finger tap = undo), stylus-only mode (turns on by itself when a stylus is used), page thumbnails, export a page as PNG or the notebook as PDF (print → Save as PDF).

## Development

`index.html` is the source. After changing it:

1. `node tools/build-standalone.js` to rebuild `daily-test.html`.
2. Bump `APP_VERSION` in `index.html` and `VERSION` in `sw.js`. For the Notes app bump `NOTES_VERSION` in `notes/index.html` and `VERSION` in `notes/sw.js` (the version shows in the app header; "Check for update" at the bottom of each page pulls a new release).

PDF reading: pdf.js 3.11.174 (Apache-2.0, `LICENSE-pdfjs.txt`). Font: Plus Jakarta Sans (SIL OFL), embedded.

## Built-in PDFs

`builtin/some-basic-concepts.pdf` ("Some Basic Concepts of Chemistry", Phys. Chem; 29 sets, 459 questions with answers and Easy / Medium / Hard from the box colour — a cleaned copy made with `tools/clean-pdf.py`, because the original was assembled from clipped page pieces that pdf.js draws wrongly) and `builtin/vectors.pdf` ("Vectors", Physics; a cleaned copy with only the visible text, 131 questions — the six optional duplicates at the end are left out) ship with the app. Built-in PDFs run in the PDF's own order. Vectors also has a **Download PDF** button for the printable question set (`builtin/vectors-questions.pdf`). It is parsed and added on first launch (and again after a reset) and cannot be deleted. Add more by listing them in `BUILTINS` in `index.html`. The old "Mole Concept" set was taken out (v1.25.1): `RETIRED_BUILTINS` removes it from devices that had it.

Difficulty follows the box colour: green = **Easy**, black = **Medium**, red = **Hard**. It is shown on every question and as counts on the PDF card.

## Chapterwise Practice

Built-in chapter sets (Vectors in Physics; Some Basic Concepts of Chemistry in Phys. Chem) are listed under **Chapterwise Practice**, separate from the Daily PDFs. They never count as "today's PDF", get no Question Bank top-up, extras, revision questions or OMR, and start straight away (no "Add extra questions" screen) in the PDF's own order. On a new install they are prepared from their PDFs first. This takes a minute or two on a tablet, and until then Chapterwise Practice shows a card with the progress (page x / y). If one fails, the card shows the reason and a **Dobara try karo** button. They are not marked: no +4 / −1 score and no row in **Recent results** — the chapter's card shows how many of its questions the latest attempt got right (e.g. **180/459 correct**, with a bar; tap it for that attempt's summary), and the summary shows correct out of the chapter's questions instead of marks. After finishing, the summary has **Download Mistakes**: a PDF of every question answered wrong (remedials included) with your answer, the correct one and the difficulty. Two more buttons for the chapter: **Download Bookmarks** (every bookmarked question of this chapter, in the PDF's order, with its bookmark note) and **Download Mistakes + Bookmarks** (the mistakes by reason, then the chapter's bookmarks; a question that is both comes once, with both notes). Any practice summary (Daily PDF or chapter, in the app — not the scheduled exam or an OMR sheet) with skipped questions has **Solve Skipped (N)**: the same test opens again with only the unanswered questions, and its score, time and summary carry on.

## Mistake log

In practice (Daily PDFs and Chapterwise Practice, not the scheduled exam), a wrong answer asks **why** it went wrong — Conceptual knowledge, Formula yaad nahi, Formula apply karna nahi pata, Language samajh nahi aaya, Calculation error, Time zyada laga (tapped a wrong option by accident? **🚫 Don't count** takes the answer back — it is not counted and not added to revision — and the question can be answered again) — and then **Type** a note, write a **Note** with the stylus on a ruled page (it opens as a big window over the test — bigger than before, not full screen; **🔒 Portrait: On** (in ⋯ More) goes full screen and keeps the tablet upright while you write; a notes-app style toolbar in one row: Pen, Highlighter, Eraser, Select, 3 recent colours, thickness, Undo/Redo, Clean up handwriting, Straighten onto lines, Auto-fix shapes, zoom and ⋯ More. Tap a chosen tool again for its panel — Pen: Ballpoint / Fountain / Pencil / Brush pen, thickness 1–20, solid / dashed / dotted line, straighten lines, 12 colours + any colour; Highlighter: chisel or round tip, thickness, opacity — highlights sit under the question and under the pen writing, like a real highlighter (on screen and in the saved note); Eraser: stroke or area eraser, size, erase highlighter only, erase all handwriting. All of it is remembered. With writing selected, a colour or thickness changes that writing; in the dark theme the page, the pens and the question on it are dark too, while the saved note and the PDF stay light; **✒️ Stylus only: On** by default — only the pen writes, fingers move the page and pinch to zoom up to 270%; －/100%/＋ buttons and Ctrl+scroll zoom too; turn it Off to write with a finger, then two fingers move/zoom) — or **🖼️ Note with Question**, which puts the question at the top of the page to write on or under it (in the Download Mistakes PDF such a question is shown once, inside its note) (low-lag pen, on a normal canvas — a low-latency "desynchronized" one turned the page black on some Android tablets: the ink is drawn as soon as the pen moves, with a short predicted tip ahead of it, and only the new bit is drawn, so it stays fast on a full page; palm rejection once a pen is used; two erasers — **✂️ Stroke Eraser** removes a whole stroke you touch, **🧽 Point Eraser** rubs out only where you touch; with a Samsung S Pen (or any stylus with a side button / eraser end) just hold the button while writing to erase with the last eraser chosen — release it to write again; **⬚ Select** — draw a loop around some writing to select it, then drag it anywhere, pull the corner dot to resize it in proportion, or use **📋 Copy** / **✂️ Cut** / **✨ Neat it** / **📏 Align it** / **🗑 Delete** on just that part; **📄 Paste** (with Select on) puts the copied writing a little lower-right, selected so it can be dragged — it stays copied while the app is open, so it can go into another note too; **➕ Page** adds more pages, moved between with ◀ ▶ and saved one under the other; **Align: On** straightens the writing onto the lines as you write (a short pause after each bit; the choice is remembered). **Auto shapes**: draw a line or shape and keep the pen still for a moment — it snaps to a straight line, triangle, rectangle, polygon, circle or ellipse (snapped shapes and big drawings are never moved by Align). **✨ Neat: On** is an auto handwriting corrector — after each short pause it makes your writing look like one neat hand: smooth strokes of one even width, one letter size (the small letters set it, so l / g tails don't shrink a word, and an odd-sized letter is evened out), the same gentle cursive lean on every line, even letter and word spacing, and each line set on the ruled lines (even with Align off). Maths stays right: a fraction (1 over a line over 2) moves as one piece and keeps its shape — even when the line and the 2 are written after a pause — powers (v²), subscripts (v₀), vector arrows, dots, + and = keep their size and place; it works with or without Align and the choice is remembered), or **Skip**. The next question opens only after that. Everything typed or written is saved in the app with that test (the handwritten note keeps its strokes too). **Edit later:** in Review Mistakes every wrong question has **⌨️ Edit text** (change the reason or the typed note), **✍️ Edit note** (opens the same handwriting to change — notes from before v1.26.0 were saved only as a picture, so those can only be replaced), **🖼️ Note with Question** / **✍️ Note** to add one, and **🗑 Note**. **◀ Prev** (practice): goes back through the questions in the order you saw them — answered ones show your answer, skipped ones can still be answered, and Next carries on from there. **★ Bookmark notes:** a bookmarked question gets its own note the same way — ⌨️ Type, ✍️ Note or 🖼️ Note with Question — right under the question (once you bookmark it) and on its card in Bookmarks, where it can be edited any time; when you practise it again, a note written earlier stays hidden until you answer (💡 shows it). **💡 Hint:** when the same question comes again — revision, bookmarks or practising the PDF again — a 💡 button on the question shows what you wrote last time (mistake notes and the bookmark note) (not in scheduled tests). Reasons and notes show in Review Mistakes, as a "Galti kyun hui" breakdown on the summary, and in the Download Mistakes PDF (there the handwriting is on a plain white background, without the ruling).
