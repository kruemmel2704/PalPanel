package de.kruemmelmz.palpanel.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.kruemmelmz.palpanel.data.ApiException
import de.kruemmelmz.palpanel.data.BackupInfo
import de.kruemmelmz.palpanel.data.PalPanelApi
import de.kruemmelmz.palpanel.data.ServerStatus
import de.kruemmelmz.palpanel.data.Settings
import de.kruemmelmz.palpanel.data.UpdateState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val settings = Settings(app)
    val api = PalPanelApi(settings)

    private val _loggedIn = MutableStateFlow(settings.isLoggedIn)
    val loggedIn: StateFlow<Boolean> = _loggedIn

    private val _status = MutableStateFlow<ServerStatus?>(null)
    val status: StateFlow<ServerStatus?> = _status

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _backups = MutableStateFlow<List<BackupInfo>>(emptyList())
    val backups: StateFlow<List<BackupInfo>> = _backups

    private val _update = MutableStateFlow<UpdateState?>(null)
    val update: StateFlow<UpdateState?> = _update

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    private var pollJob: Job? = null

    /** Wird von der Activity bei onStart/onStop gesteuert: Abfragen nur im Vordergrund. */
    fun startPolling() {
        if (pollJob?.isActive == true || !_loggedIn.value) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                refreshStatus()
                if (_update.value?.running == true) loadUpdate()
                delay(settings.refreshSeconds * 1000L)
            }
        }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    suspend fun refreshStatus() {
        try {
            _status.value = api.status()
            _error.value = null
        } catch (e: ApiException) {
            if (e.code == 401) logoutLocal("Sitzung abgelaufen – bitte neu anmelden")
            else _error.value = e.message
        } catch (e: Exception) {
            _error.value = "Panel nicht erreichbar: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun login(url: String, useToken: Boolean, secret: String) {
        viewModelScope.launch {
            _busy.value = true
            try {
                settings.serverUrl = url
                settings.useToken = useToken
                if (useToken) {
                    settings.apiToken = secret
                    api.status()   // prüft das Token
                } else {
                    settings.apiToken = ""
                    api.login(secret)
                }
                _loggedIn.value = true
                _error.value = null
                startPolling()
            } catch (e: Exception) {
                if (useToken) settings.apiToken = ""
                _messages.tryEmit(e.message ?: "Anmeldung fehlgeschlagen")
            } finally {
                _busy.value = false
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            if (!settings.useToken) api.logout()
            logoutLocal(null)
        }
    }

    private fun logoutLocal(msg: String?) {
        stopPolling()
        settings.sessionCookie = ""
        settings.apiToken = ""
        _loggedIn.value = false
        _status.value = null
        msg?.let { _messages.tryEmit(it) }
    }

    /** Führt eine Aktion aus, zeigt das Ergebnis als Meldung und aktualisiert den Status. */
    fun run(label: String, block: suspend () -> String?) {
        viewModelScope.launch {
            _busy.value = true
            try {
                val msg = block()
                _messages.tryEmit(msg?.takeIf { it.isNotBlank() } ?: "$label: erledigt")
            } catch (e: ApiException) {
                if (e.code == 401) logoutLocal("Sitzung abgelaufen – bitte neu anmelden")
                else _messages.tryEmit("$label: ${e.message}")
            } catch (e: Exception) {
                _messages.tryEmit("$label: ${e.message ?: "Fehler"}")
            } finally {
                _busy.value = false
                delay(1500)
                refreshStatus()
            }
        }
    }

    fun loadBackups() {
        viewModelScope.launch {
            runCatching { api.backups() }.onSuccess { _backups.value = it }
                .onFailure { _messages.tryEmit("Sicherungen: ${it.message}") }
        }
    }

    fun loadUpdate() {
        viewModelScope.launch {
            runCatching { api.updateState() }.onSuccess { _update.value = it }
        }
    }

    fun toast(msg: String) {
        _messages.tryEmit(msg)
    }
}
