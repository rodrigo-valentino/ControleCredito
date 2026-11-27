@file:Suppress("unused", "UNUSED_PARAMETER")
package kotlinx.coroutines.flow
interface StateFlow<out T> : Flow<T> { val value: T }
interface MutableStateFlow<T> : StateFlow<T> { override var value: T }
fun <T> MutableStateFlow(value: T): MutableStateFlow<T> = throw NotImplementedError()
inline fun <T> MutableStateFlow<T>.update(f: (T) -> T) { value = f(value) }
interface SharingStarted { companion object { fun WhileSubscribed(stopTimeoutMillis: Long = 0): SharingStarted = throw NotImplementedError() } }
fun <T> Flow<T>.stateIn(scope: kotlinx.coroutines.CoroutineScope, started: SharingStarted, initialValue: T): StateFlow<T> = throw NotImplementedError()
fun <T, R> Flow<T>.flatMapLatest(transform: suspend (T) -> Flow<R>): Flow<R> = throw NotImplementedError()
fun <T> flowOf(value: T): Flow<T> = throw NotImplementedError()
fun <T1, T2, T3, R> combine(a: Flow<T1>, b: Flow<T2>, c: Flow<T3>, transform: suspend (T1, T2, T3) -> R): Flow<R> = throw NotImplementedError()
