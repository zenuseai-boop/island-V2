# Changelog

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
