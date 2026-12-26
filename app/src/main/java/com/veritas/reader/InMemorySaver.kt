package com.veritas.reader

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope

/**
 * Gives a screen its object back after a turn of the phone. The object never enters Android's saved state, which
 * closes the app above about 1 MB. After Android ends the process it starts empty; the screens using it are closed then too.
 */
internal class InMemorySaver<T : Any> : Saver<T, Int> {
    private var kept: T? = null
    override fun SaverScope.save(value: T): Int { kept = value; return System.identityHashCode(value) }
    override fun restore(value: Int): T? = kept?.takeIf { System.identityHashCode(it) == value }
}
