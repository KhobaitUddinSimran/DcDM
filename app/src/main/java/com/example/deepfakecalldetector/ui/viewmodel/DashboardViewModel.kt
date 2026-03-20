package com.example.deepfakecalldetector.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.deepfakecalldetector.auth.AuthRepository
import com.example.deepfakecalldetector.data.CallHistoryRepository
import com.example.deepfakecalldetector.data.CallRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * UI State for Dashboard screen
 */
data class DashboardUiState(
    val isLoading: Boolean = true,
    val callHistory: List<CallRecord> = emptyList(),
    val userName: String = "User",
    val errorMessage: String? = null,
    val selectedTab: Int = 0
)

/**
 * ViewModel for Dashboard screen.
 * Manages call history loading and user session state.
 */
class DashboardViewModel : ViewModel() {
    
    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()
    
    init {
        loadUserInfo()
        loadCallHistory()
    }
    
    private fun loadUserInfo() {
        val userName = AuthRepository.displayName 
            ?: AuthRepository.currentUser?.email 
            ?: "User"
        _uiState.value = _uiState.value.copy(userName = userName)
    }
    
    /**
     * Load call history from Firestore with real-time updates.
     */
    private fun loadCallHistory() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            
            CallHistoryRepository.getCallHistoryFlow()
                .catch { e ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorMessage = "Failed to load history: ${e.message}"
                    )
                }
                .collect { records ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        callHistory = records,
                        errorMessage = null
                    )
                }
        }
    }
    
    /**
     * Change selected tab (Recent / Suspected)
     */
    fun selectTab(index: Int) {
        _uiState.value = _uiState.value.copy(selectedTab = index)
    }
    
    /**
     * Get filtered records based on selected tab.
     */
    fun getFilteredRecords(): List<CallRecord> {
        val records = _uiState.value.callHistory
        return if (_uiState.value.selectedTab == 1) {
            records.filter { it.status == CallRecord.STATUS_SUSPECTED_DEEPFAKE }
        } else {
            records
        }
    }
    
    /**
     * Refresh call history.
     */
    fun refresh() {
        loadCallHistory()
    }
    
    /**
     * Sign out user.
     */
    fun signOut() {
        AuthRepository.signOut()
    }
    
    /**
     * Clear error message.
     */
    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }
}
