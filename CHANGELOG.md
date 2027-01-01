# Changelog

Notes for released versions are in `docs/release-notes/`.

## Unreleased

- Shorter player messages, most now fit on one chat line: the respawn line, collecting an emptied grave, the sharing notice, and the not-nearby, still-saving and couldn't-open replies. The sharing notice still names the owner only when Posse allows it, and keeps how long access lasts. The respawn line still runs past one line (324 px at 123, 64, -456 in world; about 380 px with long coordinates in world_nether). Tested: unit tests (`./gradlew build`, 50) and the leak check. Not tested: the bot suites (their expected strings were updated but not run) and a real game client.
