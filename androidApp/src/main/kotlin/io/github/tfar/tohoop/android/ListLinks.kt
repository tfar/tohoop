package io.github.tfar.tohoop.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.tfar.tohoop.core.model.ListId

/** A list to open from a widget or an app shortcut (ADR-0030). */
internal data class ListLink(
    val folder: String,
    val list: ListId,
    val focusAdd: Boolean,
)

/** Intents that open a list in [MainActivity]. Other apps can send them too, so [read] checks them. */
internal object ListLinks {
    private const val ACTION = "io.github.tfar.tohoop.action.OPEN_LIST"
    private const val EXTRA_FOLDER = "folder"
    private const val EXTRA_LIST = "list"
    private const val EXTRA_FOCUS_ADD = "focusAdd"
    private const val MAX_ID = 200

    fun intent(
        context: Context,
        link: ListLink,
    ): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION)
            // A distinct URI per list and mode keeps the PendingIntents of several widgets apart.
            .setData(
                Uri.parse(
                    "tohoop://list/${Uri.encode(link.folder)}/${Uri.encode(link.list.value)}?add=${link.focusAdd}",
                ),
            ).putExtra(EXTRA_FOLDER, link.folder)
            .putExtra(EXTRA_LIST, link.list.value)
            .putExtra(EXTRA_FOCUS_ADD, link.focusAdd)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /** The link in [intent], or null if it has none or its values are not plausible ids. */
    fun read(intent: Intent): ListLink? {
        val folder = intent.getStringExtra(EXTRA_FOLDER)?.takeIf(::plausible)
        val list = intent.getStringExtra(EXTRA_LIST)?.takeIf(::plausible)
        return if (intent.action == ACTION && folder != null && list != null) {
            ListLink(folder, ListId(list), intent.getBooleanExtra(EXTRA_FOCUS_ADD, false))
        } else {
            null
        }
    }

    private fun plausible(id: String) = id.isNotBlank() && id.length <= MAX_ID
}
