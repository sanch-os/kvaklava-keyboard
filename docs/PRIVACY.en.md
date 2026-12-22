# 🐸 KvaKlava privacy policy

🌐 [Русская версия](PRIVACY.md)

> **Draft.** Version 0.4.4 · 22 December 2026 · not in force yet.
> This is not legal advice: a lawyer should see this text before it goes to Google Play.

Texts like this are usually written so that nobody reads them to the end. We are simple frogs, so the main thing comes first.

---

## 🐸 The main thing, in three ribbits

1. **While you type, the frog keeps quiet.** Not a single letter goes anywhere.
2. **Text and voice leave the phone only when you yourself have tapped the frog.** And only to the service you chose yourself.
3. **There are no ads and no tracking.** Our server is there only for the Kva+ subscription and the widget showcase. If you use neither, nothing goes to it. It never gets your API key.

If you don't feel like reading on, that is enough. But everything below is honest and in detail.

---

## 🪰 What the frog catches and where it takes it

### When you are just typing

**Nothing is sent anywhere.** Suggestions, corrections and learned words live on the phone.

### When you have tapped the frog

Then, and only then, this leaves the phone:

- **What you said.** The voice recording or the recognized text.
- **The text in the input field**, if there is any and you ask to change or translate it.
- **A picture**, if you chose it yourself through “🖼 Widget from a picture” and asked for a widget. It goes once, made smaller.

If the frog works with your own key, it goes to **the AI provider whose address is set in the settings** (OpenAI, Groq, OpenRouter, your own server: whichever you chose). The request goes straight from the phone, with **your** key. The connection is encrypted (HTTPS). Without encryption the keyboard talks only to a neural network that runs on this same device.

> ⚠️ **Important.** From there on it is the provider that handles your text, by its own rules. The frog does not answer for someone else's pond: have a look at the provider's policy.

### If the Kva+ subscription is on

Not every build has Kva+. If you entered a subscription code and picked the Kva+ frog, your voice and text go **to the KvaKlava server and from there to Cloudflare's AI models**. The server itself runs at Cloudflare too.

- **The server does not keep voice or text.** They stay in its memory only while the answer is being made.
- **Its log** says what kind of request it was, how long it took and how it ended. Never what was in it.
- **A report about an answer** goes only if you send one. Your request and the answer are attached only if you tick the box yourself.

What the server remembers about a subscription, and for how long, is below, under “How long things are kept”.

### Buttons from other apps

An app can give the keyboard its own button, such as «Insert a note». The button works only after you tap «Allow». The keyboard **gives that app nothing**: not the field's text, not where you are typing. The app gives back the text you picked in it, and it goes into the field. Nothing goes to the internet for this.

### The widget showcase

The showcase is a list of widgets people sent in. The owner of KvaKlava checks each one first.

- **When you send your widget** («📮 В витрину», only after you tap «Отправить»), the server gets **the widget's file** and a random number the phone made up itself. The number is not tied to you or to the phone. The server keeps only a fingerprint of it, to count «3 widgets a day» and to know a new version of the same widget. Only a widget the frog made on your phone can be sent.
- **The author** is the name you typed in the widget settings yourself, or «без имени» (no name). Everyone sees it.
- **The showcase list** is downloaded whole, once a day, and only if you have widgets from the showcase. The server does not learn which widgets you have: versions are compared on the phone.
- **A complaint** goes with the widget's number and a fingerprint of the same random number. A complaint from the website keeps a fingerprint of the network address, never the address itself.
- Your email, phone number, account name and the text of your fields never go to the showcase.

### Voice: three paths

| What is chosen in the settings | Where the sound goes |
|---|---|
| **On the phone** | **Nowhere.** Speech is worked out by a model you downloaded to the phone yourself. No internet is needed. |
| **Built into the phone** | To your phone's speech recognition service (usually Google's). It may send the sound to its servers. |
| **Provider API** | To the AI provider, like the text. If a **separate provider** is chosen for voice, the sound goes to that one, with your second key. |

### Password fields

**In password fields the frog is switched off.** Completely.

---

## 🔑 The API key

- The key is kept **only on the phone, encrypted** (Android's key storage).
- Once it has been checked, it is **not shown again**: only its last characters are visible.
- It is sent **only to your provider**, in every request to it.
- Tap “Delete” and the key is gone from the phone.

---

## 🧮 What is kept on the phone

- The speech recognition model, if you downloaded it. It is downloaded once from the official page of the sherpa-onnx project on GitHub and checked against a checksum.
- The neural network for punctuation (Qwen), if you downloaded it. It is downloaded once from the page of Google's LiteRT community on Hugging Face, checked against a checksum, and works without the internet: the text it corrects does not leave the phone.
- The keyboard's settings and learned words.
- The usage counter: how many requests and tokens there have been.
- The list of recently chosen models.
- Crash reports. They are **never sent by themselves**: you decide whether to send them or not.

Remove the app, and all of this is removed from the phone with it.

### ☁️ Android's backup

This is a feature of the phone itself, not ours. Android can save apps' data to **your Google account** and carry it over to a new phone. Whether it is on or off is yours to decide, in the phone's settings.

| Goes into the backup | Stays only on the phone |
|---|---|
| The keyboard's settings | **The API key** and all of the frog's settings |
| Learned words and your dictionaries | The usage counter and the list of models |
| Your own layouts and look | Downloaded speech models and the neural network |
| Crash reports, if there are any | **The clipboard** |

That backup does not reach us.

---

## 🗑 How long things are kept and how to delete them

- **Without Kva+ and the showcase** we keep nothing, so there is nothing to delete on our side.
- **With Kva+** the server holds what is in the table below. There is no voice and no text in it, except what you attached to a report yourself.
- **In the showcase** a widget you sent is kept so that it can be given out. Complaints about widgets are kept for 90 days.
- **On the phone** everything stays until you delete it. “Reset the app” in the keyboard's settings wipes all of it at once. So does removing the app.
- **At the provider** what you sent is kept by the provider's rules. It has to be deleted there.
- **In Android's backup** the data is kept by Google. You manage it in the phone's settings.

| What the server remembers about Kva+ | For how long |
|---|---|
| The subscription's term and state, a fingerprint of its code and the code's last four symbols | While the subscription lasts and 90 days after |
| Fingerprints of the random numbers your phones made up | While the phone is in the subscription; a silent one is forgotten after 180 days |
| Daily counters: requests, minutes of speech, amount of text | 35 days |
| Reports about answers | 90 days |
| A fingerprint of the network address, so that nobody can guess codes | Until the count of attempts ends, a couple of hours at most |

**A fingerprint** is a value the original cannot be read from. The server does not ask for your name, email, phone number or phone model.

“Delete my data” on the subscription screen erases every phone of that subscription from the server.

---

## 🚫 What the frog does not do

- **It shows no ads.**
- **It collects no statistics** on how you use the keyboard. The Kva+ server only counts requests, to know the daily limit.
- **It does not sell** anything about you, and passes nothing on to anyone but those named above.
- **It does not read the screen** and does not get into other apps.

---

## 🧾 Which permissions it asks for, and why

| Permission | Why |
|---|---|
| **Internet** | To send a request to the provider or to the Kva+ server when you have tapped the frog, and to download a model when you have chosen one yourself. |
| **Microphone** | To listen to you while a recording is on. The recording is visible on the screen and can always be stopped. |
| **Contacts** | Only if you turn on name suggestions yourself. Names do not leave the phone. |
| **User dictionary** | To suggest your own words. |
| **Calendar (read)** | Only for a widget you allowed “Calendar”, and only when you tap in it. The widget learns when you are busy on the chosen day, without the names of meetings. |
| **Internet for the showcase** | Sending your widget, downloading the showcase list and a widget you picked, sending a complaint. Only on your tap; the list once a day if you have widgets from the showcase. |
| **Location** | Only when you tap “📍 I'm here” in a widget. The keyboard finds the place once and puts an OpenStreetMap link into the message. The widget never gets the place. It is never taken in the background and never stored. |
| **Alarm** | So that a widget, when you tap it, can set a timer or an alarm in the phone's clock. |
| **Vibration** | To vibrate when a key is pressed. |
| **Start after a restart** | So that the keyboard is ready at once. |

---

## 👶 Children

KvaKlava is not meant for children under 13 and knowingly collects nothing about them.

---

## 🔧 If something changes

The subscription is not on sale yet: codes are given out by hand. When it goes on sale, this text will say who takes the payment and what they learn about the buyer. **If anything written above changes, this text will change before the update comes out.**

---

## 📖 Open source

KvaKlava is an open program (GPL-3.0), built on HeliBoard. **Everything written here can be checked in the code.** The frog has nothing to hide.

---

## ✉️ Contact

Developer: **[sanch-os](https://github.com/sanch-os)**

Questions: **[the issues page on GitHub](https://github.com/sanch-os/kvaklava-keyboard/issues)**. Everyone can read it, so please write nothing personal there. An address for private requests will appear here before the app comes to Google Play.

🐸 Ribbit.
