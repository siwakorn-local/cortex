# Cortex TH Terminal — Feature Inventory, Delivered Upgrades & Remaining Plan

Engineering record for the Core Upgrade & Feature Expansion task (2026-12-26). It describes what
the fork already had, what was changed in this pass, and what remains intentionally unimplemented
so future work builds on the architecture instead of duplicating it.

## 1. Existing architecture (preserved)

- **Terminal engine**: `TerminalEmulator` UTF-8 decoder, CSI/OSC/ESC state machine, SGR
  16/256/24-bit, bold/italic/underline/reverse, alternate screen, reflow on resize, DEC graphics,
  bracketed paste, synchronized output with timeout, focus reporting, mouse tracking
  (X10/VT200/cell/all-motion; UTF-8/urxvt/SGR), OSC 8 links, OSC 52 clipboard, cursor shapes and
  application cursor keys.
- **Buffer and shaping**: 5000-line scrollback with reflow; wide/astral cells; Thai combining mark
  cells; grapheme-aware row text/selection; search and URL highlighting; `CharWidth`,
  `ThaiClusters`, IBM Plex Sans Thai Looped fallback and JetBrains Mono Nerd Font Mono.
- **Session and interface**: multi-session manager, tabs with rename/close/new, drawer, search bar,
  external input panel, persistent interface visibility (`InterfaceSettings`), per-orientation
  bar heights and edit mode (`LayoutSettings`), configurable `~/.cortex/keys` toolbar
  (`ExtraKeysConfig`, `ExtraKeysLayout`, `ExtraKeysView`), basic tools installer, update manager,
  fork release CI.

## 2. Delivered in this pass

### Priority 1 — reported issues
- **PageUp/PageDown fixed**: toolbar `PGUP`/`PGDN` and hardware PageUp/PageDown now scroll local
  scrollback on the main screen (`TerminalView.scrollScrollbackPage`). On the main screen the key
  is always consumed, including with no history or at either end, so no stray `ESC[5~`/`ESC[6~`
  reaches the shell or triggers history navigation. Alternate-screen and mouse-tracking programs
  still receive the xterm Page keys. Holding `PGUP`/`PGDN` repeats page scrolling.
- **Complete Ctrl shortcuts**: `CTRL_A` … `CTRL_Z` are explicit `~/.cortex/keys` keys (labels
  `^A` … `^Z`), sending the real control character; documented in the generated
  `~/.cortex/keys.example` and class docs. Existing default rows are unchanged.
- **Sidebar default fixed**: `sidebar_button_in_top_bar` defaults to `true` in
  `InterfaceSettings` and `root_preferences.xml`; explicitly saved `false` choices still win.
- **Fork updates verified and pinned**: `UpdateManager.GITHUB_LATEST_RELEASE_URL` targets
  `siwakorn-local/cortex`; GitHub API headers updated; tests pin the fork URL, exclude upstream,
  and check fork APK asset selection. Startup offers the dialog once.
- **Basic tools**: `chafa` added to `install-basic-tools.sh`, summaries and installer tests.

### Priority 2 — interface polish
- **Cortex themes**: added `cortex_dark`, `cortex_sakura`, `cortex_jade`, `cortex_midnight`,
  `cortex_mono` (now 19 schemes total) to `TerminalColor`, settings arrays and theme picker.
- **Typography preferences**: font family (bundled JetBrains Mono Nerd Font vs system
  monospace), line height (100–160%) and letter spacing (0–0.08 em), sanitized by
  `TerminalAppearance` and applied live in `TerminalView`. Thai clusters still use the bundled
  Thai font for correct shaping. Font size and side margin inputs are clamped. Wide-glyph width
  caches are cleared on typography changes.
- **In-settings key editor**: Settings → *Edit key toolbar* opens a chrome-styled multiline
  editor for `~/.cortex/keys`; Save validates with `ExtraKeysLayout.parse` before atomic write,
  invalid input stays in the editor with the reported line, and *Restore default* removes the
  override so the next terminal resume reloads defaults.

### Priority 3 — tests and documentation
- Added JVM/Robolectric tests for `TerminalAppearance`, `ExtraKeysConfig`, local page scrolling,
  Ctrl shortcut parsing, toolbar wiring, fork update URL/assets, theme presence/order and the new
  sidebar default; updated existing expectations for `chafa`.
- Python translation checker covers the new strings (`translatable="false"` where not localized).

### Newer fork additions (native graphics, feedback and Linux audio)
- **Native inline graphics (experimental, software Canvas)**: `TerminalGraphics` decodes Kitty
  APC (`_G`, including chunked base64 and raw RGB/RGBA `f=24`/`f=32` plus PNG/JPEG/etc. `f=100`),
  Sixel (`SixelDecoder`, DCS `q`) and iTerm2 OSC 1337 inline files into bounded Bitmaps.
  Placements anchor to terminal rows/columns, scroll with history, clip to the grid and are
  released on clear/alt-screen/reset/session destroy; a byte/image budget evicts old images.
  Settings expose enable, protocol preference, maximum dimension and memory limit. GIFs are
  decoded as a static first frame; animation is not implemented.
- **Terminal feedback**: BEL and OSC 99/9/777 notifications use Android's notification stream
  (separate from PulseAudio), with independent enable switches, sound choice, volume, rate
  limiting and a settings test. OSC 99 answers OpenTUI's capability query and supports
  title/body chunks, Base64 payloads, silent, close and alive, allowing unmodified OpenCode to
  use terminal notifications when its `notifications` option is enabled.
- **Linux audio bridge settings**: `TerminalAudioManager` applies enable/volume/mute to the
  existing FIFO→AudioTrack bridge and PulseAudio script, creates an `audio.disabled` marker so
  the login profile does not auto-start it while disabled, starts/stops idempotently and reports
  status. `cortex-audio.sh` is the single PulseAudio server manager; the desktop script keeps its
  ownership flag so servers are not duplicated. `test` writes a short PCM tone to the FIFO.

## 3. Known limitations / not implemented
- **Native graphics protocols**: implementations exist and are covered by JVM/Robolectric and
  decoder tests plus `chafa` output inspection, but have not yet been verified on a physical
  Android device with arbitrary real-world images. Animated GIF playback, Unicode placeholders,
  Kitty file/SHM transmission, Sixel HLS edge cases and reflow of images across width changes
  are not supported. Truecolor, block/half-block/sextant characters and `chafa` ANSI remain the
  compatible fallback.
- **Custom accent/palette editor**: themes are selectable and Chrome follows them, but there is
  no separate color-picker UI overriding individual ANSI/accent entries yet.
- **Developer-tool GUIs**: split terminals, first-class Git status/diff/commit UI, file explorer,
  code editor, system monitor, log viewer and saved SSH/SFTP profile UI are not implemented.
  Existing CLI tools, SSH server/session support, desktop, API server and documents provider
  remain the supported path. No secret storage was added.
- **Physical-device verification**: audio playback through PulseAudio, notification permission
  prompts, OpenCode end-to-end notifications and native graphics rendering need verification on
  the target phone; this workspace can only run pure JVM/shell checks and GitHub CI compilation.
- **Local build tooling**: the Android/proot workspace has no JDK, Gradle or Android SDK. Shell
  and Python checks run here; Kotlin compilation/unit tests/APK builds require GitHub CI or a
  workstation with Android tooling. The fork release workflow (`fork-release.yml`) remains the
  packaging/signing validator.
