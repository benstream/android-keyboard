package org.futo.inputmethod.latin.uix

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment.Companion.Center
import androidx.compose.ui.Alignment.Companion.CenterVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.actions.LiveVoiceStatus
import org.futo.inputmethod.latin.uix.theme.Typography

/** Takes the place of the suggestions while live voice input is on. */
@Composable
fun RowScope.ListeningSign(status: LiveVoiceStatus, onStop: () -> Unit) {
    val scheme = LocalKeyboardScheme.current

    Spacer(Modifier.width(8.dp))

    if (status == LiveVoiceStatus.Finishing) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp).align(CenterVertically),
            color = scheme.onSurface,
            strokeWidth = 2.dp
        )
    } else {
        Icon(
            painter = painterResource(R.drawable.mic_fill),
            contentDescription = null,
            tint = scheme.onSurface,
            modifier = Modifier.size(16.dp).align(CenterVertically)
        )
    }

    Spacer(Modifier.width(8.dp))

    Text(
        text = stringResource(when (status) {
            LiveVoiceStatus.Listening -> R.string.live_voice_listening
            LiveVoiceStatus.MicrophoneBlocked -> R.string.live_voice_microphone_blocked
            LiveVoiceStatus.Finishing -> R.string.live_voice_finishing
        }),
        style = Typography.Body.Medium,
        color = scheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1.0f).align(CenterVertically).testTag("ListeningSign")
    )

    if (status != LiveVoiceStatus.Finishing) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .clickable(role = Role.Button, onClick = onStop)
                .testTag("StopListening")
                .padding(horizontal = 8.dp),
            contentAlignment = Center
        ) {
            Text(
                text = stringResource(R.string.live_voice_stop),
                style = Typography.Body.Medium,
                color = scheme.onKeyboardContainer,
                maxLines = 1,
                modifier = Modifier
                    .background(scheme.keyboardContainer, RoundedCornerShape(100))
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
    }
}
