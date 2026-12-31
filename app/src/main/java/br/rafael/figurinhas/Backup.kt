package br.rafael.figurinhas

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// copia de tudo num .zip que a pessoa escolhe onde fica (o google drive aparece na lista do android).
// depois de escolher uma vez, o app regrava o mesmo arquivo toda semana
object Backup {
    fun agendar(ctx: Context) {
        val rede = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
        val pedido = PeriodicWorkRequestBuilder<Trabalho>(7, TimeUnit.DAYS).setConstraints(rede).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("backup", ExistingPeriodicWorkPolicy.KEEP, pedido)
    }

    fun salvar(ctx: Context): Boolean = try {
        ctx.contentResolver.openOutputStream(Uri.parse(Prefs.backupUri(ctx)), "wt")!!.use { escrever(ctx, it) }
        Prefs.marcarBackup(ctx, System.currentTimeMillis())
        Store.log(ctx, "backup: ok, ${Store.figs(ctx).size} figurinhas"); true
    } catch (e: Exception) {
        // arquivo apagado ou acesso retirado: os ajustes voltam a pedir o lugar
        Prefs.marcarBackup(ctx, 0)
        Store.log(ctx, "backup: falhou $e"); false
    }

    private fun escrever(ctx: Context, saida: OutputStream) = ZipOutputStream(saida.buffered()).use { z ->
        z.setLevel(Deflater.NO_COMPRESSION)
        fun por(nome: String, f: File) { z.putNextEntry(ZipEntry(nome)); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
        por("indice.json", Store.indice(ctx))
        Store.dir(ctx).listFiles()?.forEach { por("stickers/${it.name}", it) }
        IA.pasta(ctx).listFiles()?.forEach { por("ia/${it.name}", it) }
    }

    // junta com as que ja estao no app. so mexe em alguma coisa depois de ler o arquivo inteiro
    fun ler(ctx: Context, entrada: InputStream): Int {
        val tmp = File(ctx.cacheDir, "importar").apply { deleteRecursively(); mkdirs() }
        ZipInputStream(entrada.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                val nome = e.name.substringAfterLast('/')
                val pasta = when { nome == "indice.json" -> tmp; e.name.startsWith("ia/") -> File(tmp, "ia"); else -> File(tmp, "stickers") }
                pasta.mkdirs()
                File(pasta, nome).outputStream().use { z.copyTo(it) }
            }
        }
        val vindas = Store.lerIndice(File(tmp, "indice.json")).filter { File(tmp, "stickers/${it.arquivo}").exists() }
        require(vindas.isNotEmpty())
        Store.dir(ctx).mkdirs()
        File(tmp, "stickers").listFiles()?.forEach { it.renameTo(File(Store.dir(ctx), it.name)) }
        File(tmp, "ia").listFiles()?.forEach { it.renameTo(File(IA.pasta(ctx), it.name)) }
        Store.mudar(ctx) { antes ->
            var n = vindas.maxOf { it.n }
            vindas + antes.filter { f -> vindas.none { it.arquivo == f.arquivo || (f.id.isNotBlank() && it.id == f.id) } }.map { it.copy(n = ++n) }
        }
        tmp.deleteRecursively()
        ImgCache.limpar()
        Store.gerarIcones(ctx)
        Store.log(ctx, "importou ${vindas.size}")
        return vindas.size
    }

    class Trabalho(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
        override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
            if (Prefs.backupUri(applicationContext).isNotBlank()) salvar(applicationContext)
            Result.success()
        }
    }
}
