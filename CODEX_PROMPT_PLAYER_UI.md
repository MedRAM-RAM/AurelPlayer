# Codex task: clean up the Aurel Player screen (phone + TV), publish as a beta

Read this whole file before you touch anything. Do every step in order. Do not skip, shorten or "improve" a rule.
If something here does not match the code you see, say so in your report; do not invent a replacement.

## 0. Repository, branch, hard rules

- Repository: `MedRAM-RAM/AurelPlayer` (Kotlin, Jetpack Compose, Media3; modules `core`, `player`, `app`). One APK for phone and Android TV.
- Start: `git fetch origin main && git switch -c feature/player-ui-cleanup origin/main`.
- Read first: `CLAUDE.md`, `docs/DECISIONS.md`, `.claude/skills/impeccable/SKILL.md`.
- NEVER push to `main`. NEVER merge into `main`. NEVER publish a stable release. NEVER open a pull request.
- CI (`.github/workflows/build.yml`) publishes a **beta** on every push to `feature/**`. So push **once**, when everything is done and tested.
- No new library, no new download, no new permission.
- No token or key in any URL or log line.
- Never delete, `@Ignore` or weaken a test to get green. A test that checks the OLD layout may be rewritten to check the NEW layout; list every such test in your report.
- Saved user settings (`PlayerParts`, the `Shortcut` buttons string, `PlayerSettings`) must keep decoding. Hiding something must NOT erase the saved value.
- Keep both player forms (`PlayerParts.Form.PLAIN` and `LOGOS`) and both menu styles (`Menu.PANEL` and `Menu.REELS`). Do not bring back posters, film strip, chapter pictures galleries, glass or blur.
- The timeline, times and transport stay left-to-right even in Arabic (existing rule in `docs/DECISIONS.md`). Selected is white.
- Every new string goes in `res/values/strings.xml` and all 11 `values-*` folders (`ar bn de es fr hi in ja pt ru zh`) of the same module.

## 1. What the owner wants (in plain words)

1. The player screen is messy and ugly on phone and TV. Organize it. Both player forms.
2. Fewer buttons. Especially: a button that only makes sense for a Jellyfin-type server must not appear when the video comes from **Aurelio**.
3. Some things are for phones only and must never appear on TV (example: "Minimize player").
4. Fewer words, more icons.
5. Take ideas from popular players, mainly Nuvio (github.com/NuvioMedia/NuvioTV and NuvioMobile). Ideas only: **do not copy their code, icons or art** (different license and look).

What to take from Nuvio: on TV there are no buttons on top and none in the middle; there is one timeline and **one** row of icon-only buttons under it with the time at the other end of the same row; rare actions hide behind one "more" button. On phone: small round buttons at the top, -10 / play / +10 in the middle, timeline plus one short icon row at the bottom.

## 2. Step 1: one single place that decides what is visible

Today the rules are scattered (`if (tv)` here and there, and some are missing). Fix that first.

1. In `core`, add:
   ```kotlin
   enum class Source { JELLYFIN, AUREL, AURELIO }
   val Session.source: Source
   ```
   - `AURELIO` when `Yts.isLink(serverUrl)` (`core/.../Yts.kt`, address contains `/yts/k/`).
   - else `AUREL` when `isAurelLink` (`core/.../Session.kt`).
   - else `JELLYFIN` (signed in with a server address). `JELLYFIN` and `AUREL` get exactly the same options.
   - Warning: `isAurelLink` is TRUE for Aurelio too. Do not use it to mean "Aurel Server".
2. Add a pure class `PlayerFeatures(tv: Boolean, source: Source, local: Boolean)` with one `Boolean` property per row of the table below. No Android or Compose imports. `local` = `state.stream?.local == true` (downloaded file).
3. Add `val source: Source get() = Source.JELLYFIN` to `PlayerHost` (`player/.../PlayerScreen.kt`); override it in `PlayerActivity` from `app.client.session`.
4. Provide it to Compose through a `LocalPlayerFeatures` CompositionLocal (like `playerParts()`), default `JELLYFIN`, `local = false`, `tv = television()`.
5. Every place below asks `PlayerFeatures`. Use `television()` for `tv` (it already respects the user's "tv / phone / auto" setting).

### Visibility table (this is the specification)

| Thing | Phone | TV | Aurelio | Local file |
|---|---|---|---|---|
| Quality (toolbar, Quality tab, Quality wheel) | yes | yes | **no** | **no** |
| Watch together | yes | yes | **no** | **no** (already so) |
| Play on another device (cast) | header icon | only a row in Options | **yes, keep** (Chromecast/DLNA work with Aurelio) | as today |
| Lock | yes | **no** | yes | yes |
| Picture-in-picture | row in Options | **no** | yes | yes |
| Minimize player | yes | **no** | yes | yes |
| Rotate | yes | **no** | yes | yes |
| Screenshot (Picture panel) | yes | **no** | yes | yes |
| Add a subtitle file | yes | **no** (no file picker on TV) | yes | yes |
| "Continue in background" switch | yes | **no** | yes | yes |
| Close (X) button in panels and wheels | yes | **no** (Back closes) | yes | yes |
| Gestures, long-press speed | yes | no (already so) | yes | yes |

"yes" in the Aurelio / Local columns means "follow the Phone/TV column". A "no" in any column wins.

Keep for every source: subtitles, subtitle search (works with Aurelio), audio, speed, chapters, episodes, skip intro, seek pictures, external player (still only for link sign-ins).

## 3. Step 2: fix the places in the code

All paths under `player/src/main/java/com/medram/aurelplayer/player/`.

`PlayerScreen.kt`, `Controls` (near line 935):
- Header list `top`: remove the Aspect button completely (the Options panel already has Fit / Fill / Stretch). Remove the PiP button (it becomes a row in Options, phone only). Header keeps only: Cast (phone) and Lock (phone).
- `Shortcut.MINI -> Ctl(...)` has no TV check: this is a bug. Hide it on TV like `ROTATE`.
- Delete the `written` list (the extra "Speed: Normal" and "Quality: Original" word-buttons). Speed and quality live in the menu tabs.
- Replace the two buttons "Details" and "Cast" with **one** Info button. The info pane gets two small icon tabs (details, people). No people tab when the list is empty.
- `LockPlace`: remove the floating lock button in the middle of the screen edge. Lock moves to the header. The **unlock** button (shown while locked) must appear at the same top-end spot where Lock was.
- `PanelHost` (near line 733): hide `Panel.QUALITY` from the tab list `shown` and from the REELS `wheels` when quality is not allowed; hide the `AddFile` tool in `Wheels` on TV; pass `onGather = null` when together is not allowed; pass `onHandOver = null` to `OptionsPanel` on phone (the header has it) and non-null on TV.
- Check that no other path can still open a hidden panel (remote keys near line 350, `onAction` near line 568, `Panel.parent`).

`ToolPanels.kt`:
- `Panel.TOOLS`: Minimize row (`R.string.player_minimize`, near line 64) has no TV check: hide on TV. Hide the background-playback switch on TV.
- `Panel.PICTURE`: hide Screenshot on TV.
- `Panel.BUTTONS` (near line 200): on TV also skip `Shortcut.MINI` (today only LOCK and ROTATE).

`PlayerPanels.kt`:
- `SubtitlesPanel` footer (near line 405): no "Add file" on TV.
- `PlayerPanel` header (line 166): no X button on TV. **Careful:** that X holds `tvFocus(initial = true)`. Give the initial focus to the selected row, else the first row, in every panel. Test each panel with the remote: focus must never be lost and Back must close.
- `PlayerMenu.kt` `Wheels` (line 136): no X on TV.
- `OptionsPanel` (near line 612): remove the detail text "engine: ExoPlayer/MPV" under "Playback tools" (the engine stays inside Tools). Add a "Picture-in-picture" row (phone only, when `host.pipSupported`).
- `AudioPanel` footer: the text button "Equalizer and more" becomes an icon button with the same `contentDescription`. Subtitle panel footer: icons only. Only the focused icon may show its name (one line).

`PlaybackTools.kt`: add `EPISODES` to `Shortcut.standard` (it only shows for series or a queue). Check `PlaybackToolsTest`.

## 4. Step 3: the new layout

Apply to **both** forms. The user's saved piece-by-piece choices still win; change only the **defaults** in `core/.../PlayerParts.kt` (near line 100):
- PLAIN: `tvButtons = false`, `toolsAbove = false`.
- LOGOS: `words = false` (keep the switch on the design page for people who want words).
Check the design page (`PlayerDesign.kt`, `PlayerSample`) still draws and toggles correctly.

### Bottom row (both forms, phone landscape and TV)
When `toolsAbove == false` and `timeAbove == false` and the screen is wider than tall: **merge the tools row and the times row into ONE row** under the timeline, left-to-right:

```
 chapter name (small, one line; shows the focused button's name on TV)
 ━━━━━━━━━●───────────────────────────────────────────
 [Next] [Subs] [Audio] [Episodes] [Info] [More]          12:04  −31:10  🕑 21:01
```
- Icons only, no labels. Every button has a `contentDescription` (with the current value, e.g. "Audio: English 5.1").
- "More" = the existing Options button.
- Buttons the user added in "Customize" (chapters, sleep, rotate, minimize) stand before Info, if the table allows them.
- The chapter name and the focused-button name move from the far end of the tools row to the line above the timeline.
- "Ends at 21:01" becomes a clock icon + time. Keep `R.string.player_ends_at` as the `contentDescription`.
- Phone upright (portrait): keep two rows (times, then tools); it is too narrow for one.
- If the user chose `toolsAbove` or `timeAbove`, keep those rows separate as today.

### TV
```
 (nothing on top except the title if the user's choice puts it there)

                        (big play icon only while paused)

 Title / logo
 S1 E2 · Episode name
 chapter
 ━━━━━━●───────────────────────────────
 [Next][Subs][Audio][Episodes][Info][More]            12:04  −31:10  🕑 21:01
```
- No header buttons. No cast icon alone in a corner.
- LOGOS form: remove the "Next: <title>" card on TV (it looks like a button but the remote cannot reach it; the Next button already does it). Keep the card on phone.
- Focus starts on the timeline (left/right seek, OK pause), as today. Down goes to the buttons, Up returns. Do not change the remote key handling otherwise.
- If the user turned "middle buttons on TV" on, keep them working as today.

### Phone, landscape
```
 [‹ back]  Title · S1 E2                                [Cast] [Lock]

                    [-10]     [ ▶ ]     [+10]

 chapter
 ━━━━━━●───────────────────────────────
 [Next][Subs][Audio][Episodes][Info][More]            12:04  −31:10  🕑 21:01
```
- LOGOS form: title/logo large at the foot as today; header has only back, Cast, Lock.
- Touch targets at least 48dp. Nothing may overlap at 640x360dp, 844x390dp, 360x780dp, and with font scale 1.3. If a row is too narrow it scrolls; it never wraps or clips.

## 5. Step 4: app screens outside the player (same rules)

Paths under `app/src/main/java/com/medram/aurelplayer/`. When `client.session?.source == Source.AURELIO`, hide:
- "Watch together": `ui/screens/SettingsScreen.kt` (line 162), `ui/screens/LibrariesScreen.kt` (line 110), `ui/looks/TitleMenu.kt` (near line 291).
- The "Jellyfin" administration row: `ui/screens/SettingsParts.kt` line 186 (an Aurelio administrator sees it today: wrong, `core/Yts.kt` reports `IsAdministrator`).
- In `SettingsParts.kt` Playback: "Playback mode", "Max quality", "Cinema intros". In `SeekPictures()` (near line 372): the server seek-pictures line.
- Everywhere (all sources) on TV: the "background playback" switch near line 318.

Also: when the source is Aurelio, playback must behave as if mode = `AUTO` and max bitrate = no limit (see `core/.../JellyfinClient.kt` near lines 461-475, `core/.../cast/Feed.kt` line 105), because Aurelio cannot transcode. Do **not** overwrite the saved settings; a Jellyfin account on the same device keeps them.

## 6. Step 5: tests and pictures

1. New `PlayerFeaturesTest`: every combination of tv x source x local against the table in section 2.
2. Compose tests (Robolectric, same style as `LookControlsTest` / `PlayerPanelsTest`), assert by `contentDescription`/text that:
   - TV: no Lock, Minimize, Rotate, PiP, Screenshot, Add file, header button, panel X. Check the Tools panel and the Customize panel too, with `buttons` set to every `Shortcut`.
   - Aurelio: no Quality anywhere (toolbar, tabs, wheels), no Watch together.
   - Phone + Jellyfin: Quality tab, Cast, Lock, Minimize are still there.
   - TV: focus starts on the timeline; Down reaches More; every panel opens with something focused.
3. Render screenshots (`SHOT_DIR=/some/folder ./gradlew :player:testDebugUnitTest`) for: TV, phone landscape, phone portrait; PLAIN and LOGOS; Jellyfin and Aurelio; Arabic and English. **Open and look at every PNG.** Fix overlaps, cut text, lonely icons. Look at Before vs After.
4. `./gradlew testDebugUnitTest` must be fully green (all modules). Needs JDK 17 and the Android SDK.

## 7. Step 6: version, notes, publish the beta

1. Check the newest release and newest stable: `gh api 'repos/MedRAM-RAM/AurelPlayer/releases?per_page=10'`. At the time of writing: stable `3.0.4`, so the next beta is `3.0.41`. If `3.0.41` already exists use `3.0.42`. Never skip a number.
2. `app/build.gradle.kts`: `appVersionName = "3.0.41"`, `appVersionCode` = current + 1 (now 79, so 80).
3. Replace all of `app/src/main/assets/release_notes.txt` with English only, only what this beta changes for the user, starting `What's new in 3.0.41`. Do not touch the README download links or its "Latest release" line (that names the stable).
4. Add a short entry to `docs/DECISIONS.md`: the visibility table and "one bottom row, icons only".
5. Commit, then `git push -u origin feature/player-ui-cleanup`.
6. Wait for the "build" workflow. Check it succeeded. If it failed before publishing, fix and push again with the same version. If a release was already published and you must change code, bump to the next number.

## 8. Your final report (in Arabic, short, answer first)

- Link to the beta release on https://github.com/MedRAM-RAM/AurelPlayer/releases and each APK size.
- What changed, as a short list.
- The screenshots (TV, phone landscape, phone portrait).
- Tests you rewrote and why.
- What you did NOT do or could not verify (for example: not tried on a real TV). Never claim something works if you did not run it.

## Checklist before you finish
- [ ] Nothing pushed to `main`, no PR, no stable release.
- [ ] Minimize, Lock, Rotate, PiP, Screenshot, Add file are impossible to reach on TV.
- [ ] Aurelio shows no quality, no Watch together, no Jellyfin administration.
- [ ] Cast still works as a button on phone for Aurelio.
- [ ] One bottom row, icons only, on TV and phone landscape, in both forms.
- [ ] Remote: focus never lost, Back closes every panel.
- [ ] Saved settings still load.
- [ ] All tests green, screenshots looked at.
