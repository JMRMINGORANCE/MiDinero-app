package com.midinero.control.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.midinero.control.data.Profile
import com.midinero.control.data.Profiles
import com.midinero.control.share.ShareException
import com.midinero.control.share.ShareProblem
import com.midinero.control.share.ShareSync
import com.midinero.control.share.ShareWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Compartir un perfil con otros móviles: empezar, unirse al de otra persona, ver quién está y dejarlo. */
class ShareViewModel(app: Application) : AndroidViewModel(app) {
    /** Cómo está el perfil [id]. [info] null = no se comparte. */
    class State(val id: Int, val info: ShareSync.Info?)

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    /** Hablando con el servidor porque lo ha pedido el usuario. */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _problem = MutableStateFlow<ShareProblem?>(null)
    val problem: StateFlow<ShareProblem?> = _problem.asStateFlow()

    val me: Pair<String, String> get() = Profiles.me(getApplication())

    fun load(id: Int) = viewModelScope.launch { refresh(id) }

    private suspend fun refresh(id: Int) { _state.value = State(id, ShareSync.info(getApplication(), id)) }

    fun create(id: Int, name: String, emoji: String) = working {
        Profiles.setMe(getApplication(), name, emoji)
        ShareSync.create(getApplication(), id, name, emoji)
        ShareWorker.schedule(getApplication())
        refresh(id)
    }

    /** [onJoined] recibe el perfil nuevo, ya con todo lo que tenía el otro. */
    fun join(code: String, name: String, emoji: String, onJoined: (Profile) -> Unit) = working {
        Profiles.setMe(getApplication(), name, emoji)
        val profile = ShareSync.join(getApplication(), code, name, emoji)
        ShareWorker.schedule(getApplication())
        onJoined(profile)
    }

    fun sync(id: Int) = working { ShareSync.sync(getApplication(), id); refresh(id) }

    /** Mientras se ve la pantalla, sin enseñar que se está haciendo ni protestar si no hay conexión. */
    suspend fun keepUpToDate(id: Int) {
        try { ShareSync.sync(getApplication(), id) } catch (_: ShareException) { }
        refresh(id)
    }

    fun leave(id: Int) = working {
        ShareSync.leave(getApplication(), id)
        ShareWorker.schedule(getApplication())
        refresh(id)
    }

    /** Abre la app con ese perfil (se reinicia). */
    fun open(id: Int) {
        Profiles.setActive(getApplication(), id)
        ProfileRestart.restart(getApplication())
    }

    fun clearProblem() { _problem.value = null }

    private fun working(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        _problem.value = null
        viewModelScope.launch {
            try { block() } catch (e: ShareException) { _problem.value = e.problem } finally { _busy.value = false }
        }
    }
}
