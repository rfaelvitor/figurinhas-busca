package br.rafael.figurinhas

import android.app.Application

class Figurinhas : Application() {
    override fun onCreate() {
        super.onCreate()
        Avisos.criarCanal(this)
        Updater.agendar(this)
    }
}
