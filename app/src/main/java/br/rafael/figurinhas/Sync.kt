package br.rafael.figurinhas

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// sincroniza as favoritas: o whatsapp web roda escondido dentro do app (como mais um aparelho conectado)
// e o app copia as figurinhas da aba Favoritas, com o app aberto ou fechado
@SuppressLint("StaticFieldLeak")
object Sync {
    private lateinit var a: Context
    private val principal = Handler(Looper.getMainLooper())
    private fun naTela(f: () -> Unit) { principal.post(f) }

    fun iniciar(ctx: Context) {
        a = ctx.applicationContext
        listaConversas.value = conversasRecentes()
        val pedido = PeriodicWorkRequestBuilder<Trabalho>(6, TimeUnit.HOURS).setConstraints(REDE).build()
        WorkManager.getInstance(a).enqueueUniquePeriodicWork("sincronizar", ExistingPeriodicWorkPolicy.KEEP, pedido)
    }

    private val REDE = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    // roda como trabalho do android, assim continua mesmo se a pessoa sair do app
    fun pedir(manual: Boolean, conectar: String? = null, espera: Long = 0) {
        if (web != null) { if (manual) this.manual = true; return }
        if (manual) {
            this.manual = true
            codigo.value = ""
            estado.value = if (conectar != null) Estado.Conectando else Estado.Sincronizando
            mensagem.value = ""; total.intValue = 0; feitas.intValue = 0; esperandoFavoritar.value = false
        }
        val dados = Data.Builder().putBoolean("manual", manual).putString("conectar", conectar).build()
        val pedido = OneTimeWorkRequestBuilder<Trabalho>().setInputData(dados).setInitialDelay(espera, TimeUnit.MILLISECONDS)
            .setConstraints(if (manual) Constraints.NONE else REDE).build()
        WorkManager.getInstance(a).enqueueUniqueWork("sincronizar_agora", ExistingWorkPolicy.REPLACE, pedido)
    }

    class Trabalho(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
        override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
            if (inputData.getBoolean("fundo", false)) { testarFundo(); delay(45_000); fechar(); return@withContext Result.success() }
            val numero = inputData.getString("conectar")
            if (web != null || (numero == null && !Prefs.conectado(a))) return@withContext Result.success()
            manual = inputData.getBoolean("manual", false)
            if (numero != null) conectar(numero) else sincronizar()
            try {
                // o android corta um trabalho com 10 minutos
                withTimeoutOrNull(9 * 60_000L) { while (rodando()) delay(500) }
                if (rodando()) falhar("Demorou demais. Tente de novo.")
            } finally {
                // o android interrompeu: ele mesmo tenta de novo depois
                if (rodando()) parar("interrompida pelo android")
                fechar()
            }
            if (estado.value == Estado.Erro && numero == null && !manual && runAttemptCount < 3) Result.retry() else Result.success()
        }
    }

    enum class Estado { Parado, Conectando, Conectado, Sincronizando, Processando, Pronto, Desconectado, Erro, Preparando, Enviando }

    val estado = mutableStateOf(Estado.Parado)
    val feitas = mutableIntStateOf(0)
    val total = mutableIntStateOf(0)
    val novas = mutableIntStateOf(0)
    val removidas = mutableIntStateOf(0)
    val mensagem = mutableStateOf("")
    // a aba de favoritas veio vazia: a pessoa precisa favoritar uma figurinha com o app rodando
    val esperandoFavoritar = mutableStateOf(false)
    // quem pediu: true = pela pessoa (mostra tela de espera), false = automatico (so a barrinha)
    private val manualEstado = mutableStateOf(false)
    var manual: Boolean get() = manualEstado.value; set(v) { manualEstado.value = v }
    var aoTerminar: (() -> Unit)? = null

    private val io = Executors.newSingleThreadExecutor()
    private val pasta get() = File(a.filesDir, "novas").apply { mkdirs() }
    private var conhecidos: Set<String> = emptySet()
    private var falhas = 0
    private var modo = ""
    @Volatile private var ultimoSinal = 0L
    @Volatile private var ultimoPasso = ""
    private val vigia = Handler(Looper.getMainLooper())
    private val checar = object : Runnable {
        override fun run() {
            if (estado.value != Estado.Sincronizando) return
            if (System.currentTimeMillis() - ultimoSinal > 150_000) {
                Store.log(a, "sync: travou em '$ultimoPasso'")
                falhar("O WhatsApp Web parou de responder.")
                return
            }
            vigia.postDelayed(this, 15_000)
        }
    }
    private fun sinal(passo: String? = null) { ultimoSinal = System.currentTimeMillis(); if (passo != null) ultimoPasso = passo }

    // codigo de 8 letras pra pessoa digitar no whatsapp
    val codigo = mutableStateOf("")

    private var web: WebView? = null
    private var vitrine: Presentation? = null
    private var telaVirtual: VirtualDisplay? = null
    private var quadros: ImageReader? = null

    private fun abrir(url: String) {
        if (web == null) { web = criarWeb(); esconder() }
        web!!.loadUrl(url)
    }

    // a pagina fica numa tela virtual do app: o android trata como tela de verdade e nao congela,
    // mesmo com o app fechado
    fun esconder() {
        val w = web ?: return
        if (vitrine != null) return
        soltar()
        val m = a.resources.displayMetrics
        val q = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 2)
        q.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, principal)
        val d = a.getSystemService(DisplayManager::class.java)
            .createVirtualDisplay("figurinhas", m.widthPixels, m.heightPixels, m.densityDpi, q.surface, 0)
        quadros = q; telaVirtual = d
        vitrine = Presentation(a, d.display).apply { setContentView(w); show() }
    }

    // mostra a pagina dentro do app, pra quem prefere conectar por ela
    fun mostrar(tela: Activity): WebView? {
        soltar()
        (web?.context as? MutableContextWrapper)?.baseContext = tela
        return web
    }

    private fun soltar() {
        (web?.parent as? ViewGroup)?.removeView(web)
        (web?.context as? MutableContextWrapper)?.baseContext = a
        vitrine?.dismiss(); telaVirtual?.release(); quadros?.close()
        vitrine = null; telaVirtual = null; quadros = null
    }

    private fun fechar() {
        modo = ""
        vigia.removeCallbacks(checar)
        soltar()
        web?.destroy(); web = null
    }

    private fun falhar(msg: String, novo: Estado = Estado.Erro) {
        if (!rodando()) return
        Store.log(a, "sync: $msg")
        modo = ""
        esperandoFavoritar.value = false
        mensagem.value = msg
        estado.value = novo
        aoTerminar?.invoke()
    }

    private fun caiu() {
        Prefs.marcarConectado(a, false)
        if (!manual) Avisos.mostrar(a, Avisos.RECONECTAR, "O WhatsApp desconectou", "Reconecte pra suas favoritas novas continuarem entrando sozinhas.")
        falhar("O WhatsApp desconectou este aparelho. Conecte de novo.", Estado.Desconectado)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun criarWeb(): WebView =
        WebView(MutableContextWrapper(a)).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            // pagina de computador num celular: comeca afastada pra caber o QR e o link do numero
            setInitialScale(60)
            // o whatsapp web so abre em navegador de computador
            val chrome = Regex("Chrome/[\\d.]+").find(WebSettings.getDefaultUserAgent(a))?.value ?: "Chrome/126.0.0.0"
            settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
            CookieManager.getInstance().setAcceptCookie(true)
            addJavascriptInterface(Ponte(), "FigAndroid")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    if (modo == "conectar") {
                        view.evaluateJavascript(JS_ESPERA_LOGIN, null)
                        view.evaluateJavascript(JS_CODIGO.replace("@NUM@", org.json.JSONObject.quote(numero)), null)
                    }
                    if (modo == "sincronizar") { modo = "rodando"; view.evaluateJavascript(JS_COLETA.replace("@GANCHO@", JS_GANCHO), null) }
                    if (modo == "preparar" && url.startsWith("https://web.whatsapp.com")) view.evaluateJavascript(JS_PRONTO.replace("@GANCHO@", JS_GANCHO), null)
                }
                override fun onReceivedError(view: WebView, r: WebResourceRequest, e: WebResourceError) {
                    if (r.isForMainFrame) falhar("Sem internet. Confira a conexão e tente de novo.")
                }
            }
        }

    // ---------- mandar figurinha com som pelo whatsapp web ----------
    val enviandoPara = mutableStateOf("")
    private var webPronto = false
    private var envioPendente: (() -> Unit)? = null
    private var aoEnviar: ((Boolean, String) -> Unit)? = null
    private val tempoEnvio = Runnable { terminarEnvio(false, "O WhatsApp Web demorou demais pra responder.") }

    val listaConversas = mutableStateOf<List<String>>(emptyList())

    fun webAtivo() = rodando() || estado.value == Estado.Preparando || estado.value == Estado.Enviando

    // abre o whatsapp web por tras assim que a pessoa toca numa figurinha com som, pra ganhar tempo
    fun preparar() {
        if (webAtivo() || Prefs.meuNumero(a).isBlank()) return
        webPronto = false
        estado.value = Estado.Preparando
        modo = "preparar"
        abrir("https://web.whatsapp.com/send?phone=${Prefs.meuNumero(a)}")
    }

    fun largar() {
        if (estado.value != Estado.Preparando) return
        webPronto = false; envioPendente = null
        fechar()
        estado.value = Estado.Parado
    }

    fun conversasRecentes(): List<String> = try {
        val arr = org.json.JSONArray(a.getSharedPreferences("p", Activity.MODE_PRIVATE).getString("conversas", "[]"))
        (0 until arr.length()).map { arr.getString(it) }
    } catch (e: Exception) { emptyList() }

    // alvo vazio = conversa com voce mesmo
    fun enviarComSom(f: Fig, alvo: String, fim: (Boolean, String) -> Unit) {
        if (rodando()) { fim(false, "Espere a sincronização terminar."); return }
        if (Prefs.meuNumero(a).isBlank()) { fim(false, "Conecte o WhatsApp nos Ajustes primeiro."); return }
        aoEnviar = fim
        enviandoPara.value = alvo
        Store.log(a, "envio com som: ${f.id}")
        val js = JS_ENVIAR.replace("@GANCHO@", JS_GANCHO).replace("@ALVO@", org.json.JSONObject.quote(alvo)).replace("@ID@", org.json.JSONObject.quote(f.id))
        val rodar = { modo = "enviando"; web?.evaluateJavascript(js, null); Unit }
        val estava = estado.value
        estado.value = Estado.Enviando
        vigia.removeCallbacks(tempoEnvio); vigia.postDelayed(tempoEnvio, 120_000)
        if (webPronto) rodar()
        else {
            envioPendente = rodar
            if (estava != Estado.Preparando) { webPronto = false; modo = "preparar"; abrir("https://web.whatsapp.com/send?phone=${Prefs.meuNumero(a)}") }
        }
        idEnvio = f.id
    }
    private var idEnvio = ""

    private fun terminarEnvio(ok: Boolean, msg: String) {
        vigia.removeCallbacks(tempoEnvio)
        if (estado.value != Estado.Enviando) return
        Store.log(a, "envio com som: ${if (ok) "ok" else "falhou"} $msg")
        webPronto = false; envioPendente = null
        fechar()
        estado.value = Estado.Parado
        val cb = aoEnviar; aoEnviar = null
        cb?.invoke(ok, msg)
    }

    fun rodando() = estado.value in setOf(Estado.Conectando, Estado.Sincronizando, Estado.Processando)

    private var numero = ""

    // preenche o numero na pagina de conexao e traz o codigo pra tela do app
    private fun conectar(num: String) {
        numero = num
        codigo.value = ""
        estado.value = Estado.Conectando
        mensagem.value = ""
        modo = "conectar"
        Store.log(a, "conectar: comecou")
        abrir("https://web.whatsapp.com/")
    }

    private fun sincronizar() {
        conhecidos = Store.figs(a).map { it.id }.filter { it.isNotBlank() }.toSet()
        feitas.intValue = 0; total.intValue = 0; novas.intValue = 0; removidas.intValue = 0; falhas = 0
        esperandoFavoritar.value = false
        pasta.listFiles()?.forEach { it.delete() }
        estado.value = Estado.Sincronizando
        mensagem.value = "Abrindo o WhatsApp Web…"
        modo = "sincronizar"
        Store.log(a, "sync: comecou" + if (manual) "" else " sozinha")
        esconder()
        sinal("abrindo o WhatsApp Web"); vigia.removeCallbacks(checar); vigia.postDelayed(checar, 15_000)
        abrir("https://web.whatsapp.com/send?phone=${Prefs.meuNumero(a)}")
    }

    // so nos testes: ve se a tela virtual desenha e conta o tempo com o app fechado e a tela apagada
    fun pedirTeste() {
        val dados = Data.Builder().putBoolean("fundo", true).build()
        WorkManager.getInstance(a).enqueue(OneTimeWorkRequestBuilder<Trabalho>().setInputData(dados).build())
    }

    private fun testarFundo() {
        abrir("about:blank")
        principal.postDelayed({
            web?.evaluateJavascript("""(function(){ var q = 0, t = 0, v = 0;
  (function f(){ q++; requestAnimationFrame(f); })(); setInterval(function(){ t++; }, 100);
  new IntersectionObserver(function(e){ v += e.length; }).observe(document.body);
  var n = 0; setInterval(function(){ n++; FigAndroid.log('fundo ' + n * 5 + 's quadros=' + q + ' relogio=' + t + ' visto=' + v + ' ' + document.visibilityState); q = 0; t = 0; }, 5000); })()""", null)
        }, 1500)
    }

    fun cancelar() {
        WorkManager.getInstance(a).cancelUniqueWork("sincronizar_agora")
        parar("cancelada")
    }

    private fun parar(motivo: String) {
        fechar()
        esperandoFavoritar.value = false
        estado.value = Estado.Parado
        mensagem.value = ""
        Store.log(a, "sync: $motivo")
    }

    fun desconectar() {
        fechar()
        WebStorage.getInstance().deleteAllData()
        CookieManager.getInstance().removeAllCookies(null)
        Prefs.marcarConectado(a, false); Prefs.salvarNumero(a, "")
        estado.value = Estado.Parado
    }

    class Ponte {
        @JavascriptInterface fun log(m: String) { sinal(m); Store.log(a, "sync: $m") }
        @JavascriptInterface fun conectou(jid: String) {
            // jid vem tipo 554797048612:12@c.us
            val num = jid.trim('"').substringBefore(':').substringBefore('@').filter { it.isDigit() }
            Store.log(a, "sync: conectado")
            Prefs.salvarNumero(a, num); Prefs.marcarConectado(a, true)
            naTela { estado.value = Estado.Conectado; sincronizar() }
        }
        @JavascriptInterface fun codigo(c: String) { Store.log(a, "conectar: codigo pronto"); naTela { codigo.value = c } }
        @JavascriptInterface fun codigoFalhou(m: String) {
            Store.log(a, "conectar: falhou $m")
            naTela {
                falhar(when (m) {
                    "limite" -> "O WhatsApp pediu pra esperar um pouco antes de tentar de novo."
                    "pagina" -> "O WhatsApp Web não abriu. Tente de novo."
                    else -> "O WhatsApp não aceitou esse número. Confira o DDD e o número."
                })
            }
        }
        @JavascriptInterface fun estado(s: String) {
            Store.log(a, "sync: estado $s")
            naTela {
                when (s) {
                    "desconectado" -> caiu()
                    "demorou" -> falhar("O WhatsApp Web demorou pra abrir. Tente de novo.")
                    "sem_favoritas" -> falhar("Não achei suas favoritas. Favorite uma figurinha no WhatsApp e tente de novo.")
                    "favoritas_vazias" -> falhar("O WhatsApp ainda não mandou suas favoritas. Favorite uma figurinha e tente de novo.")
                    else -> falhar("O WhatsApp Web mudou alguma coisa e não achei as figurinhas.")
                }
            }
        }
        @JavascriptInterface fun pronto(conversas: String) {
            Store.log(a, "whatsapp web pronto pra mandar")
            a.getSharedPreferences("p", Activity.MODE_PRIVATE).edit().putString("conversas", conversas).apply()
            naTela {
                listaConversas.value = conversasRecentes()
                webPronto = true
                envioPendente?.let { envioPendente = null; it() }
            }
        }
        @JavascriptInterface fun envio(r: String) {
            naTela {
                if (estado.value == Estado.Preparando) { if (r == "desconectado") Prefs.marcarConectado(a, false); largar(); return@naTela }
                when {
                    r == "ok" -> terminarEnvio(true, "")
                    r == "desconectado" -> { Prefs.marcarConectado(a, false); terminarEnvio(false, "O WhatsApp Web desconectou. Conecte de novo nos Ajustes.") }
                    r == "sem_conversa" -> terminarEnvio(false, "Não achei uma conversa com esse nome no WhatsApp Web.")
                    r == "conversa_errada" -> terminarEnvio(false, "Abriu outra conversa, então não mandei nada.")
                    r == "sem_mensagem" -> terminarEnvio(false, "Pra mandar com som, ela precisa estar uma vez na conversa com você mesmo. No WhatsApp, mande essa figurinha pra você (pela aba de favoritas) e tente de novo.")
                    r == "conversa_ambigua" -> terminarEnvio(false, "Achei mais de uma conversa com esse nome. Escreva o nome completo.")
                    r == "sem_encaminhar" || r == "sem_busca" || r == "sem_botao_enviar" -> terminarEnvio(false, "O WhatsApp Web não mostrou o botão de encaminhar ($r). Me mande o diagnóstico.")
                    else -> terminarEnvio(false, "Não deu pra mandar ($r).")
                }
            }
        }
        // o whatsapp web mostrou uma versao maior da figurinha do que a guardada no app
        @JavascriptInterface fun trocar(h: String, b64: String) {
            val f = Store.figs(a).firstOrNull { it.id == h } ?: return
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val dest = File(Store.dir(a), f.arquivo)
            if (bytes.size <= dest.length()) return
            if (f.animada == animada(bytes)) {
                dest.writeBytes(if (f.animada) bytes else paraPacote(bytes) ?: bytes)
                Store.log(a, "sync: troquei $h por uma versao maior (${bytes.size}B)")
                naTela { ImgCache.limpar() }
            }
        }
        @JavascriptInterface fun vazio() { sinal("esperando favoritas"); naTela { esperandoFavoritar.value = true; mensagem.value = "Esperando suas favoritas chegarem…" } }
        @JavascriptInterface fun mensagem(m: String) { sinal(m); Store.log(a, "sync: $m"); naTela { mensagem.value = m } }
        @JavascriptInterface fun total(n: Int) { sinal("copiando"); naTela { esperandoFavoritar.value = false; total.intValue = n } }
        @JavascriptInterface fun conhece(h: String): Boolean = h in conhecidos
        @JavascriptInterface fun existe(h: String) { sinal(); naTela { feitas.intValue++ } }
        @JavascriptInterface fun falhou() { sinal(); falhas++; naTela { feitas.intValue++ } }
        @JavascriptInterface fun nova(h: String, b64: String) {
            sinal()
            File(pasta, "$h.webp").writeBytes(Base64.decode(b64, Base64.DEFAULT))
            naTela { feitas.intValue++; novas.intValue++ }
        }
        @JavascriptInterface fun marcaSom(h: String) { sinal(); Store.marcarSom(a, h) }
        @JavascriptInterface fun precisaSom(h: String): Boolean = !File(Store.dir(a), "$h.som").exists()
        @JavascriptInterface fun som(h: String, b64: String, tipo: String) {
            sinal()
            File(Store.dir(a), "$h.som").writeBytes(Base64.decode(b64, Base64.DEFAULT))
            Store.marcarSom(a, h)
            Store.log(a, "sync: audio de $h salvo ($tipo)")
        }
        @JavascriptInterface fun fim(lista: String) {
            val ordem = lista.split(',').filter { it.isNotBlank() }
            if (ordem.isNotEmpty()) File(a.filesDir, "ordem_favoritas.txt").writeText(ordem.joinToString("\n"))
            val vistas = ordem.toSet()
            naTela { estado.value = Estado.Processando; mensagem.value = "Descrevendo as figurinhas novas…" }
            io.execute { processar(vistas) }
        }
        @JavascriptInterface fun erro(e: String) {
            Store.log(a, "sync: erro $e")
            naTela { falhar("A sincronização parou no meio.") }
        }
    }

    private fun processar(vistas: Set<String>) {
        try {
            val chegaram = mutableListOf<Fig>()
            val novasFiles = pasta.listFiles()?.filter { it.name.endsWith(".webp") } ?: emptyList()
            for ((i, f) in novasFiles.withIndex()) {
                naTela { mensagem.value = "Descrevendo figurinha ${i + 1} de ${novasFiles.size}…" }
                val id = f.nameWithoutExtension
                val bytes = f.readBytes()
                val anim = animada(bytes)
                val nome = "${id}_${if (anim) "a" else "s"}.webp"
                val destino = File(Store.dir(a), nome)
                if (anim) destino.writeBytes(bytes) else destino.writeBytes(paraPacote(bytes) ?: bytes)
                val bmp = primeiroQuadro(destino)
                val (texto, tags) = if (bmp != null) Descrever.descrever(bmp) else ("" to "")
                chegaram += Fig(0, nome, anim, texto, tags.ifBlank { "figurinha" } + if (anim) " animada" else "", id, "celular")
                f.delete()
            }
            // o whatsapp web de um aparelho recem conectado so conhece as favoritas mexidas depois da conexao,
            // entao a lista dele nao serve pra apagar o resto. So sai daqui o que ja apareceu no web antes e sumiu,
            // e mesmo assim vai pra lixeira (da pra restaurar nos ajustes)
            var tiradas = 0
            val arqVistos = File(a.filesDir, "vistos_no_web.txt")
            val jaVistos = if (arqVistos.exists()) arqVistos.readLines().filter { it.isNotBlank() }.toMutableSet() else mutableSetOf()
            if (falhas == 0 && vistas.isNotEmpty()) {
                val atuais = Store.figs(a)
                val sairiam = atuais.filter { it.id.isNotBlank() && it.id in jaVistos && it.id !in vistas }
                if (sairiam.size > 3 && sairiam.size > atuais.size * 0.3) {
                    Store.log(a, "sync: ${sairiam.size} sairiam de uma vez, nao removi nada por seguranca")
                } else if (sairiam.isNotEmpty()) {
                    Store.paraLixeira(a, sairiam)
                    Store.mudar(a) { l -> l.filter { f -> sairiam.none { it.arquivo == f.arquivo } } }
                    tiradas = sairiam.size
                }
                jaVistos.addAll(vistas)
                arqVistos.writeText(jaVistos.joinToString("\n"))
            }
            // junta so no fim: a ia pode ter mexido na lista enquanto isso
            Store.mudar(a) { l -> var n = l.maxOfOrNull { it.n } ?: 0; l + chegaram.map { it.copy(n = ++n) } }
            Prefs.marcarSync(a)
            Avisos.tirar(a, Avisos.RECONECTAR)
            Store.log(a, "sync: fim, ${novasFiles.size} novas, $tiradas removidas, $falhas falhas")
            naTela {
                removidas.intValue = tiradas
                estado.value = Estado.Pronto
                val n = chegaram.size
                mensagem.value = when {
                    n > 0 -> "$n ${if (n == 1) "favorita nova" else "favoritas novas"}"
                    tiradas > 0 -> "$tiradas ${if (tiradas == 1) "removida" else "removidas"}"
                    else -> "Tudo em dia"
                }
                aoTerminar?.invoke()
                IA.agendar(a)
                Ouvir.pendentes(a)
            }
        } catch (e: Exception) {
            Store.log(a, "sync: erro ao processar ${e.message}")
            naTela { falhar("Não deu pra guardar as figurinhas novas.") }
        }
        modo = ""
    }

    private fun animada(b: ByteArray): Boolean = String(b, 0, minOf(b.size, 200), Charsets.ISO_8859_1).contains("ANIM")

    private fun primeiroQuadro(f: File): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
    } catch (e: Exception) { null }

    // figurinha estatica fora do padrao (tamanho ou peso) e refeita em 512x512 ate 100KB
    private fun paraPacote(b: ByteArray): ByteArray? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        if (o.outWidth == 512 && o.outHeight == 512 && b.size <= 100_000) return null
        val src = BitmapFactory.decodeByteArray(b, 0, b.size) ?: return null
        val esc = 512f / maxOf(src.width, src.height)
        val w = (src.width * esc).toInt().coerceAtLeast(1); val h = (src.height * esc).toInt().coerceAtLeast(1)
        val tela = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        Canvas(tela).drawBitmap(Bitmap.createScaledBitmap(src, w, h, true), (512 - w) / 2f, (512 - h) / 2f, null)
        @Suppress("DEPRECATION")
        val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        for (q in listOf(90, 75, 60, 45, 30)) {
            val out = ByteArrayOutputStream(); tela.compress(fmt, q, out)
            if (out.size() <= 100_000) return out.toByteArray()
        }
        return null
    }

    // preenche o numero, avanca e fica de olho no codigo
    private const val JS_CODIGO = """
(async function(){
  if (window.__figCodigo) return; window.__figCodigo = true;
  var A = window.FigAndroid, NUM = @NUM@;
  var dormir = function(ms){ return new Promise(function(r){ setTimeout(r, ms); }); };
  async function esperar(fn, ms){ var t0 = Date.now(); while (Date.now() - t0 < ms){ var v = fn(); if (v) return v; await dormir(300); } return null; }
  var id = function(n){ return document.querySelector('[data-testid="' + n + '"]'); };
  var dentro = function(){ return document.querySelector('#pane-side'); };
  var parou = function(onde){
    var ids = Array.prototype.map.call(document.querySelectorAll('[data-testid]'), function(e){ return e.getAttribute('data-testid'); });
    A.log('sem ' + onde + ' | ' + ids.slice(0, 15).join(' ') + ' | ' + document.body.innerText.slice(0, 160).replace(/\s+/g, ' '));
    A.codigoFalhou('pagina');
  };
  var link = await esperar(function(){ return dentro() || id('phone-number-input') || id('link_device_qr_phone_number_link') || id('link_device_qr_phone_number_shortcut_link'); }, 60000);
  if (dentro()) return;
  if (!link) { parou('link'); return; }
  // a pagina ignora o toque enquanto termina de carregar, entao insiste, trocando de link
  var vez = 0, campo = null;
  while (!campo && vez < 20) {
    var alvo = id(vez++ % 2 ? 'link_device_qr_phone_number_shortcut_link' : 'link_device_qr_phone_number_link');
    if (alvo) alvo.click();
    campo = await esperar(function(){ return id('phone-number-input'); }, 1200);
  }
  if (!campo) { parou('campo'); return; }
  campo.focus();
  Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(campo, '+' + NUM);
  campo.dispatchEvent(new Event('input', {bubbles: true}));
  await dormir(800);
  var tela = id('link-device-phone-number-entry-screen');
  var avancar = id('link-device-phone-number-entry-next-button') || Array.prototype.slice.call((tela || document).querySelectorAll('button:not([data-testid])')).pop();
  if (!avancar) { parou('botao'); return; }
  var antes = tela ? tela.innerText : '';
  avancar.click();
  var ultimo = '', t0 = Date.now();
  while (!dentro()) {
    var c = document.querySelector('[data-link-code]');
    var novo = c ? c.getAttribute('data-link-code').replace(/[^A-Za-z0-9]/g, '') : '';
    if (novo && novo !== ultimo) { ultimo = novo; A.codigo(novo); }
    if (id('link_device_phone_number_rate_limit_qr_button')) { A.codigoFalhou('limite'); return; }
    // continua na tela do numero e apareceu um texto a mais: e o motivo da recusa
    var agora = tela && tela.isConnected ? tela.innerText : '';
    if (!ultimo && agora.length > antes.length && Date.now() - t0 > 2000) {
      var linhas = antes.split('\n'), motivo = agora.split('\n').filter(function(l){ return linhas.indexOf(l) < 0; }).join(' ').trim();
      A.codigoFalhou(/again|later|many|tarde|novamente|tentativas/i.test(motivo) ? 'limite' : motivo); return;
    }
    if (!ultimo && Date.now() - t0 > 45000) { parou('resposta'); return; }
    var velho = id('link_device_phone_code_expired_refresh_button');
    if (velho) velho.click();
    await dormir(700);
  }
})();
"""

        // espera o login na tela de conexao e pega o proprio numero salvo pelo whatsapp web
        private const val JS_ESPERA_LOGIN = """
(function(){
  if (window.__figEspera) return; window.__figEspera = true;
  var t = setInterval(function(){
    var lista = document.querySelector('#pane-side');
    if (!lista) return;
    var jid = localStorage.getItem('last-wid-md') || localStorage.getItem('last-wid') || '';
    if (!jid) return;
    clearInterval(t); FigAndroid.conectou(jid);
  }, 1500);
})();
"""

        // abre o painel de figurinhas na conversa consigo mesmo, vai na aba Favoritas e copia cada uma
        private const val JS_GANCHO = """
if (!window.__figGancho) {
  window.__figGancho = true; window.__figBlobs = [];
  var criar = URL.createObjectURL;
  URL.createObjectURL = function(b){ var u = criar.apply(this, arguments); try { if (b && b.size) { window.__figBlobs.push({u: u, b: b, t: Date.now()}); if (window.__figBlobs.length > 500) window.__figBlobs.shift(); } } catch(e){} return u; };
  var tocar = HTMLMediaElement.prototype.play;
  HTMLMediaElement.prototype.play = function(){ try { this.muted = true; this.volume = 0; } catch(e){} return tocar.apply(this, arguments); };
}
window.__figDesde = function(t, re){ return window.__figBlobs.filter(function(x){ return x.t >= t && re.test(x.b.type || ''); }); };
window.__figB64 = async function(b){ var u8 = new Uint8Array(await b.arrayBuffer()), s = ''; for (var j = 0; j < u8.length; j += 32768) s += String.fromCharCode.apply(null, u8.subarray(j, j + 32768)); return btoa(s); };
window.__figHash = async function(u8){ var dg = new Uint8Array(await crypto.subtle.digest('SHA-256', u8)); return Array.prototype.slice.call(dg, 0, 8).map(function(x){ return x.toString(16).padStart(2, '0'); }).join(''); };
window.__figRotulos = function(el){ return Array.prototype.slice.call(el.querySelectorAll('[aria-label],[data-icon],[title],img[alt]')).map(function(e){ return (e.getAttribute('aria-label') || e.getAttribute('data-icon') || e.getAttribute('title') || e.getAttribute('alt') || '').slice(0, 40); }).filter(function(x){ return x; }).join('|'); };
// toca o som de uma mensagem (mudo) e devolve o audio que o whatsapp web decifrou.
// o audio pode ter sido criado antes (quando a mensagem apareceu), entao escolhe o mais perto da imagem dela
window.__figUsados = window.__figUsados || {};
window.__figSomDaMensagem = async function(msg){
  var im = msg.querySelector('img');
  var daImg = im ? window.__figBlobs.find(function(x){ return x.u === im.src; }) : null;
  var bt = Array.prototype.slice.call(msg.querySelectorAll('[aria-label],[data-icon]')).find(function(e){ return /som|sound|audio|áudio|play|reproduz|tocar|mute|mudo|volume|speaker/i.test((e.getAttribute('aria-label') || '') + ' ' + (e.getAttribute('data-icon') || '')); });
  if (bt) (bt.closest('button,[role=button]') || bt).click();
  await new Promise(function(r){ setTimeout(r, 3000); });
  var livres = function(re){ return window.__figBlobs.filter(function(x){ return re.test(x.b.type || '') && !window.__figUsados[x.u]; }); };
  var c = livres(/audio|ogg|opus|aac|mpeg/i);
  if (!c.length) c = livres(/video|mp4/i);
  if (!c.length) return null;
  var ref = daImg ? daImg.t : Date.now();
  c.sort(function(x, y){ return Math.abs(x.t - ref) - Math.abs(y.t - ref); });
  window.__figUsados[c[0].u] = 1;
  return c[0].b;
};
"""

        private const val JS_PRONTO = """
(async function(){
  var A = window.FigAndroid;
  @GANCHO@
  var dormir = function(ms){ return new Promise(function(r){ setTimeout(r, ms); }); };
  for (var i = 0; i < 180; i++) {
    if (document.querySelector('#pane-side')) break;
    if (i > 20 && document.querySelector('canvas') && !document.querySelector('#pane-side')) { A.envio('desconectado'); return; }
    await dormir(500);
  }
  await dormir(1500);
  var nomes = [];
  Array.prototype.slice.call(document.querySelectorAll('#pane-side [role="row"], #pane-side [role="listitem"]')).forEach(function(r){
    var s = r.querySelector('span[title]'); var n = s && s.getAttribute('title');
    if (n && nomes.indexOf(n) < 0 && nomes.length < 12) nomes.push(n);
  });
  A.pronto(JSON.stringify(nomes));
})();
"""

        private const val JS_ENVIAR = """
(async function(){
  var A = window.FigAndroid, ALVO = @ALVO@, ID = @ID@;
  @GANCHO@
  var dormir = function(ms){ return new Promise(function(r){ setTimeout(r, ms); }); };
  async function esperar(fn, ms){ var t0 = Date.now(); while (Date.now() - t0 < ms){ try { var v = fn(); if (v) return v; } catch(e){} await dormir(300); } return null; }
  var hashes = {};
  async function hashDe(im){ if (hashes[im.src]) return hashes[im.src]; var h = await window.__figHash(new Uint8Array(await (await (await fetch(im.src)).blob()).arrayBuffer())); hashes[im.src] = h; return h; }
  try {
    var rodape = await esperar(function(){ return document.querySelector('#main footer'); }, 40000);
    if (!rodape) { A.envio('sem_rodape'); return; }
    await dormir(1200);
    A.log('envio: conversa com voce aberta, procurando a figurinha com som');
    // procura de baixo pra cima, subindo a conversa algumas vezes
    var msg = null;
    for (var volta = 0; volta < 10 && !msg; volta++) {
      var msgs = Array.prototype.slice.call(document.querySelectorAll('#main [data-id]')).reverse();
      for (var k = 0; k < msgs.length && !msg; k++) {
        var im = msgs[k].querySelector('img');
        if (!im || im.src.indexOf('blob:') !== 0) continue;
        if (!/sound|som|áudio|audio/i.test(window.__figRotulos(msgs[k]))) continue;
        if (await hashDe(im) === ID) msg = msgs[k];
      }
      if (!msg && msgs.length) { msgs[msgs.length - 1].scrollIntoView({block: 'start'}); await dormir(1800); }
    }
    if (!msg) { A.envio('sem_mensagem'); return; }
    msg.scrollIntoView({block: 'center'}); await dormir(500);
    // aproveita pra pegar o audio (fica mudo), pra busca pelo que e falado
    if (A.precisaSom(ID)) {
      try { var som = await window.__figSomDaMensagem(msg); if (som) A.som(ID, await window.__figB64(som), som.type || ''); else A.log('envio: audio nao veio'); } catch(e3) { A.log('envio: audio falhou ' + e3); }
    }
    var linha = msg.closest('[role="row"]') || msg;
    ['mouseover', 'mouseenter', 'mousemove'].forEach(function(ev){ msg.dispatchEvent(new MouseEvent(ev, {bubbles: true})); });
    await dormir(700);
    var enc = Array.prototype.slice.call(linha.querySelectorAll('[aria-label]')).find(function(e){ return /forward|encaminh/i.test(e.getAttribute('aria-label')); });
    if (enc) { (enc.closest('button,[role=button]') || enc).click(); }
    else {
      var menu = Array.prototype.slice.call(linha.querySelectorAll('[aria-label]')).find(function(e){ return /context menu|menu de contexto|more options|mais op|^menu$/i.test(e.getAttribute('aria-label')); });
      if (!menu) { A.log('envio: rotulos da linha ' + window.__figRotulos(linha)); A.envio('sem_encaminhar'); return; }
      (menu.closest('button,[role=button]') || menu).click();
      var item = await esperar(function(){ return Array.prototype.slice.call(document.querySelectorAll('li, [role="menuitem"], [role="button"]')).find(function(e){ return /^(forward|encaminhar)/i.test((e.textContent || '').trim()); }); }, 5000);
      if (!item) { A.envio('sem_encaminhar'); return; }
      item.click();
    }
    var dlg = await esperar(function(){ return document.querySelector('[role="dialog"]'); }, 8000);
    if (!dlg) { A.envio('sem_encaminhar'); return; }
    await dormir(800);
    var caixa = dlg.querySelector('[contenteditable="true"]') || dlg.querySelector('input[type="text"], input:not([type])');
    if (!caixa) { A.log('envio: dialogo ' + window.__figRotulos(dlg)); A.envio('sem_busca'); return; }
    caixa.focus();
    if (caixa.isContentEditable) document.execCommand('insertText', false, ALVO);
    else { var set = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set; set.call(caixa, ALVO); caixa.dispatchEvent(new Event('input', {bubbles: true})); }
    await dormir(1800);
    var alvoMin = ALVO.toLowerCase();
    var nomes = function(){ return Array.prototype.slice.call(dlg.querySelectorAll('span[title]')).filter(function(s){ return s.getAttribute('title').trim().length; }); };
    var certo = await esperar(function(){ return nomes().find(function(s){ return s.getAttribute('title').trim().toLowerCase() === alvoMin; }); }, 6000);
    if (!certo) {
      var parecidos = nomes().filter(function(s){ return s.getAttribute('title').toLowerCase().indexOf(alvoMin) >= 0; });
      var unicos = parecidos.map(function(s){ return s.getAttribute('title'); }).filter(function(v, i, arr){ return arr.indexOf(v) === i; });
      if (unicos.length === 1) certo = parecidos[0];
      else { A.log('envio: ' + unicos.length + ' conversas parecidas'); A.envio(unicos.length ? 'conversa_ambigua' : 'sem_conversa'); return; }
    }
    A.log('envio: escolhi a conversa');
    (certo.closest('[role="listitem"],[role="row"],[role="checkbox"],[role="button"],button') || certo).click();
    await dormir(900);
    var mandar = await esperar(function(){
      var d = document.querySelector('[role="dialog"]') || document;
      return Array.prototype.slice.call(d.querySelectorAll('[aria-label],[data-icon]')).find(function(e){ return /^(send|enviar)$/i.test((e.getAttribute('aria-label') || '').trim()) || /^(send|wds-ic-send-filled)$/.test(e.getAttribute('data-icon') || ''); });
    }, 6000);
    if (!mandar) { A.log('envio: dialogo ' + window.__figRotulos(document.querySelector('[role="dialog"]') || document.body).slice(0, 300)); A.envio('sem_botao_enviar'); return; }
    (mandar.closest('button,[role=button]') || mandar).click();
    var fechou = await esperar(function(){ return !document.querySelector('[role="dialog"]'); }, 8000);
    A.log('envio: ' + (fechou ? 'encaminhada' : 'dialogo nao fechou'));
    A.envio('ok');
  } catch(e) { A.envio('erro: ' + e); }
})();
"""

        private const val JS_COLETA = """
(async function(){
  var A = window.FigAndroid;
  @GANCHO@
  var dormir = function(ms){ return new Promise(function(r){ setTimeout(r, ms); }); };
  async function esperar(fn, ms){ var t0 = Date.now(); while (Date.now() - t0 < ms){ try { var v = fn(); if (v) return v; } catch(e){} await dormir(400); } return null; }
  function porRotulo(re, raiz){ return Array.prototype.slice.call((raiz||document).querySelectorAll('[aria-label]')).find(function(e){ return re.test(e.getAttribute('aria-label')); }); }
  try {
    A.mensagem('Entrando no WhatsApp Web…');
    A.log('esperando a conversa abrir');
    var rodape = await esperar(function(){ return document.querySelector('footer') || document.querySelector('[data-testid="link-device-qr-code"]'); }, 90000);
    if (rodape && !document.querySelector('footer')) rodape = null;
    if (!rodape) {
      if (document.querySelector('canvas,[data-testid="link-device-qr-code"],[data-testid="link_device_qr_phone_number_link"]')) { A.estado('desconectado'); return; }
      if (!document.querySelector('#pane-side')) { A.estado('demorou'); return; }
      A.estado('sem_conversa'); return;
    }
    A.mensagem('Abrindo suas favoritas…');
    var emoji = await esperar(function(){ return porRotulo(/emoji/i, rodape); }, 20000);
    if (!emoji) { A.estado('sem_botao_emoji'); return; }
    // aparelho recem conectado pode demorar pra receber a lista de favoritas: tenta algumas vezes
    var fav = null;
    for (var tent = 0; tent < 5 && !fav; tent++) {
      if (tent > 0) { A.mensagem('Esperando o WhatsApp mandar suas favoritas… (' + (tent + 1) + '/5)'); emoji.click(); await dormir(4000); }
      emoji.click(); await dormir(1500);
      var aba = await esperar(function(){ return Array.prototype.slice.call(document.querySelectorAll('[role="tab"]')).find(function(e){ return /sticker|figurinha|pegatina/i.test((e.getAttribute('aria-label')||'') + e.textContent); }); }, 20000);
      if (!aba) { A.estado('sem_aba_figurinhas'); return; }
      aba.click(); await dormir(2500);
      A.log('procurando favoritas, tentativa ' + (tent + 1));
      fav = await esperar(function(){ return Array.prototype.slice.call(document.querySelectorAll('button[aria-label]')).find(function(e){ return /^(favorite|favorites|favorita|favoritas|favorito|favoritos)$/i.test(e.getAttribute('aria-label').trim()); }); }, 15000);
    }
    if (!fav) { A.estado('sem_favoritas'); return; }
    fav.click(); await dormir(3000);
    var itens = function(){ return Array.prototype.slice.call(document.querySelectorAll('[data-testid="sticker-item"]')); };
    var lista = itens();
    // aparelho novo pode abrir com a aba vazia ate o whatsapp mandar a lista; espera e pede pra favoritar uma
    var inicio = Date.now(), avisou = false;
    while (lista.length === 0 && Date.now() - inicio < 300000) {
      var passou = Math.round((Date.now() - inicio) / 1000);
      if (passou > 25 && !avisou) { avisou = true; A.vazio(); }
      A.log('favoritas ainda vazias (' + passou + 's)');
      await dormir(5000);
      if (passou % 30 < 5) { fav.click(); await dormir(1500); }
      lista = itens();
    }
    if (lista.length === 0) { A.estado('favoritas_vazias'); return; }
    var antes = -1;
    for (var k = 0; k < 10 && lista.length !== antes; k++){ antes = lista.length; await dormir(800); lista = itens(); }
    A.total(lista.length);
    A.mensagem('Copiando favoritas…');
    var vistas = {}, amostras = 0;
    for (var i = 0; i < lista.length; i++){
      var it = lista[i];
      it.scrollIntoView({block: 'center'});
      var img = await esperar(function(){ var x = it.querySelector('img'); return (x && x.complete && x.naturalWidth > 0 && x.src.indexOf('blob:') === 0) ? x : null; }, 8000);
      if (!img){ A.log('figurinha ' + (i + 1) + ' nao carregou'); A.falhou(); continue; }
      var b = await (await fetch(img.src)).blob();
      var u8 = new Uint8Array(await b.arrayBuffer());
      var dg = new Uint8Array(await crypto.subtle.digest('SHA-256', u8));
      var h = Array.prototype.slice.call(dg, 0, 8).map(function(x){ return x.toString(16).padStart(2, '0'); }).join('');
      var rot = window.__figRotulos(it);
      var midia = it.querySelector('audio[src],video[src],source[src]');
      var comSom = !!(midia || /som|sound|audio|áudio|volume|speaker/i.test(rot + ' ' + (it.getAttribute('aria-label') || '')));
      var pequena = img.naturalWidth < 400;
      if (comSom || pequena) {
        // passa o mouse por cima: o whatsapp web pode carregar a versao completa (e o audio) so nessa hora
        var t0 = Date.now();
        ['mouseover', 'mouseenter', 'pointerover', 'pointerenter'].forEach(function(ev){ img.dispatchEvent(new MouseEvent(ev, {bubbles: true})); });
        await dormir(1800);
        var novosB = window.__figDesde(t0, /./);
        var dentro = it.querySelector('audio[src],video[src],source[src]');
        if (!midia && dentro) midia = dentro;
        var maior = window.__figDesde(t0, /image|webp/i).sort(function(x, y){ return y.b.size - x.b.size; })[0];
        if (maior && maior.b.size > u8.length) A.trocar(h, await window.__figB64(maior.b));
        var sons = window.__figDesde(t0, /audio|video|ogg|mpeg|mp4|opus|aac/i);
        if (sons.length && A.precisaSom(h)) { A.som(h, await window.__figB64(sons[0].b), sons[0].b.type); comSom = true; }
        if (amostras < 8) { amostras++; A.log('item ' + (i + 1) + (comSom ? ' COM SOM' : '') + ' ' + img.naturalWidth + 'x' + img.naturalHeight + ' ' + u8.length + 'B rotulos[' + rot + '] blobs depois do mouse: ' + novosB.map(function(x){ return (x.b.type || '?') + ':' + x.b.size; }).join(',') + ' html: ' + it.outerHTML.slice(0, 700)); }
      } else if (i === 0 && amostras < 8) { amostras++; A.log('item 1 ' + img.naturalWidth + 'x' + img.naturalHeight + ' rotulos[' + rot + ']'); }
      if (comSom) A.marcaSom(h);
      if (midia && A.precisaSom(h)) {
        try {
          var bs = await (await fetch(midia.src)).blob();
          var a8 = new Uint8Array(await bs.arrayBuffer()), bs64 = '';
          for (var q = 0; q < a8.length; q += 32768) bs64 += String.fromCharCode.apply(null, a8.subarray(q, q + 32768));
          A.som(h, btoa(bs64), bs.type || '');
        } catch(e2) { A.log('audio da ' + (i + 1) + ' falhou: ' + e2); }
      }
      if (vistas[h]) { A.existe(h); continue; }
      vistas[h] = 1;
      if (A.conhece(h)) { A.existe(h); continue; }
      var bin = ''; for (var j = 0; j < u8.length; j += 32768) bin += String.fromCharCode.apply(null, u8.subarray(j, j + 32768));
      A.nova(h, btoa(bin));
    }
    try {
      var msgs = Array.prototype.slice.call(document.querySelectorAll('#main [data-id]')).slice(-40);
      var comSomMsg = msgs.filter(function(m){ return m.querySelector('img') && /som|sound|audio|áudio|volume|speaker/i.test(window.__figRotulos(m)); });
      A.log('conversa: ' + msgs.length + ' mensagens olhadas, ' + comSomMsg.length + ' com som');
      for (var m = 0; m < comSomMsg.length && m < 6; m++) {
        var mi = comSomMsg[m].querySelector('img');
        if (!mi || mi.src.indexOf('blob:') !== 0) continue;
        var mh = await window.__figHash(new Uint8Array(await (await (await fetch(mi.src)).blob()).arrayBuffer()));
        A.marcaSom(mh);
        if (!A.precisaSom(mh)) continue;
        A.log('conversa: rotulos ' + window.__figRotulos(comSomMsg[m]));
        var sm = await window.__figSomDaMensagem(comSomMsg[m]);
        if (sm) A.som(mh, await window.__figB64(sm), sm.type || ''); else A.log('conversa: audio de ' + mh + ' nao veio');
      }
      var tipos = {}; window.__figBlobs.forEach(function(x){ var k = (x.b.type || '?').split(';')[0]; tipos[k] = (tipos[k] || 0) + 1; });
      A.log('blobs criados: ' + JSON.stringify(tipos));
    } catch(e4) { A.log('conversa: falhou ' + e4); }
    A.fim(Object.keys(vistas).join(','));
  } catch(e) { A.erro(String(e)); }
})();
"""
}
