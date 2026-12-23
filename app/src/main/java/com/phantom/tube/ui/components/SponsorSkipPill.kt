package com.phantom.tube.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phantom.tube.R
import com.phantom.tube.core.theme.NeonAmber
import com.phantom.tube.core.theme.OverlayButtonTint
import com.phantom.tube.core.theme.TextPrimary
import com.phantom.tube.core.theme.YouTubeRed
import com.phantom.tube.core.theme.phantomGlassSurface

@Composable
fun SponsorSkipPill(
    visible: Boolean,
    skippedSeconds: Int,
    category: String = "sponsor",
    isManualMode: Boolean = false,
    onSkip: () -> Unit = {},
    onUndo: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val categoryLabel = when (category) {
        "intro" -> stringResource(R.string.sponsor_category_intro)
        "outro" -> stringResource(R.string.sponsor_category_outro)
        "selfpromo" -> stringResource(R.string.sponsor_category_selfpromo)
        "interaction" -> stringResource(R.string.sponsor_category_interaction)
        else -> stringResource(R.string.sponsor_category_sponsor)
    }
    val pillShape = remember { RoundedCornerShape(22.dp) }
    val actionShape = remember { RoundedCornerShape(14.dp) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .phantomGlassSurface(shape = pillShape, shadowElevation = 10.dp)
                .padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = PhantomIcons.FastForward,
                    contentDescription = null,
                    tint = NeonAmber,
                    modifier = Modifier.size(15.dp)
                )

                Spacer(modifier = Modifier.width(6.dp))

                Text(
                    text = if (isManualMode) {
                        stringResource(R.string.sponsor_pill_detected, categoryLabel, skippedSeconds)
                    } else {
                        stringResource(R.string.sponsor_pill_skipped, categoryLabel, skippedSeconds)
                    },
                    color = TextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.width(6.dp))

                if (isManualMode) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(actionShape)
                            .background(YouTubeRed)
                            .iosBounceClick(scaleDown = 0.92f, onClick = onSkip)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.sponsor_pill_skip_button),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(actionShape)
                            .background(OverlayButtonTint)
                            .iosBounceClick(scaleDown = 0.92f, onClick = onUndo)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = PhantomIcons.Undo,
                            contentDescription = stringResource(R.string.player_cancel),
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.player_cancel),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
