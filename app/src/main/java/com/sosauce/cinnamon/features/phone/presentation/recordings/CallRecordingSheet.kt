@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.sosauce.cinnamon.features.phone.presentation.recordings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sosauce.cinnamon.R
import com.sosauce.cinnamon.features.messaging.presentation.conversation.components.bubble.AudioAttachment
import com.sosauce.cinnamon.features.phone.data.recordings.CallRecording
import com.sosauce.cinnamon.features.phone.data.recordings.RecordingDirection
import java.text.NumberFormat

/**
 * Plays a call recording, faster if wanted, and shares it
 *
 * @param title who the call was with
 */
@Composable
fun CallRecordingSheet(
    recording: CallRecording,
    title: String,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    var speedIndex by rememberSaveable(recording.uri) { mutableIntStateOf(0) }
    val speed = PLAYBACK_SPEEDS[speedIndex]

    ModalBottomSheet(onDismissRequest = onDismissRequest) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding()
        ) {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 1
                )
                Text(
                    text = recordingDescription(context, recording),
                    style = MaterialTheme.typography.bodyMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AudioAttachment(
                audio = recording.uri,
                bubbleColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                playbackSpeed = speed,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { speedIndex = (speedIndex + 1) % PLAYBACK_SPEEDS.size },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.playback_speed, speed.formatSpeed()))
                }
                FilledTonalButton(
                    onClick = { context.shareRecording(recording) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.share),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize)
                    )
                    Text(
                        text = stringResource(R.string.share),
                        modifier = Modifier.padding(start = ButtonDefaults.IconSpacing)
                    )
                }
            }
        }
    }
}

/**
 * "23 dic 2026, 15:09 · Incoming" for the recording's date and direction
 */
fun recordingDescription(context: Context, recording: CallRecording): String = buildList {
    add(
        DateUtils.formatDateTime(
            context,
            recording.timestamp,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
        )
    )
    when (recording.direction) {
        RecordingDirection.IN -> add(context.getString(R.string.incoming))
        RecordingDirection.OUT -> add(context.getString(R.string.outgoing))
        RecordingDirection.CONFERENCE -> add(context.getString(R.string.conference_call))
        null -> Unit
    }
}.joinToString(" · ")

private fun Context.shareRecording(recording: CallRecording) {
    val share = Intent(Intent.ACTION_SEND).apply {
        type = recording.mimeType
        putExtra(Intent.EXTRA_STREAM, recording.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        startActivity(Intent.createChooser(share, getString(R.string.share)))
    } catch (_: ActivityNotFoundException) {
    }
}

private fun Float.formatSpeed(): String = NumberFormat.getNumberInstance().apply {
    maximumFractionDigits = 1
}.format(this)

private val PLAYBACK_SPEEDS = floatArrayOf(1f, 1.5f, 2f)
