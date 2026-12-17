package com.veritas.reader

import android.content.Context
import android.os.storage.StorageManager
import java.io.File

/**
 * Free space as Android counts it for a new download or export: what is free now plus the cache other
 * apps hold that Android will clear on request. Checking only the free space refused downloads that
 * Android could have made room for. [reserve] asks Android to clear that room before the write starts.
 */
internal object FreeSpace {
    @Volatile private var appContext: Context? = null

    /** Called by whatever starts first (screens, the repository, workers); only the application context is kept. */
    fun remember(context: Context) { if (appContext == null) appContext = context.applicationContext }

    fun available(directory: File, context: Context? = appContext): Long {
        val free = directory.usableSpace
        val storage = context?.getSystemService(StorageManager::class.java) ?: return free
        return runCatching { maxOf(free, storage.getAllocatableBytes(storage.getUuidForPath(directory))) }.getOrDefault(free)
    }

    /** True when [bytes] fit in [directory]'s storage, clearing other apps' cache first if it must. */
    fun reserve(directory: File, bytes: Long, context: Context? = appContext): Boolean {
        if (directory.usableSpace >= bytes) return true
        val storage = context?.getSystemService(StorageManager::class.java) ?: return false
        return runCatching {
            val uuid = storage.getUuidForPath(directory)
            if (storage.getAllocatableBytes(uuid) < bytes) return false
            storage.allocateBytes(uuid, bytes)
            true
        }.getOrDefault(false)
    }
}
