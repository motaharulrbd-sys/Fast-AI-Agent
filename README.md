<div align="center">

<img src="docs/readme/fastcode-logo.svg" alt="FastCode app icon" width="112">

# Fast AI

**FastCode and Fast AI in one Android app: coding agents in a real Linux environment on the phone, plus BYOK chat, Live Voice characters, Image Studio and Website/App Builder.**

Built on FastCode (itself based on AntiGem, GPLv3 — see NOTICE.md). The FastCode systems are kept exactly as they were; the Fast AI hub lives in `app/src/main/java/ai/antigem/fastai` and opens from the chat drawer's bottom bar.

[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Go](https://img.shields.io/badge/Bridge-Go-00ADD8?style=flat-square&logo=go&logoColor=white)](https://go.dev)
[![License](https://img.shields.io/badge/License-GPLv3-blue?style=flat-square)](LICENSE)

[Changelog](CHANGELOG.md) · [Plugin SDK](extension_docs/README.md) · [Setup guide (বাংলা)](SETUP-BN.md)

</div>

---

## What you get

### Five coding agents

Each one is the real CLI of its maker, running in the app's Linux environment. Replies, approvals, questions, subagents and diffs show up as a proper chat, not terminal text. Turn on any of them in **Settings → Agents**.

| Agent | In short |
| :--- | :--- |
| **Antigravity** | Google's `agy` CLI on your Google plan. |
| **Claude Code** | Anthropic's `claude` CLI: your Claude plan or Console account, or other providers with your own key. |
| **OpenCode** | The open-source agent: 200+ providers and models with your own API keys, plus free models with no account. |
| **Codex** | OpenAI's `codex` CLI with your ChatGPT account. |
| **DeepSeek Harness** | DeepSeek's `dsh`: built-in providers or your own endpoint. |

Bring your own models and API keys — many keys, 200+ models — and chat with on-device models offline.

### Chat and voice

- Streaming chat with tool cards, diffs, approvals, plan mode, subagents and slash commands.
- Voice assistant to use the whole app by voice.
- Teams, global context and agent memory shared by every agent.

### Build on the phone

- **Linux terminal** — a real Linux environment you download and set up in the app (about 381 MB), with Termux packages, Python, Node, Git and Go. No root needed.
- **Code editor and Git** — touch-friendly editor, diffs, commit, pull and push.
- **Browser** — preview your site and let the agent drive it.
- Build Android apps, run checkpoints to undo agent changes, and more.

### Tools for your agents

- Built-in MCP servers, plugins and skills.
- Mini apps that run like real Android apps.
- Android automation, network interceptor and reverse-engineering tools.

### Your phone, your way

- Light, dark and custom themes, pets, floating chat and home-screen widgets.
- Private Space for passwords, API keys and 2FA codes, encrypted and out of reach of the agents.
- Notes, files, backups and data protection.

---

## Download

Get the latest APK from this repository's **Releases** page. FastCode installs next to the Termux app and runs at full speed without proot.

---

## Building from source

**Requirements:** JDK 21, the Android SDK (API 37), Android NDK 27.1.12297006 and Go for the bridge.

```bash
git clone https://github.com/motaharulrbd-sys/Fast-Code.git
cd Fast-Code
./scripts/build_all_apks.sh
```

The debug APK is copied to `output/`.

---

## Privacy

FastCode has no analytics or tracking and sends nothing about you or how you use it. Your API keys stay on your phone.

## Disclaimer

FastCode is an independent project. It is not affiliated with, endorsed by or sponsored by Google, Anthropic, OpenAI, OpenCode, DeepSeek or any other AI provider. Product names are trademarks of their owners and are used only to say which tools the app works with. You install each tool from its official source and sign in with that tool's own login.

FastCode is free software, provided as is, without warranty, as described in the [license](LICENSE).

## License and credit

FastCode is a modified version of [AntiGem](https://github.com/antigem/antigem) (based on AntiGem 2.0.8), rebranded with its own name and logo. See [NOTICE.md](NOTICE.md) for attribution.

Licensed under the [GNU General Public License v3.0](LICENSE) or any later version — the complete source code is in this repository, and anyone may copy, modify and redistribute it under the same license.
