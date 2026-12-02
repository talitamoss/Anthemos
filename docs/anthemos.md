# Anthemos

Anthemos is a voice-first tool for recording a life and getting things done, with very few screens. You talk, and it writes down what you said, works out what you meant, and either records it or acts on it. Everything stays yours: it is kept encrypted on the phone, signed, synced to your pod, and shared with Kronk only when you choose.

Since 2.56 (Tal, 2026-11-28) it is just Anthemos: the app is `com.anthemos.app`, its branch is `main` (1.x kept on `anthemos-1`) and its builds are `anthemos-latest.*`; the version stays 2.x, the second major version. It started from `smart-anthemos`, which added the Direct AI chat screen. It reuses the 14 kinds of entry and the encrypted storage from 1.x.

## What it does

Two kinds of request, two rules:

- **Records** ("I just had lunch, chicken and a salad") save immediately. Anthemos reads back "Lunch logged", and "undo" takes it back.
- **Actions** ("Call Sam") ask first: "Calling Sam?", and you say "yes". Anything that leaves the phone always confirms first: calls, messages, posts to Kronk.

Every entry keeps your exact words next to what Anthemos understood. A better model later can re-read the history and find more in it.

## Words first

Fixed kinds (Food, Water, Caffeine...) lock us in: a sentence holds several things, and life doesn't fit a list decided in advance. So:

- **The words are the record.** Each thing said is one entry: the time and exactly what was said (`voice/Entry.kt`).
- **Readings sit on top.** A reader finds the items in the words: "chicken sandwich (lunch)", "salad", "coffee". Each item has a loose `kind` (food, drink, activity, call), a `label` in the person's own words, and a wider `group` ("flat white" is a coffee). Labels are open; nothing is a closed list. Each entry records which reader made its items, so a better reader can redo them.
- **Recall reads both.** Questions are answered from the items, falling back to the words.
- **Changing an entry** edits its words, then reads them again (`voice/Change.kt`): "change the coffee to tea", "no, it was tea not coffee", "make that two", "delete the coffee", "the walk was at seven", "that was yesterday". A thing named is found in the last week's entries, newest first; "that" means the last one. When more than one of today's entries fits ("the coffee" with two coffees), it asks "Which coffee, 8:00 am or 11:00 am?" and takes a time, "first", "last", or a tap. Forms that could just be something to keep ("the meeting was at three") are kept as said when nothing matches.
- The 1.x kinds become views over entries rather than storage.

## Where the thinking happens

Not on a big model on the phone, and not on a server we run for everyone: on **each person's own server**, the same one that holds their pod. Hosting and setting that up is the service people pay for. The phone does what it can alone (speech, rules, simple questions) and sends the rest to its owner's server: Whisper for harder speech, a language model as the better reader and for harder questions. No one else's server sees the words.

Beside that, since 2.47, **the members' AI** (Tal, 2026-11-26): one model on the Anthemos server, shared by everyone with a pod there, for questions the phone can't answer. It keeps nothing, so no one's words are kept or shared; see Members AI.

## Whistle to wake

Since 2.59 (Tal, 2026-12-02: "activate anthemos with a whistle instead of 'hey polly'", their own whistle, replacing Hey Poly). The **Whistle to wake** switch in Settings (`ui/settings/sections/WhistleSetting.kt`) turns on listening for your whistle, all the time, until it's switched off (`voice/WakeService.kt`). On hearing it, a short tone, and Speak opens listening, over the lock screen if need be. Until 2.58 it listened for the phrase "Hey Poly" with the speech model.

- **Teaching it your whistle:** **Teach it your whistle** (also offered when the switch is turned on before it's taught) records three takes of a short tune, each with Record and Stop. Two notes, low then high, works well. The three must be alike, or it asks to start again. Teaching it again replaces the old one.
- **How a whistle is heard** (`voice/Whistle.kt`): no speech model. Each 30th of a second, the strongest pitch between 500 and 4,000 Hz, kept only when most of the sound is at that pitch (a whistle is one clear note; speech and noise aren't). A run of such moments, with breaks of up to a tenth of a second, is a whistle, from a fifth of a second to five seconds. Its tune is how the pitch moves, in notes, centred on its average pitch, so a little higher or lower still counts; timing is lined up before comparing, so a little faster or slower counts too.
- **When it's yours** (`YourWhistle`): a whistle about as long as one of your takes (half to twice), whose tune is within a few notes of it on average. How far is allowed comes from how far apart your own three takes were, between 1 and 2.5 notes.
- **Nothing is kept or sent.** Audio is only checked for the whistle, on the phone. Your whistle is kept as three tunes (numbers, not sound) in the app's settings.
- **Light on battery:** each fifth of a second is measured first, and only sound louder than the room's own noise is looked at for a whistle (`SoundGate`). It lets go of the microphone during calls, on battery saver, below 15% (unless charging), and while Speak is listening.
- **Android's limits:** a foreground service with a notification, and GrapheneOS's microphone dot, while it runs. It can only take the microphone while Anthemos is on screen, so after a restart a notification asks for one tap. Opening Speak from the background needs "Display over other apps", asked for when it's switched on; without it, hearing the phrase shows a "Tap to talk" notification.
- **It says what it's doing** (since 2.35): under the switch, what it's doing now (listening, paused and why, another app has the microphone, stopped) and the last whistle it heard, yours or not and how many notes off, so "it doesn't hear me" can be told apart from "it hears me as something else". It can't look on while hearing nothing: if Android hands it only zeros for 20 seconds (`SilenceWatch`: muted after being started again from the background, or the phone's microphone switch off) it stops and a notification asks for a tap; a Speak turn that never said it ended stops counting after two minutes; a crash stops the service instead of leaving its notification up.

## Commands

Everything Anthemos understands is organised by focus, so what it does can be read in one place:

- A **focus** is one area of what it does, each in its own file in `focus/`: `LogFocus`, `NotesFocus`, `ChangeFocus`, `QuestionsFocus`, `CalendarFocus`, `CallsFocus`, `PhoneFocus`, `PlacesFocus`, `KronkFocus`, `MediaFocus`, `HomeFocus`, `ClockFocus`, `DeviceFocus`, `WeatherFocus`.
- Each focus lists its **commands**. A command has an id (`calendar.add`), one line on what it does, example sentences, how it is recognised, and what it does then. Everything a focus does sits in its file.
- **`voice/Commands.kt`** gathers the focuses and holds **one order** in which commands are tried. It crosses focuses on purpose: "remind me to call Dad" is the calendar before it is a call, "this is home" is a place before it is something to log, and anything left is logged.
- **`focus/Turn.kt`** is what a focus can do while handling one thing said: reply, ask something and wait for the answer (`Waiting`, with buttons as `Choice`s; `confirm` for yes or no), ask a prompt, need location. Speak (`ui/voice/VoiceViewModel.kt`) provides it and does nothing else: listening, replies, questions waiting, prompts.
- **`CommandsTest`** checks that every example lands on its own command and that every command is in the order.

To add a command: add it, with examples, to its focus and to the order. To add a focus: a new file in `focus/`, listed in `Commands.focuses`. The test shows if a new command takes over another one's sentences.

## Prompts

Anthemos asks about **gaps, not a script** (`prompts/PromptRules.kt`). A prompt fires only when something usual is missing from today:

| Prompt | When | Asked if |
|---|---|---|
| How did you sleep? | 7:00–11:00 | no sleep recorded today |
| Had breakfast yet? | 8:30–10:30 | no breakfast |
| What did you have for lunch? | 13:00–14:30 | no lunch |
| Had any water today? | 14:00–16:00 | none today, and water is usual (3 of the last 14 days) |
| Get outside or move today? | 16:30–18:00 | no activity, and activity is usual |
| What did you have for dinner? | 19:00–20:30 | no dinner |
| Anything from today you want to keep? | 20:30–21:00 | always |
| Anything to remember from the call with X? | after a call made through Anthemos ends | always |

- At most three a day; quiet from 21:00 to 7:00; each at most once a day.
- Three unanswered in a row rests a prompt for a week; "Stop asking this" ends it.
- Prompts arrive as notifications (checked every 15 minutes on the phone, no Google services). Tapping opens Speak listening; the answer is read in the light of the question ("seven hours" to "How did you sleep?" is sleep) and keeps the question with the entry.
- **One follow-up per entry** when an obvious detail is missing: how long a walk was, how many hours of sleep, how much something bought cost. The answer fills in that entry.
- Later, the reader on the person's own server words prompts and follow-ups from context ("the bus was late again, third time this week").

## A day in detail

Planned (Tal, 2026-11-18): someone should be able to record their day in great detail by voice. What the phone can notice it keeps itself, with permission; everything else Polly must recognise when said, and ask after what's missing.

**What the phone can notice** (each behind its own permission, off until allowed):

| Thing | From | Status |
|---|---|---|
| Screen time, app use | usage access | built |
| Phone down and picked up (sleep guess) | usage access | built |
| Places, stays, travel, time away from home | location | built |
| Calls made, received, missed: who, how long | call log (`READ_CALL_LOG`) | not built; only calls made through Anthemos now |
| Texts sent and received (SMS only, counts) | SMS log | not built; Signal and WhatsApp can't be read |
| Steps | step counter (`ACTIVITY_RECOGNITION`) | not built |
| Walking, running, cycling, driving | steps and speed from location | not built; Google's activity recognition needs Play services |
| Music listened to | media sessions (notification access) | not built |
| Photos taken: when and where | photos (`READ_MEDIA_IMAGES`) | not built |
| Meetings and events | Proton link, own calendar | built |
| Weather that day | Open-Meteo | built, as an answer only |

**What has to be said**, and the follow-up when a detail is missing. Read by `voice/Day.kt` (2.20); at most two follow-ups per entry (`PromptRules.followUp`), each only if the detail wasn't said; "skip" or no answer ends it. Status: **built** (recognised and asked), **logged** (recognised, no follow-up yet), **new** (kept only as a note today).

| Said | Follow-up | Then | Status |
|---|---|---|---|
| A meal with nothing in it ("I had lunch") | What did you have? | | built |
| Woke up | How many hours did you sleep? | How did you sleep? | built |
| Went to bed | | | logged |
| A walk, run, swim, gym, yoga, nap with no time | How long for? | | built |
| A walk, run or ride | How long for? | How far? | new (distance) |
| Gym or a workout | How long for? | What did you work on? | built |
| A sport ("played tennis") | How long for? | Who with? | built |
| Spending with no amount | How much was it? | | built |
| Spending with no thing ("spent $40") | What on? | | built |
| Coffee, tea, food, water, alcohol | (alcohol with no count) How many? | | logged; new (count) |
| Water with no amount | How many glasses? | | new |
| Poo or wee | | | logged |
| Medication, vitamins | What did you take? | How much? | built |
| Pain, headache, feeling sick | How bad, out of ten? | Where? (pain) | built |
| Period started or ended | Light, medium or heavy? | | built |
| Weight | | | built |
| Mood ("feeling flat", "great day") | Out of ten? | Anything behind it? | built |
| Energy, stress, anxiety | Out of ten? | | built |
| Grateful for | | | built |
| A dream | | | built |
| Saw someone ("caught up with Sam") | How was it? | | built |
| Saw someone with no name ("met a friend") | Who was it? | How was it? | built |
| A meeting | Who was it with? | What was it about? | built |
| A call not made through Anthemos | Who was it with? | Anything to remember? | built |
| Worked, or worked on something | How long for? | On what? | built |
| A task done ("finished the report") | | | built |
| Studied or read | What was it? | How long for? | built |
| Watched or listened to something | What was it? | | built |
| Cooked | What did you make? | | built |
| Groceries | How much did it come to? | | built |
| Chores: cleaning, laundry, dishes | | | built |
| Watered plants, fed or walked the pet | | | built |
| Time outside, in the sun | How long for? | | built |
| Sex | (never asked) | | built |

**Prompts from what the phone noticed** (planned): after a long call outside Anthemos, "Anything to remember from the call with X?"; in the evening, for a stay at a place with no name, "What were you doing at <street>?"; on a day with few steps and no activity said, the existing "Get outside or move today?".

## Calendar

Proton Calendar is end-to-end encrypted and doesn't share its events with Android's calendar store, so no other app can read or add to it. Anthemos keeps **its own calendar in its encrypted store** (`calendar/`), and hands each event to Proton with one tap ("Also add to Proton", Android's standard new-event request; it works if Proton accepts it).

- **Add by voice or typing:** "add dentist Thursday at three", "put lunch with Sam tomorrow at half past twelve at the bakery", "I've got the market on the twenty-first". Confirmed before saving.
- **Reminders:** "remind me to call Dad at five", "in twenty minutes". Anthemos sets off its own alarm and notification (exact alarms, set again after a restart). A "call" reminder opens Anthemos ready to make the call.
- **Questions:** "What's on tomorrow?", "When's the dentist?", "Am I free Friday afternoon?", "What's in my calendar today?"
- **Reading Proton:** Proton can share a calendar as a read-only link ("Share with anyone", full view). Paste it into Speak, or copy it and say "connect my calendar"; the link is kept encrypted (`calendar/LinkedCalendar.kt`) and the calendar fetched at most every ten minutes, with the last copy kept for offline. Questions answer from both calendars; an event in both is told once. `calendar/Ics.kt` reads the file, with weekly, monthly and yearly repeats, skipped and moved occurrences. "Disconnect my calendar" forgets the link.
- **Adding with Proton linked:** the event is kept in Anthemos and Proton's new-event screen opens filled in; a tap on save keeps it there too. Proton lets no app save for you.
- **After events:** "How was the dentist?" within three hours of the end, as a prompt (same limits; "Stop asking this" stops them all).
- Later: sync to the person's own server (CalDAV), which Proton can subscribe to.

## Music

Through whichever app plays music on the phone, with the phone's own media controls; nothing to sign in to (`focus/MediaFocus.kt`, `media/Music.kt`). "Play", "pause", "skip", "previous song", "turn it up". "Play Bonobo" hands the words to the music app's search, which plays the best match (the first time, Android may ask which app). Replies are shown, not said, so Polly doesn't talk over the music. "I played tennis" is still something that happened.

## Phone

The phone's own things, by voice.

- **Timers and alarms** (`clock/Clock.kt`, `focus/ClockFocus.kt`) are set in the phone's Clock app (Android's standard requests), so they ring as usual with Anthemos closed. "Set a timer for ten minutes", "pasta timer for 12 minutes", "wake me up at 7 every weekday", "stop the timer", "show my alarms" (cancelling one is picked there). An alarm with no am or pm is for the morning.
- **Torch, apps, battery** (`device/Device.kt`, `focus/DeviceFocus.kt`): "turn on the torch", "open Signal" (by the app's name; if no app has it and Home Assistant is connected, it goes there: "open the garage"), "how much battery".

## Weather

Open-Meteo's forecast (`weather/Forecasts.kt`): free, no account, nothing kept about who asks. The phone's position goes rounded to about a kilometre; a place said by name is looked up first. "What's the weather like", "will it rain tomorrow", "how hot will it be on Saturday", "what's the weather in Melbourne this weekend" (`weather/Weather.kt` reads the question and words the answer). Inside is the house's: "how cold is it inside" goes to Home Assistant.

## Home

The house, through Home Assistant (`home/HomeAssistant.kt`, `focus/HomeFocus.kt`). Added in Settings: the address used at home or over the VPN (a bare IP gets `http://` and `:8123`), and a long-lived token from Home Assistant's profile page, under Security; checked before it's kept, encrypted. Anthemos only decides the words are for the house ("turn off the lounge lights", "set the heating to 20", "lock the front door", "is the back door locked", "what's the temperature inside") and hands them to Home Assistant's own Assist (`/api/conversation/process`), which knows the devices and rooms, does it, and its answer is said back. Nothing is asked first (Tal's choice). A follow-up within five minutes carries on Assist's conversation. A question nothing else answers is tried on Assist before "I can't answer that yet". Plain http is allowed (`res/xml/network_security_config.xml`) since a home Home Assistant usually has no certificate; the VPN encrypts it away from home.

## Places

Location stays on the phone. No map service is asked where anything is or what it is called (Tal, 2026-11-18: not OSM's public server).

- **The trail:** "start tracking" and "stop tracking". A foreground service (`place/LocationService.kt`, with a notification while it runs) takes a reading every two minutes or on moving 50 m, from plain GPS and the phone's own network location (GrapheneOS has no Google location service). Readings are kept in the encrypted store (pluginId `trail`). Time spent in one spot, ten minutes or more within 150 m, becomes an entry the phone noticed: "At home, 6:00 pm to 8:10 am" (`place/Geo.kt`).
- **Places are named by voice:** "this is home", "this is mum's place", "call this place the gym", "save this place as work". "This is..." only names a place when it sounds like one, so "this is my third coffee" is still a coffee.
- **Questions:** "Where am I?" (a named place, or how far you are from the nearest one), "Where was I yesterday?"
- **Later:** walks and rides as trips between stays; OsmAnd track recording ("start recording"), imported for the full route.

## Kronk

Anthemos links to Kronk once, and from then on what it shares is signed by the phone (Kronk's `docs/spaces/map.md`, Live location, and `docs/decisions.md`, 2026-11-18).

- **Connect:** "connect to Kronk" opens Kronk's sign-in in the browser (OAuth; Anthemos registers itself as an app). Coming back (`anthemos://kronk`), it makes a P-256 key in the Android Keystore, which never leaves the phone, and gives Kronk the public half, signed to prove it holds the key. The token is kept in encrypted preferences (`kronk/Kronk.kt`). The server is shadow.kronk.info until live location is released to kronk.info.
- **Live location:** "share my location with Ana for an hour", "let Dad see where I am until five", "share my live location with Ana and Sam", "share live tracking with Jye on Kronk". It finds them among your Kronk Mates, asks "Share your exact location with Ana Lee until 4:00 pm?", and only on yes starts. An hour unless said, a day at most. The location service then sends a signed reading about every 30 seconds; the notification says who sees it and has Stop sharing. "Stop sharing" or "stop sharing with Ana" ends it, as does Stop under the location button on Kronk's Map.
- **Your Kronk pin:** "update my location on Kronk" or "put me on the map" asks, then moves your pin to where the phone is. Kronk keeps it to the town, as every pin, and keeps who sees it and its note.
- **Names by sound:** the speech model only knows ordinary words, so an unusual name comes back as whatever it sounds nearest: Pargo as "pago" or "par go", Kronk as "cronk" or "crank". Anthemos keeps your Kronk Mates on the phone (fetched on connecting, again after a day, or when a name isn't found) and matches what was heard by sound (`kronk/SoundsLike.kt`): the consonants as said, "c" and "k" one sound, an "r" after a vowel dropped. A name said exactly wins; two that sound alike are asked about. "Kronk" is also heard as cronk, crank, krunk and conk. Settings, Connections shows how many Mates are known.
- **Asks from Kronk:** Share and Update under the location button on Kronk's Map are asks (Kronk's `docs/spaces/map.md`, Asks from Kronk; `focus/KronkAsks.kt`). Kronk keeps the ask and opens Anthemos with only its token (`anthemos://kronk/ask?id=<token>&server=<host>&for=<acct>`). Anthemos reads it with its own sign-in, so an ask made in another Kronk account never comes back; when `for` isn't the account Anthemos is connected as, it says which is which and does nothing. The ask shows as "From Kronk, @you: …" with a button for yes (Move it, Share) and Not now. It is a tap: nothing is said aloud and Speak doesn't listen. Anthemos then answers Kronk, signed by the phone (done, declined or failed, with the pin's town or why), and Kronk's Map says what happened. Asks run out after five minutes and are answered once. A new kind is a handler in `KronkAsks.HANDLERS` and an entry in Kronk's `AnthemosAsk::PAYLOAD`. Things asked by voice are still confirmed by voice.
- **Started on Kronk, before asks:** Kronk 2.1.16 opens `anthemos://kronk/share?to=<account id>&server=<host>` and `anthemos://kronk/update?server=<host>`. These still work, confirmed by voice, until Kronk releases asks; then they go.
- **On Kronk** the Mates named get a nudge and see you live on the Map, exact, with "From Anthemos, signed by their phone". Kronk keeps only the latest point, until the share ends. For now Kronk's server can read it as it passes; next, it is encrypted to viewers who use Anthemos.
- **Later:** the same link carries other shares (treks, sleep, mood) as signed, revocable permissions.

## Pieces

1. **Ears.** Anthemos registers as the phone's default assistant (`VoiceInteractionService`), so a headset or steering-wheel button opens it. Push to talk first; a wake word is optional later. Speech becomes text on the phone (Whisper via whisper.cpp, or Android's on-device recogniser).
2. **Mind.** A small language model on the phone turns the text into one structured result: a record (kind + fields) or an action (verb + target). Its output is held to a JSON shape built from the kinds' field definitions. Common phrases ("call X", "note ...") take a fast path without the model.
3. **Hands.** These carry out actions: call a contact (`CALL_PHONE` plus a contacts lookup), take a note, set a timer. Later: text messages and posting to Kronk.
4. **Voice back.** Short spoken confirmations through Android text-to-speech.
5. **Memory.** The existing encrypted `data_points` store. Each entry gets its transcript, a timestamp and a signature from a key in the Android Keystore.
6. **Pod and Kronk (later).** Sync to the person's pod. Share chosen entries through the membrane as signed, revocable grants.

## Build order

1. **Voice loop.** Assistant role, push to talk, on-device speech to text, spoken reply. Shows the transcript only.
2. **Three requests.** Log food or an activity, call a contact, take a note. Rules first, then the on-device model.
3. **Store and day view.** Save to the encrypted store with transcript and signature. One day timeline screen. Undo.
4. **Spoken questions** about the record.
5. **All 14 kinds** through the model.
6. **Pod sync**, then **Kronk sharing**.

The test phone is a Pixel 8 or newer, so on-phone AI is the default and the server is only a fallback.

## One page

Since 2.26 Anthemos is one page (`ui/voice/VoiceScreen.kt`; Tal, 2026-11-22: clean, clear, not overstimulating). From the top: Anthemos and Settings; coming up; the reflections; today's entries; what was heard and said back, with any buttons; a box to type in; and the mic, a white ring at the bottom that turns glaucous while it listens. The look is anthemos.org's: black, white, glaucous (#6ECBB5) for what matters now, grey for what is quieter, a dashboard of square tiles two to a row (since 2.30), each a 1px line round a barely raised black, JetBrains Mono throughout (`ui/theme/`, bundled, SIL Open Font License). There is no light mode and no wallpaper colour. The old Collect and Reflect pages and the bar are gone from view.

Since 2.48 the page is two, side by side (Tal, 2026-11-26: a simple listening button in the middle). The first is the listen button alone in the middle (a mic until 2.52, now the Anthemos spiral; Tal, 2026-11-28), what was heard and said back under it, and Record and Sketch below. Swipe for the second: the dashboard above, then the box to type in. Two dots at the bottom say which page is showing; being opened to listen goes back to the first.

## Record and Sketch

Since 2.48, the two buttons under the mic. **Record** makes an audio file (AAC in .m4a) with one big button, and lists what you've recorded to play. Since 2.50 (Tal, 2026-11-28) tapping a recording's name renames it (left blank, it shows the date), its transcript button writes out what was said, heard on the phone by the same Vosk model as Speak (`media/Transcribe.kt`; the small English model, so expect rough edges) and kept to open again, and recordings have no delete. **Sketch** is a pad to scribble on with a finger, with Undo, Clear and Save; it saves a PNG on the page's colours, and a strip of past sketches opens one to look at or delete. Leaving with an unsaved sketch asks first.

Both are saved on the phone straight away, in Anthemos's own files (`recordings/`, `sketches/`), and a sealed copy goes to the pod when one is linked (`anthemos/recordings/v1/`, `anthemos/sketches/v1/`); any that didn't make it go the next time the page opens (`media/Saved.kt`). A recording's name and transcript are small text files beside it (`<file>.name.txt`, `<file>.transcript.txt`), sealed to the pod the same way and sent again when they change. Deleting a sketch removes both copies.

## Pod

Everything in the encrypted store is copied to your Solid pod (`pod/`, since 2.33; Tal, 2026-11-23: sealed on the phone). Settings, Connections, Pod, Link with Kronk (below); since 2.46 that is the only way in from the app (Tal, 2026-11-26: connecting a pod from elsewhere by hand comes later). Underneath it is a client credential made on the pod's account page (`/.account/`, Client credentials, for your WebID), its id and secret. Anthemos swaps them for a short-lived token bound to a key made for the session (DPoP, `pod/Dpop.kt`, `pod/PodClient.kt`), so a copied token is no use alone.

- **Sealed first.** Each item is encrypted with AES-256-GCM under a key made on the phone (`pod/Seal.kt`) and goes as one file under `anthemos/v1/`, named by an HMAC of its id, so the pod and whoever hosts it see only scrambled files with meaningless names. The key is kept in the phone's encrypted preferences and shown once at connecting as a **recovery code** (52 letters and digits in groups of four), to keep in a password manager; Settings can show it again. Without it the pod's copy can't be read; no one can recover it.
- **Sending** (`pod/PodSync.kt`, `pod/PodWorker.kt`): every hour on a network, and on Sync now. What is new or changed goes up (an item is marked sent only if it didn't change on the way); what was deleted here is deleted there. A phone with nothing in it never empties the pod.
- **A new phone:** connect to the same pod with its recovery code, and the pod's items are brought onto the phone before anything is sent. Two phones writing to one pod comes later (it needs a record of deletions).
- **Making a pod with Kronk** (since 2.34): Settings, Pod, Link with Kronk (Create with Kronk until 2.46) opens `pod.anthemos.org/signup/start` in the browser. Kronk asks whether Anthemos Pods may know who you are (`openid profile` only: your username, nothing to post with). A small service on the anthemos server (`signup.py`, standard library only) makes your pod at `pod.anthemos.org/<kronk username>/` the first time, with its top folder private and only the profile public, and a fresh client credential each time you sign in. The browser comes back to `anthemos://pod/joined` with a one-time pickup code, which the app trades for the credential, so no secret is ever in a web address; then it connects as above and shows the recovery code. Signing in again from a new phone finds the same pod and asks for its recovery code. If a pod with your Kronk name is already there but wasn't made this way (Tal's, made by hand), Anthemos asks for that pod's own login once (the browser comes back with `?claim=` instead of a pickup code, and the app posts the login to `/signup/claim`), links it to your Kronk account and carries on; the password is used only then (5 tries). Since 2.37 the Kronk step opens over Anthemos (a Custom Tab), not off in the browser. Accounts can only be made by that service: the pod server refuses account creation from outside. Each pod may hold 1 GB, watched nightly rather than enforced (the pod server's own quota re-measures the whole pod on every write). Later (Tal, 2026-11-23), the other way round: logging in to Kronk with Anthemos, the pod's identity being the one that stays.
- Tal's pod is `https://pod.anthemos.org/tal/` (Community Solid Server 7.2.0; 7.3.0 crashed hourly), made before sign-ups by hand.

### Your pod

What's on the pod, read from the pod itself rather than from what the phone thinks it sent (since 2.53; Tal, 2026-11-28). Settings, Connections, Pod, What's on it (`ui/settings/sections/PodPage.kt`, `pod/PodContents.kt`). It only shows; nothing is changed. Everything there is sealed under scrambled names, so each is named on the phone: one the phone also has is known by its sealed name, one it doesn't (from another phone) is opened with the key. One tile for each kind; tap one to see inside.

- **Space:** the pod's files added up, out of the 1 GB, and how much of it is Anthemos's. Sizes come from the pod server's own listing.
- **Things said:** how many entries, from when to when, and the kinds their readings found (food, drink…); also how many are on the phone and not yet on the pod, and the other way round. At most 500 not on the phone are opened at once; more are counted, not read.
- **Recordings:** each by its name, or its day, with its size; played from the pod's copy. **Sketches:** as thumbnails, from the phone's copy when it has one. The name and transcript notes beside them aren't counted. At most 30 from another phone are opened to tell them from notes.
- **Phone backup:** contacts, texts and calls, how many and the months they cover, from the backup's own list.
- **Your voice:** how many of the 593 sentences are recorded.

## Phone backup

What a phone reset loses and no other backup keeps: your contacts, texts and call log, kept on your pod (`backup/`, since 2.39; Tal, 2026-11-24). Settings, Connections, Phone backup, once a pod is connected.

- **Sealed the same way** as the store, with the pod's key and recovery code, under `anthemos/phone/v1/`. Texts and calls go in one file a month, contacts in one file, plus a list of the files and how many records each holds (`backup/Pack.kt`).
- **Daily** (`BackupWorker`, on a network and not on a low battery), and on Back up now. Only months that changed since the last run are sent. A changed month is added to what the pod already holds, never put in its place, so a wiped or new phone can't shrink the backup, and deleting something on the phone doesn't delete it from the pod. A contact is matched by name, so an edited contact replaces its old copy; a text by number, time, direction and words; a call by number, time and direction.
- **What's kept:** each record's own columns, less what only means something on one phone (ids, threads, SIM slots, a photo's file id). Contacts keep the standard details (numbers, emails, addresses, birthdays, notes, photo…), not group memberships or other apps' entries (WhatsApp's, say). Not MMS yet.
- **Restore to this phone** adds only what the phone is missing; nothing on it is changed or removed. Contacts come back as contacts kept on the phone, not in an account. Android lets only the texting app write texts, so for texts Anthemos asks to be the texting app for that moment, then sends you to choose yours again (`backup/TextingApp.kt`). Becoming the texting app can restart Anthemos, so the texts are marked as waiting (for ten minutes) and put back by `TextsRestore` on whichever screen Anthemos opens to, not by the Settings dialog that asked (2.41). The parts a texting app must have are switched off except then, so Anthemos isn't offered for text links. A text arriving meanwhile is filed in the inbox; an MMS in that moment is lost.
- **Allowed by you:** contacts, texts and call log permissions, asked when backup is turned on or a restore starts. A kind not allowed is left out. Android keeps Wi-Fi passwords, other apps' data and system settings from apps, so those can't be backed up here.

## Moving to the new Anthemos

Since 2.56 the app's id is `com.anthemos.app` (Tal, 2026-11-28: just Anthemos, not Anthemos 2; the version stays 2.x, the second major version). It was `com.anthemos.app.two`, and Android treats a new id as another app, so the old one can't update into it. 2.55 is the old one's last build: Settings shows **Move to the new Anthemos**, which links to the new one's download and, once it's installed, hands everything over (`move/Move.kt`, `move/MoveIn.kt`): files (recordings, sketches, your voice, Hey Poly's training, settings kept by DataStore), the store's database, and every settings file. Settings locked with the phone's keystore can't be copied as they are, since each app's keystore is its own, so the old app writes them out plainly in the handed-over file and the new one locks them again with its own key. The file goes only to `com.anthemos.app` signed with the same key (checked from the calling app), through a one-time read grant, and the old app deletes it once handed over; the new one puts it in place at its next start, before anything is opened (first thing in `App.onCreate`, before Hilt; in 2.56 it ran in `attachBaseContext`, where the application context is still null, so the keystore-locked settings failed and the new app looked empty), replacing what was there. If that fails, the file stays to try again at the next start and Settings says why. Not moved: the Kronk link, which rests on a key that can't leave the old app's keystore (link again), the speech model (unpacked again), and Android's permissions and roles (asked again). Then the old one offers to uninstall itself.

## Your voice

Anthemos speaking in your own voice, or later a Mate's (Tal, 2026-11-26). Settings, Anthemos, Your voice, once a pod is connected (`voice/OwnVoice.kt`, since 2.45).

- **Recording:** you read 593 sentences aloud, about an hour, one at a time and at your own pace; it picks up where you left off. They are CMU ARCTIC's set A (`assets/voice/sentences.txt`), out-of-copyright sentences chosen to cover the sounds of English. Each recording is checked for silence, can be played back or redone, and is sealed into your pod under `anthemos/voice/v1/` like everything else (mono, 22,050 a second, about 160 MB for all). Recording live in the app, rather than uploading a file, is also what makes copying someone else's voice hard. The whistle listener lets go of the microphone meanwhile.
- **Making the voice (next):** the phone hands the recordings to the Anthemos server, which starts a DigitalOcean GPU droplet, trains a Piper voice from a base trained only on freely licensed recordings (so a voice can be sold), returns the voice and deletes the recordings and the droplet. Only the voice is kept, sealed in your pod.
- **Speaking with it (next):** Anthemos runs the voice on the phone, offline.
- **Later:** buying the use of a Mate's voice, the Mate earning from it.

## Members AI

One model everyone with a pod on pod.anthemos.org may ask (Tal, 2026-11-26: pooled, members only, nothing remembered or shared). Anthemos asks it when nothing on the phone answers a question and the pod is linked (`ai/MembersAi.kt`, from Questions); the answer shows as it is written and is said once whole.

- **Where:** `ai.anthemos.org/ask`, a small service on the Anthemos server (`/opt/anthemos/ai/ai.py`) in front of Ollama running Qwen3 8B (Apache 2.0), about five words a second on the server's 8 CPUs; one question at a time, a few more waiting, then "busy".
- **Members only:** the phone sends its pod sign-in token and a proof made for this one request with a key that never leaves the phone (DPoP). The service checks both against the pod server, so it knows the asker is a member, but the token is no use to it on their pod.
- **Keeps nothing:** no questions, answers or names are written anywhere: no access log (nginx or the service), only start-up and errors, which say neither who nor what. In memory only: how many questions each member asked in the last hour (40 each, to share fairly) and recent proof ids (so a proof can't be used twice), forgotten within the hour.
- **What the phone sends:** the question and today's date, nothing else yet. Sending only what a question needs about you (this week's sleep, say) comes next.
- **Trust:** for now that it keeps nothing rests on the code and on whoever runs the server. Later, confidential hardware could prove it to every member (enclaves that prove what code runs).

## Coming up

At the top of the page since 2.28 (`reflect/Ahead.kt`), two tiles side by side since 2.30: the weather where you are (now, and today's low, high and chance of rain; from six in the evening, tomorrow's), and the rest of today's and tomorrow's events, Anthemos's own and the linked calendar's, three on the tile, an event in both told once. With nothing until then, the next one in the week. The weather shows only when location is already allowed, approximate is enough and a reading from the last three days will do; the page never asks. The events don't wait for it. When either tile is empty it says why (location not allowed, no calendar linked, the link didn't load, nothing on), so a missing one can be put right. It is fetched from Open-Meteo at most every half hour, with the position rounded to a tenth of a degree (about ten kilometres).

## Reflections

What you've recorded, looked at, on the page above today's entries (`reflect/`). Each kind is a **lens**: it reads the record and gives one reflection (a title, a number, a short note, the last seven days as thin bars), or nothing, so only what you actually record shows. The record is the entries from the encrypted store, plus what the phone saw (sleep and screen time) when usage access is on; it is read on the phone and nothing leaves it. A new reflection is a new lens in `Lenses.ALL`.

- **Sleep score**, out of 100, over the week: 70 for length against eight hours, 30 for how steady bedtime was once three are known. A night comes from what was said ("slept seven hours"), then "went to bed" and "woke up", then the phone's guess.
- **Movement:** sport, the gym, walks and time outside this week, in minutes when said, otherwise times, and the usual one.
- **Mood:** the week's average of scores given, and the word said most.
- **Screen time:** today, against the days before.
- **Since 2.27, also:** steps; energy; water and coffee a day; alcohol this week and the days without; smoke-free and cannabis-free days (since the last time, or since you said you quit; on a day you had some, how many); alcohol-free days, once you've said a day was; meditation; time with people; work; learning; making; each thing you do for yourself as days out of seven (flossed, sauna); weight and its month; the latest of each measure (heart rate, blood pressure, temperature, blood sugar, oxygen, waist); symptoms; gratitude; wins; scrolling. They are built from a few shapes in `reflect/More.kt` (time this week, a count a day, days since, days out of seven, the latest measure), so most new ones are a line.

## Kinds

A **kind** is the area one thing said belongs to (`Item.kind`): what reflections and questions find things by. The reader (`voice/RuleReader.kt`, `voice/Day.kt`) knows these, each with its label (what it was, in your words) and any amounts and details:

- **Body:** sleep, nap, bed, wake, dream, energy, weight, symptom, injury, period, toilet, intimacy, vital (heart rate, resting heart rate, blood pressure, temperature, blood sugar, oxygen, waist; numbers spoken or typed), steps.
- **Food and drink:** food, drink (water, coffee, tea, alcohol and more by group; "didn't drink" is a drink of none), cooking, craving, fasting.
- **Cutting out:** smoking (cigarettes or vapes, how many, none today, quit), cannabis.
- **Health:** medication.
- **Moving and stillness:** activity (sport, gym, walk, run, swim, ride, yoga, hike, dance, surf, meditation, breathwork), outside.
- **Mind:** mood, worry, gratitude, win, idea, goal, journal, spirit (prayer, church and the like).
- **People:** social, call, conflict.
- **Work and making:** work, meeting, task, study, creative (an instrument, painting, drawing, writing a song, knitting).
- **Looking after:** care (flossed, brushed teeth, skincare, cold plunge, sauna, massage, haircut, stretched, bath), chore, pet.
- **Life:** shopping, spend, place, travel, volunteer, media, scrolling.

A new kind is a `Kind` in `Day.kt` (a pattern, how to read it, and up to two questions after), with a line in `KindsTest`; a reflection for it is a lens. Anything no kind fits is still kept as words.

Sharing a reflection to Kronk comes later, and will be more open than a fixed card (Tal, 2026-11-22).

## Where it stands

**alpha 1 and 2** cover steps 1–3, without a model yet:

- **Speak** is the home page: the middle button in the bar. Tap the big button and talk. It shows what it heard and says what it did. (Since 2.26 it is the only page; see One page.)
- **Speech to text** (alpha 2) is Vosk with its small English model inside the app (`voice/Listener.kt`), so it works on GrapheneOS, which has no Google speech service, and nothing leaves the phone. The model is fetched at build time (`fetchVoskModel`) and is not in git. Alpha 1 used Android's recogniser and failed on GrapheneOS with error 5. Whisper can replace Vosk later for accuracy. The APK is arm64 only.
- **Spoken replies** use the phone's text-to-speech. If there is none (GrapheneOS ships none; RHVoice or eSpeak can be installed), replies are only shown, and a call still asks yes or no.
- **Understanding** is the rule-based fast path in `voice/RuleParser.kt`. It covers food ("I just had lunch, chicken and a salad"), water, coffee and tea, alcohol, movement ("went for a walk for 40 minutes"), notes ("note that ..."), calls ("call Sam") and "undo". Anything else is kept as a Journal entry with your words. Tests are in `RuleParserTest`.
- **Records** are saved to the existing encrypted store with `source = "voice"` and the transcript in `metadata`, using the same value keys as manual entries. Today's entries show under the button, with **Undo last**.
- **Calls** look up the contact, ask "Call Sam?" out loud, then listen for yes or no (buttons too), and only then dial.
- **Opened to listen:** a headset or Bluetooth long press (`VOICE_COMMAND`), holding the power button, the Listen tile, or the `com.anthemos.LISTEN` intent all open Speak listening, over the lock screen if need be.
  - **Holding power** (since 2.49; Tal, 2026-11-26: a shortcut like double-pressing power for the camera). Android lets no app take the double press, which is the camera's, so it's the hold: Anthemos is a digital assistant (`voice/Assistant.kt`, a `VoiceInteractionService`), and once chosen under Default apps, Digital assistant app, holding power (or the assist gesture) opens it. Each session opens Speak and goes, showing nothing of its own. Android only lists an assistant that names a recogniser, so `AssistantRecognition` is one that declines everything; Speak hears through Vosk. Settings has "Hold power to listen", which says whether it's chosen and opens the phone's page for it; Android doesn't let an app choose itself. On some phones the power button also needs setting to the assistant rather than the power menu. GrapheneOS has no such setting (holding power is always the power menu, and double-pressing is the camera), so there the Listen tile is the shortcut (Tal, 2026-11-28: a volume-key shortcut through an accessibility service was offered and not wanted).
  - **The Listen tile** (since 2.49, `voice/ListenTile.kt`): added to Quick Settings by hand, one tap from the shade or the lock screen.
  - Not the volume buttons: only an accessibility service can catch them, which sees everything on screen, and not with the screen off.
- **Updates itself** (`update/Updater.kt`): on opening, Speak checks `anthemos.org/builds/anthemos2-latest.json` quietly and puts a dot on its Settings button when a newer build is out. Settings shows the version, "Check for updates", and "Update ready" with one button (`update/UpdateCard.kt`). It downloads the APK, checks its SHA-256 and installs it through Android's package installer. The first time, Android asks to allow "Install unknown apps" for Anthemos 2. CI signs every build with one fixed key (secrets `ANTHEMOS_KEYSTORE_B64` and `ANTHEMOS_KEYSTORE_PASSWORD`) and numbers it 100 + the run number. Before this, each build had a throwaway key, so a new build wouldn't install over the old one.
- **Installed beside 1.x** as `com.anthemos.app.two` ("Anthemos 2"), so 1.x data is untouched. CI publishes each build as `anthemos.org/builds/anthemos2-latest.apk`.

**Next:** app commands: "play X on Spotify" (Android's play-from-search), pause and skip for whatever is playing, start and stop track recording in OsmAnd (its intent API), "open X", timers.

**alpha 3** (words first):

- **Several things per sentence**, kept as one entry with the words and the items found (`voice/RuleReader.kt`). Spoken numbers ("forty five minutes") count.
- **Questions, answered in words and aloud** (`voice/Questions.kt`): "When did I last call Dad?", "How many coffees this week?", "How much water today?", "Did I have a coffee today?", "What did I eat yesterday?". Periods: today, yesterday, this or last week or month, this year, the last N days.
- **Calls are kept as entries** when dialled, so they can be asked about. Only calls made through Anthemos are known; the phone's call log could be added.
- **Calling copes with mishearing**: call, ring, phone, "give Dad a call", and "call" heard as "cool" or "coal" (then only if a contact matches; otherwise the words are kept).
- **Who "Mum" is**: taught names ("Dad is John Moss", or it asks when it doesn't know), contact nicknames, relations on a contact card, and names one letter off. Taught names are in app-private preferences for now.

**alpha 4:** prompts and follow-ups (above); money ("fifteen dollars fifty", "$12") and "How much have I spent this week?".

**alpha 5:** calendar (above); **typing** as well as talking (the same path; typed turns are answered on screen, not aloud); **screen time and estimated sleep** (below, the first two).

**alpha 6:** changing entries by voice or typing (above); a quieter Speak screen (no example text, Undo only right after something is kept, one line per entry); help with Android's "restricted settings" block on usage access for apps not from a store.

**alpha 7:** changes ask which one when several of today's entries fit. The own-server and shared-server reader is parked for now (Tal, 2026-11-17); the rules keep growing meanwhile.

**alpha 8:** a waiting prompt or follow-up lasts three minutes, and only something to keep answers it; a follow-up answer that holds its own things ("I had a coffee") is a new entry, not added to the old one. "A coffee with lunch" is the coffee, not lunch as well.

**alpha 9:** listening goes on through short pauses and ends after about two seconds of quiet (or Stop), up to a minute; eight seconds of nothing at all ends it. A time said is when it happened ("a coffee at about 8 am"; a time still to come today is taken as the morning one), and parts said with different times become separate entries ("woke up at 5:30, having a coffee now"). Waking and going to bed are read as moments ("woke up", "went to bed"). Undo takes back everything from the last thing said.

**alpha 10:** more follow-ups: "What did you have?" after a meal with nothing in it, "How many hours did you sleep?" after waking, "How did you sleep?" after hours with no word for how. A check before keeping doubtful words: when nothing is found in them and either the recogniser was unsure of them (Vosk word confidence) or they sound like something eaten or drunk ("I have a thief"), it asks "Try again, or keep it as a note?".

**alpha 11:** nothing is a note unless asked for ("take a note", "note to self", "remember", "write down", "dear diary"). Anything else with nothing found in it asks "Try again, or keep it as a note?"; something found in words the recogniser wasn't sure of asks "log coffee? Say yes, or try again."

**alpha 12:** places and the trail, and live location through Kronk (above, Places and Kronk).

**alpha 14:** Hey Poly (above).

**alpha 15:** "Hey Polly" at the start of anything said is dropped before it's
read, so questions and the calendar hear it too. Undo takes "undo the last
entry", "delete my last one" and the like. "What time did I go to sleep
yesterday", "when did I wake up", "what time did I have coffee": going to
sleep is said ("went to bed") or worked out from a wake-up and the hours
slept, and a night belongs to the evening it began; the phone's guess
answers only when nothing was said. A question nothing answers is said so,
never logged (`questions.other`). Proton Calendar read through its share
link, and adding opens Proton filled in. Music: play, pause, skip, louder,
"play" anything.

**2.16:** versions are now 2.<release>.<build> (2.16.132): the release
(`anthemosRelease` in `gradle.properties`) goes up with each batch of
features, where the alphas counted before; the build is CI's run count.
Hey Poly and updates moved from Speak to Settings, with "Check for
updates"; Speak's Settings button shows a dot when an update is ready.

**2.17:** Home Assistant (above).

**2.18:** Timers, alarms, the torch, apps, battery, and the weather (above).

**2.19:** The toilet is logged ("I did a poo", "just had a wee"; kind
`toilet`), so "when did I last poo" answers. "Hey Holly" is heard as Hey
Polly, only after "hey", so "Holly called" stays someone.

**2.20:** The rest of a day (`voice/Day.kt`, "A day in detail" above):
meetings, people seen, calls outside Anthemos, medication, symptoms,
period, weight, mood, energy, work, tasks, study and reading, what was
watched, cooking, groceries, chores, time outside, sports, dreams,
gratitude. What was said is read into the item's details (who, about,
score, dose); up to two follow-ups ask what's missing; "skip" ends them.

**2.21:** Settings has a **Connections** section
(`ui/settings/sections/ConnectionsSettings.kt`): Kronk (tap to sign in in
the browser; tap again to disconnect, which unlinks the phone on Kronk and
stops live sharing), Home Assistant, Proton Calendar (paste the share
link), screen time and location (each opens the phone's setting), and what
needs nothing: music, the Clock, the weather.

**2.28:** Coming up at the top of the page: the weather, and your next events from Anthemos and the linked calendar.

**2.34:** Make a pod by signing in with Kronk (above, Pod).

**2.35:** Hey Poly says what it's doing and what it last heard, and no longer looks on while hearing nothing (above, Hey Poly).

**2.36:** Hey Poly hears the name again: it had come back 38% sure against an 80% bar, split between four alike spellings (above, Hey Poly).

**2.37:** Create with Kronk opens over Anthemos, and a pod that's already there is linked in the app with its own login (above, Pod).

**2.38:** Create with Kronk finishes: coming back with a pickup code no longer fails with "The coroutine scope left the composition".

**2.39:** Phone backup: contacts, texts and call log kept on your pod daily, sealed, and put back on a new or reset phone (above, Phone backup).

**2.40:** Connecting to your pod after Create with Kronk no longer stays on "Connecting to your pod…" once it's done; the recovery code shows.

**2.41:** Restoring texts finishes after Anthemos becomes the texting app; it had stopped there, because Android restarts Anthemos at that point (above, Phone backup).

**2.42:** Restoring texts waits up to a minute for Android to report Anthemos as the texting app (it had looked once, too soon, and stopped), and says so if it never does.

**2.43:** Whether Anthemos is the texting app is asked of Android's role itself; on GrapheneOS the older answer never came, so restoring texts waited for ever. The counts after a restore are what the phone actually took.

**2.44:** Putting texts back shows a progress bar and how many of how many.

**2.45:** Your voice: recording sentences into your pod, the first step to Anthemos speaking in your voice (above, Your voice).

**2.46:** Called Anthemos (not Anthemos 2), with Tal's logo as its icon, white on black. The pod dialog just offers Link with Kronk. Phone backup's actions are one tidy column.

**2.47:** The members' AI answers questions Anthemos can't, for anyone with a pod on pod.anthemos.org (above, Members AI). Anthemos reads its name and colours from `assets/look.json`, the start of each person's own Anthemos.

**2.48:** Home is the mic in the middle with Record and Sketch below it; swipe for the dashboard (above, One page, and Record and Sketch).

**2.49:** Hold the power button to listen, once Anthemos is chosen as the digital assistant; and a Listen tile for Quick Settings (above, Opened to listen).

**2.50:** Rename a recording by tapping its name; write out what was said in it; no delete for recordings (above, Record and Sketch).

**2.51:** Installing an update that stalls (Android's prompt dismissed or never shown) offers Try again instead of waiting forever.

**2.52:** The listen button on the home page shows the Anthemos spiral instead of a mic (above, One page).

**2.53:** Your pod: a page showing what's on it, read from the pod (above, Your pod).

**2.54:** 2.52 and 2.53 crashed on opening: the spiral's outline was longer than Android's build tools keep, so it is now written more compactly (the same picture).

**2.55:** The last build of the old Anthemos (`com.anthemos.app.two`): Move to the new Anthemos in Settings (above, Moving to the new Anthemos).

**2.56:** Just Anthemos: the app is `com.anthemos.app` and is installed fresh, then filled by Move from 2.55 (above, Moving to the new Anthemos).

**2.57:** Moving into the new Anthemos finishes: 2.56 copied everything but not the locked settings, so it looked empty. A move that was handed over is put in place at the next start (above, Moving to the new Anthemos).

**2.59:** Whistle to wake replaces Hey Poly: teach it your whistle in Settings, three times, and whistling it opens Speak (above, Whistle to wake). A Hey Poly switch left on waits until it's taught.

**2.58:** Move reaches the new Anthemos: the handed-over file carries a type, and the new one's door for it didn't list one, so Android found nowhere to send it and the old app closed. It now takes any type.

**2.33:** Your pod: everything copied to it every hour, sealed on the phone first, with a recovery code to keep (above, Pod).

**2.32:** Finding where the phone is asks Android's fused location first (Android 12+), which many phones place themselves through while the network and GPS providers stay quiet; the weather tile had said it couldn't tell where you were.

**2.31:** A monthly repeat like "the last weekday of the month" (BYSETPOS, or BYDAY without a number) no longer hangs reading the linked calendar, which had left both tiles stuck; such repeats are now read, and a daily one from years ago still shows. The two tiles fill independently.

**2.30:** The page is a dashboard: Weather and Coming up side by side at the top, then a tile for each reflection, two to a row, then today. An empty tile says why it's empty.

**2.29:** Coming up shows the events straight away instead of after the weather, and the weather works with approximate location.

**2.27:** many more kinds (smoking and vaping, cannabis, alcohol-free days, steps, heart rate, blood pressure and other measures, injuries, cravings, fasting, care habits, journal, prayer, creative work, scrolling, arguments, worries, wins, ideas, goals, pets, travel, volunteering) and reflections for them and for drinks, people, work and learning. Naps no longer count as the night's sleep, and meditation isn't movement.

**2.26:** one page, in anthemos.org's black, white and glaucous, with the mic at the bottom. Reflections above today's entries: sleep score, movement, mood and screen time, from what you've recorded and what the phone saw.

**2.25:** asks from Kronk. Share and Update on Kronk's Map show as a card with Move it or Share, and Not now, a tap rather than a spoken yes, and only for the Kronk account Anthemos is connected as; otherwise it says which account the ask was for. Kronk's Map then shows what happened. Connecting says which account it connected as.

**2.24:** "Update my location on Kronk" (or "put me on the map") moves your Kronk pin to where you are, after asking; Mates see the town, never the spot. Kronk's Map hands Update over the same way (`anthemos://kronk/update?server=<host>`), from the location button top left.

**2.23:** Hey Poly only opens Speak for the phrase said on its own and clearly, not for a guess partway through a sentence. Coming back to Speak from Settings no longer starts listening again after Speak was opened by Hey Poly, a reminder or a headset.

**2.22:** names are matched by sound against your Mates kept on the phone, "Kronk" is heard as cronk or crank too, and Share live location on Kronk's Map opens Anthemos to ask.

**alpha 13:** sharing also takes "tracking", "position" or "where I am" for location, and "on Kronk" at the end.

**What the phone already knows** (opt-in, each one separately):
- **Screen time** (alpha 5, `sense/PhoneSense.kt`): from Android's usage access, turned on in Settings from a card on Speak. Android greys out the switch for apps installed outside a store until App info, ⋮, Allow restricted settings; the card says so after the first try, with an App info button. "How much screen time today?" answers with the total and the top three apps; each morning yesterday's total is kept as an entry (source "phone").
- **Sleep, estimated** (alpha 5): the longest gap in phone use overnight (6 pm to 1 pm, three hours or more; glances under five minutes ignored). The morning prompt says "Phone down at 11:10 pm, up at 6:40 am. How did you sleep?" and keeps those hours if the answer gives none. "How long did I sleep?" answers from it.
- **Location** (alpha 12): stays at places named by voice, from the trail when it's on (above, Places).
- **Steps:** the phone's step counter sensor, no Google Fit.

**Not yet:** signatures on entries, the on-device language model, spoken questions, a wake word.

## Outside things we need

- [ ] **Phones.** A Pixel 8 or newer (have one), plus a second Android phone for testing if possible.
- [x] **Builds.** GitHub Actions builds and publishes every push to `main` (`anthemos-2` until 2.56), signed with the fixed key. The keystore also needs a copy in ProtonPass.
- [ ] **Distribution.** Sideload first. Later: a Play Console account and a privacy policy. Play limits SMS permissions to default messaging apps, so calls are easy and texts are harder.
- [ ] **Speech model.** Whisper (base or small, about 75–250 MB). MIT licence.
- [ ] **Language model.** About 1 GB on the phone. Licence check: Qwen is Apache 2.0; Gemma and Llama have conditions.
- [ ] **Model hosting.** Somewhere for the app to download models from on first run, rather than bundling them in the APK.
- [ ] **Server.** api.anthemos.org is up with Ollama, but the droplet is small (2 CPU, 4 GB). Decide whether to upsize it as a fallback or stay phone-only.
- [ ] **Pod.** pod.anthemos.org returns 502. Repair it, or choose which pod server to run. Add backups.
- [ ] **Identity.** Choose how IDs and keys work (`did:key` or `did:web`). Keys live in the Android Keystore.
- [ ] **Wake word (optional).** openWakeWord is free; Porcupine needs a licence.
- [ ] **Car.** Headset and wheel buttons need no approval. Android Auto messaging needs Google's approval, so it comes later.
- [ ] **Domain.** Keep anthemos.org renewed.

## Open questions

- Which pod server, and does each person host their own or do we host for them at first?
- Which language model: smallest that understands the kinds well enough?
- Does a PineTime button make a good trigger?
