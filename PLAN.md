# FastCode — project plan

Owner-approved 2026-12-14. FastCode = updated, rebranded fork of AntiGem 2.0.8
(GPLv3, source stays public, attribution in NOTICE.md). User rule: **keep EVERY
AntiGem feature, not one missing** — rebrand/build changes must not drop any.

## Source facts (verified 2026-12-14)
- Kotlin/Jetpack Compose + Go bridge (`agy_ide_bridge`), Gradle wrapper, Java 21 CI.
- namespace `ai.antigem` (code package, unchanged), applicationId was `ai.antigem`
  → now **`ai.fastcod`**, debug `ai.fastdev`. CRITICAL: applicationId must stay
  exactly 10 chars — Termux packages are rewritten byte-for-byte from `com.termux`
  (TermuxRelocation). Do not use a longer package name.
- minSdk 24, targetSdk 28, compileSdk 37. arm64 main (+armeabi-v7a), x86_64 variant, chroot variant.
- Submodules (empty in ZIP, fetched in CI): `termux-am` (termux/TermuxAm),
  `termux-terminal-emulator` (termux/termux-app).
- Existing updater: `AppUpdateManager` reads `version.json`
  (`min_supported_version_code`, `is_critical`) — already supports forced updates;
  URL repointed to `cryptomastermotaharulbd-del/FastCode` (standalone branch).
- Release signing: `app/release.jks` from GitHub secret `RELEASE_KEYSTORE_BASE64`
  (own FastCode keystore still to create; debug builds need none).
- Rootfs/bootstrap, mini-app catalog, pet store, plugins, REA/android-dev setup
  scripts still download from upstream AntiGem repos — works today; mirror later.

## Feature inventory — ALL must stay (checklist)
Agents & models:
- [ ] Antigravity (Google `agy` CLI, Google plan, quota, cloud agents)
- [ ] Claude Code (Claude plan/Console, or OpenRouter/Kimi/DeepSeek/GLM own key)
- [ ] OpenCode — **200+ providers**, own API keys (many keys), any OpenAI-compatible
      endpoint, Ollama/LM Studio local models, free models with no account
- [ ] Codex (ChatGPT account, plan mode, /review, queued messages)
- [ ] DeepSeek Harness (24 built-in providers or own OpenAI/Anthropic/Gemini endpoint)
- [ ] Bring-your-own-models / custom providers & endpoints, model picker + usage/quota
- [ ] On-device offline models (phone GPU)
Chat & voice:
- [ ] Streaming chat, tool cards + diffs, approvals, plan mode, subagents, images,
      costs/token stats, slash commands (+ custom slash commands)
- [ ] Jarvis voice assistant (whole app by voice, screen off, 10 settings pages)
- [ ] Voice call, dictation, chat audio
- [ ] Teams (AI members, roles, memory, group chats), global context, agent memory
Build on phone:
- [ ] Linux terminal (Termux packages, pkg, Python/Node/Git/Go, no root/proot)
- [ ] Code editor + Git (diffs, commit/pull/push, GitHub sign-in, repo clone)
- [ ] Built-in browser (live preview, agent control, Playwright/Puppeteer, DevTools,
      extensions, tabs/history)
- [ ] Build Android apps on phone (Kotlin/Compose, Flutter, React Native, adev)
- [ ] Ubuntu chroot (rooted), Linux desktop X11 (XFCE/LXQt, Termux:X11)
- [ ] Checkpoints (project snapshot before every message, undo agent changes)
Tools:
- [ ] Built-in MCP servers + presets + custom MCP, Cascade catalog
- [ ] Plugins (ZIP/GitHub, details/permissions page) + skills + Plugin SDK
- [ ] Mini apps (store + agent-built, installer)
- [ ] Reverse engineering REA (APK/Flutter/RN/native)
- [ ] Android automation (Accessibility: tap/type/read, virtual screen beta, ADB Connect)
- [ ] Network Interceptor (see/edit/replay app traffic, VPN-based, netcap engine)
Phone & personal:
- [ ] Themes (light/dark/custom, wallpapers), appearance settings
- [ ] Pets (floating pet, Pet Store), floating chat/bubble, home-screen widgets/shortcuts
- [ ] Private Space / GemVault (passwords, API keys, 2FA, encrypted, biometric)
- [ ] Multi-language UI + agent translation, notes/to-dos, file manager
- [ ] Backups/restore (environment, projects, chats), data-loss protection
- [ ] Diagnostics (live log, runtime info, network inspector, developer options)
Remote:
- [ ] Connect to PC (VS Code extension / browser, same chats)
- [ ] Server mode (own VPS/SSH tunnel), cloud agents
- [ ] In-app updater (version.json, beta channel, critical/min-version forcing)

## Phases
1. **Rebrand + build** (started 2026-12-14): name FastCode, green </> icon,
   package ai.fastcod, version 1.0.0/code 1, NOTICE attribution, CI debug build
   workflow `.github/workflows/fastcode-build.yml`. Fork upstream to user's GitHub
   (public, GPL), push rebrand, run cloud build, test APK on his phone.
   Then own release keystore → secret → signed release APK.
2. **Firebase + force update**: NEW Firebase project (separate from Fast AI's
   fast-ai-43cdf). App: email/Google login, Firestore `config/app`
   {minVersionCode, latestVersion, downloadUrl, message, forceUpdate} checked on
   launch with internet → full-screen "আপডেট করুন" block when below min (admin
   controlled), plus announcements/feature flags. Existing version.json updater
   stays as fallback. No fake config — real google-services.json from his project.
3. **Android admin app** (separate small app, his phone): login (admin email only),
   users list, force-update control (min version + download link + message),
   announcements/notifications, feature flags. Same Firebase project.
4. **Release/distribution**: signed APK on GitHub Releases + listing on
   apk-fast-pro.netlify.app (free app, download-countdown ads per site policy),
   promo video/caption, update channel = his repo version.json + Firebase control.

## User phone steps needed (one at a time)
- Approve GitHub fork creation (approval card) / later rename repo to FastCode
  in GitHub Settings if fork keeps name `antigem`.
- Create new Firebase project + Android app `ai.fastcod`, send google-services.json.
- Test debug APK on phone; approve release keystore secret step.

## Status 2026-12-14 (logo + bootstrap correction)
- Approved logo (green </> + lightning, dark bg) applied: all mipmap densities
  (48/72/96/144/192) square + round, adaptive foreground
  `drawable-nodpi/ic_launcher_foreground.png` (432px, safe-zone scaled) +
  near-black adaptive background; docs copy `docs/readme/fastcode-logo.png`.
  Visually verified.
- GitHub repo `cryptomastermotaharulbd-del/FastCode` (and antigem fork) NOT
  found yet — user Fork step still needed before push/cloud build. Source +
  `.github/workflows/fastcode-build.yml` push-ready locally.
- **Linux environment bootstrap MUST stay** (user insisted 2026-12-14; earlier
  "won't be included" was wrong). Flow preserved exactly:
  `ui/onboarding/LinuxSetup.kt` + `data/local/LocalEnvironmentManager.kt`.
  Full rootfs arm64 `bootrapz_2026-11-19.zip` 400,054,861 bytes (~381 MiB),
  sha256-pinned, currently downloads from upstream
  `github.com/antigem/antigem/releases/download/rootfs-v2/...` with Hugging
  Face mirror `santoshkurmi/rootfs-v2`; Termux base bootstrap fallback from
  termux/termux-packages. Plan: mirror same asset (same name+sha256) to his
  FastCode repo Release tag `rootfs-v2`, then repoint HARDCODED_ROOTFS_URL /
  GITHUB_ROOTFS_PAGE to his repo — only after mirror verified, so setup never
  breaks. Keep HF mirror as fallback.
- **Onboarding quiz REMOVED** (user decision 2026-12-14: "এই প্রশ্নগুলো যেন না থাকে" — many users don't understand English and would be blocked entering). The 7-question "Stay Safe" security review is gone: setup is now 4 steps (Permissions → Linux → Agents → Make it yours → Done), the start-up security dialog for existing users is removed, `SecurityReviewDialog.kt` deleted. The quiz set no settings (only a completed flag, still marked done in `finish()`), so checkpoints/approvals and every other feature keep their existing safe defaults — only the questions are gone. A setup left on the old SAFETY step resumes on Done. Which features to drop later is the user's decision, only after the app is built.
- GitHub check 2026-12-14: no `FastCode` repo and no antigem fork under `cryptomastermotaharulbd-del` yet — user Fork step still needed before push/cloud build/APK.

## Status 2026-12-14 (phases 2+3 implemented, final ZIP)
- User decision: build himself with a SEPARATE GitHub account; nothing pushed/
  built/forked on his current account (quota). Deliverable = one source ZIP.
- Remote control implemented WITHOUT Firebase SDK/google-services.json:
  `data/remote/FastCodeRemoteConfig.kt` reads Firestore `config/app` via REST
  using project id + Web API key from `assets/fastcode-remote.json` (empty =
  OFF, app unchanged). `ui/remote/FastCodeRemoteGate.kt` overlays MainActivity:
  Bengali force-update block below minVersionCode, maintenance screen (fresh
  fetch only), announcement banner. version.json updater stays fallback.
  No mandatory user login (existing no-login flow untouched).
- Web admin panel: `admin-panel/index.html` (single file, Firebase Auth,
  admin-email only, edits all config/app fields incl. feature flags).
- Android admin app: `admin-app/` complete small Gradle project (REST login +
  same controls, no Firebase SDK); constants at top of its MainActivity.
- Build workflow hardened for ZIP upload on a fresh account: triggers on
  main+standalone, clones Termux submodules directly if gitlinks missing.
- SETUP-BN.md: Bengali guide (separate-account build, Firebase creation,
  Firestore rules, panel/app config). Not compile-verified locally (no
  Gradle/JDK here); JS/JSON/YAML syntax checked.
