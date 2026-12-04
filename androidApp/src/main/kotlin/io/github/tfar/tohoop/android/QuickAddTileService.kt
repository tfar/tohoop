package io.github.tfar.tohoop.android

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.TileService

/**
 * The Quick Settings tile "Quick add" (ADR-0049). On a locked phone it asks to unlock first:
 * quick add shows the household's list names, which stay private on the lock screen.
 */
class QuickAddTileService : TileService() {
    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::open) else open()
    }

    private fun open() {
        val intent =
            Intent(this, ShareActivity::class.java)
                .setAction(ShareActivity.ACTION_QUICK_ADD)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
    }
}
