# Changelog

Notes for released versions are in `docs/release-notes/`.

## Unreleased

- Shorter player messages, most now fit on one chat line: collecting an emptied grave, the sharing notice, and the not-nearby, still-saving and couldn't-open replies. The sharing notice still names the owner only when Posse allows it, and keeps how long access lasts: a time, or until the sharer stops. The respawn line keeps that your things are safe, says to right-click the lantern and what `/grave` does, so it runs to two lines (about 500 px at 123, 64, -456 in world). Unit tests updated for this wording; CI runs them. Not tested locally: the unit tests, the bot suites (their expected strings were updated but not run) and a real game client.
