<p align="center">
	<img src="docs/icon.png" width="128" alt="CalScribe icon">
</p>

# CalScribe

A small personal Android app that turns free-form text into a calendar event.
Type something like `dentist appointment tomorrow 2pm` or `pajama day dec 5`,
and CalScribe uses a small LLM (via OpenRouter) to parse it into a title, date,
time, and optional location — then pushes the event to a Fastmail calendar over
CalDAV.

> [!CAUTION]
> This is a single-user development app: credentials are stored in plaintext SharedPreferences, and a dev/debug signing key is used. It is not hardened for distribution. Cloud backup is disabled (`android:allowBackup="false"`) so the plaintext credentials never reach Google Drive.

## How it works

1. **Parse** — the text is sent to OpenRouter
   (`deepseek/deepseek-v4.1-flash-1017`) with a system prompt that pins the
   current date, weekday, time, and time zone. The model returns a JSON object
   with `title`, `date`, `time`, `endTime`, and `location`.
2. **Preview** — the parsed event is shown in a dialog for confirmation.
3. **Push** — the event is rendered as RFC 5545 ICS and `PUT` to the selected
   Fastmail CalDAV calendar.

Parsing rules:
- Relative dates (`today`, `tomorrow`, `next friday`, `dec 5`) are resolved
  against the current date; the current year is assumed, rolling to the next
  occurrence if the date has passed.
- No time given → all-day event.
- A time range (`4 to 6 pm`) sets an explicit end time; overnight ranges
  (`10pm to 2am`) roll to the next day. Otherwise the event defaults to 1 hour.
- Timed events are stored as *floating* local time (no `TZID`), per RFC 5545.
  The LLM prompt pins the device time zone so "2pm" resolves correctly at parse
  time, but if the device's time zone changes later, the event displays at the
  shifted wall-clock time. Fine for a single-user app; use UTC + `TZID` if it
  ever matters.

## Setup

Requirements: JDK 17+ and an Android SDK with platform 36. The build expects
`ANDROID_HOME` to be set (or a `local.properties` with `sdk.dir`).

```sh
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

> This repo keeps a self-contained toolchain under `.tools/` (JDK, Android SDK,
> Gradle) so it survives container resets. That directory is gitignored. If you
> don't have it, point `ANDROID_HOME`/`JAVA_HOME` at your own installs.

### In-app configuration

Open the app and tap the settings icon:

- **OpenRouter API key** — from <https://openrouter.ai/keys>.
- **Fastmail email + app password** — create an app password in Fastmail under
  *Settings → Security → App passwords* with the **CalDAV** permission
  ("Download, modify, and permanently delete your calendars and events").
- **Calendar** — tap *Load calendars* to list the account's CalDAV calendars and
  pick one. Read-only calendars (subscribed/holiday) are labelled and disabled;
  the first writable calendar is selected by default.

## Usage

Type an event and press Enter (or *Add to calendar*). Confirm the preview, and
the event lands in the chosen Fastmail calendar.

## Project layout

| File | Responsibility |
| --- | --- |
| `MainActivity.kt` | Activity; switches between main and settings screens |
| `MainViewModel.kt` | UI state + orchestration (parse → preview → push) |
| `ui/MainScreen.kt` | Main screen + preview dialog |
| `ui/SettingsScreen.kt` | Settings screen (keys, credentials, calendar picker) |
| `ui/components.kt` | Shared composables (`PasswordField`, `CalendarPicker`) |
| `network/HttpClient.kt` | Single shared `OkHttpClient` (30s connect / 60s read) |
| `network/OpenRouterClient.kt` | OpenRouter chat call, prompt, JSON → `ParsedEvent` |
| `network/CalDavClient.kt` | Fastmail CalDAV: list calendars, create event |
| `network/PropfindParser.kt` | PROPFIND response → `CalDavCalendar` list (pure, unit-tested) |
| `data/Ics.kt` | RFC 5545 ICS generation (all-day, timed, folding) |
| `data/ParsedEvent.kt` | Parsed event model |
| `data/SettingsStore.kt` | SharedPreferences-backed settings as a `StateFlow` |

Unit tests live in `app/src/test/` and cover the pure logic: ICS building and
line folding (`IcsTest`), PROPFIND parsing (`PropfindParserTest`), and model
response parsing (`OpenRouterClientTest`). Run with `./gradlew test`.

### CalDAV notes

- Endpoint: `https://caldav.fastmail.com` with HTTP basic auth
  (email + app password).
- Calendar home: `/dav/calendars/user/<email>/`; calendars are discovered with a
  `Depth: 1` PROPFIND.
- `DAV:href` values are resolved against the *request URI* per RFC 5323 §10.2
  (Cyrus returns bare names like `Personal`).
- Events are `PUT` to `<calendar>/event-<uuid>.ics` (a new resource inside the
  collection), expecting `201 Created`.
- Writability is read from `current-user-privilege-set`
  (`write-content`/`all`), per RFC 3744.
