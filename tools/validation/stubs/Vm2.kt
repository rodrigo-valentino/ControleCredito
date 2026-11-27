@file:Suppress("unused", "UNUSED_PARAMETER")
package kotlinx.coroutines
interface CoroutineScope
interface Job
fun CoroutineScope.launch(block: suspend CoroutineScope.() -> Unit): Job = throw NotImplementedError()
annotation class ExperimentalCoroutinesApi
