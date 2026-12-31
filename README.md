# Hermoder Messenger

Your app for texts and messages with pictures (SMS and MMS), made to work with [Alfodr Launcher](https://github.com/abnormisdictum/Alfodr-Launcher) and just as well without it. It looks up names in Android's contacts, such as those that [Gjallarhorn Phone](https://github.com/abnormisdictum/Gjallarhorn-Phone) keeps.

There is no RCS: Android lets only Google's and some makers' own apps use it. Messages go through your phone company and nobody else. The app itself uses the internet for one thing only, and only if you turn that on: to look on GitHub for a new version of itself. Messages stay in Android's own list, so another app for texts finds them there if you change back.

## What it does

- **Conversations** with one person or a group, with photos and files. Delivery reports tell when a text arrived.
- **Login codes** stand at the top of the list for ten minutes, with a button that copies them.
- **Days and times** in a message become a button that adds them to your calendar.
- **Search** in names, numbers and all messages, with whole words first.
- **Send later**, at a minute you choose. Your phone has to be on then.
- **Send to several people**, each on their own or as one group.
- **Two SIMs**: a small button beside the message starts on the one set in Android's settings. A tap takes the other for that conversation, and holding it shows them all.
- **Hold a message** to copy, forward, save its photo, try again or delete it. Hold a conversation to mute or delete it.
- **Notifications** that you can answer from, or copy a code from. The code itself is hidden on a locked screen.
- **Block** numbers, in the list that Android keeps for all apps.
- **Updates** when you want them: it looks as often as you choose, from every 15 minutes to every 5 days, and you install a new version with a tap or leave it for a day. Android only takes an update signed with the same key.
- Six themes and eight accent colours, on phones and tablets, upright and sideways.

## What the launcher may do

Nothing, until you switch it on under the orange ring. Each ability has a switch of its own: see unread texts, read and search older ones as far back as you choose (by a part of a name, by words, or all of a time such as the last 5 hours), write drafts, send, send to several people, mark as read, delete single texts, and change the theme. What it sent is marked in orange. One switch at the top turns all of it off and keeps your choices.

Before the assistant writes, sends, marks or deletes something, this app asks you. It writes the question itself, from what it found and not from what the assistant said, and the launcher shows or speaks it. Your yes comes back with a code that works once, for five minutes, for exactly that. Before the assistant reads your texts, the app asks once per chat, every time or never, as you choose. What is switched off is answered with "Access denied". *What it did* lists every question, your answer and what came of it. When you change a switch, the app tells the launcher.

Login codes and the conversations you hide are never given to it, whatever is switched on.

The two talk from app to app on the phone, in [MCP](https://modelcontextprotocol.io)'s message format. There is no server and no open port. The app answers only Alfodr Launcher, which it knows by its signing certificate, and only while the phone is unlocked.

## Making it your app for messages

Tap *Use it for messages* when it opens. From Android 15 on, Android may first say that this is restricted, as it does for apps that didn't come from a store. Then open Android's app info for Hermoder Messenger, tap the three dots at the top, choose *Allow restricted settings*, and try again.

In some countries Google Play Protect stops the installation of any app that can read texts when it comes from a browser or file manager. [Google describes that here](https://developers.google.com/android/play-protect/warning-dev-guidance). No app for texts can do without that permission.

## The code

`app` is the orchestrator: it starts the modules, passes events to them and handles their errors. Each folder in `modules` is one feature that knows only `contracts`, the words they share.

| Module | Does |
|---|---|
| `texts` | Reads and writes Android's own storage of messages |
| `radio` | Has Android send and fetch messages, and hears what comes |
| `mms` | Reads and writes the format of messages with pictures |
| `role` | Knows whether this is the app for messages |
| `sims` | Knows the SIMs, and which of them Android texts with |
| `people` | Reads names, photos and numbers from the contacts |
| `finding` | Finds conversations, messages and people |
| `codes` | Finds login codes |
| `dates` | Finds days and times |
| `pictures` | Loads pictures, and makes them small enough to send |
| `drafts` | Keeps what isn't sent yet |
| `later` | Keeps what is to be sent later, and wakes the app for it |
| `marks` | Remembers what the launcher sent |
| `blocking` | Uses Android's list of blocked numbers |
| `alerts` | Shows notifications |
| `clipboard` | Copies, and keeps codes from being shown |
| `drawing` | Draws every page |
| `links` | Opens other apps |
| `settings` | Keeps your choices |
| `door` | Lets the launcher's messages in |
| `security` | Checks who asks, and what they may see |
| `mcp` | Reads and writes the messages |
| `tools` | Says what the launcher can ask for, and words the questions and answers |
| `consent` | Keeps the codes for your yes, and which chat may read |
| `announcing` | Remembers that the launcher listens, and tells it that its tools have changed |
| `diary` | Lists what the launcher did |
| `logbook` | Keeps the debug log, which you can share yourself |
| `github` | The only way to the internet, and only to GitHub |
| `updates` | Reads which version is the newest, and hands its APK to Android |

```
./gradlew test :app:lintRelease :app:assembleRelease
```

builds and tests everything. `checkRules` runs with it, and fails the build when code outside `github` uses the network or when a module uses another one. The tests of `drawing` leave a picture of every page in `modules/drawing/build/pages`.

## License

[GPL-3.0](LICENSE). What it is built from is in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
