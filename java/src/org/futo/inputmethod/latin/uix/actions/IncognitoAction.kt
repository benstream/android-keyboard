package org.futo.inputmethod.latin.uix.actions

import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.Action
import org.futo.inputmethod.latin.uix.IncognitoMode

val IncognitoAction = Action(
    icon = R.drawable.incognito,
    name = R.string.action_incognito_title,
    simplePressImpl = { manager, _ ->
        val context = manager.getContext()
        val enabled = !IncognitoMode.isEnabled(context)
        IncognitoMode.setEnabled(context, enabled)
        manager.announce(
            context.getString(
                if (enabled) R.string.incognito_enabled_announcement
                else R.string.incognito_disabled_announcement
            )
        )
    },
    windowImpl = null,
)
