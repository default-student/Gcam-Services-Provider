# Gcam Services Provider, lock screen viewer fork

This is a fork of [lukaspieper/Gcam-Services-Provider](https://github.com/lukaspieper/Gcam-Services-Provider). It
changes one thing: when the device is locked, tapping the thumbnail in Google Camera shows the pictures you just took
in a small built-in viewer above the lock screen. Only the *photosonly* flavor is built and published.

## The apps involved

| App | Role | Changed by this fork |
|-----|------|----------------------|
| Google Camera (Pixel Camera) | Takes the pictures, also when started from the lock screen. | No, unchanged |
| Gcam Services Provider, flavor *photosonly* (package `com.google.android.apps.photos`) | Poses as Google Photos and hands the camera's thumbnail tap to the gallery app. | Yes, this fork replaces it |
| Gallery app, for example Fossify Gallery | Shows the picture. | No, unchanged |
| Google Photos | The app the camera really expects. | Not installed |

## The problem

Google Camera always calls "Google Photos" when its thumbnail is tapped. The upstream app receives that call and
forwards it to the default gallery app with a plain `VIEW` intent. That works while the device is unlocked.

Gallery apps normally may not show above the lock screen. So when the device is locked, the lock screen jumps in front
and goes away again (a flicker), and nothing opens. This is upstream issue
[#153](https://github.com/lukaspieper/Gcam-Services-Provider/issues/153), open since February 2025.

Observed on a Pixel with GrapheneOS (Android 17), Google Camera 10.4 and Fossify Gallery 1.14.3.

## What this fork does

The thumbnail tap is handled in one of three ways:

- **Device unlocked:** unchanged. The default gallery app opens.
- **Device locked, and the camera passes the media of the current locked session** (extras
  `com.google.android.apps.photos.api.secure_mode` and `com.google.android.apps.photos.api.secure_mode_ids`): a
  minimal built-in viewer shows exactly those photos and videos above the lock screen. Nothing else from the library
  is reachable there. The viewer needs Android 11 or newer.
- **Device locked otherwise:** the app asks for the unlock first, then opens the default gallery app.

What the viewer can do:

- Swipe left or right on a photo to move between the items of the session.
- Pinch to zoom, drag to pan, double tap to zoom in and back out.
- Previous and next buttons with a position counter.
- Tap a video to play or pause it.
- "Open in gallery": asks for the unlock first, then opens the current item in the default gallery app.
- It closes when the screen turns off.

## Why a fork and not something else

- **Upstream:** the upstream app only forwards to the gallery app and cannot show anything itself. Issue #153 is
  unresolved.
- **Changing the gallery app:** that would be the wrong place. A gallery that may show above the lock screen puts the
  whole library there. This fork shows only the items the camera names for the locked session.
- **Ready made alternatives:** they mean giving something up. Either use the GrapheneOS camera app, which has its own
  lock screen viewer, instead of Google Camera, or install the real Google Photos.

The idea is not new: CalyxOS'
[GCamPhotosPreview](https://gitlab.com/CalyxOS/platform_external_calyx_GCamPhotosPreview) solved the same problem with
a built-in viewer at one point.

## Install

1. Uninstall the upstream app first. It has the same package ID (`com.google.android.apps.photos`) but a different
   signing key, so Android will not install one over the other.
2. Install `gcam-services-provider-fork.apk` from the
   [releases page](https://github.com/default-student/Gcam-Services-Provider/releases), for example with Obtainium
   using the repository URL `https://github.com/default-student/Gcam-Services-Provider`.
3. Optional: grant the photos and videos permission in the app's permissions in the Android settings. It is needed to
   page through all items of a locked session. Without it only the tapped item is shown.

The app still has no internet permission. The download links and the signing certificate hash in the upstream README
below belong to the upstream app, not to this fork.

## Updates from upstream

A workflow checks every other day for a new upstream release tag. If there is one, it merges it and publishes a signed
APK, signed with the same fork key so it installs as an update. Details are in
[.github/FORK_RELEASE.md](.github/FORK_RELEASE.md).

---

The original upstream README follows unchanged.

# Gcam Services Provider

[![continuous](https://github.com/lukaspieper/Gcam-Services-Provider/workflows/continuous/badge.svg)](https://github.com/lukaspieper/Gcam-Services-Provider/actions)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](https://github.com/lukaspieper/Gcam-Services-Provider/blob/master/LICENSE)

This app 'simulates' certain components of Google Play Services required by the Google Camera (Gcam) app, enabling it
to be used on devices without Google Play Services.

### Comparison: [GrapheneOS' Gcam support](https://grapheneos.org/usage#google-camera)

> [!IMPORTANT]
> On GrapheneOS the *photosonly* flavor is the only one that is supported.

Since April 2023 GrapheneOS is able to run Gcam without additional steps. Here is the relevant part of
the [changelog](https://grapheneos.org/releases#2023040400):

> add generic compatibility shim catching the exception from the Gservices provider being missing to enable apps like
> Google Camera [...] to work without GSF installed since they don't have any actual hard dependency on either GSF or
> Play services

However, the button that opens the last photo taken won't work unless Google Photos is installed. If you want to use
your favourite gallery app instead, install the *photosonly* flavor of this app.

### Comparison: [microG](https://github.com/microg)

microG is a open source re-implementation of the Google Play Services (client side). Among other
things, [signature spoofing](https://github.com/microg/android_packages_apps_GmsCore/wiki/Signature-Spoofing) is used to
achieve this goal. In comparison, this app only aims to get Gcam running without Play Services. Therefore this app does
not need any security compromising hacks or permissions (no Internet access, no storage access and of course no root
access).

## How to install this app?

> [!IMPORTANT]
> Using GrapheneOS? Make sure you read the comparison with *GrapheneOS' Gcam support* above!

There are three flavors of this app named *basic*, *photos*, and *photosonly*. All come without UI and therefore have no
icon in the app drawer. But of course the installation is listed in the Android settings (e.g. for uninstallation).

*Basic* includes everything you need to get Gcam running but the button opening the last taken photo will not work. The
*photosonly* flavor supports this button but does **not** provide the features of the *basic* flavor; it is meant to be
used alongside Play Services/microg. The *photos* flavor has all features from *basic* and *photosonly* combined in one 
app.

| Flavor       | Incompatible apps                                                 | Download                                                                                                                                              |
|--------------|-------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------|
| *Basic*      | - Google Service Framework (GSF)<br/>- microg                     | [GitHub](https://github.com/lukaspieper/Gcam-Services-Provider/releases)<br/>[F-Droid](https://f-droid.org/de/packages/de.lukaspieper.gcam.services/) |
| *Photosonly* | - Google Photos                                                   | [GitHub](https://github.com/lukaspieper/Gcam-Services-Provider/releases)                                                                              |
| *Photos*     | - Google Service Framework (GSF)<br/>- microg<br/>- Google Photos | [GitHub](https://github.com/lukaspieper/Gcam-Services-Provider/releases)                                                                              |

### Gcam compatibility

The following does not apply to the *photosonly* flavor!

* Use a [compatible Android OS](https://github.com/lukaspieper/Gcam-Services-Provider/discussions/28) ([#22](https://github.com/lukaspieper/Gcam-Services-Provider/issues/22#issuecomment-814239882)) or modded Gcam
* Gcam version >=10.x is currently unsupported ([#190](https://github.com/lukaspieper/Gcam-Services-Provider/issues/190))

### Signing certificate hash (SHA-256)

```
357c243c84da6b10b6b34fcdccabb6c9f839d8cf0f7d93d4f45f0213fed6bc5e
```

