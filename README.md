<p align="center">
  <img src="docs/icon.png" width="96" alt="Cortex Terminal icon" />
</p>

<h1 align="center">Cortex Terminal Thai</h1>

<p align="center">
  <b>Real Ubuntu on your Android phone, with Thai-first rendering and input. No root needed.</b>
</p>

<p align="center">
  <a href="https://github.com/siwakorn-local/cortex/releases/latest"><img src="https://img.shields.io/github/v/release/siwakorn-local/cortex?style=for-the-badge&color=89b4fa&labelColor=1e1e2e" alt="Latest release" /></a>
  <a href="https://github.com/siwakorn-local/cortex/releases"><img src="https://img.shields.io/github/downloads/siwakorn-local/cortex/total?style=for-the-badge&color=a6e3a1&labelColor=1e1e2e" alt="Downloads" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache%202.0-f9e2af?style=for-the-badge&labelColor=1e1e2e" alt="Apache 2.0" /></a>
</p>

<p align="center">
  <img src="docs/screenshots/cortex-neofetch.jpg" width="24%" alt="neofetch showing Ubuntu in Cortex" />
  <img src="docs/screenshots/cortex-keyboard.jpg" width="24%" alt="The terminal with tabs and extra keys" />
  <img src="docs/screenshots/cortex-api.jpg" width="24%" alt="cortex-api on the phone" />
  <img src="docs/screenshots/cortex-themes.jpg" width="24%" alt="Color themes" />
</p>

---

## What is Cortex Terminal Thai?

**Cortex Terminal Thai** is a community fork of [Cortex Terminal](https://github.com/ssfuisu/cortex),
maintained at [siwakorn-local/cortex](https://github.com/siwakorn-local/cortex). It keeps the same
real Ubuntu 26.04 environment, fast native execution and no-root design as the regular Cortex
Terminal, then adds improvements aimed at Thai users and everyday usability.

In short: it is **Cortex Terminal for Thai** — the regular terminal's Ubuntu engine, with Thai
typography and input fixed, smoother terminal redraws, more control over the interface and a few
convenience features built in.

### How does it differ from the regular Cortex Terminal?

| Area | Regular Cortex Terminal | Cortex Terminal Thai |
| --- | --- | --- |
| Thai text | Uses the default terminal fonts and metrics | Uses **JetBrains Mono Nerd Font Mono** with **IBM Plex Sans Thai Looped** fallback, shaped Thai clusters, and full line height so tone marks and above/below vowels are not clipped |
| Thai input | Basic Android keyboard input | Supports **Samsung HoneyBoard Thai** input and reports the correct text to terminal programs |
| Redrawing | Standard terminal redraws | Uses synchronized output (DEC mode 2026), frame coalescing and complete-frame drawing for flicker-free scrolling and typing |
| Interface | Fixed bar and panel layout | Lets you show or hide the input panel, extra keys toolbar and session tabs; move the session sidebar button to the top bar; resize bars per orientation in **Edit layout** mode |
| First start | Install tools manually | Offers a one-time **basic tools installer** (`curl`, `ca-certificates`, `git`, `nano`, `unzip`, `zip`, `file`, `python3`, `openssh-client`, `tmux`, `fzf`), with progress, Skip/Retry and a Settings entry to run it again |
| Updates | Standard app update flow | CI builds use one persistent signing key and an increasing `versionCode`; the updater checks the downloaded APK's signing certificate and offers a data backup if the signing key changed |
| Icon | Original Cortex icon | Refreshed adaptive icon that keeps the original silver “C”, prompt chevron and orange cursor |

The Ubuntu runtime, package manager, desktop, API and speed are the same as upstream Cortex Terminal.
The standard release keeps the package name `org.cortex.terminal`. A separate standalone build variant
(`org.cortex.terminal.fork`, labelled **Cortex Fork**) can also be installed alongside the regular app.

## What is Cortex Terminal?

Cortex Terminal is a terminal app for Android. It puts **Ubuntu 26.04** on your phone, so you can use
the same commands and programs as on a Linux computer.

- You install programs with `apt`, just like on Ubuntu.
- Programs run at the full speed of your phone.
- You do **not** need root. You do **not** need a computer.

## How is it different from other Linux apps?

Most apps that put Linux on a phone use a tool called **PRoot**. PRoot stands between every
program and Android and checks each thing the program does. That works, but it makes programs
slow.

**Cortex does not use PRoot.** It also does not use a virtual machine or an emulator. Ubuntu's
programs run directly on your phone's processor, like Android's own apps. A small library inside
Cortex only fixes the few things that are different on Android, such as where files are kept.
That is why programs start fast and run at almost the full speed of your phone.

So Cortex is not a plain Ubuntu terminal: it is real Ubuntu 26.04, made to run on Android
**without root, without PRoot and without a virtual machine**.

## Install

1. Download **`Cortex-arm64-v8a-signed.apk`** from the
   [latest Cortex Terminal Thai release](https://github.com/siwakorn-local/cortex/releases/latest).
   (Very old 32-bit phones: take `Cortex-armeabi-v7a-signed.apk` instead.)
2. If you already have the regular Cortex Terminal installed, back up your data and uninstall it
   once. Both apps use `org.cortex.terminal`, but this fork is signed with a different key, so the
   first switch cannot install in place. After that, later Cortex Terminal Thai releases update
   over the previous one.
3. Open the file on your phone and allow the install.
4. Open Cortex. The first start takes a minute while Ubuntu is set up.

You need **Android 7.0 or newer**.

## First steps

Type a command and press Enter. Some to try:

```bash
sudo apt update                 # get the list of programs
sudo apt install python3 git    # install programs
python3                         # start Python
cd /sdcard/Download             # your phone's Download folder
```

Want a desktop with windows and a web browser? Open the menu and tap **Desktop**.

## What can I do with it?

- Write code: Python, Node.js, C, C++, Rust, Go, Java
- Use `git` and work on your projects
- Run small servers and bots (nginx, Redis, a Telegram bot)
- Connect from your computer with SSH (`cortex-sshd`)
- Use your phone from scripts: notifications, clipboard, battery, vibration (`cortex-api`)

## Good to know

- **Is it safe?** Yes. Cortex is a normal app. It cannot change Android or other apps.
  Uninstalling it removes everything it installed.
- **Your phone's files** are in `/sdcard`, after you allow storage access.
  Be careful: commands can delete files there.
- **What does not work:** Docker, `systemd`, and anything that needs real root access to the
  phone's system.
- **`pip install` refuses?** That is Ubuntu's rule. Use `sudo apt install python3-NAME`
  or `python3 -m venv`.

## Help

- Found a problem? Go to **Settings > Send a bug report** in the app, then open an
  [issue](https://github.com/siwakorn-local/cortex/issues) and attach the file.
- Questions about this fork: open a [discussion or issue](https://github.com/siwakorn-local/cortex/issues).
- Upstream project and general Cortex questions: [ssfuisu/cortex](https://github.com/ssfuisu/cortex)
  and [Telegram](https://t.me/ratzgn).
- How it works inside, in detail: [technical README](docs/TECHNICAL.md)
- Cortex's runtime in your own app, with your own root file system: [docs/embedding.md](docs/embedding.md)
- What changed in each version: [CHANGELOG](CHANGELOG.md)

---

<p align="center">
  Apache License 2.0
</p>
