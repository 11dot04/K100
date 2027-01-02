# K100

**Flattens 99% of your icons to monochrome, give or take a tap. Just don't play too many games and you'll be fine.**

Most "themed icons" slap a duotone filter on your app icons and call it a day. K100 digs the actual glyph out of each one, puts it on a shape and colour of your choosing, and builds you a real icon pack, right on your phone. Named after 100% black ink: one colour, no tints, no excuses.

## How it gets a glyph

It uses the app's own monochrome icon if there is one. If not, it tries the foreground layer, the art inside the badge, or the difference between the layers, and picks what looks best.

When it guesses wrong, tap the app and take over:

- **Method:** choose one of the other attempts.
- **Crop:** keep only the good bit.
- **Parts:** tap areas to keep or drop them. Suspiciously powerful.
- **Import:** bring your own SVG or PNG.
- **Frame:** resize and nudge.

## Style

Circle, squircle, rounded, square, a handful of Material shapes, or **Random**, which gives every app its own and remembers it. Backgrounds can be dynamic, any colour you like, or nothing at all. Glyphs can be dynamic or any colour. Dynamic follows light and dark mode.

System apps get the same treatment. They hide behind the **System** toggle, where they belong.

## Getting it onto your home screen

1. Download the APK from the latest run in the [Actions tab](https://github.com/11dot04/K100/actions) and install it (Android 13 or newer).
2. Wait for your apps to load, pick a style, hit **Export** and let K100 install the pack.
3. Apply **K100 Pack** in your launcher's icon settings.

## The fine print

- Tested on realme UI's stock launcher. Other launchers with icon pack support should work, but nobody has checked.
- Pack not showing up? Restart your phone. Yes, really.
- New wallpaper colours may also need a restart.
- Some OEMs (realme, for one) limit third-party icon packs to default settings, so folders and other launcher bits may not match your shape.
- Installed new apps? Export again.
- **Back up** your edits from the Style screen before uninstalling. If you do uninstall K100, uninstall the pack too: its signing key leaves with the app.

## Build it

Push to GitHub and the included workflow builds the APK, or run `gradle :app:assembleDebug` with JDK 17 and the Android SDK.

## Borrowed with thanks

Glyph extraction grew up in [WDGTS](https://github.com/11dot04/WDGTS). Packs are written with [ARSCLib](https://github.com/REAndroid/ARSCLib) and signed with apksig. SVGs are read by AndroidSVG. Titles are set in Redaction 35 ([OFL](app/OFL-Redaction.txt)), and the icons are Material Icons.

GPL-3.0. See [LICENSE](LICENSE).
