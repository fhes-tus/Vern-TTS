package com.veritas.reader

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * Text in the reader's chosen language for places that have no screen: the playback service,
 * notifications, background work and exported files. Screens use their own localized context; a
 * service or worker gets the phone's language unless the reader picked another one in Vern.
 */
internal object AppText {
    @Volatile private var cached: Pair<String, Context>? = null

    fun context(context: Context): Context {
        val app = context.applicationContext ?: context
        val tag = runCatching { AppLanguages.selectedTag(app) }.getOrDefault("")
        if (tag.isBlank()) return app
        cached?.takeIf { it.first == tag }?.let { return it.second }
        val configuration = Configuration(app.resources.configuration).apply { setLocales(LocaleList.forLanguageTags(tag)) }
        return app.createConfigurationContext(configuration).also { cached = tag to it }
    }

    fun get(context: Context, @StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) context(context).getString(id) else context(context).getString(id, *args)

    fun plural(context: Context, @PluralsRes id: Int, count: Int, vararg args: Any): String =
        context(context).resources.getQuantityString(id, count, *args)
}

/** Shorthand for [AppText.get] from a service or worker. */
internal fun android.content.Context.pbText(@StringRes id: Int, vararg args: Any): String = AppText.get(this, id, *args)
