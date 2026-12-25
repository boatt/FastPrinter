package com.zoro.mobileprinter.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class ServiceState(
    val running: Boolean = false,
    val activeJobId: Long? = null,
    val message: String = "",
)

/** 前台服务与 UI 之间的共享状态，避免 Service 与 Activity 强绑定。 */
@Singleton
class PrintQueueState @Inject constructor() {
    private val _state = MutableStateFlow(ServiceState())
    val state: StateFlow<ServiceState> = _state.asStateFlow()

    fun update(state: ServiceState) {
        _state.value = state
    }
}
