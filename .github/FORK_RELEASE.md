# Fork notes

This fork of [lukaspieper/Gcam-Services-Provider](https://github.com/lukaspieper/Gcam-Services-Provider) adds a lock screen viewer. Only the `photosonly` flavor is built and published.

## What is different

See [fork-release-features.md](fork-release-features.md). The code lives in `PreviewRedirectActivity.kt` and `ZoomImageView.kt`. Google Camera passes the media store ids of the locked session in the extra `com.google.android.apps.photos.api.secure_mode_ids`; the viewer shows exactly these and nothing else.

## Install

1. Uninstall the upstream app (same package ID `com.google.android.apps.photos`, different signing key).
2. Install `gcam-services-provider-fork.apk` from the latest release, for example with Obtainium.
3. Optional: allow access to photos and videos in the app's permissions, so the viewer can page through all items of a locked session.

## Releases

`.github/workflows/fork-release.yml` is the only workflow in this fork. Every other day (04:47 UTC on odd days) it checks upstream for a newer stable release tag, merges it into `main`, records the tag in `.github/upstream-release-tag` and publishes a signed APK. A scheduled run builds only when it merged a new upstream release in that run. It also builds on pushes to `main` (except changes under `.github/` and Markdown files) and can be started with **Actions > Build and publish customized Gcam Services Provider > Run workflow**.

The fork owns `.github/workflows/`: the sync merges with `--no-commit`, then resets that folder to the fork's state, so upstream workflows never come back. If other files conflict, the run creates the marker branch `sync-conflict/<tag>`, fails once with instructions, and later runs skip that upstream release with a warning. To resolve, merge the upstream tag by hand, keep the fork's `.github/workflows/`, set `.github/upstream-release-tag` to the tag, push to `main`, and delete the marker branch.

The version is set by the workflow through `FORK_VERSION_NAME` and `FORK_VERSION_CODE` (see the end of `app/build.gradle.kts`). The upstream version lines stay untouched, so upstream version bumps merge cleanly.

Repository Actions secrets:

- `GSP_KEYSTORE_BASE64`: base64-encoded fork-specific release keystore, key alias `gsp-release`
- `GSP_KEYSTORE_PASSWORD`: keystore password
- `GSP_KEY_PASSWORD`: key password

Use the same keystore for every release so Android accepts later APKs as updates.
