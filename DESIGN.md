# LineupWatch: v1 design

How the app meets [REQUIREMENTS.md](REQUIREMENTS.md). If they disagree, the requirements win.

**Status:** draft. Items marked **Unproven** need a test.

## Summary

- The portal is a JavaScript app with no useful HTML. LineupWatch skips the page and makes the same API request the page makes.
- Each scheduled minute, an alarm wakes the app. It fetches today’s shifts, compares them with the last successful check, saves the result, and redraws one notification.
- Anything other than a complete, valid answer from the portal counts as a failure, never as “no work”.
- All decisions are made in plain Kotlin with no Android code, so a downloaded log can be replayed on a computer.

## How the portal works

Taken from browser captures and the portal’s own JavaScript, December 2026.

| Part | What it is |
| --- | --- |
| `staffportal.mtnhub.io` | Angular app: static files only |
| `api.mtnhub.io` | GraphQL API: `POST /` with `Authorization: Bearer <access token>` |
| `mtnhub.us.auth0.com` | Auth0 hosted login |

### Reading the calendar

1. `employeesFromUser { id }` gives the instructor’s employee ID. The portal uses the first one. The app fetches it at login and saves it.
2. `AvailabilitiesAndShifts` takes the employee ID and a `from` and `to` time, and returns two lists:
   - `shiftsOfEmployee`: the work on the calendar. Each has an ID, start, end, label, location and, for lessons, a group and its guests.
   - `availabilitiesOfEmployee`: blocks of the day with a type, such as “Adult Groups”, “Late Start”, “Sick” or “Day Off”.

The portal sets `from` and `to` to the start and end of today in the device’s time zone, sent as UTC. The app does the same. In the capture, the calendar request took 3 seconds.

Example with invented data, cut down to the fields that matter:

```json
{"data": {"shiftsOfEmployee": [
  {"id": "1001", "start": "2026-12-27T15:30:00.000Z", "end": "2026-12-27T16:30:00.000Z",
   "label": "Stand-by Pay", "activitysession": null, "worklocation": {"id": "7"}},
  {"id": "1002", "start": "2026-12-27T16:30:00.000Z", "end": "2026-12-27T21:30:00.000Z",
   "label": null, "worklocation": {"id": "7"},
   "activitysession": {"group": {"id": "2001",
     "variant": {"name": "Adult Group Ski - Beginner Package Full Day"},
     "activity": {"id": "897"}}}}
]}}
```

### Logging in

A full login, as captured:

| Step | Request | Answer |
| --- | --- | --- |
| 1 | `GET /authorize` with a PKCE challenge and a random `state` | 302 to `/u/login?state=…`, sets cookies |
| 2 | `GET /u/login` | 200, a form with `state`, `username` and `password` |
| 3 | `POST /u/login` with those three fields | 302 to `/authorize/resume` |
| 4 | `GET /authorize/resume` | 302 to `staffportal.mtnhub.io/?code=…&state=…` |
| 5 | `POST /oauth/token` with the code and PKCE verifier | 200 with an access token |

- **How long a login lasts:** the access token works for 5 days (`expires_in` 432000). There is no refresh token.
- **Wrong password:** step 3 returns HTTP 400, with `data-error-code="wrong-email-credentials"` in the page.
- **Rejected token:** the calendar API returns HTTP 500, not 401, with `errors[0].extensions.code` set to `UNAUTHENTICATED`. Tested with two made-up tokens. A real token that has expired should give the same code, but that is **unproven**.
- **No CAPTCHA** appeared. Auth0 can add one at any time if logins look suspicious.
- **Auth0 session cookie:** it lasts 72 hours, less than the token. In the capture, the portal started several logins at once, and Auth0 asked for the password again seconds after accepting it. The app doesn’t rely on this cookie.

## Getting a login

The app keeps the access token and the password, and throws the cookies away after each login.

1. **Use the saved token** while it has more than a day left.
2. **Log in with the saved password** when less than a day is left, or when the API answers `UNAUTHENTICATED`. The app looks for that code before the HTTP status, because the status alone looks like a server fault. That is about one login every four days.
3. **Ask the user** if Auth0 shows anything unexpected, such as a CAPTCHA. The app opens the real login page inside the app, and the user finishes there.

Renewing a day early means a failed connection during login does no harm: the old token still works for that check.

| Login result | Effect |
| --- | --- |
| Token received | The check continues |
| `wrong-email-credentials` | Login stopped, no more attempts |
| CAPTCHA, extra step, blocked account or unrecognized page | Login stopped, no more attempts |
| No network, timeout or Auth0 server error | Use the old token if it still works. Otherwise a failed check, tried again next time. Once the password has been sent, it isn’t sent again in the same check. |
| Token received, but the API rejects it too | Failed check. No new login for an hour, so the app can’t log in every minute. |

“Login stopped” brings the user back to the disclaimer and login screens, and doesn’t repeat the setup. If the same user logs in, the last calendar is kept, so a change made in between is still caught.

The username, password and token are encrypted with a key held in Android Keystore. Android cloud backup is turned off for the whole app.

## One check

1. The alarm fires. The app first sets the next alarm, so a crash can’t end the chain.
2. If the mode is Paused, Login stopped or Off hours, skip to step 6. No request is sent.
3. Get a login, then request today’s shifts. See [the time limit](#time-limit-for-a-check).
4. Validate the answer.
5. Compare it with the last successful check, and save the log entry and new state in one database transaction.
6. Redraw the notification.

### What counts as a successful check

All of these must be true:

- HTTP 200 with valid JSON
- no `errors` in the answer (GraphQL can report errors with HTTP 200)
- `shiftsOfEmployee` and `availabilitiesOfEmployee` are both present and are lists
- every item has its own ID, a start and an end
- the employee ID is known

Everything else is a failed check. An empty list is “no work” only after all five pass.

### What counts as a change

Any material change to the calendar counts. Items are matched by ID and sorted, so order doesn’t matter.

| Compared | Not compared |
| --- | --- |
| Shift added or removed, including “Stand-by Pay” | Order of shifts or guests |
| Start and end | `__typename` and response headers |
| Label and location | Color and other display settings |
| Lesson name, group, activity and level | Guest birthdays |
| Guest added, removed or swapped, or their ability level for that lesson’s sport changed | |
| Whether the lesson was booked with this instructor by request | |
| Availability block added or removed, or its time or type changed | |

- **Stand-by Pay** is treated like any other shift, so it also counts as work at the first check.
- **Availability** changes count, because these blocks can say things like “Late Start” or “Day Off”. A block alone is not work, so it doesn’t alert at the first check.
- **Days off** arrive as a “Day Off” availability block with an empty list of shifts. A working day with nothing assigned looks the same with other block types. Neither alerts at the first check.

The first successful check of the day has no earlier check to compare with, so it alerts if there is any work. “Day” is the phone’s local date.

All times use the phone’s clock and time zone. Alberta stopped changing its clocks in 2026, so a device with old time zone data shows portal times an hour early. The test phone had the right time because it was set to Saskatchewan’s time zone (`America/Regina`).

### Guest privacy

Spotting a swapped guest needs guest names, so the app downloads them, and they appear in the log as the requirements allow. The portal’s own request also downloads birthdays. The app leaves those out, because GraphQL lets it ask for only the fields it compares.

## Waking up on time

| Choice | Reason |
| --- | --- |
| One exact alarm at a time (`setExactAndAllowWhileIdle`) | Fires while the phone is asleep. Each alarm sets the next one. |
| Battery set to Unrestricted | Lets the app use the network while the phone is asleep |
| Short foreground service for each check | Stops Android from ending the app mid-check. It uses the app’s one notification, so no second one appears. |
| Wake lock of up to 50 seconds | Keeps the processor awake during the check. A foreground service alone doesn’t. |
| Alarms continue when paused or logged out | A swiped notification must return at the next scheduled time |

Alarms are set again after a restart, an app update, a clock or time zone change, and a change to the alarm permission.

### What the alarm test showed

A Pixel 8a on Android 17 ran the test app for 23 hours, on December 28 and 29, 2026.

| | Phone in deep sleep | Otherwise |
| --- | --- | --- |
| Alarms | 84 | 154 |
| Missed | 0 | 0 |
| Longest delay | 0.9 s | 1.2 s |
| Requests that failed | 22 | 0 |

- **Alarms work as designed.** The `setAlarmClock` fallback isn’t needed.
- **The network is the weak point.** All 22 failures were between 10:54 am and 3:56 pm, in clusters. The longest run was 10 in a row. Every :54 to :01 window still had at least one success.
- **Deep sleep doesn’t block the network by itself:** 62 requests worked during it. Poor signal is the likely cause, but **unproven**, because the log didn’t record signal strength.
- **Time limits must be enforced by the app.** Each step had a 7.5-second limit, but some requests ran for over a minute, and one for over 3 minutes.
- **Not covered:** the phone wasn’t in deep sleep overnight, possibly because it was charging.

### Time limit for a check

| Situation | Limit |
| --- | --- |
| No network at all | Wait up to 15 seconds for one, then fail |
| Network present but slow | Retry within the check, for up to 45 seconds in total |

One timer covers the whole check, including looking up the server’s address. A check always ends before the next one starts. The log records the network type and signal strength for each check. **Unproven:** how many failures the retries avoid.

## State

One saved record holds everything the notification needs:

| Field | Used for |
| --- | --- |
| Setup done: the user has seen the test notification | Setup mode |
| Paused until (date) | Paused mode |
| Login stopped | Login stopped mode |
| Last successful check: time, date and calendar | “Last checked”, and the next comparison |
| Unseen change: time and check ID | “Calendar changed” |
| Failures in a row | “Last 2 connections failed” |
| Hidden, until the next alarm | Swiped notifications |
| Schedule and stagger | Next alarm |

Off hours is worked out from the schedule and isn’t saved. The headline is worked out from this record each time and isn’t saved either.

The decision code is a set of small functions, one for each event: **old state + event → new state**. Events are check finished, swiped, tapped, paused, resumed and alarm fired.

A check that ends after the user paused or logged out is ignored.

## Notification

- One notification ID, always updated in place.
- One channel at default importance, because Android can hide silent notifications on the lock screen.
- Marked public, so its text shows on a locked screen.
- The [graphic](docs/graphics/README.md) for the headline appears twice: in full color beside the text, and in one color as the status bar icon.
- Routine updates are silent. A new change may sound or vibrate, depending on the phone’s settings.
- Swipes and taps carry the ID of the change that was on screen. If a newer change arrived in the meantime, it stays unseen.
- “Last checked” comes first in the smaller text, because Android can cut off the end on a locked screen. It includes the day unless it is today.
- A tap goes through the app, which marks the change as seen and then opens the portal in the browser. The browser has its own login.

## Log

- Stored in the same database as the state. Cleaned up after each check using the limits in the requirements.
- **Response received** shows the shifts as a list. **View source** shows the JSON.
- **Secrets are removed before saving.** That covers the `Authorization`, `Cookie` and `Set-Cookie` headers, the login form, the token response, and login codes in URLs. The failed login page repeats the username, so every known secret is also searched for and removed from every address, header and body.
- **Download log** saves one JSON file through Android’s file picker. Until the log screen exists, the button is on the home screen and is called **Save log**.

## Code layout

| Module | Contents |
| --- | --- |
| `core` | Schedule, validation, comparison, state, headline. Plain Kotlin, no Android. |
| `portal` | Auth0 login and GraphQL requests. Plain Kotlin with OkHttp. |
| `app` | Alarms, notification, database (SQLite), encryption, screens (Jetpack Compose). Still missing: the schedule and log screens, and the login page shown for a CAPTCHA. |
| `alarmtest` | Throwaway [alarm test app](alarmtest/README.md), kept until the network retries are proven |
| `replay` | Command-line tool that reads a downloaded log and repeats each decision using `core` |

The oldest supported version is Android 14. The baseline phone is the Pixel 8a, which shipped with it.

## Distribution

Instructors download an APK and install it themselves. Nothing updates automatically, so each person installs new versions by hand over the old one.

- **Signing:** every version must be signed with the same key. If the key is lost, everyone has to uninstall and set up again. The key is kept out of the repository and backed up.
- **Alarm permission:** outside Play, the app can use the permission meant for alarm apps (`USE_EXACT_ALARM`), which needs no step from the user.
- **Developer verification:** Google is rolling out checks on apps installed outside Play, and plans to extend them worldwide in 2027. Without registration, each instructor would go through a longer install with a 24-hour wait. Google offers a [limited distribution account](https://developer.android.com/developer-verification/guides) for small groups. Its device limit is reported as 50, up from 20. **Unproven:** confirm the limit and register before the first release.

## Testing

| What | How |
| --- | --- |
| Decisions: every row of the headline table, first check, pause, swipe | Unit tests on `core` |
| Portal: success, wrong password, rejected token (HTTP 500 with `UNAUTHENTICATED`), other HTTP 500, GraphQL error, timeout, unexpected page | A fake server with invented data |
| Log has no secrets | Run every portal test, then search the saved log for the test username, password, cookies and tokens |
| Saved state, alarms, notification, log cleanup | Unit tests on `app`, with a fake portal and clock |
| Alarm to notification, and reading it on a locked phone | On an emulator |
| A full day in a pocket | By hand on a Pixel 8a |

GitHub Actions builds the apps and runs the unit tests, lint and an emulator test on every push. The debug APK is attached to each run.

No real capture is committed to this repository, because it is public and the captures contain guest details and session cookies. If the portal changes and a new capture is needed, save a HAR file from Firefox, run `python3 tools/redact_har.py capture.har`, and share only the `.redacted.har` file.

## Build order

1. **Alarm test:** done. See [the results](#what-the-alarm-test-showed).
2. **Login test:** log in and read today’s shifts on a phone, using the first version of the app. Done on January 2, 2027: a real login and the calendar took 8 seconds on a Pixel 8a, with no CAPTCHA.
3. The rest of `core`, with its tests: done.
4. Checks, notification and state on the phone: built. The full-day test on a Pixel 8a is next.
5. Screens and log.
6. A full-day trial with one or two instructors, then everyone.
