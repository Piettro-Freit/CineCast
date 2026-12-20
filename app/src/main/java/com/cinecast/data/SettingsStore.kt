package com.cinecast.data

import android.content.Context

/** Preferências simples. (DataStore é melhor para produção; SharedPreferences basta no esqueleto.) */
class SettingsStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** null = automático | "saimo" | "mix" | URL de repositório reserva */
    var liveSource: String?
        get() = p.getString("liveSource", null)
        set(v) { p.edit().putString("liveSource", v).apply() }

    var dataSaver: Boolean
        get() = p.getBoolean("dataSaver", false)
        set(v) { p.edit().putBoolean("dataSaver", v).apply() }
}
