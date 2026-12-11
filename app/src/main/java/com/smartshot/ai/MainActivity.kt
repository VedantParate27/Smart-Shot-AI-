package com.smartshot.ai

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import com.smartshot.ai.data.local.entity.SessionInputSource
import com.smartshot.ai.data.trash.TrashSpikeProbe
import com.smartshot.ai.domain.AnalyzeSessionUseCase
import com.smartshot.ai.presentation.MainDestination
import com.smartshot.ai.presentation.MainFlowViewModel
import com.smartshot.ai.presentation.progress.ProgressScreen
import com.smartshot.ai.presentation.review.ReviewScreen
import com.smartshot.ai.presentation.screens.Phase0SpikeScreen
import com.smartshot.ai.presentation.select.SelectScreen
import com.smartshot.ai.ui.theme.SmartShotAITheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainFlowViewModel by lazy {
        ViewModelProvider(this)[MainFlowViewModel::class.java]
    }

    private var sharedUris by mutableStateOf<List<Uri>>(emptyList())
    private var sharedTriggerKey by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            SmartShotAITheme {
                val destination by viewModel.destination.collectAsState()
                val latestSession by viewModel.latestSession.collectAsState()
                val progress by viewModel.progress.collectAsState()
                val reviewData by viewModel.activeReviewData.collectAsState()
                val errorMessage by viewModel.errorMessage.collectAsState()

                val pickMediaLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickMultipleVisualMedia(
                        maxItems = viewModel.pickLimit,
                    ),
                ) { pickedUris ->
                    if (pickedUris.isNotEmpty()) {
                        viewModel.startNewSession(pickedUris, SessionInputSource.PICKER)
                    }
                }

                when (destination) {
                    MainDestination.SELECT -> {
                        SelectScreen(
                            pickLimit = viewModel.pickLimit,
                            latestSession = latestSession,
                            errorMessage = errorMessage,
                            onSelectPhotosClick = {
                                pickMediaLauncher.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            },
                            onOpenSessionResults = { sessionId ->
                                viewModel.openReview(sessionId)
                            },
                            onResumeSession = { sessionId ->
                                viewModel.resumeSession(sessionId)
                            },
                            onClearAllData = {
                                viewModel.clearAllAnalysisData()
                            },
                            onOpenDiagnostics = {
                                viewModel.openDiagnostics()
                            },
                            onDismissError = {
                                viewModel.dismissError()
                            },
                        )
                    }

                    MainDestination.PROGRESS -> {
                        BackHandler { viewModel.cancelAnalysis() }
                        ProgressScreen(
                            progress = progress,
                            onCancelClick = { viewModel.cancelAnalysis() },
                        )
                    }

                    MainDestination.REVIEW -> {
                        BackHandler { viewModel.navigateToSelect() }
                        ReviewScreen(
                            reviewData = reviewData,
                            onSwapKeeper = { groupId, newKeeperPhotoId ->
                                viewModel.swapGroupKeeper(groupId, newKeeperPhotoId)
                            },
                            onToggleReviewed = { groupId, currentStatus ->
                                viewModel.toggleGroupReviewed(groupId, currentStatus)
                            },
                            onBackHome = { viewModel.navigateToSelect() },
                        )
                    }

                    MainDestination.DIAGNOSTICS -> {
                        BackHandler { viewModel.closeDiagnostics() }
                        Phase0SpikeScreen(
                            incomingSharedUris = sharedUris,
                            sharedTriggerKey = sharedTriggerKey,
                            onBack = { viewModel.closeDiagnostics() },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val extracted = TrashSpikeProbe.extractSharedImageUris(intent)
            .take(AnalyzeSessionUseCase.MAX_SESSION_IMAGES)
        if (extracted.isNotEmpty()) {
            sharedUris = extracted
            sharedTriggerKey++
            viewModel.startNewSession(extracted, SessionInputSource.SHARE)
        }
    }
}
