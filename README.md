# The Mimic (Fabric 1.20.1)

A shadow creature that takes your skin and talks to you in a copy of your voice.

## 1. Build the mod
Install Java 17 or 21 (adoptium.net). In this folder run:

    gradlew.bat build        (Windows)
    ./gradlew build          (Mac/Linux)

The mod is `build/libs/mimic-1.0.0.jar`.

## 2. Install
Put these in your `mods` folder: the mimic jar, Fabric API (1.20.1), Simple Voice Chat (1.20.1).

## 3. Start the voice AI (on the PC that hosts the world)
Install Python 3.11, then in the `voice-server` folder:

    py -3.11 -m venv venv
    venv\Scripts\activate
    pip install -r requirements.txt
    python server.py

The first start downloads the models and asks you to accept the XTTS licence (non-commercial use).
Keep the window open. A GPU makes replies much faster.

## Ollama (the brain that invents sentences)
Install it from ollama.com, then run once:

    ollama pull gemma3:4b

It runs free on your PC. The mimic follows the language you speak (17 languages).

## 4. Play
- `/mimic voice on` : let it learn your voice (each player decides for themselves)
- `/mimic spawn`    : spawn a copy of you (needs cheats)
- `/mimic spawn Name` : spawn a copy of another player. It walks up to people and talks
  with anyone who has voice on. It uses the copied player's voice only if they have voice on too.
- Talk near it. After about 6 seconds of speech it starts answering.
- `/mimic voice off`: it forgets your voice

Recordings stay on the host PC in a temporary folder, deleted on `voice off`, leaving,
or stopping the server with Ctrl+C. Tell friends before they turn it on.
