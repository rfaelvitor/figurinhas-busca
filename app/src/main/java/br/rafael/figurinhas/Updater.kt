package br.rafael.figurinhas

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

// procura versao nova no github uma vez por dia e instala por cima, sem toque, com o app fechado
object Updater {
    private const val API = "https://api.github.com/repos/rfaelvitor/figurinhas-busca/releases/latest"
    private val REDE = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    data class Versao(val numero: Int, val url: String)

    fun versaoAtual(ctx: Context): Int =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()

    fun agendar(ctx: Context) {
        val pedido = PeriodicWorkRequestBuilder<Trabalho>(24, TimeUnit.HOURS).setConstraints(REDE).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("atualizar", ExistingPeriodicWorkPolicy.KEEP, pedido)
    }

    // agora = a pessoa tocou em instalar, entao nao espera fechar o app
    fun procurar(ctx: Context, agora: Boolean = false, arquivo: String? = null) {
        val dados = Data.Builder().putBoolean("agora", agora).putString("arquivo", arquivo).build()
        val pedido = OneTimeWorkRequestBuilder<Trabalho>().setInputData(dados)
            .setConstraints(if (arquivo == null) REDE else Constraints.NONE).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("atualizar_agora", ExistingWorkPolicy.REPLACE, pedido)
    }

    private fun buscarNova(ctx: Context): Versao? {
        val c = URL(API).openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.connectTimeout = 15_000; c.readTimeout = 15_000
        val o = JSONObject(c.inputStream.bufferedReader().readText())
        val n = o.getString("tag_name").removePrefix("build-").toInt()
        val assets = o.getJSONArray("assets")
        val url = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") }?.getString("browser_download_url")
        return if (url != null && n > versaoAtual(ctx)) Versao(n, url) else null
    }

    private fun baixar(ctx: Context, v: Versao): File {
        val apk = File(ctx.cacheDir, "atualizacao-${v.numero}.apk")
        if (apk.exists()) return apk
        ctx.cacheDir.listFiles()?.filter { it.name.startsWith("atualizacao") }?.forEach { it.delete() }
        val tmp = File(ctx.cacheDir, "atualizacao.tmp")
        // o HttpURLConnection segue o redirecionamento do github sozinho
        URL(v.url).openStream().use { ins -> tmp.outputStream().use { ins.copyTo(it) } }
        tmp.renameTo(apk)
        return apk
    }

    private fun instalar(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("app.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstalouReceiver::class.java), flags).intentSender)
        }
    }

    fun podeInstalar(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    fun pedirPermissao(a: Activity) =
        a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}")))

    // o android quer um toque: mostra na hora se o app esta aberto, senao avisa
    fun precisaDeToque(ctx: Context) {
        Prefs.marcarAtualizacaoPendente(ctx, true)
        Avisos.mostrar(ctx, Avisos.ATUALIZAR, "Versão nova do Figurinhas", "Toque pra instalar.")
    }

    class Trabalho(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
        override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
            val ctx = applicationContext
            val local = inputData.getString("arquivo")
            try {
                val apk = if (local != null) File(ctx.filesDir, local) else {
                    val v = buscarNova(ctx)
                    if (v == null) { Prefs.marcarAtualizacaoPendente(ctx, false); return@withContext Result.success() }
                    Store.log(ctx, "atualizador: versao ${v.numero} disponivel")
                    baixar(ctx, v)
                }
                if (!podeInstalar(ctx)) { precisaDeToque(ctx); return@withContext Result.success() }
                if (!inputData.getBoolean("agora", false)) {
                    // instalar fecha o app, entao espera a pessoa sair dele
                    repeat(30) { if (MainActivity.naTela) delay(15_000) }
                    if (MainActivity.naTela) return@withContext Result.retry()
                }
                Store.log(ctx, "atualizador: instalando")
                instalar(ctx, apk)
                Result.success()
            } catch (e: java.io.IOException) {
                Store.log(ctx, "atualizador: $e"); Result.retry()
            }
        }
    }
}

class InstalouReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        when (val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmar = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                Store.log(ctx, "atualizador: o android pediu confirmacao")
                if (MainActivity.naTela && confirmar != null) ctx.startActivity(confirmar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else Updater.precisaDeToque(ctx)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Prefs.marcarAtualizacaoPendente(ctx, false)
                Avisos.tirar(ctx, Avisos.ATUALIZAR)
                Store.log(ctx, "atualizador: instalado")
            }
            else -> Store.log(ctx, "atualizador: status $st ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        }
    }
}
