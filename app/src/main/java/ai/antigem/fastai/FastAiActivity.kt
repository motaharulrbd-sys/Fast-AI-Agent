package ai.antigem.fastai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ai.antigem.domain.model.AgentKind
import ai.antigem.fastai.data.devtools.AiAgents
import ai.antigem.fastai.data.local.AppSettings
import ai.antigem.ui.chat.ChatViewModelHolder

/**
 * The Fast AI hub inside the merged app: BYOK chat, characters / Live Voice,
 * Image Studio, Website/App Builder and the API Hub, exactly as in the
 * Fast AI app. Opened from the chat drawer's bottom bar; Back returns to
 * the FastCode chat.
 *
 * Terminal, Linux Server, Code Editor and AI Agents are not copied here:
 * they are FastCode's real systems (the Linux environment downloaded and
 * set up on the phone, the agents downloaded and installed inside it, the
 * Termux terminal, the Sora editor), so those entries close this hub and
 * open the matching FastCode screen instead.
 */
class FastAiActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Load persisted Fast AI preferences before the first frame so the
        // chosen theme/language/character apply immediately.
        AppSettings.init(applicationContext)
        enableEdgeToEdge()
        setContent {
            FastAiApp(onOpenFastCode = ::openFastCode)
        }
    }

    private fun openFastCode(route: String) {
        val viewModel = ChatViewModelHolder.peek()
        when (route) {
            "terminal", "linux_server" -> viewModel?.requestViewMode("TERMINAL")
            "code_editor" -> viewModel?.requestViewMode("IDE")
            // The agent whose original logo was tapped: preselect it for the
            // new FastCode chat, where the same logo row sits on screen.
            "ai_agents" -> {
                val agent = when (AiAgents.selectedName(this)) {
                    "Antigravity" -> AgentKind.AGY
                    "OpenCode" -> AgentKind.OPENCODE
                    "Codex" -> AgentKind.CODEX
                    "DeepSeek" -> AgentKind.DSH
                    else -> AgentKind.CLAUDE
                }
                viewModel?.setNewChatAgent(agent)
                viewModel?.requestViewMode("CHAT")
            }
        }
        finish()
    }
}
