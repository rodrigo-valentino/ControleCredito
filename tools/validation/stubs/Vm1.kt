@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.lifecycle
abstract class ViewModel
val ViewModel.viewModelScope: kotlinx.coroutines.CoroutineScope get() = throw NotImplementedError()
