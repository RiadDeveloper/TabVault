# TabVault

A lightweight, high-security Kotlin Android browser where **every tab is fully isolated**.

Open a site in one tab and log in. Open a new tab and that login is not
there — no cookies, no localStorage, no cache, no session is shared.
You can log in with a different account in the new tab, in the same app.

## How isolation works

Each tab gets its own Android WebView **profile** (`androidx.webkit` multi-profile API):

- `ProfileStore.getOrCreateProfile("tab_<uuid>")` creates the profile.
- `WebViewCompat.setProfile(webView, name)` binds the tab's WebView to it before anything loads.
- Cookies, DOM storage, cache, service workers and geolocation permissions live inside that profile only.
- Deleting a tab requires typing `DELETE` (or instant wipe in Burn-After-Close mode) and permanently deletes its profile.
- Popups opened by a page become tabs sharing only the parent tab's profile.
- Downloads send only the current tab's cookies.

## Features (1.0.3)

### Privacy, Security & Isolation
- Built-in **Ad & Tracker Blocker** with live blocked counter & per-site whitelist
- **HTTPS-Only Mode** (auto-upgrades `http://` to `https://`)
- **URL Tracking Parameter Stripper** (`utm_*`, `fbclid`, `gclid`, etc.)
- **Anti-Fingerprint Shield** (canvas noise, DoNotTrack, hardware spoofing)
- **4-Digit Vault PIN Lock** (app lock + individual tab locking)
- **Burn-After-Close** ephemeral tabs
- **Cookie & LocalStorage Live Inspector / Editor** per tab
- **Site Security & SSL Info Sheet** + Suspicious URL / IDN Homograph warnings
- **User-Agent Switcher** (Default, Desktop Chrome, iPhone Safari, Firefox Linux, Googlebot, Custom)

### Tab Management & Power Browsing
- **Color Tags, Categories & Pinning** for tabs
- **Full-Screen Vault Tab Overview** with live search, category/pinned filters, duplicate, hibernate, and split-screen
- **Split-Screen Dual-Tab View** (browse two isolated tabs simultaneously)
- **Tab Hibernate / Sleep** to save RAM on background tabs
- **Recently Closed Tabs** (undo/reopen)
- **Picture-in-Picture (PiP)** mode
- **Long-Press Link Context Menu** (open in new isolated tab, copy, download)
- **Bottom-bar swipe gestures** to switch tabs

### Developer & Power-User Suite
- **In-App DevTools** (live Console + interactive JS REPL, Network Request Logger, Page Source Viewer)
- **Element Hider** (tap any element on a page to hide it)
- **Custom CSS Injector** per tab
- **Force Dark Mode** for bright websites
- **Userscripts & `.zip` / `.crx` Extension Importer** with built-in templates (`GM_addStyle`, `GM_log`)
- **QR Code Generator** for sharing URLs
- **Save Page as PDF**, **Full-Viewport Screenshot**, and **Offline `.mht` Page Archives**

### Reading, Search & Customization
- **Custom Animated Vault UI** (rounded bottom sheets, spring dialogs, 5 dynamic accent themes)
- **Bottom Address Bar** (one-handed mode) & **Immersive Fullscreen**
- **Live Floating Find-in-Page Bar** with match counter
- **Enhanced Reader Mode** (Dark / Sepia / Light themes, font switcher, reading time)
- **Text-to-Speech (TTS) Read Aloud** with speed control (`1.0x`–`2.0x`)
- **Multi-Language Page Translator**
- **Smart Address Bar Autocomplete** (Bookmarks, History, Open Tabs, Clipboard "Paste & Go", Voice Search)
- **Parallel Download Manager** with live speed, progress, pause/resume/open
- **Night Light Blue-Light Filter**, **Vault Calculator**, **Scratchpad Notes**, and **JSON Backup/Restore**

## Build

```bash
./gradlew assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

Developed by **Riad Developer**.
