package com.example.privacy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class PrivacyViewModel(private val repository: PrivacyRepository) : ViewModel() {

    private val _state = MutableStateFlow(PrivacyUiState())
    val state: StateFlow<PrivacyUiState> = _state.asStateFlow()

    private var currentUserId = ""

    fun load(userId: String) {
        currentUserId = userId
        viewModelScope.launch {
            val exportReq  = repository.getExportStatus(userId)
            val deleteReq  = repository.getDeletionRequest(userId)
            _state.update { it.copy(exportRequest = exportReq, deletionRequest = deleteReq) }
        }
    }

    fun requestDataExport() {
        viewModelScope.launch {
            _state.update { it.copy(isExportLoading = true, error = null) }
            val req = repository.requestDataExport(currentUserId)
            _state.update { it.copy(isExportLoading = false, exportRequest = req, exportSuccess = req != null) }
        }
    }

    fun startDeletionFlow() {
        _state.update { it.copy(deletionStep = DeletionStep.CONFIRM_REASON) }
    }

    fun confirmDeletion(reason: String?, feedback: String?) {
        _state.update { it.copy(deletionStep = DeletionStep.CONFIRM_FINAL) }
    }

    fun submitDeletion(reason: String?, feedback: String?) {
        viewModelScope.launch {
            _state.update { it.copy(isDeletionLoading = true, error = null) }
            val req = repository.requestAccountDeletion(currentUserId, reason, feedback)
            _state.update {
                it.copy(
                    isDeletionLoading = false,
                    deletionRequest = req,
                    deletionStep = if (req != null) DeletionStep.SUBMITTED else DeletionStep.NONE,
                    error = if (req == null) "Could not process deletion. Please try again." else null
                )
            }
        }
    }

    fun cancelDeletion() {
        viewModelScope.launch {
            repository.cancelAccountDeletion(currentUserId)
            _state.update { it.copy(deletionRequest = null, deletionStep = DeletionStep.CANCELLED) }
        }
    }

    fun dismissStep() {
        _state.update { it.copy(deletionStep = DeletionStep.NONE) }
    }

    fun clearExportSuccess() {
        _state.update { it.copy(exportSuccess = false) }
    }
}
