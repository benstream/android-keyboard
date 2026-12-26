package org.futo.inputmethod.latin.uix.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.futo.inputmethod.latin.R

@Composable
fun BenboardLogoLine(
    modifier: Modifier = Modifier,
    height: Dp = 36.dp
) {
    val scale = height.value / 36f
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(4.053.dp * scale))
        Image(
            painter = painterResource(R.drawable.futo_o),
            contentDescription = null,
            modifier = Modifier.size(36.dp * scale)
        )
        Spacer(Modifier.width(5.307.dp * scale))
        Icon(
            painter = painterResource(R.drawable.futo_logo),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .width(162.105.dp * scale)
                .height(33.69.dp * scale)
                .offset(y = (-1.031.dp * scale))
        )
    }
}

@Composable
fun BenboardLogoStacked(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier) {
        val scale = minOf(maxWidth.value / 300f, maxHeight.value / 310f)
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.futo_o),
                contentDescription = null,
                modifier = Modifier.size(92.59.dp * scale)
            )
            Spacer(Modifier.height(37.41.dp * scale))
            Icon(
                painter = painterResource(R.drawable.benboard_word_stacked),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .width(280.dp * scale)
                    .height(163.378.dp * scale)
            )
            Spacer(Modifier.height(16.622.dp * scale))
        }
    }
}
