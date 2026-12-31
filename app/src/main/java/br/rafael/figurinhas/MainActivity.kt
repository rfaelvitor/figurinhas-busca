package br.rafael.figurinhas

import android.Manifest
import android.annotation.SuppressLint
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import java.io.File
import java.util.concurrent.Executors

enum class Tela { Comecar, Busca, Sugerir, Conectar, Ajustes, IA }

class MainActivity : ComponentActivity() {

    private val io = Executors.newFixedThreadPool(2)
    private val fila = ArrayDeque<String>()
    private var voltarDepois = false
    private var aoTerminar: (() -> Unit)? = null

    // estado que a tela observa
    val tela = mutableStateOf(Tela.Busca)
    val total = mutableIntStateOf(0)
    val enviando = mutableStateOf(false)
    val enviandoFig = mutableStateOf<Fig?>(null)
    val importando = mutableStateOf(false)
    val pacotesOk = mutableStateOf(true)
    val atualizacaoPendente = mutableStateOf(false)
    val aviso = mutableStateOf<String?>(null)
    val recado = mutableStateOf<Recado?>(null)
    val recentes = mutableStateOf<List<String>>(emptyList())
    val maisUsadas = mutableStateOf<List<Fig>>(emptyList())
    val semResultado = mutableStateOf<List<String>>(emptyList())
    val conectado = mutableStateOf(false)
    val caiu = mutableStateOf(false)
    val lixeira = mutableIntStateOf(0)

    // o que faz o app se virar sozinho
    val autoOk = mutableStateOf(false)
    val autoCaiu = mutableStateOf(false)
    val tentouAuto = mutableStateOf(false)
    val bateriaOk = mutableStateOf(false)
    val avisosOk = mutableStateOf(false)
    val instalarOk = mutableStateOf(false)
    val autostartVisto = mutableStateOf(false)
    val xiaomi = Build.MANUFACTURER.equals("xiaomi", true)

    val temBackup = mutableStateOf(false)
    val ultimoBackup = mutableLongStateOf(0)
    val salvandoBackup = mutableStateOf(false)

    private var telaAntesDeConectar = Tela.Busca

    // usado pelo teste automatico no emulador pra abrir cada tela direto
    var demoPasso = 0
    var demoBusca = ""
    var demoTexto = ""
    private var demoPronto = false

    private val pedirPacote = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val extras = r.data?.extras?.keySet()?.joinToString { k -> "$k=${r.data?.extras?.get(k)}" } ?: "-"
        Store.log(this, "retorno add pacote res=${r.resultCode} extras=$extras")
        r.data?.getStringExtra("validation_error")?.let { aviso.value = "O WhatsApp recusou o pacote: $it" }
        proximoPacote()
    }

    private val pedirMicrofone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        Store.log(this, "permissao de audio: $ok")
        if (ok) Ouvir.pendentes(applicationContext)
    }
    private var pedirMicAoFecharAviso = false
    fun avisoFechado() { if (pedirMicAoFecharAviso) { pedirMicAoFecharAviso = false; pedirMicrofone.launch(Manifest.permission.RECORD_AUDIO) } }

    private fun pedirTranscricao() {
        if (!Ouvir.podeTranscrever(this) || Ouvir.faltando(this).isEmpty() || Ouvir.temPermissao(this)) return
        val p = getSharedPreferences("p", MODE_PRIVATE)
        if (p.getBoolean("pediu_mic", false)) return
        p.edit().putBoolean("pediu_mic", true).apply()
        aviso.value = "Algumas favoritas têm som. Pra busca achar pelo que é falado nelas, o Android vai pedir a permissão de áudio. O app não usa o microfone, só lê o som das figurinhas."
        pedirMicAoFecharAviso = true
    }

    private val pedirNotificacao = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        avisosOk.value = ok
        if (!ok) startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }
    private val abrirZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { importar(it) } }
    private val criarBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        Prefs.salvarBackupUri(this, uri.toString())
        Backup.agendar(this)
        salvarBackup()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        Sync.aoTerminar = {
            atualizarListas()
            val erro = Sync.estado.value == Sync.Estado.Erro
            val novas = Sync.novas.intValue
            if (tela.value != Tela.Conectar) when {
                erro && Sync.manual -> recado.value = Recado(Sync.mensagem.value, true, "De novo") { sincronizarAgora() }
                !erro && (Sync.manual || novas > 0) && Sync.estado.value == Sync.Estado.Pronto -> recado.value = Recado(Sync.mensagem.value)
            }
            Sync.manual = false
            pedirTranscricao()
        }
        if (!Prefs.configurado(this) && Store.figs(this).isNotEmpty() && Prefs.pacoteNoWhatsApp(this, Store.PACK_EST)) Prefs.marcarConfigurado(this)
        tela.value = if (Prefs.configurado(this)) Tela.Busca else Tela.Comecar
        if (BuildConfig.DEBUG) demo() else if (b == null) Updater.procurar(this)
        val versao = Updater.versaoAtual(this)
        if (Prefs.versaoVista(this) in 1 until versao) recado.value = Recado("Atualizado pra versão $versao")
        Prefs.marcarVersaoVista(this, versao)
        atualizarListas()
        lerIA()
        setContent { App(this) }
        // carrega os vetores de ia em segundo plano pra primeira busca nao travar
        io.execute { Vetores.carregar(this) }
    }

    // telas de teste no emulador
    private fun demo() {
        intent.getStringExtra("demo_instalar")?.let { Updater.procurar(this, arquivo = it) }
        intent.getStringExtra("demo_importar")?.let { Backup.ler(this, File(filesDir, it).inputStream()) }
        intent.getStringExtra("demo_recentes")?.replace('_', ' ')?.split(",")?.reversed()?.forEach { Prefs.guardarBusca(this, it) }
        intent.getStringExtra("demo_usadas")?.split(",")?.forEach { Prefs.registrarUso(this, it) }
        if (intent.getBooleanExtra("demo_fundo", false)) Sync.testarFundo()
        intent.getStringExtra("demo_tela")?.let { t -> tela.value = Tela.valueOf(t) }
        demoPasso = intent.getIntExtra("demo_passo", 0)
        demoBusca = intent.getStringExtra("demo_q")?.replace('_', ' ') ?: ""
        demoPronto = intent.getBooleanExtra("demo_pronto", false)
        if (demoPronto) { Prefs.salvarNumero(this, "5500900000000"); Prefs.marcarConectado(this, true); Prefs.marcarSync(this) }
        demoTexto = intent.getStringExtra("demo_texto")?.replace('_', ' ') ?: ""
        when (intent.getStringExtra("demo_sync")) {
            "copiando" -> { Sync.manual = true; Sync.estado.value = Sync.Estado.Sincronizando; Sync.total.intValue = 48; Sync.feitas.intValue = 17 }
            "esperando" -> { Sync.manual = true; Sync.estado.value = Sync.Estado.Sincronizando; Sync.esperandoFavoritar.value = true }
            "codigo" -> { Sync.estado.value = Sync.Estado.Conectando; Sync.codigo.value = "ABCD1234" }
            "numero" -> Sync.pedir(manual = true, conectar = "5500900000000")
            "sessao" -> { Prefs.salvarNumero(this, "5500900000000"); Prefs.marcarConectado(this, true); Sync.pedir(manual = false, espera = 15_000) }
            "fim" -> recado.value = Recado("3 favoritas novas")
            "versao" -> recado.value = Recado("Atualizado pra versão ${Updater.versaoAtual(this)}")
            "erro" -> recado.value = Recado("Sem internet. Confira a conexão e tente de novo.", true, "De novo")
        }
    }

    override fun onStart() { super.onStart(); naTela = true }
    override fun onStop() { super.onStop(); naTela = false }
    override fun onDestroy() { super.onDestroy(); if (isFinishing) Sync.aoTerminar = null }

    override fun onResume() {
        super.onResume()
        pacotesOk.value = Prefs.pacoteNoWhatsApp(this, Store.PACK_EST) && Prefs.pacoteNoWhatsApp(this, Store.PACK_ANIM)
        if (demoPronto) pacotesOk.value = true
        autoOk.value = AutoConfirma.ativo(this)
        if (autoOk.value) Prefs.marcarAutoLigou(this, true)
        autoCaiu.value = !autoOk.value && Prefs.autoJaLigou(this)
        bateriaOk.value = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        avisosOk.value = Avisos.podeAvisar(this)
        instalarOk.value = Updater.podeInstalar(this)
        autostartVisto.value = Prefs.viuAutostart(this)
        atualizacaoPendente.value = Prefs.atualizacaoPendente(this)
        atualizarListas()
        IA.agendar(this)
        // se o celular segurou o segundo plano, poe em dia agora
        if (conectado.value && System.currentTimeMillis() - Prefs.ultimaSync(this) > 6 * 3600_000L) Sync.pedir(manual = false)
    }

    fun atualizarListas() {
        total.intValue = Store.figs(this).size
        recentes.value = Prefs.recentes(this)
        semResultado.value = Prefs.semResultado(this)
        conectado.value = Prefs.conectado(this)
        caiu.value = !conectado.value && Prefs.meuNumero(this).isNotBlank()
        lixeira.intValue = Store.naLixeira(this)
        temBackup.value = Prefs.backupUri(this).isNotBlank()
        ultimoBackup.longValue = Prefs.ultimoBackup(this)
        val porArquivo = Store.figs(this).associateBy { it.arquivo }
        maisUsadas.value = Prefs.maisUsadas(this).mapNotNull { porArquivo[it] }.take(12)
    }

    // ---------- favoritas ----------

    fun abrirConectar() {
        if (tela.value != Tela.Conectar) telaAntesDeConectar = tela.value
        tela.value = Tela.Conectar
    }
    fun sairDeConectar() { if (tela.value == Tela.Conectar) tela.value = telaAntesDeConectar }

    fun conectar(numero: String) {
        if (temInternet()) Sync.pedir(manual = true, conectar = numero)
        else { Sync.mensagem.value = "Sem internet. Confira a conexão e tente de novo."; Sync.estado.value = Sync.Estado.Erro }
    }

    fun sincronizarAgora() {
        if (temInternet()) Sync.pedir(manual = true)
        else recado.value = Recado("Sem internet. Confira a conexão e tente de novo.", true, "De novo") { sincronizarAgora() }
    }

    private fun temInternet() = getSystemService(ConnectivityManager::class.java).activeNetwork != null

    fun desconectarWhatsApp() { Sync.desconectar(); atualizarListas() }

    fun restaurarRemovidas() {
        io.execute {
            val n = Store.restaurarLixeira(this)
            runOnUiThread { atualizarListas(); recado.value = Recado("$n de volta") }
        }
    }

    // ---------- busca ----------

    fun buscar(q: String): List<Fig> = Store.buscar(this, q)
    fun sugerir(texto: String, intencao: String?): List<Fig> = Store.sugerir(this, texto, intencao)
    fun colarTexto(): String = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
        .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
    fun registrarSemResultado(q: String) { Prefs.registrarSemResultado(this, q); semResultado.value = Prefs.semResultado(this) }
    fun limparHistorico() { Prefs.limparHistorico(this); recentes.value = emptyList() }

    // ---------- mandar ----------

    // salva a busca nos pacotes, pede pro whatsapp recarregar e volta pro chat
    fun enviar(q: String, resultado: List<Fig>, primeira: Fig?, conversa: Boolean = false) {
        if (enviando.value) return
        if (resultado.isEmpty() && primeira == null && q.isBlank()) return
        primeira?.let { Prefs.registrarUso(this, it.arquivo) }
        enviando.value = true
        enviandoFig.value = primeira ?: resultado.firstOrNull()
        if (!conversa) { Prefs.guardarBusca(this, q); recentes.value = Prefs.recentes(this) }
        io.execute {
            // refaz a busca na hora: se o enter vier antes da tela atualizar, nao manda o resultado antigo
            val base = if (!conversa && q.isNotBlank()) Store.buscar(this, q) else resultado
            val res = if (primeira == null) base else listOf(primeira) + base.filter { it.n != primeira.n }
            if (res.isEmpty()) { runOnUiThread { enviando.value = false; enviandoFig.value = null }; return@execute }
            if (enviandoFig.value == null) runOnUiThread { enviandoFig.value = res.first() }
            val mudou = Store.preencherPacotes(this, res, so = res.first().animada)
            runOnUiThread {
                fila.clear(); fila += mudou
                voltarDepois = true
                aoTerminar = null
                proximoPacote()
            }
        }
    }

    fun adicionarPacotes(depois: () -> Unit) {
        if (Store.arquivosDoPacote(this, Store.PACK_EST).isEmpty()) Store.preencherPacotes(this, Store.figs(this))
        fila.clear(); fila += listOf(Store.PACK_EST, Store.PACK_ANIM)
        voltarDepois = false
        aoTerminar = depois
        proximoPacote()
    }

    private fun proximoPacote() {
        val p = fila.removeFirstOrNull()
        if (p == null) {
            enviando.value = false
            enviandoFig.value = null
            pacotesOk.value = Prefs.pacoteNoWhatsApp(this, Store.PACK_EST) && Prefs.pacoteNoWhatsApp(this, Store.PACK_ANIM)
            aoTerminar?.invoke(); aoTerminar = null
            if (voltarDepois) { abrirWhatsAppSo(); finish() }
            return
        }
        val i = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").apply {
            putExtra("sticker_pack_id", p); putExtra("sticker_pack_authority", Store.AUTH)
            putExtra("sticker_pack_name", if (p == Store.PACK_ANIM) "🔍 Busca GIF" else "🔍 Busca")
        }
        Store.log(this, "pedindo add/atualizar do pacote $p")
        AutoConfirma.pedidoEm = System.currentTimeMillis()
        try { pedirPacote.launch(i) } catch (e: Exception) {
            enviando.value = false; enviandoFig.value = null
            aviso.value = "Não encontrei o WhatsApp neste celular."
        }
    }

    fun abrirWhatsAppSo() { packageManager.getLaunchIntentForPackage("com.whatsapp")?.let { startActivity(it) } }

    // ---------- backup ----------

    fun escolherArquivo() = abrirZip.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
    fun escolherBackup() = criarBackup.launch("figurinhas-backup.zip")

    fun salvarBackup() {
        salvandoBackup.value = true
        io.execute {
            val ok = Backup.salvar(this)
            runOnUiThread {
                salvandoBackup.value = false; atualizarListas()
                recado.value = if (ok) Recado("Backup salvo") else Recado("O backup não foi salvo. Escolha o lugar de novo.", true)
            }
        }
    }

    private fun importar(uri: Uri) {
        importando.value = true
        io.execute {
            val r = try {
                val n = contentResolver.openInputStream(uri)!!.use { Backup.ler(this, it) }
                Recado("$n figurinhas no app")
            } catch (e: Exception) {
                Store.log(this, "importar: $e"); Recado("Esse arquivo não é um backup do Figurinhas.", true)
            }
            runOnUiThread { importando.value = false; atualizarListas(); lerIA(); IA.agendar(this); recado.value = r }
        }
    }

    // ---------- o que o android precisa liberar ----------

    fun abrirAcessibilidade() {
        tentouAuto.value = true
        Toast.makeText(this, "Procure \"Figurinhas: confirmar pacote\" e ative", Toast.LENGTH_LONG).show()
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
    fun abrirInfoDoApp() = startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    @SuppressLint("BatteryLife")
    fun pedirBateria() = startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))

    fun pedirAvisos() {
        if (Build.VERSION.SDK_INT >= 33 && !Avisos.podeAvisar(this)) pedirNotificacao.launch(Manifest.permission.POST_NOTIFICATIONS)
        else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    fun abrirAutostart() {
        val tela = ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
        try { startActivity(Intent().setComponent(tela)) } catch (e: Exception) { abrirInfoDoApp() }
        Prefs.marcarAutostart(this)
    }

    fun pedirAtalho() {
        if (Build.VERSION.SDK_INT >= 33) {
            getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(this, BuscaTile::class.java), "Buscar figurinha", Icon.createWithResource(this, R.drawable.ic_tile), mainExecutor
            ) { r -> if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) recado.value = Recado("O atalho já está na barra") }
        } else Toast.makeText(this, "Puxe a barra de notificações, toque no lápis e arraste \"Buscar figurinha\"", Toast.LENGTH_LONG).show()
    }

    fun concluirConfiguracao() { Prefs.marcarConfigurado(this); tela.value = Tela.Busca }

    fun atualizarApp() {
        if (Updater.podeInstalar(this)) Updater.procurar(this, agora = true) else Updater.pedirPermissao(this)
    }

    // ---------- ia ----------

    val iaFeitas = mutableIntStateOf(0)
    val iaErro = mutableStateOf("")
    val temChaveIA = mutableStateOf(false)
    // null enquanto testa, depois se deu certo, e a frase pra mostrar
    val testeIA = mutableStateOf<Pair<Boolean?, String>?>(null)

    fun lerIA() {
        val n = Store.figs(this).count { IA.feita(this, it) }
        if (n != iaFeitas.intValue) { iaFeitas.intValue = n; Store.limparCache() }
        iaErro.value = Prefs.erroIA(this)
        temChaveIA.value = Prefs.chaveIA(this).isNotBlank()
    }
    fun salvarChaveIA(texto: String) {
        val k = texto.trim()
        if (k.length !in 30..200 || k.any { it.isWhitespace() }) { testeIA.value = false to "O que está copiado não parece a chave. Copie de novo na página do Google."; return }
        testeIA.value = null to "Testando com uma figurinha…"
        io.execute {
            val r = IA.testar(this, k)
            if (r.first) { Prefs.salvarChaveIA(this, k); Prefs.marcarErroIA(this, "") }
            runOnUiThread { testeIA.value = r; lerIA(); IA.agendar(this) }
        }
    }
    fun refazerIA() {
        IA.pasta(this).listFiles()?.forEach { it.delete() }
        lerIA(); IA.agendar(this)
    }

    fun diagnostico(): String = "Versão ${Updater.versaoAtual(this)} · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\n" +
        "confirmação ${autoOk.value} · bateria ${bateriaOk.value} · avisos ${avisosOk.value} · instalar ${instalarOk.value} · conectado ${conectado.value}\n\n" + Store.lerLog(this)

    companion object { @Volatile var naTela = false }
}
