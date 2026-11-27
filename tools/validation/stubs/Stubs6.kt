@file:Suppress("unused", "UNUSED_PARAMETER")
package kotlinx.coroutines.flow
interface Flow<out T>
fun <T, R> Flow<T>.map(transform: suspend (T) -> R): Flow<R> = throw NotImplementedError()
fun <T1, T2, T3, T4, R> combine(a: Flow<T1>, b: Flow<T2>, c: Flow<T3>, d: Flow<T4>, transform: suspend (T1, T2, T3, T4) -> R): Flow<R> = throw NotImplementedError()
fun <T1, T2, T3, T4, T5, R> combine(a: Flow<T1>, b: Flow<T2>, c: Flow<T3>, d: Flow<T4>, e: Flow<T5>, transform: suspend (T1, T2, T3, T4, T5) -> R): Flow<R> = throw NotImplementedError()
