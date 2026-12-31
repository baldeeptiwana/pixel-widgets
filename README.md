<p align="center">
  <img src="docs/banner.png" alt="Pixel Widgets: Home screen widgets in your colors, your font and your size" width="100%">
</p>

<p align="center">
  <a href="https://github.com/baldeeptiwana/pixel-widgets/releases/latest"><img src="https://img.shields.io/github/v/release/baldeeptiwana/pixel-widgets?label=version&color=2563C9" alt="Newest version"></a>
  <a href="https://github.com/baldeeptiwana/pixel-widgets/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/baldeeptiwana/pixel-widgets/build.yml?branch=main" alt="Build status"></a>
  <img src="https://img.shields.io/badge/Android-14%20or%20newer-3DDC84?logo=android&logoColor=white" alt="Android 14 or newer">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose">
</p>

<p align="center">
  <b><a href="https://github.com/baldeeptiwana/pixel-widgets/releases/latest">Download</a></b> ·
  <a href="#widgets">Widgets</a> ·
  <a href="#the-app">The app</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="CHANGELOG.md">Version history</a>
</p>

Pixel Widgets is an Android app with five Home screen widgets and a network speed display for the status bar and a cursor for one-handed use. It is made for Pixel phones, and you can change the colors, font and shape of each widget to match your Home screen.

## Widgets

### Big clock

<img src="docs/clock.png" alt="The Big clock widget in two sizes, showing New York by day and Tokyo by night" width="480">

Two cities side by side, each with its own time, weather and moving sky.

- The sky follows the weather and the time of day in each city
- Optional details such as feels-like temperature, humidity and chance of rain
- A bar that shows how far along the day is
- Eight fonts, and a see-through style without the sky

### Fitbit today

<img src="docs/fitbit.png" alt="The Fitbit today widget in two sizes, with steps, heart rate, distance, calories and sleep" width="480">

Today's numbers from Google Health, in blocks that fill up toward your goals.

- Steps, heart rate, distance, calories, floors, sleep, resting heart rate, sleep stages, heart rate variability and breathing rate
- Your own goals, and a color of your choice for each block
- Tap to read the newest numbers

### Smart folder

<img src="docs/folder.png" alt="Three smart folders with different sizes, icon shapes and colors" width="480">

Your apps in a folder of any size, down to one slim column, that you can scroll through.

- Tap the plus to open your apps over the Home screen, then drag them in
- Icons in your colors, or in their own
- Your most used apps first when you add some, if you allow Usage access

### Battery

<img src="docs/battery.png" alt="Six looks of the battery widget: a sky with the sun, hours left, a filled block, a wavy line, a moon and a falling line" width="480">

How much battery is left, and when it runs out by your phone's own estimate.

- Nine looks: a sky where the sun and the moon move with the real time, a bar for each hour left, a filled block, a wavy line, a moon, a falling line, plain words, a hundred dots and a clock dial
- The falling line starts at your last full charge and goes on to when the battery runs out
- While it charges, the time it will be full
- Turns red when the battery is low, at the level you choose

### Music

<img src="docs/music.png" alt="Looks of the music widget, from a round cover with buttons around it to a slim bar" width="480">

The song that plays, with previous, play, next, thumbs up and thumbs down.

- Choose the size, and see fifteen looks as they will be in it. Then slide through the button placements, the cover designs and the button shapes, and mix them as you like
- Colors that match the artwork, from your wallpaper, eight ready ones, or any you pick
- How far the song is, as a ring, a wavy line or a block that fills up
- Turn each thumb on or off
- Made for YouTube Music, and it can follow whichever player is playing

It needs Android's notification access, the only way for an app to see and control another one's music.

### Network speed

A small number in the status bar that shows how fast your internet is right now: download, upload, their total, or whichever is higher. It is off until you turn it on, and it pauses while the screen is off.

### One-handed cursor

Swipe in from a handle at the edge of the screen, and a cursor appears that reaches every corner.

- Slide the circle under your thumb to move the cursor, and tap the circle to tap where it points
- Hold for a long press, or hold and then slide to scroll or to move things
- Push the cursor against the top for your notifications, and again for Quick Settings
- Push the cursor into a pad at the edge for a screenshot. Add up to eight pads, move them anywhere, and choose what each does, like Home, flashlight, next song or opening an app
- Put the handle on the left, the right or both edges, at the height and size you like
- Five cursor shapes and five circle styles, in any size and color
- A switch for each feature, so that you keep only what you use
- Or call the cursor with a floating button, a Quick Settings tile, or two taps on the back of a Pixel

It is off until you turn it on, and it needs Android's Accessibility permission.

## The app

| All widgets | On Home screen | Customize | Settings |
| :---: | :---: | :---: | :---: |
| <img src="docs/app-all.png" alt="The All widgets tab" width="200"> | <img src="docs/app-home.png" alt="The On Home screen tab" width="200"> | <img src="docs/app-editor.png" alt="Customizing the clock, with a live preview" width="200"> | <img src="docs/app-settings.png" alt="The Settings tab" width="200"> |

- **Live preview** of every change, on your own wallpaper. Nothing reaches the Home screen until you tap Done.
- **Saved looks and settings**, so you can try something new and go back.
- **Backup to a file**, with every widget's name and settings.
- **Updates in the app**, installed with a tap.

## Install

You need a phone with Android 14 or newer.

1. On the phone, open the [newest release](https://github.com/baldeeptiwana/pixel-widgets/releases/latest) and download `pixel-widgets.apk`.
2. Open the file. If Android asks, allow your browser to install apps.
3. Open Pixel Widgets, pick a widget and tap **Add to Home screen**.

After that, new versions appear in the app under **Settings**.

For the Fitbit widget, Google Health has to share its data with Health Connect. The app shows you what is missing.

## Privacy

- **Health numbers stay on your phone.** They are never uploaded, and the backup file leaves them out.
- **No account, no ads, no tracking.**
- **The app goes online for two things.** It asks [Open-Meteo](https://open-meteo.com) for the weather and for city names, sending only a city's coordinates or the letters you type. It asks GitHub whether there is a new version.
- **The music widget** is set to be handed no notifications, although Android's permission is named after them. The song that plays stays on your phone.
- **Network speed** reads the phone's own counters and sends nothing.
- **One-handed cursor** may only make touches. It doesn't ask to read your screen.

## Build it yourself

You need JDK 21, Gradle 8.14 and the Android SDK (platform 36).

```sh
git clone https://github.com/baldeeptiwana/pixel-widgets.git
cd pixel-widgets
gradle assembleRelease      # the app, in app/build/outputs/apk/release
gradle testDebugUnitTest    # the tests, with pictures of every widget in app/build/pictures
```

A build of your own is signed with a different key, so Android can't install it over a downloaded one.

The app is written in Kotlin with Jetpack Compose. Each change to the app on `main` is built and released by [GitHub Actions](.github/workflows/build.yml).

## Credits

- Weather data by [Open-Meteo](https://open-meteo.com), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- Icons from [Material Symbols](https://fonts.google.com/icons), Apache 2.0
- Fonts under the SIL Open Font License, listed in [`licenses`](licenses)

Pictures on this page use sample cities and numbers. This is a personal project, not affiliated with or endorsed by Google. Pixel and Fitbit are trademarks of Google LLC.
