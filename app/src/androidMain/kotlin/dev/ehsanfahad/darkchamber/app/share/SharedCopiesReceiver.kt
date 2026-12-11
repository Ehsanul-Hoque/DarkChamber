package dev.ehsanfahad.darkchamber.app.share

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.koin.core.context.GlobalContext

/**
 * Where the deletion's wake ([AndroidDeletionWake]) and the notification's Delete now ([AndroidSharedCopiesNotice])
 * arrive — declared in the manifest, not exported, so only the app's own alarm and notification reach it, and so it
 * starts the process if Android had ended it. The wake reads the shared copies again: what is past its deadline is
 * deleted, and the keeper sets the next wake for what is left. Delete now deletes them all, locked or not — it needs no
 * key. Runs on the main thread, where the keeper lives.
 */
class SharedCopiesReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val keeper = GlobalContext.getOrNull()?.getOrNull<SharedCopiesKeeper>() ?: return
        if (deletesNow(intent.action)) keeper.deleteNow() else keeper.refresh()
    }
}
