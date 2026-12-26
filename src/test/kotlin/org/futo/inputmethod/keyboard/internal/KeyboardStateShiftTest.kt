package org.futo.inputmethod.keyboard.internal

import org.futo.inputmethod.event.Event
import org.futo.inputmethod.keyboard.internal.KeyboardLayoutPage.Base
import org.futo.inputmethod.keyboard.internal.KeyboardLayoutPage.ManuallyShifted
import org.futo.inputmethod.keyboard.internal.KeyboardLayoutPage.ShiftLocked
import org.futo.inputmethod.keyboard.internal.KeyboardLayoutPage.Shifted
import org.futo.inputmethod.latin.common.Constants
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardStateShiftTest {
    private var autoCaps = Constants.TextUtils.CAP_MODE_OFF
    private var layout = KeyboardLayoutElement(KeyboardLayoutKind.Alphabet0, Base)
    private val state: KeyboardState

    init {
        val actions = object : SwitchActions {
            override fun setKeyboard(element: KeyboardLayoutElement) {
                layout = element
            }

            override fun requestUpdatingShiftState(autoCapsFlags: Int) {
                state.onUpdateShiftState(autoCapsFlags)
            }
        }
        state = KeyboardState(actions)
    }

    private val page get() = layout.page

    private fun press(code: Int) = state.onPressKey(code, true, autoCaps)

    private fun send(code: Int) {
        val event = if (code > 0) {
            Event.createSoftwareKeypressEvent(code, Constants.NOT_A_CODE, 0, 0, false)
        } else {
            Event.createSoftwareKeypressEvent(Constants.NOT_A_CODE, code, 0, 0, false)
        }
        state.onEvent(event, autoCaps)
        state.onUpdateShiftState(autoCaps)
    }

    private fun release(code: Int) = state.onReleaseKey(code, false, autoCaps)

    private fun tap(code: Int) {
        press(code)
        send(code)
        release(code)
    }

    private fun tapShift(): KeyboardLayoutPage {
        tap(Constants.CODE_SHIFT)
        return page
    }

    private fun longPressShift() {
        press(Constants.CODE_SHIFT)
        tap(Constants.CODE_CAPSLOCK)
    }

    private fun startOfSentence() {
        autoCaps = 1
        state.onUpdateShiftState(autoCaps)
        assertEquals(Shifted, page)
    }

    private fun type(letter: Char) {
        press(letter.code)
        autoCaps = Constants.TextUtils.CAP_MODE_OFF
        send(letter.code)
        release(letter.code)
    }

    @Test
    fun tapsStepThroughShiftCapsLockAndOff() {
        repeat(2) {
            assertEquals(ManuallyShifted, tapShift())
            assertEquals(ShiftLocked, tapShift())
            assertEquals(Base, tapShift())
        }
    }

    @Test
    fun tapsFromAnAutomaticCapitalGoCapsLockOffShift() {
        startOfSentence()
        assertEquals(ShiftLocked, tapShift())
        assertEquals(Base, tapShift())
        assertEquals(ManuallyShifted, tapShift())
        assertEquals(ShiftLocked, tapShift())
        assertEquals(Base, tapShift())
    }

    @Test
    fun doubleTapOnAnAutomaticCapitalEndsOff() {
        startOfSentence()
        tapShift()
        tapShift()
        assertEquals(Base, page)
    }

    @Test
    fun typingAfterOneTapUsesUpShift() {
        tapShift()
        type('a')
        assertEquals(Base, page)
        assertEquals(ManuallyShifted, tapShift())
    }

    @Test
    fun typingUsesUpAnAutomaticCapital() {
        startOfSentence()
        type('a')
        assertEquals(Base, page)
        assertEquals(ManuallyShifted, tapShift())
    }

    @Test
    fun typingBetweenTapsAfterAnAutomaticCapitalStartsAgainAtShift() {
        startOfSentence()
        tapShift()
        tapShift()
        type('a')
        assertEquals(ManuallyShifted, tapShift())
    }

    @Test
    fun capsLockStaysOnWhileTypingUntilShiftIsTapped() {
        tapShift()
        tapShift()
        type('a')
        type(' ')
        assertEquals(ShiftLocked, page)
        assertEquals(Base, tapShift())
    }

    @Test
    fun capsLockFromAnAutomaticCapitalStaysOnWhileTyping() {
        startOfSentence()
        tapShift()
        type('a')
        type(' ')
        assertEquals(ShiftLocked, page)
        assertEquals(Base, tapShift())
    }

    @Test
    fun holdingShiftWhileTypingDoesNotLock() {
        press(Constants.CODE_SHIFT)
        type('a')
        assertEquals(ManuallyShifted, page)
        type('b')
        assertEquals(ManuallyShifted, page)
        release(Constants.CODE_SHIFT)
        assertEquals(Base, page)
        assertEquals(ManuallyShifted, tapShift())
    }

    @Test
    fun holdingShiftThatIsAlreadyOnEndsOff() {
        tapShift()
        press(Constants.CODE_SHIFT)
        type('a')
        type('b')
        release(Constants.CODE_SHIFT)
        assertEquals(Base, page)
        assertEquals(ManuallyShifted, tapShift())
    }

    @Test
    fun holdingShiftOnAnAutomaticCapitalEndsOff() {
        startOfSentence()
        press(Constants.CODE_SHIFT)
        type('a')
        assertEquals(ShiftLocked, page)
        type('b')
        release(Constants.CODE_SHIFT)
        assertEquals(Base, page)
        assertEquals(ManuallyShifted, tapShift())
    }

    @Test
    fun longPressLocksFromEveryState() {
        startOfSentence()
        longPressShift()
        assertEquals(ShiftLocked, page)
        longPressShift()
        assertEquals(ShiftLocked, page)
        tapShift()
        longPressShift()
        assertEquals(ShiftLocked, page)
        tapShift()
        tapShift()
        assertEquals(ManuallyShifted, page)
        longPressShift()
        assertEquals(ShiftLocked, page)
        assertEquals(Base, tapShift())
    }

    @Test
    fun capsLockSurvivesAVisitToSymbols() {
        tapShift()
        tapShift()
        tap(Constants.CODE_SWITCH_ALPHA_SYMBOL)
        assertEquals(KeyboardLayoutKind.Symbols, layout.kind)
        tap(Constants.CODE_SWITCH_ALPHA_SYMBOL)
        assertEquals(KeyboardLayoutKind.Alphabet0, layout.kind)
        assertEquals(ShiftLocked, page)
    }

    @Test
    fun shiftOnSymbolsOnlySwitchesBetweenItsTwoPages() {
        tap(Constants.CODE_SWITCH_ALPHA_SYMBOL)
        repeat(3) {
            assertEquals(ManuallyShifted, tapShift())
            assertEquals(Base, tapShift())
        }
        assertEquals(KeyboardLayoutKind.Symbols, layout.kind)
    }
}
