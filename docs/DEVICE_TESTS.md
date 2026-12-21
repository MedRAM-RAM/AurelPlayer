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

## 2.2.0 playback and TV

- [ ] Try a TV and a box in forced TV mode. Test Menu, arrows, OK, Back, channel and caption buttons with Arabic and English layouts.
- [ ] Open chapters and episodes with the remote. Select a different title and verify the timer, episode list and Trickplay frames.
- [ ] Use the advanced shortcut layout on a narrow screen. Scroll to the last button, hide a shortcut, reorder it and restore defaults.
- [ ] Check a direct file with embedded ASS in MPV, switch back to ExoPlayer, verify playback position, then select an external subtitle.
- [ ] Verify auto fallback, volume boost, equalizer, cropping and screenshot output on both ARM ABIs.
- [ ] Enable background audio, switch apps, pause from notification, return and compare with PiP when disabled. Minimize, restore, switch titles, sign out.
- [ ] Check sleep and A–B playback near the end of an episode with auto-next enabled.
