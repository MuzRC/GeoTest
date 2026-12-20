package com.muzrc.geotest.state

import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.MockError
import com.muzrc.geotest.data.model.MockLocationState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object MockStateStore {

    private val _state = MutableStateFlow(MockLocationState())
    val state: StateFlow<MockLocationState> = _state.asStateFlow()

    fun setStarting(point: GeoPoint, intervalMs: Long) {
        _state.value = MockLocationState(
            isRunning = false,
            activePoint = point,
            activeProviders = emptySet(),
            injectionCount = 0L,
            lastUpdatedMs = System.currentTimeMillis(),
            intervalMs = intervalMs,
            lastError = MockError.NONE,
            errorDetail = null
        )
    }

    fun markInjected(point: GeoPoint, providers: Set<String>, intervalMs: Long) {
        _state.update { current ->
            current.copy(
                isRunning = true,
                activePoint = point,
                activeProviders = providers,
                injectionCount = current.injectionCount + 1L,
                lastUpdatedMs = System.currentTimeMillis(),
                intervalMs = intervalMs,
                lastError = MockError.NONE,
                errorDetail = null
            )
        }
    }

    fun updateTargetPoint(point: GeoPoint) {
        _state.update { current ->
            current.copy(activePoint = point)
        }
    }

    fun setError(error: MockError, detail: String? = null) {
        _state.update { current ->
            current.copy(
                isRunning = false,
                activeProviders = emptySet(),
                lastError = error,
                errorDetail = detail,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun setStopped() {
        _state.update { current ->
            MockLocationState(
                isRunning = false,
                activePoint = current.activePoint,
                activeProviders = emptySet(),
                injectionCount = 0L,
                lastUpdatedMs = System.currentTimeMillis(),
                intervalMs = current.intervalMs,
                lastError = MockError.NONE,
                errorDetail = null
            )
        }
    }

    fun clearError() {
        _state.update { current ->
            current.copy(lastError = MockError.NONE, errorDetail = null)
        }
    }
}
