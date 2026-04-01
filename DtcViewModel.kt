package com.example.dz_diag


import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DtcUiState(
    val query: String = "",
    val items: List<DtcItem> = emptyList()
) {
    val filtered: List<DtcItem>
        get() {
            val q = query.trim()
            if (q.isBlank()) return items
            return items.filter {
                it.code.contains(q, ignoreCase = true) ||
                        it.description.contains(q, ignoreCase = true) ||
                        it.status.contains(q, ignoreCase = true)
            }
        }
}

class DtcViewModel(
    private val repo: DtcRepository = DtcRepository()
) : ViewModel() {

    private val _state = MutableStateFlow(DtcUiState(items = repo.getAll()))
    val state: StateFlow<DtcUiState> = _state.asStateFlow()

    fun onQueryChange(value: String) {
        _state.value = _state.value.copy(query = value)
    }

    fun readDemo() {
        repo.addDemoCode()
        _state.value = _state.value.copy(items = repo.getAll())
    }

    fun clearDemo() {
        repo.clearAll()
        _state.value = _state.value.copy(items = repo.getAll())
    }

    // PLUS TARD : ici on branchera le vrai OBD
    // fun setFromObdCodes(codes: List<String>) { ... }
}
