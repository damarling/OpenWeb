# openweb

A small open source web browser built on Electron (Chromium). It has tabs, back, forward, reload, an address bar with a choice of search engine (Google by default), and keyboard shortcuts.

## Run it

Install [Node.js](https://nodejs.org) (current LTS), then in this folder:

    npm install
    npm start

## Build installers with GitHub

Push this project to GitHub, open the Actions tab, pick "Build desktop apps" and open the finished run. Download the file for your system: `open-web-windows`, `open-web-macos` or `open-web-linux`.

The installers are not signed by a verified publisher. On Windows, choose More info, then Run anyway. On macOS, try to open the app, then allow it under System Settings, Privacy & Security. On Linux, make the AppImage executable before running it.

## Shortcuts

Ctrl (Cmd on macOS) + T new tab, W close tab, L address bar, R reload. Alt + Left/Right goes back and forward.

## Build with GitHub

Push this project to GitHub, open the Actions tab, and wait for "Build openweb". The finished run offers downloads for Android, Windows, macOS and Linux. These are unsigned test builds, so your system may warn you before opening them. The macOS build is for Apple silicon.

## Android (10 or newer)

You can also open the `android` folder in Android Studio and press Run.

The Android app has tabs, search, reload, downloads and Back button support. It does not yet support file uploads, fullscreen video or keeping tabs after the app is closed.

## Limits

This is an early version. It has no bookmarks, saved history, extensions, ad blocking or automatic updates, and websites are denied camera, microphone, location and notifications. Keep Electron up to date for security fixes, and don't rely on it for banking or other sensitive use.

## License

MIT
