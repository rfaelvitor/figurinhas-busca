package br.rafael.figurinhas

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

// notificacoes so do que a pessoa precisa resolver
object Avisos {
    const val ATUALIZAR = 1
    const val RECONECTAR = 2
    private const val CANAL = "avisos"

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    fun criarCanal(ctx: Context) =
        nm(ctx).createNotificationChannel(NotificationChannel(CANAL, "Avisos do app", NotificationManager.IMPORTANCE_DEFAULT))

    fun podeAvisar(ctx: Context) = nm(ctx).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun mostrar(ctx: Context, id: Int, titulo: String, texto: String) {
        if (!podeAvisar(ctx)) return
        val abrir = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm(ctx).notify(id, Notification.Builder(ctx, CANAL).setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(titulo).setContentText(texto).setStyle(Notification.BigTextStyle().bigText(texto))
            .setColor(0xFF1DAA61.toInt()).setContentIntent(abrir).setAutoCancel(true).build())
    }

    fun tirar(ctx: Context, id: Int) = nm(ctx).cancel(id)
}
