package dev.hydrogen.tieba

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.hydrogen.tieba.ui.HydrogenApp
import dev.hydrogen.tieba.ui.TiebaViewModel

class MainActivity : ComponentActivity() {
    private val model by viewModels<TiebaViewModel>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openIncomingLink(intent)
        setContent { HydrogenApp(model) }
        model.updates.onLaunch()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openIncomingLink(intent)
    }
    private fun openIncomingLink(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> if (intent.type == "text/plain") {
                intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
            } else null
            else -> null
        }
        if (intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_SEND) model.openSharedLink(text?.toString().orEmpty())
    }
    override fun onResume() {
        super.onResume()
        model.refreshAccount()
    }

}
