package com.example.deepseekclient.ui

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect as AndroidRect
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import kotlin.math.roundToInt

/**
 * Custom TextToolbar for chat messages that adds a native "Quote" ("Цитировать") action
 * directly inside the Android floating text selection menu, matching ChatGPT/Claude UX.
 */
class QuoteTextToolbar(
    private val view: View,
    private val isEnglishProvider: () -> Boolean,
    private val onQuoteSelected: (String) -> Unit
) : TextToolbar {
    private var actionMode: ActionMode? = null
    override var status: TextToolbarStatus = TextToolbarStatus.Hidden
        private set

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        val currentMode = actionMode
        if (currentMode != null) {
            currentMode.finish()
            actionMode = null
        }

        val callback = object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                val en = isEnglishProvider()
                if (onCopyRequested != null) {
                    menu.add(0, ID_QUOTE, 0, if (en) "Quote" else "Цитировать")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                    menu.add(0, ID_COPY, 1, if (en) "Copy" else "Копировать")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                if (onPasteRequested != null) {
                    menu.add(0, ID_PASTE, 2, if (en) "Paste" else "Вставить")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                if (onCutRequested != null) {
                    menu.add(0, ID_CUT, 3, if (en) "Cut" else "Вырезать")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                if (onSelectAllRequested != null) {
                    menu.add(0, ID_SELECT_ALL, 4, if (en) "Select all" else "Выбрать всё")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                return menu.size() > 0
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                when (item.itemId) {
                    ID_QUOTE -> {
                        val copyAction = onCopyRequested
                        if (copyAction != null) {
                            val clipboard = view.context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val previousClip = runCatching { clipboard?.primaryClip }.getOrNull()
                            copyAction.invoke()
                            val selected = runCatching {
                                clipboard?.primaryClip?.getItemAt(0)?.coerceToText(view.context)?.toString()
                            }.getOrNull().orEmpty().trim()
                            if (previousClip != null) {
                                runCatching { clipboard?.setPrimaryClip(previousClip) }
                            }
                            if (selected.isNotEmpty()) {
                                onQuoteSelected(selected)
                            }
                        }
                        mode.finish()
                        return true
                    }
                    ID_COPY -> {
                        onCopyRequested?.invoke()
                        mode.finish()
                        return true
                    }
                    ID_PASTE -> {
                        onPasteRequested?.invoke()
                        mode.finish()
                        return true
                    }
                    ID_CUT -> {
                        onCutRequested?.invoke()
                        mode.finish()
                        return true
                    }
                    ID_SELECT_ALL -> {
                        onSelectAllRequested?.invoke()
                        return true
                    }
                    else -> return false
                }
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                if (actionMode === mode) {
                    actionMode = null
                    status = TextToolbarStatus.Hidden
                }
            }

            override fun onGetContentRect(mode: ActionMode, view: View, outRect: AndroidRect) {
                outRect.set(
                    rect.left.roundToInt(),
                    rect.top.roundToInt(),
                    rect.right.roundToInt(),
                    rect.bottom.roundToInt()
                )
            }
        }

        status = TextToolbarStatus.Shown
        actionMode = view.startActionMode(callback, ActionMode.TYPE_FLOATING)
    }

    override fun hide() {
        status = TextToolbarStatus.Hidden
        actionMode?.finish()
        actionMode = null
    }

    private companion object {
        const val ID_QUOTE = 1
        const val ID_COPY = 2
        const val ID_PASTE = 3
        const val ID_CUT = 4
        const val ID_SELECT_ALL = 5
    }
}
