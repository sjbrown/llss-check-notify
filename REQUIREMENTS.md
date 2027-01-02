# LineupWatch: v1 requirements

## Goal and scope

With gloves on, an instructor presses the phone’s side button and sees whether their calendar has changed, and whether the app is still working.

Instructors released from lineup must check the staff portal calendar 5 minutes before each hour. If they have work, they must be at lineup in uniform or call the office immediately. LineupWatch checks the calendar for them and shows the result on the lock screen.

- **Users:** 10–15 instructors at one ski school. The school has cleared the policy question.
- **Phone:** Pixel 8a is the target. Choices should carry over to other Android phones where possible.
- **Source:** the instructor’s own daily calendar at https://staffportal.mtnhub.io/calendar/daily, behind a username and password.

**The most important rule:** silence must never look like “no work”. The time of the last successful check stays visible, so an old time warns the instructor to check for themselves.

## Checking the calendar

By default, the app checks today’s calendar 10 times an hour, every day, from 7:00 am to 4:01 pm.

- **Minutes:** :54, :55, :56, :57, :58, :59, :00, :01, :29 and :30. The first check is at 7:00 am. The last two are at 4:00 and 4:01 pm.
- **Stagger:** each phone picks a random delay of 0–45 seconds once and keeps it. Checks stay a minute apart, and phones don’t all reach the portal at once.
- **Today only:** tomorrow’s calendar is ignored.
- **What counts as a change:** any calendar entry added, edited or cancelled. Page noise such as timestamps, layout and the date rolling over is ignored.
- **First successful check of the day:** alerts if there is any work on today’s calendar. It also clears any alert left from the day before.
- **Later checks:** alert if the calendar differs from the last successful check. Changes made during a pause or an outage are therefore caught afterwards.
- **Rejected password:** checks stop until the user logs in again, so the app doesn’t lock them out of their account. This doesn’t count as a failed connection.
- **Restart:** checking resumes after the phone restarts and is unlocked once.

## The notification

The app shows exactly one notification and updates it in place. When several things are true, the highest row in this table is the headline.

| Priority | Headline | Shown when | Smaller text | Tap opens |
| --- | --- | --- | --- | --- |
| 1 | Paused until tomorrow | The user paused for the day | Tap to make changes | App |
| 2 | Calendar changed, 9:56 | A change hasn’t been swiped or tapped yet | Last checked 9:57 | Portal calendar |
| 3 | Login failed, open app | The portal rejected the password, or the login needs the user, such as for a CAPTCHA | Last checked 9:30 | App |
| 4 | Last 2 connections failed | Two or more checks in a row failed | Last checked 9:30 | Portal calendar |
| 5 | No new changes | None of the above | Last checked 9:57 | Portal calendar |

- **“Last checked”** is always the last successful check.
- **A failure never hides a change.** If both apply, the change stays as the headline and the failure is added to the smaller text.
- **Swiping or tapping “Calendar changed”** marks it as seen. The notification then shows the next headline that applies.
- **Swiping any other headline** hides it only until the next scheduled check time. This applies even when paused or logged out, although no check runs. After the last check of the day, the notification stays until swiped, and a swiped one returns at the next day’s first check.
- **Sound isn’t relied on,** because instructors can’t hear a phone in a pocket. It’s allowed if Android needs it to show the notification on the lock screen.

Each headline has its own [graphic](docs/graphics/README.md). All are the same ski helmet and goggles. A face behind the goggles means the app is watching, and an empty helmet means it isn’t.

![Status graphics: surprised red face with a maple leaf, calm blue face, and empty helmets with a question mark, pause symbol and padlock](docs/graphics/status-graphics.png)

![Lock screen mockups: no new changes, calendar changed, changed then lost connection, connection failure, login failed, paused](docs/mockups/lock-screens.png)

## State transitions

The app tracks three things: its mode, whether a calendar change is unseen, and whether the connection is working. The priority table above turns those into one headline.

### App mode

```mermaid
stateDiagram-v2
    state "Off hours" as OffHours
    state "Login stopped" as LoginStopped
    [*] --> Setup
    Setup --> Checking: test seen
    Checking --> OffHours: hours end
    OffHours --> Checking: hours start
    Checking --> LoginStopped: password rejected
    LoginStopped --> Checking: login works
    Checking --> Paused: Pause tapped
    Paused --> Checking: first check next morning, or Resume tapped
```

Checks run only in the Checking mode.

Pause also works from Off hours and Login stopped. Resume returns to whichever mode applies at that moment, so pausing doesn’t clear a login problem.

### Calendar alert and connection

**Calendar alert**

```mermaid
stateDiagram-v2
    state "Nothing new" as NothingNew
    state "Change unseen" as ChangeUnseen
    [*] --> NothingNew
    NothingNew --> ChangeUnseen: change found, or work at first check
    ChangeUnseen --> ChangeUnseen: another change updates the time
    ChangeUnseen --> NothingNew: swiped or tapped, or first check of a new day finds no work
```

**Connection**

```mermaid
stateDiagram-v2
    state "One failure (headline unchanged)" as OneFailure
    [*] --> Connected
    Connected --> OneFailure: check fails
    OneFailure --> Failing: check fails
    OneFailure --> Connected: check succeeds
    Failing --> Failing: check fails
    Failing --> Connected: check succeeds
```

Because these are separate, losing the connection never clears a change the instructor hasn’t seen.

## App screens

The [mockups](docs/mockups/README.md) show intent, not exact Android styling. Where they differ from the text, the text wins.

![App mockups: disclaimer, portal login, setup guide, home, schedule](docs/mockups/app-screens.png)

### First run

1. **Disclaimer:** simple sentences, each with a checkbox. The user must tick them all to continue. It comes back before every login the user does, but not when they only mistyped the password, or when the app logs in again by itself.
   - LineupWatch can miss changes or stop working without warning
   - Checking my calendar is still my responsibility
   - If “Last checked” is old, or there’s no notification, I’ll check the calendar myself
   - Using WhatsApp empowers American billionaire oligarchs
   - Signal is free, private, and Open Source

   An **Install Signal** button, with Signal’s logo, at the bottom of the screen opens Signal’s page in the Play Store.
2. **Portal login:** username and password, stored encrypted on the phone and sent only to the portal.
3. **Setup guide:** steps matched to the phone’s Android version, covering notifications, alarms, battery use and lock screen display.
4. **Test:** the app sends a test notification, and the user confirms seeing it on the locked screen.

### After setup

- **Home:** current status, last and next check, Pause all day, and Open calendar. It links to the schedule, setup guide, login and log.
- **Pause all day:** one tap with no confirmation. It stops all checks and alerts, including failure alerts. The button becomes Resume. Checking restarts by itself at the first check of the next scheduled day.
- **Schedule:** the user picks days, start and end hours, and minutes. Minutes offered are every five minutes plus the defaults. One button restores the defaults.
- **Setup guide and test:** can be run again at any time.
- **Large buttons** for the main actions, so they’re easier to use with gloves.

### Log

The log shows the request and response behind the current status, so users can see why the app said what it did and the developer can debug failures.

- **List:** every check, newest first, with its time, result and response code or error. The checks behind the current status are pinned at the top.
- **One check:** the request, the response code, headers, size and duration, and the reason for the result, such as “1 entry added”. Failures show the error, such as “timed out”.
- **Response received:** a readable list of the shifts in the portal’s response. The response itself can also be viewed. Nothing is loaded from the network.
- **Download log:** saves one file to the phone that the user can send to the developer. It contains the log, the saved responses, and the app version, Android version, phone model and schedule.
- **Secrets:** usernames, passwords, cookies and login tokens are removed before anything is written to the log. Nothing else is removed.
- **Privacy:** saved responses can contain client names, which are kept. The app never sends the log anywhere itself.
- **How long it’s kept:** 2 days of check results, plus any older check the current status depends on. Full responses are kept only for the latest check, failures, and the before and after of each change. Older entries are deleted automatically.

![Log mockups: list of checks, and the detail of one check](docs/mockups/log-screens.png)

## Done when

Each test runs on a Pixel 8a with the default schedule and the phone locked.

1. Over a full 7-to-4 day in a pocket, a calendar change made before :54 shows on the lock screen by :56.
2. Airplane mode from :53 shows “Last 2 connections failed” by :56. The next successful check clears it.
3. A change followed by airplane mode keeps “Calendar changed” as the headline, with the failure in the smaller text.
4. A day that starts with work already on the calendar alerts at the first check. A day with no work doesn’t.
5. Reloading an unchanged calendar all day produces no alert.
6. A rejected password causes one login attempt, then no more until the user logs in again.
7. Pausing stops all checks and alerts, and checking restarts by itself the next morning.
8. The app never shows two notifications at once.
9. For a change, a failed connection and a rejected password, the log shows the request and the response or error that caused the status.
10. A downloaded log contains no username, password, cookie or login token, and is enough to repeat the app’s change decision on a computer.

## Not in v1

- Assignment details in the notification
- Tomorrow’s calendar
- A button to call the office
- iPhone
- Any central server

## Open for the design stage

- **Disclaimer:** the first three sentences are drafts. Who approves them?
