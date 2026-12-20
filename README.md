<p align="center"><img src="docs/icon.png" width="120" alt="Mochi Island"></p>

# AndroidIsland

Dynamic-Island style overlay for Android punch-hole phones. Hidden when idle; it morphs out of the camera hole with spring physics.

| Feature | What it does |
|---|---|
| **Notifications** | Telegram / Viber / TikTok (and optionally any app). Compact pill → tap → rich card with avatar, app badge, time. Blur-sequence reveal. Swipe ←/→ = last 8, swipe ↑ = dismiss, tap the card = open the app. |
| **Volume pill** | Appears on volume key presses. Drag horizontally on it to scrub the real volume. |
| **Clipboard drawer** | Every copy (text, link, photo) is kept. Cards: tap = select, copy icon / *Tap to Paste* = paste, **long-press = drag into another app**. Drag a photo/text/link from a chat **up into the island** to save it. |
| **Fallbacks** | If the target app ignores a drag, the island offers *Tap to share* (photo, Android share sheet) or *Tap to paste* (text, via the optional Accessibility service). |
| **Settings** | Position, compact size, unified corner radius, speed, bounce, display time. |

`preview/index.html` is the interactive browser prototype (same spring maths and layout) — open it in any browser.

Gestures on the punch-hole: **tap** = latest notification · **hold** = notification stack + clipboard bubble · **swipe down** = clipboard. Swipe the clipboard **up** to close. Add the **Clipboard** Quick Settings tile for one-tap access.

Saving into the clipboard: copy, **Share → Save to Mochi Island** (any app), text-selection menu, or drag up to the island from apps that start system drags (Chrome, Photos, Files…). Telegram and Viber do not start system drags, so use Share there.

Enable the **Island accessibility service** so the island is drawn above the status bar and covers the signal / battery icons.

## Upload to GitHub (easy)
Run `push-to-github.command` (double-click on macOS, or `./push-to-github.command`), paste your empty repo URL, done.

## Build

```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
```
Or push to GitHub → **Actions → Build debug APK** → download the artifact. Or open in Android Studio (JDK 17).

### Release
Push a tag: `git tag v2.0.0 && git push --tags` → the *Release APK* workflow attaches the APK to a GitHub Release.
To sign with your own key add repo secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (otherwise the debug key is used).

## First run
Grant **Display over other apps**, **Notification access**, (Android 13+) **Notifications**, then switch **Island on**.
Optional: enable the **Island** accessibility service so *Tap to Paste* can paste straight into the focused text field. It only performs "paste" and never reads screen content.

## Limits (Android, not bugs)
- Android 10+ blocks background clipboard reads; the app briefly flashes a transparent activity to read it.
- The system volume panel still shows; Android has no API to hide it.
- Dropping files *into* the island depends on the source app granting read access to the dropped URI; some apps don't. Copying the image instead always works.
- Drag & drop out of the island only works in apps that accept drops (Telegram, Chrome, Gmail… vary by app/version).
- Cutout position differs per phone: adjust *Horizontal* / *Top distance* in settings.

## Project layout
```
app/src/main/java/com/apex/island/
  Island.kt        overlay windows + spring engine + gestures + drag & drop
  NotifViews.kt    compact / expanded notification content
  VolumeBar.kt     volume pill     ClipPanel.kt   clipboard drawer
  IslandService.kt foreground service (clipboard + volume listeners)
  NotifListener.kt notification capture      PasteService.kt  optional auto-paste
  Models.kt        Item, Clip, ClipStore      MainActivity.kt  settings UI
preview/index.html browser prototype
```

## မြန်မာ အကျဉ်း
Punch-hole camera နေရာမှာ iPhone Dynamic Island လို ပေါ်လာတဲ့ overlay app ပါ။ Telegram/Viber/TikTok notification၊ volume pill၊ clipboard drawer (drag & drop နဲ့) ပါတယ်။ GitHub ကို push လုပ်ရင် Actions က APK ထုတ်ပေးပါမယ်။ Settings ထဲက permission သုံးခု ခွင့်ပြုပြီး "Island on" ဖွင့်ပါ။
