package com.smartshot.ai.presentation.screens

import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartshot.ai.analysis.decode.SafeBitmapDecoder
import com.smartshot.ai.data.trash.TrashSpikeProbe
import kotlinx.coroutines.launch

/**
 * Minimal diagnostic-only screen for Phase 0 device verification:
 * - Spike S1: [SafeBitmapDecoder] bounded decoding, EXIF orientation, and OOM isolation.
 * - Spike S2: [TrashSpikeProbe] `PickMultipleVisualMedia` (<= 100), `ACTION_SEND_MULTIPLE`,
 *   URI resolution, and `MediaStore.createTrashRequest` outcome verification.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Phase0SpikeScreen(
    incomingSharedUris: List<Uri>,
    sharedTriggerKey: Int,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val decoder = remember(context) { SafeBitmapDecoder(context.contentResolver) }
    val trashProbe = remember(context) { TrashSpikeProbe(context.applicationContext) }

    val pickLimit = remember(trashProbe) {
        trashProbe.computePickLimit(TrashSpikeProbe.MAX_PICK_LIMIT)
    }
    val platformLimit = remember(trashProbe) {
        trashProbe.getPlatformPickImagesMaxLimit()
    }

    var activeUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var activeSourceLabel by remember { mutableStateOf("None") }
    var isBusy by remember { mutableStateOf(false) }
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var pendingSubmittedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val logs = remember { mutableStateListOf<String>() }

    fun appendLog(line: String) {
        Log.d(TAG, line)
        logs.add(line)
    }

    LaunchedEffect(sharedTriggerKey) {
        if (incomingSharedUris.isNotEmpty()) {
            activeUris = incomingSharedUris
            activeSourceLabel = "ACTION_SEND_MULTIPLE (${incomingSharedUris.size})"
            previewBitmap = null
            appendLog("--- Received ${incomingSharedUris.size} shared URI(s) via ACTION_SEND_MULTIPLE ---")
            incomingSharedUris.forEachIndexed { index, uri ->
                appendLog("  [$index] $uri")
            }
        }
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = pickLimit),
    ) { uris ->
        if (uris.isEmpty()) {
            appendLog("PickMultipleVisualMedia cancelled or 0 items selected.")
        } else {
            activeUris = uris
            activeSourceLabel = "PickMultipleVisualMedia (${uris.size})"
            previewBitmap = null
            appendLog("--- Picked ${uris.size} URI(s) (cap=$pickLimit, platformLimit=$platformLimit) ---")
            uris.take(10).forEachIndexed { index, uri ->
                appendLog("  [$index] $uri")
            }
            if (uris.size > 10) {
                appendLog("  ... (${uris.size - 10} more)")
            }
        }
    }

    val trashIntentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { activityResult ->
        val submitted = pendingSubmittedUris
        pendingSubmittedUris = emptyList()
        scope.launch {
            isBusy = true
            try {
                val outcome = trashProbe.evaluateTrashResult(
                    resultCode = activityResult.resultCode,
                    submittedUris = submitted,
                )
                appendLog(
                    "S2 Result -> ${outcome.outcomeType} (resultCode=${outcome.resultCode}, " +
                        "trashed=${outcome.trashedCount}/${outcome.requestedCount}, " +
                        "notTrashed=${outcome.notTrashedCount}, unknown=${outcome.unknownStatusCount})",
                )
                outcome.details.forEach { detail -> appendLog("  $detail") }
            } finally {
                isBusy = false
            }
        }
    }

    fun launchTrashProbe(mode: TrashSpikeProbe.UriResolutionMode) {
        if (activeUris.isEmpty() || isBusy) return
        scope.launch {
            isBusy = true
            try {
                appendLog("--- Starting S2 Trash Probe (mode=$mode, count=${activeUris.size}) ---")
                when (val prep = trashProbe.prepareTrashRequest(activeUris, mode)) {
                    is TrashSpikeProbe.TrashRequestPrepResult.Ready -> {
                        prep.probeItems.forEach { item ->
                            appendLog("  [${item.status}] ${item.note}")
                        }
                        appendLog("Launching createTrashRequest for ${prep.submittedUris.size} URI(s)...")
                        pendingSubmittedUris = prep.submittedUris
                        trashIntentSenderLauncher.launch(
                            IntentSenderRequest.Builder(prep.intentSender).build(),
                        )
                    }

                    is TrashSpikeProbe.TrashRequestPrepResult.Failed -> {
                        prep.probeItems.forEach { item ->
                            appendLog("  [${item.status}] ${item.note}")
                        }
                        appendLog("S2 Prep Failed: ${prep.reason}")
                    }
                }
            } finally {
                isBusy = false
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(text = "Phase 0 Spikes (API ${Build.VERSION.SDK_INT})")
                },
                actions = {
                    if (onBack != null) {
                        TextButton(onClick = onBack) {
                            Text(text = "Back")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Source: $activeSourceLabel | Pick cap: $pickLimit (platform=${platformLimit ?: "N/A"})",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        pickMediaLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Pick <= $pickLimit")
                }

                Button(
                    onClick = {
                        if (activeUris.isEmpty() || isBusy) return@Button
                        scope.launch {
                            isBusy = true
                            previewBitmap = null
                            appendLog("--- Starting S1 Decode Probe (${activeUris.size} URIs) ---")
                            var successCount = 0
                            var failCount = 0
                            try {
                                activeUris.forEachIndexed { index, uri ->
                                    when (val result = decoder.decode(uri)) {
                                        is SafeBitmapDecoder.DecodeResult.Success -> {
                                            successCount++
                                            val bmp = result.bitmap
                                            appendLog(
                                                "  [$index] OK ${result.originalWidth}x${result.originalHeight} -> " +
                                                    "${bmp.width}x${bmp.height} (sample=${result.sampleSize}, " +
                                                    "exif=${SafeBitmapDecoder.exifOrientationName(result.exifOrientation)})",
                                            )
                                            if (previewBitmap == null) {
                                                previewBitmap = bmp.asImageBitmap()
                                            } else {
                                                bmp.recycle()
                                            }
                                        }

                                        is SafeBitmapDecoder.DecodeResult.Failure -> {
                                            failCount++
                                            appendLog("  [$index] FAIL ${result.reason}: ${result.detail}")
                                        }
                                    }
                                }
                                appendLog("S1 Complete: success=$successCount, failed=$failCount")
                            } finally {
                                isBusy = false
                            }
                        }
                    },
                    enabled = activeUris.isNotEmpty() && !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "S1 Decode")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (activeUris.isEmpty() || isBusy) return@OutlinedButton
                        scope.launch {
                            isBusy = true
                            try {
                                appendLog("--- Inspecting MediaStore URI Resolution (${activeUris.size}) ---")
                                val items = trashProbe.inspectAndResolve(
                                    uris = activeUris,
                                    mode = TrashSpikeProbe.UriResolutionMode.RESOLVE_MEDIASTORE,
                                )
                                items.forEachIndexed { index, item ->
                                    appendLog("  [$index] ${item.status}: ${item.note}")
                                }
                            } finally {
                                isBusy = false
                            }
                        }
                    },
                    enabled = activeUris.isNotEmpty() && !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Inspect URIs")
                }

                OutlinedButton(
                    onClick = { logs.clear() },
                    enabled = logs.isNotEmpty() && !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Clear Log")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { launchTrashProbe(TrashSpikeProbe.UriResolutionMode.DIRECT) },
                    enabled = activeUris.isNotEmpty() && !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "S2 Trash (Direct)")
                }

                Button(
                    onClick = { launchTrashProbe(TrashSpikeProbe.UriResolutionMode.RESOLVE_MEDIASTORE) },
                    enabled = activeUris.isNotEmpty() && !isBusy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "S2 Trash (Resolved)")
                }
            }

            previewBitmap?.let { imageBitmap ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "First decoded S1 preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(120.dp)
                            .padding(4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = "Diagnostic Log (${logs.size})",
                style = MaterialTheme.typography.labelLarge,
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(logs) { entry ->
                    Text(
                        text = entry,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                    )
                }
            }
        }
    }
}

private const val TAG = "Phase0SpikeScreen"
