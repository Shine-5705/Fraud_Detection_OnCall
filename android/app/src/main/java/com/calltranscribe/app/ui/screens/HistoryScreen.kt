package com.calltranscribe.app.ui.screens

import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.calltranscribe.app.R
import com.calltranscribe.app.data.local.CallEntity
import com.calltranscribe.app.data.local.TranscriptLineEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    calls: List<CallEntity>,
    onCallClick: (String) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.history)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        if (calls.isEmpty()) {
            Text(
                text = stringResource(R.string.no_calls),
                modifier = Modifier.padding(padding).padding(16.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                items(calls, key = { it.id }) { call ->
                    CallHistoryRow(call = call, onClick = { onCallClick(call.id) })
                }
            }
        }
    }
}

@Composable
private fun CallHistoryRow(call: CallEntity, onClick: () -> Unit) {
    val dateFormat = SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault())
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(text = call.remoteNumber, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = dateFormat.format(Date(call.startedAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (call.durationSeconds > 0) {
                Text(
                    text = formatDuration(call.durationSeconds),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallDetailScreen(
    call: CallEntity?,
    loadTranscript: suspend (String) -> List<TranscriptLineEntity>,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var transcript by remember { mutableStateOf<List<TranscriptLineEntity>>(emptyList()) }

    LaunchedEffect(call?.id) {
        call?.id?.let { callId ->
            repeat(20) {
                transcript = loadTranscript(callId)
                if (transcript.isNotEmpty()) return@LaunchedEffect
                kotlinx.coroutines.delay(2000)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(call?.remoteNumber ?: "") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    call?.let { exportTxt(context, it, transcript) }
                }) {
                    Text(stringResource(R.string.export_txt))
                }
                Button(onClick = {
                    call?.let { exportPdf(context, it, transcript) }
                }) {
                    Text(stringResource(R.string.export_pdf))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (transcript.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.waiting_for_speech),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(transcript, key = { it.id }) { line ->
                    val speaker = if (line.speaker == "me") "Me" else "Caller"
                    Text(
                        text = "$speaker: ${line.text}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

private fun formatDuration(seconds: Int): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return "${mins}m ${secs}s"
}

private fun exportTxt(
    context: android.content.Context,
    call: CallEntity,
    transcript: List<TranscriptLineEntity>,
) {
    val content = buildString {
        appendLine("Call: ${call.remoteNumber}")
        appendLine("Date: ${Date(call.startedAt)}")
        appendLine("Duration: ${call.durationSeconds}s")
        appendLine()
        transcript.forEach { line ->
            val speaker = if (line.speaker == "me") "Me" else "Caller"
            appendLine("$speaker: ${line.text}")
        }
    }
    val file = File(context.cacheDir, "transcript_${call.id}.txt")
    file.writeText(content)
    shareFile(context, file, "text/plain")
}

private fun exportPdf(
    context: android.content.Context,
    call: CallEntity,
    transcript: List<TranscriptLineEntity>,
) {
    val document = PdfDocument()
    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
    val page = document.startPage(pageInfo)
    val canvas = page.canvas
    val paint = Paint().apply { textSize = 12f }
    var y = 40f
    canvas.drawText("Call: ${call.remoteNumber}", 40f, y, paint)
    y += 20f
    transcript.forEach { line ->
        val speaker = if (line.speaker == "me") "Me" else "Caller"
        canvas.drawText("$speaker: ${line.text}", 40f, y, paint)
        y += 18f
        if (y > 800f) return@forEach
    }
    document.finishPage(page)

    val file = File(context.cacheDir, "transcript_${call.id}.pdf")
    file.outputStream().use { document.writeTo(it) }
    document.close()
    shareFile(context, file, "application/pdf")
}

private fun shareFile(context: android.content.Context, file: File, mimeType: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(intent, "Export transcript").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        },
    )
}
