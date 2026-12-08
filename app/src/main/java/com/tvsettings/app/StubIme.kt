package com.tvsettings.app

import android.inputmethodservice.InputMethodService
import android.view.View

/**
 * An input method that does nothing: it shows no keyboard. Selecting it is the way to bring up the on-screen keyboard
 * without a physical keyboard (for example under scrcpy).
 */
class StubIme : InputMethodService() {
    override fun onCreateInputView(): View? = null
}
