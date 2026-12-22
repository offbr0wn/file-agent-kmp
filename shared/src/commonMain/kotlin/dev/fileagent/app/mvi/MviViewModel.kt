package dev.fileagent.app.mvi

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/**
 * Model-View-Intent base for a feature screen.
 *
 * - [S] state: one immutable value the screen draws, read from [state].
 * - [I] intent: everything the user can do, sent with [onIntent]. The only way in.
 * - [E] effect: one-off things the screen does once (close, open a link), read from [effects].
 *
 * State changes only through [setState], so every change is a pure reduction of the old state.
 */
abstract class MviViewModel<S, I, E>(initial: S) : ViewModel() {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<S> = _state.asStateFlow()

    private val _effects = Channel<E>(Channel.BUFFERED)
    val effects: Flow<E> = _effects.receiveAsFlow()

    protected val current: S get() = _state.value

    abstract fun onIntent(intent: I)

    protected fun setState(reduce: S.() -> S) = _state.update(reduce)

    protected fun sendEffect(effect: E) {
        _effects.trySend(effect)
    }
}
