<div align="center">

<img src="app/src/main/res/drawable-xhdpi/banner.png" width="320" alt="Clatterboard">

# Clatterboard

[![CI](https://github.com/nickhartjes/clatterboard/actions/workflows/ci.yml/badge.svg)](https://github.com/nickhartjes/clatterboard/actions/workflows/ci.yml)

Split-flap board for Android TV

**Turn your TV into a station departure board.**<br>
Live data, flaps that really fall, and the sound of a real Solari board.

[**Download the latest version**](https://github.com/nickhartjes/clatterboard/releases/latest)<br>
On the TV: enter code [**5659800**](https://aftv.news/5659800) in [Downloader](#on-the-tv-with-downloader)

<img src="docs/flip-clock.png" width="820" alt="The full-screen flip clock in the Slate style">

</div>

- **16 modes**: a full-screen flip clock, trains, weather, aircraft overhead, news, scores, prices, clocks and more
- **9 styles**: from soft Slate and near-black Midnight to blue-and-yellow Railway and vintage Ivory
- **Mechanical motion**: every flap passes every character, falls under gravity and bounces
- **Recorded sound**: one real flap hit for each flap that lands, not a loop
- **Home Departures**: dinner, football and bedtime as a station board, planned [from your phone](#from-your-phone)
- **Counts down to New Year**, or any day, and ends in [fireworks](#countdown-and-fireworks) made of flaps
- **Strikes the hour**: the whole board roars to the new time, then one heavy flap for every hour
- **Screensaver**: the same board when the TV is idle
- **Updates itself**, and needs no accounts or API keys

| | |
| --- | --- |
| ![Departures, Slate style](docs/departures.png) | ![Flip clock, Ivory style](docs/flip-ivory.png) |
| ![Home Departures](docs/home.png) | ![Striking six o'clock](docs/hour.png) |
| ![Clock, Charcoal style](docs/clock.png) | ![Weather, Daylight style](docs/weather.png) |
| ![Space station, Terminal style](docs/space.png) | ![Crypto, Ivory style](docs/crypto.png) |
| ![Flap art, Midnight style](docs/art.png) | ![The board while flipping](docs/flipping.png) |

## Install

Needs Android TV or Google TV with Android 8 or newer.

### On the TV, with Downloader

1. Install [Downloader](https://www.aftvnews.com/downloader/) by AFTVnews from the TV's app store.
2. Enter the code **`5659800`** on its home screen. It always gives the latest version.

   The full address works too:

   ```
   https://github.com/nickhartjes/clatterboard/releases/latest/download/clatterboard.apk
   ```

3. Allow Downloader to install apps when Android asks, then choose **Install**.

### From a computer

Turn on developer options and network debugging on the TV, download
[clatterboard.apk](https://github.com/nickhartjes/clatterboard/releases/latest/download/clatterboard.apk), then:

```sh
adb connect <tv-address>
adb install clatterboard.apk
```

### As the screensaver

Choose **OK > Board > Use as screensaver** and pick Clatterboard in the TV's own list. Many TVs, Google TV
in particular, have no menu for third-party screensavers. There, set it once from a computer:

```sh
adb shell settings put secure screensaver_components io.github.nickhartjes.clatterboard/.FlapDreamService
```

### Updates

The app and the screensaver look for a new version when they start and every 6 hours, and download it
in the background. Installing closes the board, so it waits until you leave the app, the screensaver
ends or the TV goes off. You can also install it at once: it is at the top of the panel when ready.

Android asks once for permission: choose **Install** under Updates and allow Clatterboard to install
apps. On Android 11 and older, every update needs a confirmation from that same menu. Automatic
updates can be turned off there. Only files signed with this project's key are accepted.

## Remote

| Key | Action |
| --- | --- |
| Left / right | Previous / next mode |
| Up / down | Previous / next page (news, sport, history) |
| OK | Open the panel with modes and settings |
| Play/pause | Rotate through the modes, or stay on this one |

In the panel, OK shows a mode and stays on it; left and right put it in or out of rotation, or change
a setting. **Rotate modes**, at the top, or play/pause moves on by itself again.
The first city is guessed from the TV's time zone.

## From your phone

<img src="docs/phone.png" width="260" align="right" alt="The phone page: a message with a preview, and the plans">

Choose **OK > Connect a phone** and scan the code with a phone on the same Wi-Fi. No app and no account. On the
page you can:

- send a message to the board, for 1 minute, 10 minutes or an hour;
- plan **Home Departures**: once or weekly, with or without a time, and a place such as "Kitchen";
- announce a delay or cancel one, so the board tells everyone.

Phones have no access until you open that card for the first time. After that, anyone on your network who has
the code can use the page, but only while the board is on screen. **Turn off phone access** on the same card makes the code useless; the next one is
different. Plans stay on the TV and are not sent anywhere else. The connection is plain HTTP, so use it only
on a network you trust.

<br clear="right">

## On the hour

The board turns over completely, from left to right, to the new time. Then it strikes: one heavy flap per hour,
each turning an orange block yellow. It is silent while the night dimming is on, and follows the sound
setting. Under **OK > Board > On the hour** you can choose only the roar, or nothing.

Once in an hour or more a letter stops one flap short, hesitates and corrects itself. That is not a fault, but
**OK > Board > Sticky flap** cures it.

## Countdown and fireworks

<img src="docs/fireworks.png" width="410" align="right" alt="A burst of colour flaps spreading over the board">

**Countdown** counts to New Year, or to your own day under **OK > Countdown date**. The last 10 minutes show
seconds. For the last minute the board turns into a sky full of stars, the last 10 seconds fill it one by one, and
then every flap goes off. It works at night too: the dimming waits until it is over.

It happens when the board is on Countdown, or is rotating through modes that include it. **OK > Preview the
fireworks** shows it right away. Left or right on the remote ends it.

<br clear="right">

## Modes

| Mode | Shows | Source | Refresh |
| --- | --- | --- | --- |
| Clock | Large time, date | TV clock | 1 min |
| Flip clock | A few huge cards; seconds optional | TV clock | 1 min or 1 s |
| Weather | Now and the next 4 days | Open-Meteo | 10 min |
| Departures | Trains or all transport from a station; red time = delayed | Transitous | 30 s |
| Home Departures | Your own plans, with delays and last calls | [your phone](#from-your-phone) | 1 min |
| Flights | Nearest aircraft in the air | adsb.lol | 15 s |
| News | Headlines from BBC, NOS, The Guardian or Hacker News | RSS | 5 min |
| Sport | Scores and fixtures for 8 leagues | ESPN (unofficial) | 30 s |
| Crypto | 7 coins with 24 h change | CoinGecko | 90 s |
| Currencies | Daily reference rates | Frankfurter | 1 h |
| World clock | Home and 6 cities | TV clock | 1 min |
| Space station | ISS position and speed | wheretheiss.at | 10 s |
| On this day | Events from past years | Wikipedia | daily |
| Countdown | Days, then hours and minutes, then seconds; ends in [fireworks](#countdown-and-fireworks) | your date | 1 min or 1 s |
| Message | Your own text | | |
| Flap art | Moving colour patterns | | 7 s |

No accounts or API keys are needed. If a source stays unreachable the board says so instead of
showing old data as live. While rotating, a mode without data gives way after 10 seconds and sits out
for 5 minutes.

## Burn-in

The picture wanders a little every minute, and dims from 23:00 to 07:00. Change the hours or turn
that off under **OK > Board > Night dimming**. On an OLED TV, prefer a dark style and let the modes rotate.

## Styles

Slate (default), Midnight, Charcoal, Terminal, Railway, Airport, Ivory, Daylight and Phosphor. Choose one under
**OK > Board > Style**; the board changes at once.

## Build

Needs the Android SDK (platform 37.2) and [mise](https://mise.jdx.dev), which installs Java and the
check tools.

```sh
mise install
mise run setup   # git hooks: checks before a commit, unit tests before a push
mise run check   # formatting, scripts, workflows, typos, secrets
mise run test
mise run lint
mise run build
```

GitHub Actions runs the same on every push and pull request, and asks all live sources for data once a week
(`mise run sources`). Renovate proposes new versions weekly.

To publish a version, raise `appVersion` in `gradle.properties`, commit, and run
`mise run release "What changed"`. It first starts the finished app on a TV emulator (`mise run smoke`)
and stops if that crashes. Publishing needs the release key, which is not in this repository.
Your own builds are signed with your debug key, so they cannot update from the releases here. In a
fork, point `LATEST` in `update/Updater.kt` to your own repository.

## How it works

- `board/FlapEngine.kt`: motion as a pure function of time. Every module has one fixed drum that
  turns only forwards, so it passes every face on the way. Flaps topple under gravity, several are
  in the air at once, and the last one bounces.
- `audio/FlapSound.kt`: mixes one recorded hit per landing flap, at the sample where it lands and
  panned to its column. There is no loop.
- `ui/BoardView.kt`: draws the board, only while something moves.
- `ui/FlipClockView.kt`: the flip clock, with each card turned in true perspective.
- `data/Sources.kt`: feeds and parsers. `modes/Layouts.kt`: one pure function per mode.
- `phone/`: the page for phones and the small web server behind it. `home/Plan.kt`: when a plan departs.
- `update/Updater.kt`: finds, downloads and installs new releases.
- To add a mode: an entry in `modes/Mode.kt`, a layout, and a branch in `Conductor.build`.
- To add a style: one entry in `ui/Style.kt`.

## Credits

- Flap sound: cut with `tools/cut_flaps.py` from
  [mab-bigboard-mono-lowcut](https://freesound.org/s/23025/) by mab,
  [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), filtered, denoised and split into hits.
  It is the Solari board of Philadelphia's 30th Street Station, recorded in 2006.
- QR codes: [ZXing](https://github.com/zxing/zxing), Apache License 2.0.
- Typefaces: [Barlow](https://github.com/jpt/barlow), [Bebas Neue](https://github.com/dharmatype/Bebas-Neue), [B612](https://github.com/polarsys/b612) and
  [Arvo](https://fonts.google.com/specimen/Arvo), SIL Open Font License.
- Weather data by [Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0); aircraft data by
  [adsb.lol](https://adsb.lol/) (ODbL); departures by [Transitous](https://transitous.org/).
  Scores come from an unofficial ESPN feed. Several of these services are free for non-commercial use only; check their terms before publishing.
