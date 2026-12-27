# Codex prompt: two stable releases (Aurel Server + Aurel Player) with a fixed Downloader code

## 0. Context and hard rules
Repos (all under MedRAM-RAM): `Aurel` (server app), `AurelPlayer` (player, runs on phone and Android TV), `Aurel-Dashboard` (site).
Read each repo's `CLAUDE.md` and `.claude/skills/android-dev-standards` first and obey them. The ones that matter here:
- Reply to the owner in Arabic, short, answer first. Code, paths, errors stay exact.
- **Version numbers go up one step only.** Look up the newest release AND newest stable of each repo, count from the stable: `5.6.0` -> betas `5.6.01`, `5.6.02` -> stable `5.6.1`; after `x.y.9` comes `x.(y+1).0`. Never skip.
- Bump `versionCode` + `versionName`. Aurel: `app/build.gradle` and the `AUREL_VERSION_CODE/NAME` env in `.github/workflows/apk.yml`. AurelPlayer: `app/build.gradle.kts` (`appVersionCode`, `appVersionName`).
- Release notes (`app/src/main/assets/release_notes.txt`, also the GitHub release text): **English only**, `What's new in <version>`, only this release's **app user-facing** changes, none from older versions, nothing about the site, dashboard, deployment or admin.
- `README.md` "Latest release" line = new version + one sentence. The server README points to `MedRAM-RAM/aurel-addons`.
- Every new UI text needs all 11 languages (`app/src/main/assets/i18n_<lang>.json`, inside `exact` / `templates`). Keep `ScreenTextsTranslatedTest` and `I18nDictionariesTest` green. Arabic lines with Latin parts: `F.tf` / `ltr()`, never nest isolates.
- Third-party GitHub Actions stay pinned to a commit SHA with the tag as a comment.
- Secrets/tokens/keys never appear in a URL or a log line.
- Do not claim a step is done unless you ran/verified it. Say what failed.

## 1. The meaning of "stable only, TV edition, fixed Downloader code" (decided, do not re-ask)
The owner wants Android TV users to type **one fixed short code in the "Downloader" app** (AFTVnews Downloader) and always get the **latest stable** Aurel Player. Same idea for phone.
Facts found in the repos:
- Player release APKs are named `AurelPlayer-<version>-<abi>.apk` (`app/build.gradle.kts` line ~90; abi = arm64-v8a, armeabi-v7a, x86_64, universal). The name changes every release, so no fixed URL exists today.
- `build.yml` creates stable releases normally and betas with `--prerelease --latest=false`. GitHub's `/releases/latest/download/<name>` URL skips pre-releases, so it already means "latest stable" **if the asset name is constant**.
- The TV build is the same APK (leanback feature in the manifest, `player/.../Television.kt`). A TV runs a 32-bit or 64-bit userspace: use the **universal** APK for TV so one fixed link fits every box.

Deliver:
1. In `AurelPlayer/.github/workflows/build.yml`, for **stable** releases only, also upload fixed-name copies next to the versioned ones (keep the versioned files: the server's `ApkAssets.pick` and `PlayerInstall` depend on them):
   - `AurelPlayer-tv.apk` (copy of the universal APK) + `AurelPlayer-tv.apk.sha256`
   - `AurelPlayer-phone.apk` (copy of the arm64-v8a APK) + `.sha256`
   Betas must NOT upload these fixed names. Use `--clobber` on re-runs. Check the uploaded SHA-256 equals the original's.
2. Stable fixed links (write them in one Kotlin constants object in the **server app**, e.g. `install/PlayerDownload.kt`, plus the README of AurelPlayer):
   - TV: `https://github.com/MedRAM-RAM/AurelPlayer/releases/latest/download/AurelPlayer-tv.apk`
   - Phone: `https://github.com/MedRAM-RAM/AurelPlayer/releases/latest/download/AurelPlayer-phone.apk`
   Verify with `curl -sIL` after the stable release exists (expect a redirect chain ending in 200 and the APK size).
3. **The Downloader code itself.** Downloader's numeric code is registered by hand on AFTVnews' site for a given URL; it cannot be created from here. Therefore:
   - Put the code in one constant `DOWNLOADER_CODE_TV` (and `_PHONE` if the owner makes one) in `PlayerDownload.kt`, empty by default.
   - If the constant is empty the card (below) shows the fixed link itself, with a copy button and the text "Type this address in the Downloader app", and **do not invent a code**.
   - In your final report, give the owner the exact URL to register and the steps: open Downloader app on the TV -> Settings -> or aftvnews.com Downloader codes -> register the TV link -> send you the number. Never publish a made-up number.
   - Do not hide the fact that the code stays valid because the URL is fixed, so it never changes between releases.

## 2. Aurel Server changes (repo Aurel)
**S1. "Get Aurel Player" card with the Downloader code, clearly visible.**
- Where: Settings > Addons > Watch in other apps (`settings/StremioSettings.kt`, `settings/WatchLinksSettings.kt`), as the first card of the page, and a short entry on Home first steps (`ui/home/FirstSteps`) while the player is not paired. One place for the data, two doors.
- Content, two clearly labelled blocks, "TV" and "Phone":
  - TV: big Downloader code (monospace-like Latin digits, `ltr()`), the fixed link below it, buttons "Copy code", "Copy link", "Share/QR" (a QR of the link is welcome, only if a QR lib already exists in the repo; no new dependency otherwise).
  - Phone: "Install now" (existing `install/PlayerInstall`), and the fixed phone link with copy.
  - Show the latest stable version number if known (`AddonUpdater`-style cached lookup of `releases/latest`, offline-safe, no crash without internet).
- Use `UiKit`/`ui/design` kit, `fill()` for the one main button, the six looks and RTL must work. No tokens or admin key in any URL.
- Tests: unit test for constants (links end with the fixed names, no version in them), a shot in `app/src/test/.../shots` (including 320 dp wide and Arabic).
- Keep `GatewayApiTest`, `SignInAskTest`, `PlayerLinkProviderTest` green.

**S2. Settings breadcrumb ("map") at the top.** When the user goes into a setting inside a section, show a tappable path: `Addons > Languages & subtitles`, `Addons > Watch in other apps > Links`, `System > Updates`. Source names from `ui/settings/SettingsTab.kt` and `settings/SettingsPages.kt` (also handle the old names `find` knows). Each segment goes back to that level; the last one is plain text. Translated, correct in RTL (separator mirrored, Latin parts via `ltr()`), single line with ellipsis in the middle on narrow screens (320 dp), focusable. Shot per tab and a test for the path building.

**S3.** Server release notes: only app changes of S1 and S2 (and any other app fix). English.

## 3. Aurel Player changes (repo AurelPlayer)
**P1. Progress bar on TV reachable with the remote.** In the TV UI (`Television.kt`, `player/.../PlayerScreen.kt`, `ui/screens/RemoteScreen.kt`, `MainActivity.kt`), the download/progress bar is hard to reach. Fix:
- Make it a D-pad focus target with a defined focus order (no traps, Back always leaves), visible focus ring, large enough hit/visual size, default focus when the controls show.
- Left/Right = seek steps while focused (hold = faster), OK = play/pause, Up/Down moves to the neighbouring controls.
- Phone touch behaviour unchanged.
- If the "download progress" is a different bar than the playback seek bar (e.g. in the update/download UI), apply the same focus rules to it and say in the report which bars you changed.
- Tests: focus-order test and a TV shot.

**P2. Startup logo animation must draw above the update message.** At first start the update message currently covers or lies above the logo animation. Fix the layering (Compose z-index / window order / splash theme in `app/src/main/res/values-v31/themes.xml`): the logo overlay stays on top until its animation ends; the update message appears after it or below it, never over it. Verify on TV and phone, API 31+ and older. Add a test or shot proving the order.

**P3. One-time message after the first start of this stable update.** Text (English source, 11 languages): the new Aurel Player is **experimental (beta)**; if you have notes or problems, share them through **"Share your feedback"**. Show once, flagged in prefs with the version it was shown for, with two buttons: "Share your feedback" (opens `ui/screens/FeedbackDialog.kt`) and "OK". Works with the TV remote (focus on the first button). Test: shown once, not again after dismiss; decide and document the fresh-install behaviour.

**P4. Move "Share your feedback" to the top of Settings, next to Ko-fi,** as the server does (`Aurel/.../ui/settings/SettingsTab.kt`: `feedbackAction` and the Ko-fi `HeaderAction` sit together in the header). Remove the old placement (`SettingsParts.kt`, `TitleHeader.kt`, others found with grep) so it exists in one place only. Must be focusable and visible on TV. Keep `FeedbackDialogTest`, `UserFeedbackTest` green.

**P5.** Player release notes: only P1-P4 and player app fixes (the fixed-name download files are release plumbing, not a user-facing change: do not list them).

## 4. Site changes (repo Aurel-Dashboard)
Only after both stable releases exist. Work on `main`: run `npm run releases` (writes `src/releases.json`), add the fixed TV/phone links and the Downloader code (if registered) to the player section with the page's own texts in Arabic and English (`src/site/texts.js`), keep the look rules (Readex Pro, no gradients/shadows/emoji, colours via `src/looks.css`). Run `npm ci && npm run build && node --test src/site/site.test.js`, push, check https://aurel.medram.win shows it. Site/dashboard changes never go into app release notes.

## 5. Order of work
1. Per repo create the working branch (`claude/...` or `feature/...` so CI builds a beta). Implement section 1 (workflow), 2, 3 with tests.
2. Run locally: `./gradlew :app:compileDebugJavaWithJavac` (set `sdk.dir` in `local.properties`), the tests named above, `graphify update .` in each repo.
3. Push, wait for the beta CI run of each repo, read only the failing job's log tail if it fails (`gh api repos/{o}/{r}/actions/jobs/{id}/logs | tail -n 80`), fix, repeat. Confirm the beta did **not** upload fixed-name assets.
4. **Merge every branch worked on since the last stable into `main`** in both app repos (check ALL remote branches: `git log main..<branch>`, `git cherry`; port the content if a branch is too old; leave nothing on a side branch). Never merge without checking `git log origin/main..<branch>`.
5. Choose versions (one step above each repo's last stable), bump, release notes, README.
6. Publish the **two stable releases from `main`**: Aurel Server (dispatch `apk.yml` with `channel=stable` on a `[skip ci]` commit) and Aurel Player (its stable path in `build.yml`). Server first or player first is fine, but the server must point to the fixed player links, so the player stable must exist before the server stable is announced.
7. Verify: both runs green; the fixed links resolve (`curl -sIL`); `AurelPlayer-tv.apk` SHA-256 matches; the server's `PlayerInstall` still picks the right versioned APK.
8. Section 4 (site).

## 6. Final report to the owner (Arabic, short)
Per repo: version, release link, APK size, what changed, tests run with result. Then: the two fixed links, the Downloader code status (registered number or "needs registration" + the exact URL to register), and anything not done with the reason.
