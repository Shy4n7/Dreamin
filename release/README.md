# Release signing key

`dreamin-friends.jks` signs the APKs that the Release APK workflow publishes for friends.
It is committed on purpose so GitHub can build without any stored secret. That means anyone can
sign an APK with this key, so it is only suitable for a small private-circle app. It is a different
key from the one on the owner's own phone (the local debug key), so the two installs cannot update
each other.

Keep using the same key for every release: a different key forces people to uninstall, which deletes
their playlists and history.

To publish a new version: change the number in `release/VERSION` and merge it to main. The workflow builds the APK and creates the release `v<number>`.

The number also becomes the version inside the app. Once a day at most, the app looks up the newest
release on GitHub, and Home shows "Update to <number>" on phones with an older one. So give every
release a higher number, made of digits and dots only.
