package org.futo.inputmethod.engine.general

import org.futo.inputmethod.engine.IMEInterface
import org.futo.inputmethod.event.Event

/** Something that writes text while the normal keyboard stays in use, such as live dictation. */
interface LiveInput {
    /** Called before a key press is handled. Returns true if it must not be handled now. */
    fun beforeEvent(event: Event): Boolean

    /** Called before a swipe, or before a gesture moves the cursor or deletes. */
    fun beforeGesture()

    fun onSelectionChanged(selStart: Int, selEnd: Int)

    /** The app started input again while the keyboard stayed open. */
    fun onInputRestarted()

    fun onInputFinished()
}

/**
 * Tells [input] about everything the user does on the keyboard, then passes it on. [input] can end
 * its input transaction when it is told, so [current] is asked again after that.
 */
class LiveInputIME(
    ime: IMEInterface,
    private val input: LiveInput,
    private val typing: () -> IMEInterface,
    private val current: () -> IMEInterface
) : IMEInterface by ime {
    override fun onEvent(event: Event) {
        if (!input.beforeEvent(event)) current().onEvent(event)
    }

    override fun onStartBatchInput() {
        input.beforeGesture()
        current().onStartBatchInput()
    }

    override fun onMovePointer(steps: Int, stepOverWords: Boolean, select: Boolean?) {
        input.beforeGesture()
        current().onMovePointer(steps, stepOverWords, select)
    }

    override fun onMoveDeletePointer(steps: Int) {
        input.beforeGesture()
        current().onMoveDeletePointer(steps)
    }

    override fun isGestureHandlingAvailable(): Boolean = typing().isGestureHandlingAvailable()
}
