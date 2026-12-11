package com.smartshot.ai.presentation

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smartshot.ai.data.local.db.SmartShotDatabase
import com.smartshot.ai.data.local.entity.AnalysisSessionEntity
import com.smartshot.ai.data.local.entity.GroupReviewStatus
import com.smartshot.ai.data.local.entity.SessionInputSource
import com.smartshot.ai.data.repository.RoomSessionRepository
import com.smartshot.ai.data.trash.TrashSpikeProbe
import com.smartshot.ai.domain.AnalysisProgress
import com.smartshot.ai.domain.AnalyzeSessionUseCase
import com.smartshot.ai.domain.SessionReviewData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class MainDestination {
    SELECT,
    PROGRESS,
    REVIEW,
    DIAGNOSTICS,
}

/**
 * Top-level state holder coordinating the Phase 2 Pick & Compare workflow:
 * `Select -> Progress -> Review`, plus optional access to Phase 0 `Diagnostics`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainFlowViewModel(application: Application) : AndroidViewModel(application) {

    private val database = SmartShotDatabase.getInstance(application)
    private val repository = RoomSessionRepository(database)
    private val analyzeSessionUseCase = AnalyzeSessionUseCase(
        contentResolver = application.contentResolver,
        repository = repository,
    )
    private val trashProbe = TrashSpikeProbe(application)

    val pickLimit: Int = trashProbe.computePickLimit(AnalyzeSessionUseCase.MAX_SESSION_IMAGES)

    val latestSession: StateFlow<AnalysisSessionEntity?> = repository.observeLatestSession()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = null,
        )

    val progress: StateFlow<AnalysisProgress> = analyzeSessionUseCase.progress

    private val _destination = MutableStateFlow(MainDestination.SELECT)
    val destination: StateFlow<MainDestination> = _destination.asStateFlow()

    private val _activeReviewSessionId = MutableStateFlow<Long?>(null)
    val activeReviewData: StateFlow<SessionReviewData?> = _activeReviewSessionId
        .flatMapLatest { sessionId ->
            if (sessionId == null) {
                flowOf(null)
            } else {
                repository.observeSessionReview(sessionId)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = null,
        )

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var analyzeJob: Job? = null
    private var returnFromDiagnosticsTo: MainDestination = MainDestination.SELECT

    fun startNewSession(uris: List<Uri>, inputSource: SessionInputSource) {
        val capped = uris.distinct().take(AnalyzeSessionUseCase.MAX_SESSION_IMAGES)
        if (capped.isEmpty()) return

        analyzeJob?.cancel()
        _errorMessage.value = null
        _destination.value = MainDestination.PROGRESS

        analyzeJob = viewModelScope.launch {
            try {
                val sessionId = analyzeSessionUseCase.analyzeNewSession(capped, inputSource)
                openReview(sessionId)
            } catch (_: CancellationException) {
                _destination.value = MainDestination.SELECT
            } catch (t: Throwable) {
                _errorMessage.value = t.message ?: "Analysis failed unexpectedly."
                _destination.value = MainDestination.SELECT
            }
        }
    }

    fun resumeSession(sessionId: Long) {
        analyzeJob?.cancel()
        _errorMessage.value = null
        _destination.value = MainDestination.PROGRESS

        analyzeJob = viewModelScope.launch {
            try {
                val completedId = analyzeSessionUseCase.resumeSession(sessionId)
                openReview(completedId)
            } catch (_: CancellationException) {
                _destination.value = MainDestination.SELECT
            } catch (t: Throwable) {
                _errorMessage.value = t.message ?: "Failed to resume session."
                _destination.value = MainDestination.SELECT
            }
        }
    }

    fun cancelAnalysis() {
        analyzeJob?.cancel()
        analyzeJob = null
        _destination.value = MainDestination.SELECT
    }

    fun openReview(sessionId: Long) {
        _activeReviewSessionId.value = sessionId
        _destination.value = MainDestination.REVIEW
    }

    fun navigateToSelect() {
        _destination.value = MainDestination.SELECT
    }

    fun openDiagnostics() {
        if (_destination.value != MainDestination.DIAGNOSTICS) {
            returnFromDiagnosticsTo = _destination.value
        }
        _destination.value = MainDestination.DIAGNOSTICS
    }

    fun closeDiagnostics() {
        _destination.value = returnFromDiagnosticsTo
    }

    fun swapGroupKeeper(groupId: Long, newKeeperPhotoId: Long) {
        viewModelScope.launch {
            analyzeSessionUseCase.swapGroupKeeper(groupId, newKeeperPhotoId)
        }
    }

    fun toggleGroupReviewed(groupId: Long, currentStatus: GroupReviewStatus) {
        val nextStatus = if (currentStatus == GroupReviewStatus.KEPT) {
            GroupReviewStatus.UNREVIEWED
        } else {
            GroupReviewStatus.KEPT
        }
        viewModelScope.launch {
            analyzeSessionUseCase.markGroupReviewed(groupId, nextStatus)
        }
    }

    fun clearAllAnalysisData() {
        analyzeJob?.cancel()
        analyzeJob = null
        viewModelScope.launch {
            analyzeSessionUseCase.clearAllAnalysisData()
            _activeReviewSessionId.value = null
            _destination.value = MainDestination.SELECT
        }
    }

    fun dismissError() {
        _errorMessage.value = null
    }
}
