# Changelog

## 2.6.0
- Reply box redesigned with a blue tint, single input capsule and animated send button.
- Bluetooth uses the supplied headphone SVG.
- Softer springs, content fades, no overshoot.

## 2.5.0
- Customize screen redesigned (fixed preview, island chips, main-screen sliders).
- Volume pill: no longer hidden by the system volume panel; faster level detection.
- Fixed islands sliding in from the side after a size change.
- Removed the green line on the music island; glass download percent circle.
- Battery/Bluetooth percent arcs, smaller particles, cleaner battery card, Battery Saver and Charge Limit buttons.

## 2.4.0
- Added **Battery & Charging Island** (`BatteryViews.kt`) modeled faithfully after the "My Energy" Soft Fluid design:
  - **Compact Battery Island** (`bat_mini`): left side shows a 3D frosted horizontal battery with glowing liquid fill; right side shows percentage (`18%` / `60%` / `80%`) and **smoothly morphs into a glowing ⚡ lightning bolt** when charging starts.
  - **Full Battery Card** (`bat_card`): expands smoothly on tap with Soft Fluid translucent glass + top-down **Green (>60%) / Yellow-Amber (21–60%) / Coral-Red (≤20%)** optical tints, **drifting glowing background energy particles** (zero `BlurMaskFilter` for 120fps no-lag performance), centered 3D frosted battery with dual-clip high-contrast percentage, live status row (`Charging · Fast` / `Low battery` · `% used`), and `Energy | Details` glass pill switcher.
  - Wired real Android `ACTION_BATTERY_CHANGED`, `ACTION_POWER_CONNECTED`, and `ACTION_POWER_DISCONNECTED` listeners in `IslandService.kt` with automatic low-battery alerts (20%, 15%, 10%, 5%) and persistent charging mini-island option.
  - Added `bat_mini` and `bat_card` to `CustomizeActivity.kt`, plus Settings toggles and interactive demo buttons (`Charging Anim`, `Low Battery`, `Battery Card`) in `MainActivity.kt` and `preview/index.html`.

## 2.3.1
- **Fixed Music Card Close / Dismiss**:
  - Added smooth swipe-up to close on the Music Card (and Download / Flashlight cards) in both Android (`Island.kt` / `Cards.kt`) and browser preview (`preview/index.html`).
  - Added tap-outside to collapse/close (`FLAG_WATCH_OUTSIDE_TOUCH`), punch-hole tap to dismiss `Mode.CARD`, and toggle-off when clicking the Music test button again.
  - Properly sets `dismissedTrack` and clears demo playback so the dismissed music card stays closed.
- **Fixed Music Slider Lag**:
  - Replaced click-only handler in `preview/index.html` with live `pointerdown` / `pointermove` / `pointerup` scrubbing (`setPointerCapture`, zero latency, paused tick during drag).
  - Kept Android `MusicSeekBar` isolated from card swipe-up / collapse clicks.
- **Fixed Play / Pause Flicker**:
  - Swaps Play/Pause SVG in-place in `preview/index.html` instead of rebuilding DOM and replaying the blur entry animation.
  - Added `lastMediaKey` caching in Android `Cards.kt` so play/pause never re-sets album art or ambient aura gradients.

## 2.3.0
- Renamed theme to **Zero-Lag Soft Fluid** (`Classic`, `Soft Fluid Dark`, `Soft Fluid Light`, `Soft Fluid Auto`) and tuned optical translucency to match Mochi Chat V48 Soft Fluid so wallpaper/icons bloom cleanly through dark & light frosted glass with crisp top/bottom light rims and zero-blur feathered side rims.
- **Music Card redesigned** to match the sleek translucent glass layout: rounded album art with bottom-right white play badge, crisp title/artist, borderless cast icon, borderless media controls (`shuffle · prev · pause · next · repeat`), glowing slim pill progress bar with `MM:SS` timestamps, and removed the continuous background `drift` animator for zero GPU drain.
- **Fixed Notification Reply**:
  - Fixed Reply button getting clipped off the bottom of the 78dp expanded notification card (compact `time + dot` row, hidden empty counter, dynamic `88dp` height when replyable).
  - Fixed `NotifListener` cancelling notifications *before* reply (which invalidated `RemoteInput` PendingIntents); replyable notifications now stay valid and are cancelled after reply/dismiss.
  - Also checks `WearableExtender` actions, sets `RemoteInput.SOURCE_FREE_FORM_INPUT`, Android 14+ `ActivityOptions`, keyboard IME Send action, reliable soft-keyboard focus, and tap-outside dismissal.
- **Fixed Flashlight Control & Slider**:
  - Safely finds the rear flash camera, wraps all Camera2 calls in `runCatching`, overrides `onTorchStrengthLevelChanged` (API 33+), and prevents callback echo jitter while scrubbing.
  - Rebuilt `TorchSlider` with explicit `onMeasure`, crisp vector flashlight & power icons, smooth multi-level brightness control, and working slide-left-to-turn-off even on single-level hardware devices.
  - Shrinks to a persistent mini `Flash` pill while flashlight is on so you can tap anytime to reopen the slider.
- **Compact Download Island**: shrunk compact pill from `160×54dp` down to `114×34dp` and expanded card from `340×122dp` down to `276×78dp` with a slim `4dp` progress bar.

## 2.2.0
- Added **Zero-Lag Soft Glass** theme ported from Mochi Chat (V48 Soft Fluid Glass) across every island design: compact/expanded notifications, volume pill, clipboard drawer, floating clipboard bubble, notification stack, download ring/card, flashlight, quick reply, and music player.
- Four theme options in Settings: **Classic**, **Soft Glass Dark**, **Soft Glass Light**, and **Soft Glass Auto** (follows system dark/light mode), plus **Soft Glass blur** strength (`Off / Low / Balanced / Rich`) and optional **Touch rim shimmer**.
- Eliminated mobile Soft Glass lag & stutter:
  - Replaced heavy `MaskFilter.blur` side rims with single-pass cached horizontal `LinearGradient` feathered side rims + crisp `1.2dp` vertical top/bottom directional light rims (zero `onDraw` allocations).
  - Optimized hardware cross-window `Blur.kt` (reusable `GradientDrawable`, throttled Binder IPCs, zero blur behind opaque Classic black pills).
  - Quantized `Fx.kt` reveal `RenderEffect` updates and removed redundant per-frame `pill.requestLayout()` calls in `Island.kt`.

## 2.1.0
- Sender's real photo from Telegram / Viber (MessagingStyle person icon, large icon fallback); group chats show "name: message".
- Newest message first: re-posted old chats are ignored; recall always starts from the latest.
- Optional Accessibility service now also lifts the island above the status bar, hiding signal / battery icons behind it.
- "Hide Android's own banner": the original notification is dismissed once shown on the island.
- Hold the punch-hole: notification stack + floating clipboard bubble. Swiping through older notifications shows a faded, blurred stack behind the card (never on a fresh notification).
- Clipboard: swipe up to close, swipe down on the punch-hole to open, Quick Settings tile, Share → "Save to Mochi Island" and text-selection entry; drawer opens as soon as a drag starts.
- New sliders: notification width, clipboard width.
- Saving to the clipboard (copy, Share → Save to Mochi Island, drop) is animated: the drawer opens with a staggered blur reveal, the new card drops in from the top with a soft overshoot while the others glide aside, and a "✓ Saved" chip blurs in and out.
- Swipe transition rewritten: card follows the finger (tilt + soft fade), flies off with blur, the next card rises from the stack while the stack glides forward; rubber-band when there is nothing to browse.

## 2.0.0
- New multi-property spring engine (width, height, radius, opacity) shared by every island shape; one unified corner radius.
- Rich notifications: compact pill + expanded card with avatar, app badge, time, counter and the staggered blur reveal.
- Volume pill: follows real volume changes, drag to scrub, speaker icon changes with level.
- Clipboard drawer: text / link / photo cards, Clear All, Tap to Paste, long-press a card to drag it into another app, drag photos/text up into the island to save them.
- Fallbacks when an app ignores drag & drop: share sheet for photos, optional accessibility auto-paste for text.
- Settings screen rebuilt to match the preview (new sliders, permissions, test buttons).
- Gradle wrapper, release workflow (tag `v*` → GitHub Release with APK), optional release signing.

## 1.0
- First prototype: clipboard + Telegram/Viber/TikTok notifications.
