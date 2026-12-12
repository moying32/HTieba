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
        if (savedInstanceState == null) openIncomingLink(intent)
        else model.restoreTaskOnce(savedInstanceState.getString("reading-task"))
        model.activityAttached = true
        setContent { HydrogenApp(model) }
        model.updates.onLaunch()
    }
    // Capture while the reader still has its foreground viewport, before system inset changes.
    private var pausedTask: String? = null
    override fun onPause() {
        pausedTask = model.taskCheckpoint().encode()
        super.onPause()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("reading-task", pausedTask ?: model.taskCheckpoint().encode())
        super.onSaveInstanceState(outState)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openIncomingLink(intent)
    }
    private fun openIncomingLink(intent: Intent) {
        if (intent.action == dev.hydrogen.tieba.data.ForumSignTileService.Action) {
            model.openSignTile()
            return
        }
        model.reminders.destination(intent)?.let { destination ->
            model.requestNotice(destination)
            return
        }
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
        pausedTask = null
        model.refreshAccount()
    }

}
