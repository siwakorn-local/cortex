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

## 3. Known limitations / not implemented
- **Native graphics protocols**: Sixel, Kitty graphics and iTerm2 inline images are not supported
  by the Canvas cell renderer. Truecolor, block/half-block/sextant characters and `chafa` ANSI
  output work, and `chafa` is installed as the compatible fallback. Do not claim native image
  protocol support.
- **Custom accent/palette editor**: themes are selectable and Chrome follows them, but there is
  no separate color-picker UI overriding individual ANSI/accent entries yet.
- **Developer-tool GUIs**: split terminals, first-class Git status/diff/commit UI, file explorer,
  code editor, system monitor, log viewer and saved SSH/SFTP profile UI are not implemented.
  Existing CLI tools, SSH server/session support, desktop, API server and documents provider
  remain the supported path. No secret storage was added.
- **Local build tooling**: the Android/proot workspace has no JDK, Gradle or Android SDK. Shell
  and Python checks run here; Kotlin compilation/unit tests/APK builds require GitHub CI or a
  workstation with Android tooling. The fork release workflow (`fork-release.yml`) remains the
  packaging/signing validator.
