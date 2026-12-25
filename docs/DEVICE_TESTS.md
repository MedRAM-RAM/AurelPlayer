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

## 2.3.0 designs

- [ ] Settings → Interface: switch between Stage and Classic; the choice is kept after a restart.
- [ ] TV, Stage: hold left and right on a long row, change rows, hold OK for the menu, open a title and come back to the same frame.
- [ ] TV: a series opens on its next episode; Down shows the season, similar titles and cast.
- [ ] TV player: opening a title never shows a black screen; hold right to seek, then release; OK during an intro skips it; Back hides the controls and then leaves.
- [ ] Phone, Stage: swipe up and down between titles and sideways between rows; hold a title for its menu.
- [ ] Tablet in both rotations, a foldable open and closed, a phone on its side.
- [ ] Arabic and English on each of the above.

## 2.3.1 Wall and Index

- [ ] Settings → Interface shows Stage, Wall, Index and Classic; each opens at once without a restart.
- [ ] TV, Wall: hold left on a long row, go down through all rows, press OK on an open card; the picture grows to the title page and Back folds it into the same card.
- [ ] TV, Index: hold down through a long list, change lists with left and right, open a title and come back to the same name.
- [ ] Phone, Wall: the row names stay on top while scrolling; a tap opens the panel under the row and marks the poster, a second tap closes it, Details opens the title page.
- [ ] Phone, Index: the list snaps to a name; the page and the bottom bar change colour together.
- [ ] Both designs on a tablet, a phone on its side, in Arabic and English, and with a film that has no picture.

## 2.3.2 Tonight

- [ ] Settings → Interface → Tonight. TV: Up from the first title reaches the bedtime, left and right move it by a quarter, Down goes back to the list; titles change places while the focus stays on the same one.
- [ ] TV: on a series, left and right add and remove episodes; play it and check that playback stops after the last one.
- [ ] TV: the time on the title page equals the one on the bar; hold OK for the menu.
- [ ] Phone: drag the bedtime line slowly and quickly, tap it for the wheel, close the app and open it again: the time is kept.
- [ ] Phone: tap a banner for the sheet, change the number of episodes, play; hold a banner for the menu; pull down to refresh.
- [ ] After the bedtime the heading says so and the shortest titles come first; after five in the morning the usual time is back.
- [ ] Player → sleep timer → after 2 episodes.
- [ ] 12-hour and 24-hour clock, Arabic and English, tablet and a phone on its side.

## 2.4.0 library

- [ ] TV and phone, every design: hold a title for the menu; More on its page opens the same menu; Back goes one page of the menu back.
- [ ] Menu → File, sound and subtitles: play the second file with other sound and no subtitles; the player starts with exactly those.
- [ ] Trailer from the library and from the web (YouTube app installed and not installed).
- [ ] Create a playlist from the menu, add three titles, reorder, rename, play all, shuffle, remove one, delete the playlist.
- [ ] Add a film to a collection; the film's page shows the rest of it; play all.
- [ ] A series with missing and coming episodes: they are dim, show their date and do not play.
- [ ] Open a person from the cast; walk the titles with the remote, the photo stays beside them.
- [ ] Library: filter by letter, genre and years, then shuffle; the count beside Filter is right; Clear brings everything back.
- [ ] Search by voice on a TV with a microphone remote and on a phone; the microphone is missing on a device without speech input.
- [ ] Settings → Interface → Home rows: hide, show and move rows; the home page follows at once.
- [ ] With an Aurel link the menu has no Delete; with an administrator account it does, and asks first.
- [ ] Update over 2.3.2 while the app is open in the background: it starts on the home page.

## 2.5.0 devices

- [ ] Phone and TV with the same account: hold a title on the phone → Play on another device → the TV. The film opens on the TV at the right place, the strip appears on the phone.
- [ ] Remote page: play, pause, both skips, drag the timeline, previous and next episode, volume and mute, sound, subtitles, stop. The phone's volume keys change the TV's volume.
- [ ] Arrows: walk the TV's home page, hold an arrow, OK, Back, Menu; type a word and check the TV's search page.
- [ ] While a film plays on the TV: Options → Continue on another device → the phone; and Continue here on the phone's remote page. Same second, sound and subtitles.
- [ ] Pick up the phone while the TV plays: the strip offers the remote after a moment; Hide keeps it away for that film.
- [ ] From Jellyfin Web on a computer: play on Aurel Player, seek, change the subtitles, send a message.
- [ ] Watch something on one device, go to the home page of another that stays open: it follows after a few seconds.
- [ ] TV asleep or app closed: the remote page says so and the strip goes.
- [ ] Aurel link with Aurel Server 5.3.0 and older: the devices page asks to update the server; with 5.3.01 phone and TV see each other.
- [ ] Android 7 to 9 TV box: the arrow keys from the phone work.

## 2.6.0 downloads

- [ ] Phone, every design: Download on a film; the button counts up, then says On device. The notification shows the same and its Pause works.
- [ ] A series: next 3 episodes, then the open season; the sizes look right and an offer that does not fit says so.
- [ ] Close the app from the recent apps while a file is coming: it goes on. Restart the phone: it goes on.
- [ ] Turn Wi-Fi off half way: the page says it waits for Wi-Fi; turn it on: it goes on from the same place, not from zero.
- [ ] Stream another title while one is coming: the download stands still and goes on after it.
- [ ] Airplane mode: the home page shows what is here within a few seconds; play a film with subtitles, seek with previews, skip the intro, next episode.
- [ ] Watch half of it in airplane mode, go back online and open the title on another device: same place there.
- [ ] Settings → Downloads → Delete after watching: watch to the end; the file goes, and the title is marked as watched on the server.
- [ ] SD card or USB drive: choose it, download, take it out and put it back.
- [ ] TV: walk the Downloads page, hold OK on a title, pause and delete with the remote.
- [ ] An account without the download right has no Download button.
- [ ] Aurel Server on the same phone: no Download button, because the files are already here.
- [ ] Android 15 or later: a very long download goes on after six hours once the app is opened.

## 2.7.0 Aurel Server

- [ ] Aurel Server 5.3.02 with an administrator account: Library shows Discover and Requests, Settings shows Aurel Server.
- [ ] Discover: scroll far down, open a title, come back: same place, and what was asked for has a clock.
- [ ] Ask for a film; follow it in Requests until it is in the library. The note comes, a tap opens it.
- [ ] Ask for two seasons of a series, later for a third from the series' own page (More → More seasons).
- [ ] Close the app after asking: the note still comes, within about an hour of the title.
- [ ] Look for another copy, cancel a download, take a request back.
- [ ] A link without the right to ask: no Discover, no search outside, Requests shows only what is on its way.
- [ ] Aurel Server 5.3.01: Settings → Aurel Server asks to update it, nothing else changes. A plain Jellyfin server: no trace of all this.
- [ ] TV: walk Discover, the year list, a series down to its last season and back up, and Requests with the remote.
- [ ] TV signs in with a code while Aurel Server is open on the phone: the question appears there.
- [ ] Aurel Server on the same phone: Open in Aurel Player opens the right title; signed in to another server it says so.
- [ ] Turn a service off, then start it from Settings → Aurel Server.

## 2.8.0 Watching together, trailers, intros

- [ ] Phone and TV with two accounts: start a group from a title's menu on one, join in Library > Watch together on the other. Both play, and the sound is together.
- [ ] Pause, skip and change the subtitles on each side: the first two are for both, the subtitles are not.
- [ ] A series: the next episode opens on both.
- [ ] Turn Wi-Fi off on one for ten seconds: the other waits for a moment and goes on; the first finds its way back.
- [ ] Close the player on one: the other plays on. The strip at the bottom leads to the group and back to the film.
- [ ] Take a call, or pull the headphones out, while in a group.
- [ ] Join with Jellyfin's web page or its own app.
- [ ] An account without the right to watch together: no such entry in a title's menu.
- [ ] A trailer on a phone: upright, on its side, the player's own full-screen button, back. It closes at its end.
- [ ] A trailer on a TV: OK pauses, left and right skip, down reaches the player's own buttons (an advertisement's Skip), back closes.
- [ ] A TV box without a web view: the trailer opens in YouTube.
- [ ] A server with an intro plug-in: the intro runs before a film from its beginning, Skip leads to the film; none when the film goes on, none when switched off.

## 2.9.0 Accounts

- [ ] Settings → Switch account → Add account: sign in as a second person; home, favorites, searches and downloads are theirs.
- [ ] Back to the first: one tap, no password, everything as it was.
- [ ] TV with two accounts: the question comes when the app opens; back closes it with the last account still in.
- [ ] Change a password on the server so that a session ends, then choose that account: the app asks for the password once.
- [ ] Airplane mode: switching still works and shows that person's downloads.
- [ ] Two accounts on two servers: the server's name stands below each.
- [ ] Settings → Sign in another device: the code of a TV app, and a wrong one.
- [ ] An Aurel link as one of the accounts; take the link back on the server and choose it.

## 2.13.0 Subtitles in time, people, settings, opening

- [ ] A film with an added subtitle that is early or late: it is right within about half a minute, a note at the top says by how much, and the next time it is right from the start.
- [ ] The subtitle of another cut or another film: nothing moves, the timing panel says that it is not sure.
- [ ] Move the subtitle by hand: it stays there, also after closing the player. Automatic in the timing panel puts it right again.
- [ ] Mobile data: no listening unless the server is near. Settings → Subtitles and sound: the switch stops it.
- [ ] A series without marks on the server: from the second episode on, Skip appears at the intro and at the credits, in time.
- [ ] Choose a subtitle, close, open the same title: it comes back. The next episode has the same language. "None" is remembered too. Then on another device of the account.
- [ ] A phone upright: the lines stand in the middle of the black area below the picture. Sideways with the controls up: between the pause button and the timeline, also with two lines and the largest size.
- [ ] Every font in Arabic, with vowel signs, and in English, French and Turkish. The size stays about the same from one to the next.
- [ ] Aurel Server 5.4.01 on the same phone, stopped: open the player, tap a name; the library starts by itself and the home page comes. The same without Wi-Fi and without internet.
- [ ] The same on the slowest phone at hand, right after the phone was restarted (2.13.1 and Aurel Server 5.4.02): neither app closes.
- [ ] Aurel Server 5.4.0 on the same phone: signing in still works through its own window.
- [ ] A second phone comes in with the owner's link, answers "Somebody else": a new account with the same library; neither sees what the other one watched. Remove that person in Aurel Server.
- [ ] Settings → Account and watch history: switch saving off, watch something: nothing appears under Continue watching anywhere.
- [ ] TV starts a film: within about ten seconds the phone shows it above its bar. Pause from there, then Continue here: the same second, and the TV stops.
- [ ] TV: the first start is in Arabic; English on the sign-in page and back. No Discover in the library, search and settings.
- [ ] TV: walk the settings with the remote; the page follows the list, left goes into it and back comes out.
- [ ] Settings → Appearance: one design for the app and another for the player.
- [ ] The opening on a phone, on a TV box, with a tap in the middle of it, with animations switched off in Android, and when a title is opened from Aurel Server.
- [ ] The launcher icon round, square and themed; the banner on the TV.

## Languages and feedback

- [ ] On a phone and TV, open the globe on sign-in. Choose a language, relaunch, check the settings and playback controls, then switch back to the device language. Check Arabic direction, Bengali and Hindi glyphs, Indonesian and Simplified Chinese.
- [ ] On sign-in and in Settings → Updates and about, try both feedback types. Verify the text limit and device preview. Dismiss, reopen and check the draft.
- [ ] With a test dashboard, disconnect during submission, then retry. Check for one Player report, no credentials, a cleared draft on success and a retained draft on HTTP 429. Check app filters and the older Server rows.
