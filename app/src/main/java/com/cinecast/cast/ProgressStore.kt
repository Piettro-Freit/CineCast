package com.cinecast.cast

import android.content.Context

/** Guarda "continuar assistindo": posição por id de mídia (filmes/episódios). */
class ProgressStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("progress", Context.MODE_PRIVATE)

    fun save(id: String, positionMs: Long, durationMs: Long) {
        // Perto do fim = concluído, zera para não retomar nos créditos.
        val value = if (durationMs > 0 && positionMs > durationMs * 0.95) 0L else positionMs
        p.edit().putLong(id, value).apply()
    }

    fun get(id: String): Long = p.getLong(id, 0L).let { if (it < 30_000) 0L else it }
}
