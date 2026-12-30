# TabVault

A lightweight Kotlin Android browser where **every tab is fully isolated**.

Open a site in one tab and log in. Open a new tab and that login is not
there — no cookies, no localStorage, no cache, no session is shared.
You can log in with a different account in the new tab, in the same app.
Give each tab a name, like "Work Gmail" or "Personal", and see all tabs
in the overview screen.

Deleting a tab asks you to type `DELETE` first, because it removes that
tab's login, cookies and all its data for good.

## How isolation works

Each tab gets its own Android WebView **profile**
(`androidx.webkit` multi-profile API):

- `ProfileStore.getOrCreateProfile("tab_<uuid>")` creates the profile.
- `WebViewCompat.setProfile(webView, name)` binds the tab's WebView to it
  before anything loads.
- Cookies, DOM storage, cache, service workers and geolocation
  permissions live inside that profile only.
- Deleting a tab deletes its profile, so its logins and data are wiped.
- A popup window opened by a page becomes a new tab sharing the parent
  tab's profile, exactly like a desktop browser popup. It never sees any
  other tab's data.
- Downloads send only the current tab's cookies.

## Permissions

Voice (microphone), camera, location and notifications work: when a
site asks, TabVault asks Android for the permission and passes the
answer to the page.

## Extensions and scripts

Turn on **Developer mode** in Settings, then tap **Ext** and load an
extension file (`.zip` or `.crx`). TabVault reads its `manifest.json`
and runs its **content scripts** on matching sites.

Honest limit: real Chrome extensions cannot fully run inside Android
WebView. Content scripts work; background pages, popups and `chrome.*`
APIs do not. That is an Android limit, not an app choice.

You can also add **userscripts** directly: your JavaScript runs on
matching pages, Tampermonkey style, with `GM_addStyle` and `GM_log`.

## Requirements

- Android 7.0 (API 24) or newer.
- An up-to-date Android System WebView (or Chrome) that supports the
  multi-profile feature, checked at runtime with
  `WebViewFeature.MULTI_PROFILE`. Most phones with an updated WebView
  support it, including Android 11 and 13 devices.
- If the WebView is too old, the app says so and allows only one tab,
  instead of silently sharing one session between tabs.

## Features

- Named, fully isolated tabs, tab strip and full-screen tab overview
- Delete confirmation: type `DELETE` to remove a tab and its data
- Address bar with search, back / forward / reload / home
- Voice, camera, location and notification permissions
- Userscripts (extension-style JavaScript per site)
- Google sign-in per tab, a different Google account in each tab
- Fast parallel downloads with resume, file upload, tabs survive restart
- Settings: developer mode, desktop site, JavaScript, block images,
  autoplay, popups, search engine, text size, download connections,
  third-party cookies, Safe Browsing, clear history, keep screen on
- Bookmarks, history, find in page, reader mode, translate, share,
  copy link, clear one tab's data
- Very small: no AppCompat, no Material, just androidx.webkit

## Build

Open the project in Android Studio and run, or from a terminal:

```
./gradlew assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

Developed by **Riad Developer**.
