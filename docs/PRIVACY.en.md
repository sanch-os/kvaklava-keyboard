# 🐸 KvaKlava privacy policy

🌐 [Русская версия](PRIVACY.md)

> **Draft.** Version 0.3.3 · 18 December 2026 · not published yet.
> This is not legal advice: a lawyer should see this text before it goes to Google Play.

Texts like this are usually written so that nobody reads them to the end. We are simple frogs, so the main thing comes first.

---

## 🐸 The main thing, in three ribbits

1. **While you type, the frog keeps quiet.** Not a single letter goes anywhere.
2. **Text and voice leave the phone only when you yourself have tapped the frog.** And only to the service you chose yourself.
3. **We have no server of our own, no ads and no tracking.** We see neither your texts nor your key. At all.

If you don't feel like reading on, that is enough. But everything below is honest and in detail.

---

## 🪰 What the frog catches and where it takes it

### When you are just typing

**Nothing is sent anywhere.** Suggestions, corrections and learned words live on the phone.

### When you have tapped the frog

Then, and only then, this leaves the phone:

- **What you said.** The voice recording or the recognized text.
- **The text in the input field**, if there is any and you ask to change or translate it.

It goes to **the AI provider whose address is set in the settings** (OpenAI, Groq, OpenRouter, your own server: whichever you chose). The request goes straight from the phone, with **your** key. The connection is encrypted (HTTPS). Without encryption the keyboard talks only to a neural network that runs on this same device.

> ⚠️ **Important.** From there on it is the provider that handles your text, by its own rules. The frog does not answer for someone else's pond: have a look at the provider's policy.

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

That backup does not reach us: we still have no server of our own.

---

## 🗑 How long things are kept and how to delete them

- **We keep nothing.** There is no server of ours, so there is nothing to delete on our side.
- **On the phone** everything stays until you delete it. “Reset the app” in the keyboard's settings wipes all of it at once. So does removing the app.
- **At the provider** what you sent is kept by the provider's rules. It has to be deleted there.
- **In Android's backup** the data is kept by Google. You manage it in the phone's settings.

---

## 🚫 What the frog does not do

- **It shows no ads.**
- **It collects no statistics** on how you use the keyboard.
- **It does not sell or pass on** anything about you. There is nothing to sell: we do not have it.
- **It does not read the screen** and does not get into other apps.

---

## 🧾 Which permissions it asks for, and why

| Permission | Why |
|---|---|
| **Internet** | To send a request to the provider when you have tapped the frog, and to download a model when you have chosen one yourself. |
| **Microphone** | To listen to you while a recording is on. The recording is visible on the screen and can always be stopped. |
| **Contacts** | Only if you turn on name suggestions yourself. Names do not leave the phone. |
| **User dictionary** | To suggest your own words. |
| **Vibration** | To vibrate when a key is pressed. |
| **Start after a restart** | So that the keyboard is ready at once. |

---

## 👶 Children

KvaKlava is not meant for children under 13 and knowingly collects nothing about them. Nor, for that matter, about adults.

---

## 🔧 If something changes

We are thinking about a subscription and a built-in neural network. **If a server of ours, ads or anything else that changes what is written above appears, this text will change before the update comes out,** and the keyboard will say so when it starts.

---

## 📖 Open source

KvaKlava is an open program (GPL-3.0), built on HeliBoard. **Everything written here can be checked in the code.** The frog has nothing to hide.

---

## ✉️ Contact

Developer: **[the name from the store listing: to be filled in before publishing]**

Questions and requests: **[contact address: to be filled in before publishing]**

🐸 Ribbit.
