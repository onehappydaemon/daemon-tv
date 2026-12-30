package com.onehappydaemon.tv.data

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class TvSource(
    val id: String,
    val label: String,
    val type: Int,
    val state: Int?,
    val passthrough: Boolean,
) {
    fun viewIntent(): Intent {
        val uri = if (passthrough) TvContract.buildChannelUriForPassthroughInput(id)
        else TvContract.buildChannelsUriForInput(id)
        return Intent(Intent.ACTION_VIEW, uri)
    }
}

fun tvSourcesFlow(context: Context): Flow<List<TvSource>> = callbackFlow {
    val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
    if (manager == null) {
        trySend(emptyList())
        close()
        return@callbackFlow
    }

    fun refresh() {
        val sources = runCatching {
            manager.tvInputList
                .filter { it.isPassthroughInput || it.type == TvInputInfo.TYPE_TUNER }
                .filterNot { Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && it.isHidden(context) }
                .map { input ->
                    val label = runCatching {
                        val customLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            input.loadCustomLabel(context)
                        } else null
                        (customLabel ?: input.loadLabel(context))?.toString().orEmpty()
                    }.getOrDefault("")
                    TvSource(
                        id = input.id,
                        label = label,
                        type = input.type,
                        state = if (input.isPassthroughInput) {
                            runCatching { manager.getInputState(input.id) }.getOrNull()
                        } else null,
                        passthrough = input.isPassthroughInput,
                    )
                }
                .sortedWith(compareBy<TvSource> {
                    when (it.type) {
                        TvInputInfo.TYPE_HDMI -> 0
                        TvInputInfo.TYPE_TUNER -> 2
                        else -> 1
                    }
                }.thenBy { it.label })
        }.getOrDefault(emptyList())
        trySend(sources)
    }

    val callback = object : TvInputManager.TvInputCallback() {
        override fun onInputAdded(inputId: String) = refresh()
        override fun onInputRemoved(inputId: String) = refresh()
        override fun onInputUpdated(inputId: String) = refresh()
        override fun onInputStateChanged(inputId: String, state: Int) = refresh()
    }
    val registered = runCatching {
        manager.registerCallback(callback, Handler(Looper.getMainLooper()))
    }.isSuccess
    refresh()
    awaitClose {
        if (registered) runCatching { manager.unregisterCallback(callback) }
    }
}
