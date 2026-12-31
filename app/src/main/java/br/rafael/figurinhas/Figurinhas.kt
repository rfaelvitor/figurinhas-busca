package br.rafael.figurinhas

import android.app.Application

class Figurinhas : Application() {
    override fun onCreate() {
        super.onCreate()
        Avisos.criarCanal(this)
        Updater.agendar(this)
        Sync.iniciar(this)
        if (Prefs.backupUri(this).isNotBlank()) Backup.agendar(this)
    }
}
