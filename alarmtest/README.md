# Alarm Test

A throwaway app that answers one question before LineupWatch is built: does Android wake a locked phone on time, minute after minute, with a working network?

It sets the same kind of alarms LineupWatch will use, at the same minutes, but all day and all night. After each alarm it makes one tiny request to Google’s connection test page. It never contacts the staff portal.

## Running the test

1. Install the APK and open **Alarm Test**.
2. Tap **Allow notifications** and **Allow unrestricted battery**.
3. Tap **Start test** and lock the phone.
4. Use the phone normally for a day, mostly in a pocket. Overnight, leave it still and off the charger, because that is when Android sleeps most deeply.
5. Tap **Save log**.

Don’t use **Force stop** in Android’s settings. It cancels every alarm until the app is opened and started again.

## Reading the result

| Result | Meaning |
| --- | --- |
| No missed alarms, few or none over 10 s late | The design works as written |
| Alarms late or missed when `sleep=deep` or `sleep=light` | Try `setAlarmClock` instead |
| Alarms on time, but the network fails while asleep | The request needs a different approach |

The log is a CSV file. `sleep` is how deeply the phone was sleeping when the alarm went off.
