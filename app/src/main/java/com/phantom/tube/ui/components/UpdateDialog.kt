package com.phantom.tube.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.phantom.tube.R
import com.phantom.tube.core.theme.DialogChangelogSurface
import com.phantom.tube.core.theme.GlassBorderLight
import com.phantom.tube.core.theme.GlassSurface
import com.phantom.tube.core.theme.TextPrimary
import com.phantom.tube.core.theme.TextSecondary
import com.phantom.tube.core.theme.YouTubeRed
import com.phantom.tube.core.theme.phantomGlassSurface
import com.phantom.tube.core.update.AppUpdateInfo
import com.phantom.tube.core.util.findActivity

sealed class UpdateDialogState {
    data class Available(val info: AppUpdateInfo) : UpdateDialogState()
}

@Composable
fun UpdateDialog(
    state: UpdateDialogState,
    onDismiss: () -> Unit,
    onOpenRelease: (AppUpdateInfo) -> Unit
) {
    val context = LocalContext.current
    val info = when (state) {
        is UpdateDialogState.Available -> state.info
    }
    val isForceUpdate = info.isForceUpdate
    val isCancellable = !isForceUpdate
    val dialogShape = remember { RoundedCornerShape(26.dp) }
    val changelogShape = remember { RoundedCornerShape(14.dp) }
    val buttonShape = remember { RoundedCornerShape(14.dp) }

    val handleDismissOrExit: () -> Unit = {
        if (isForceUpdate) {
            context.findActivity()?.finishAffinity()
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = {
            handleDismissOrExit()
        },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .phantomGlassSurface(shape = dialogShape, shadowElevation = 20.dp)
                .animateContentSize(animationSpec = IosSpringSpecs.TopBarSize)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(YouTubeRed.copy(alpha = 0.16f))
                        .border(1.dp, YouTubeRed.copy(alpha = 0.32f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = PhantomIcons.SystemUpdate,
                        contentDescription = null,
                        tint = YouTubeRed,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (isForceUpdate) {
                            stringResource(R.string.update_dialog_mandatory_title)
                        } else {
                            stringResource(R.string.update_dialog_available_title)
                        },
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isForceUpdate) {
                            stringResource(R.string.update_dialog_mandatory_desc, info.versionName)
                        } else {
                            stringResource(R.string.update_dialog_available_desc, info.versionName)
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    if (info.changelog.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                                .clip(changelogShape)
                                .background(DialogChangelogSurface)
                                .border(0.75.dp, GlassBorderLight, changelogShape)
                        ) {
                            Column(
                                modifier = Modifier
                                    .padding(14.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = stringResource(R.string.update_dialog_changelog_title),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = YouTubeRed,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = info.changelog,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = TextPrimary,
                                        lineHeight = 18.sp
                                    )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(buttonShape)
                                .background(GlassSurface)
                                .border(0.75.dp, GlassBorderLight, buttonShape)
                                .testTag("update_dialog_later_btn")
                                .iosBounceClick(scaleDown = 0.95f) { handleDismissOrExit() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isCancellable) {
                                    stringResource(R.string.update_dialog_later)
                                } else {
                                    stringResource(R.string.update_dialog_exit)
                                },
                                color = TextSecondary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(buttonShape)
                                .background(YouTubeRed)
                                .testTag("update_dialog_confirm_btn")
                                .iosBounceClick(scaleDown = 0.95f) { onOpenRelease(info) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.update_dialog_update_now),
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

