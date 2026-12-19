# Device tests (manual)

Run on a real phone with an Aurel server. Mark each line pass / fail with the phone model.

- [ ] Sign in with an Aurel link; the address shows masked in Settings.
- [ ] Sign in with address + user + password; with Quick Connect (code approved from another device).
- [ ] Home loads continue watching, next up, libraries, latest. Pull to refresh.
- [ ] Library sort and filters; series page with seasons and episodes; search; favourite; mark watched.
- [ ] HEVC 10-bit (direct play or transcode fallback, no black screen).
- [ ] AV1 file on a phone without an AV1 decoder falls back to transcode.
- [ ] DTS and TrueHD audio play (FFmpeg); passthrough Off vs Default on a soundbar.
- [ ] ASS subtitles, PGS subtitles, external SRT, own subtitle file from the phone.
- [ ] Subtitle size, colour, background and position apply.
- [ ] Gestures: double tap seek, drag seek, volume (right), brightness (left), pinch, hold speed, lock.
- [ ] Skip intro button and auto skip; next episode countdown; "still watching?" after 3 episodes.
- [ ] Resume position is kept after closing the player.
- [ ] Picture in picture (home button while playing), back to full screen.
- [ ] Dolby Vision file on a phone without DV plays (HDR10 fallback).
- [ ] External player (VLC / MX) with an Aurel link.
- [ ] Arabic: layout right-to-left, player controls left-to-right.

## 1.1.0: engines and player controls
- [ ] Settings > Player engine: Automatic / ExoPlayer / mpv are saved and used on the next film.
- [ ] mpv plays: H.264, HEVC 10-bit, AV1, a file with DTS/TrueHD. Image appears (surface), seek, pause, speed, resume position.
- [ ] mpv: ASS (styled) and PGS subtitles show; subtitle size, colour, position apply; external SRT and own file work.
- [ ] mpv: subtitle delay and audio delay change the sync; picture sliders change the image; Anime-tuned and Sharper presets; aspect ratios; screenshot saved; frame step.
- [ ] mpv over HTTPS server (valid certificate) and over the Aurel link (HTTP).
- [ ] Automatic: a file with ASS subtitles starts in mpv (badge "mpv" in the top bar); a plain SRT file starts in ExoPlayer.
- [ ] Automatic: a file ExoPlayer cannot decode switches to mpv once, at the same position, then to server conversion if mpv fails too.
- [ ] Switch engine from the player: position kept, speed kept, no sound from the old engine.
- [ ] Seek bar: drag shows a thumbnail preview and time; chapter ticks; skippable segment highlighted; "ends at" time.
- [ ] Buttons: repeat one, sleep timer (minutes and end of episode), A-B loop (3 taps), chapters list, episodes list (plays the chosen one), volume boost, rotate, audio only, previous/next chapter.
- [ ] Customize buttons: hide, show and reorder; reset; survives closing the player.
- [ ] Background: press Home while playing: sound continues with a notification (play/pause, seek); return to the app: video is back. Setting off: pauses instead.
- [ ] Notification permission (Android 13+) asked once; playback works if refused.
- [ ] Android 7 phone: no mpv option, the app and ExoPlayer work.

## 1.3.0

- Minimize from the player: sound continues, the strip appears above the tabs, play/pause, progress, tap returns to the video, the cross stops playback and closes the player.
- Minimize with "Keep playing in the background" turned off: it still keeps playing (minimize is explicit).
- Subtitles > Search online: pick a language, results list from the server plugin; tap one: it appears as a subtitle on the picture within a few seconds, with ExoPlayer and with mpv. With no plugin installed the page says the search failed.

## 1.4.0

- Equalizer with ExoPlayer: a preset changes the sound; Flat returns to normal; the setting survives restarting the app and switching engine. Check a device whose equalizer has only a few bands.
- Equalizer with mpv: same checks (the filter is applied through mpv's `af`).
- Crop: pick 2.39:1 on a file with baked bars; the picture fills the screen with ExoPlayer (subtitles also scale) and mpv (`video-crop`; needs mpv 0.33+). Auto detect needs a title with trickplay on the server.
