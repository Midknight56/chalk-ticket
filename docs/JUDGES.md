# Testing Chalk Ticket

DRAFT, 17 Nov 2026. Lines marked **OWED** are not true yet. Every other line was read from the code on `main`.

Chalk Ticket is for alteration tailors. You type the fitting note the way you always do. The model on your device
turns it into lines, each one beside your own words. Code checks every line and pins what looks wrong. You approve
with a held press and print the ticket.

## Open it

- Web: `https://chalk-ticket-mk.web.app` in Chrome on a computer or a phone. **OWED: the site is not live yet.**
  On a phone the steps are the same, and the cloud reads the notes.
- Android: The `chalk-ticket.apk` file is uploaded with the entry. It runs on Android 8 or newer. See **Install on Android** below.
- iPhone: **OWED: the TestFlight link.** A TestFlight install may ask for an Apple account. That is TestFlight, not
  this app.

## Logins

None. The app signs you in by itself with a guest account the first time it opens. It needs no password, payment or
key.

## Install on Android

1. Download `chalk-ticket.apk` on the phone. Open it from the download notice, or from **Files**, **Downloads**.
2. Android says "For your security, your phone currently isn't allowed to install unknown apps from this source."
   Press **Settings**, turn on **Allow from this source**, then go back. If the phone shows the file list again,
   open `chalk-ticket.apk` again. Some phone makers word this a little differently.
3. "Do you want to install this app?" Press **Install**.
4. "App installed." Press **Open**.
5. The first card reads "Type the fitting note. The phone reads it." The test steps below are the same on Android.

The cloud steps check that the app runs on a real phone with Google Play services (Firebase App Check with Play
Integrity). They do not run on an Android emulator. Everything on the phone itself still works there.

## Test steps (web)

1. The first screen shows three cards. Press **Skip**, or **Next** to read them.
2. Under **Your unit**, press **cm**. Press **Start**.
3. The **Model** screen says whether this computer can read notes by itself. Press **Done**. On a phone it says
   "This browser has no built in model. Notes are read in the cloud when you have signal." Press **Done** and go on.
   - To get the model: update Chrome (`chrome://settings/help`), then press **Get the model**. No Chrome flags are
     needed. On 17 Nov a new Chrome 157 profile with no flags offered the model and downloaded it in a few minutes.
   - Chrome's own needs for the model (https://developer.chrome.com/docs/ai/prompt-api): Chrome 148 or later, 22 GB free, and more than 4 GB of video memory, or 16 GB of memory and 4 processor cores.
   - Without the model the app still works. Press **Use the cloud for now**. Each line then says where it was read.
4. On **Queue**, press **New ticket**. Pick **Trousers**. Press **Save and write the note**.
5. Type: `Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.` Press **Read note**. When the cloud reads it,
   a box called **What goes up** shows the exact words that will be sent. Press **Send**.
6. **Review lines** shows each line beside the words it came from, and a chip that says who read it:
   **On this device**, **In the cloud** or **By hand**. This note gets two pins. A blue pin on the leg lines says
   "Left 1.5 cm, right 2 cm. On purpose?". Press **Yes**. A red pin on the right leg line says "Check what should be
   done.", because "right leg 2 cm" does not say shorten. Press **Shorten**. Then press **Confirm lines**. The second
   reader asks the same way in a **What goes up** box. Press **Send**, or **Not this time**. The ticket opens.
7. Press **Approve**. Choose **Cut** or **Turn up, keep cloth**. Hold **Hold to approve**. The **Ticket** opens.
   Press **Print**. Then press **Back** to return to the ticket.
8. On the ticket, press **New fitting**. Type `Waist now 1 in total.` Press **Read note**, then **Send**. It shows
   two pins: one for the changed unit, "Last time: 2 cm. Now: 1 in (2.54 cm).", and "Check what should be done.", because the
   sentence does not say take in. Press **Take in** and **Keep 1 in**. Press **Confirm lines**, then **Send** or
   **Not this time**. On the ticket, press **Compare** to see what changed between the two fittings.

## What each AI path shows

| Path | When | What you see |
| --- | --- | --- |
| On the device | Chrome with the model ready | The note screen says "This device will read it." Lines carry the chip **On this device**. Turn the network off and read another note to see it work with no signal. |
| In the cloud | No model on this computer, and signal | The note screen says "The cloud will read it." and links to **See what goes up.**, the exact words sent. Lines carry the chip **In the cloud**. |
| By hand | No model and no signal | The note screen says "No model and no signal. Add lines by hand." The note is kept. **Save. Read when signal returns** reads it later. |
| Second reader | After you confirm lines | **Approve** shows whether a second cloud reading agrees: "Second reader matches these lines.", "Second reader differs: see 1", or "Second reader: Waiting for the cloud" ("Second reader is waiting for signal" when there is no signal). When the first reader's model had to read again, it adds "Repeat reading with the same model." |
| Dropped lines | The model returned a line whose words are not in the note, or a line twice | The footer counts them. Press it to see each dropped quote and why. |

The cloud steps are on in the United States, Canada, Australia, New Zealand and Jamaica. Elsewhere the app says
"Cloud steps are off in your region." and reads on the device or by hand. The app is for shop owners aged 18 or over.

## More

- **More**, **Ledger**: which side answered each call.
- **More**, **Model**: the model state of this device.
- **More**, **Settings**, **Delete my data**: removes every ticket, price and customer. It asks twice: press **Yes**,
  then type DELETE.

## Android and iPhone

- Android: On a phone on Google's Gemini Nano list the model screen
  says the phone can read notes by itself; on any other phone it says "This phone is not on the list for Gemini
  Nano." and notes are read in the cloud.
- iPhone: **OWED: the TestFlight link.** On an iPhone with Apple Intelligence the note is read on the phone. If it is
  off, the model screen says "Apple Intelligence is off. Turn it on in Settings, then come back."
