# Status graphics

Every graphic is the same ski helmet and goggles. A face means the app is watching the calendar. An empty helmet means nobody is.

![The five status graphics, on light and dark backgrounds](status-graphics.png)

| Status | Color | Behind the goggles | In front of the helmet |
| --- | --- | --- | --- |
| Calendar changed | Red | Wide oval eyes, surprised oval mouth | Maple leaf |
| No new changes | Blue | Calm eyes, small smile | Nothing |
| Last 2 connections failed | Gray | Empty | Question mark |
| Paused until tomorrow | Gray | Empty | Pause symbol |
| Login failed | Amber | Empty | Padlock |

Android allows only one color in the status bar, so each graphic also has a one-color version. The app icon is the calm face.

`generate.js` draws all of them and writes them into the app. To change one, edit that file, then run `npm install` and `npm run generate` here, and then regenerate the [mockups](../mockups/README.md).

The maple leaf comes from [flag-icons](https://github.com/lipis/flag-icons) (MIT). The question mark comes from Roboto (SIL Open Font License).
