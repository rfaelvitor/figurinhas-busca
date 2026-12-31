package br.rafael.figurinhas

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Conectar(a: MainActivity) {
    var numero by rememberSaveable { mutableStateOf("") }
    // quem prefere pode conectar pela propria pagina do whatsapp web
    var pagina by remember { mutableStateOf(false) }
    val st = Sync.estado.value
    val conectando = st == Sync.Estado.Conectando
    val fim = st == Sync.Estado.Pronto
    fun sair() { if (conectando) Sync.cancelar(); a.sairDeConectar() }
    BackHandler { if (pagina) pagina = false else sair() }
    if (pagina && conectando) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Topo("WhatsApp Web") { pagina = false }
            AndroidView(factory = { android.widget.FrameLayout(it).apply { Sync.mostrar(a)?.let { w -> addView(w) } } }, Modifier.weight(1f).fillMaxWidth(), onRelease = { Sync.esconder() })
        }
        return
    }
    val digitos = numero.filter { it.isDigit() }
    // sem o codigo do pais, assume brasil
    val completo = if (numero.startsWith("+")) digitos else "55$digitos"
    val valido = if (numero.startsWith("+")) digitos.length >= 10 else digitos.length in 10..11
    val mandar = { if (valido) a.conectar(completo) }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Topo("") { sair() }
        val etapa = when { fim -> 3; conectando && Sync.codigo.value.isNotEmpty() -> 2; conectando -> 1; else -> 0 }
        AnimatedContent(etapa, Modifier.weight(1f), label = "etapa",
            transitionSpec = { (slideInHorizontally(tween(260)) { it / 6 } + fadeIn(tween(220))) togetherWith fadeOut(tween(120)) }) { e ->
            Column(Modifier.fillMaxSize().padding(24.dp, 8.dp, 24.dp, 20.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    when (e) {
                        0 -> {
                            val foco = remember { FocusRequester() }
                            LaunchedEffect(Unit) { foco.requestFocus() }
                            Titulo("Qual é o seu número?", "O mesmo do seu WhatsApp, com DDD. O app conecta como mais um aparelho e copia só as figurinhas favoritas.")
                            Spacer(Modifier.height(28.dp))
                            OutlinedTextField(
                                value = numero, onValueChange = { n -> numero = n.filter { it.isDigit() || it in "+ ()-" } }, singleLine = true,
                                modifier = Modifier.fillMaxWidth().focusRequester(foco), label = { Text("Número com DDD") }, placeholder = { Text("47 99999-9999") },
                                prefix = { if (!numero.startsWith("+")) Text("+55 ") }, shape = RoundedCornerShape(16.dp),
                                textStyle = LocalTextStyle.current.copy(fontSize = 20.sp),
                                isError = st == Sync.Estado.Erro,
                                supportingText = if (st == Sync.Estado.Erro) { { Text(Sync.mensagem.value, fontSize = 14.sp) } } else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { mandar() })
                            )
                            Spacer(Modifier.height(12.dp))
                            Text("Nada é enviado e nenhuma conversa é lida. O número fica só neste celular e no WhatsApp.", fontSize = 14.sp, lineHeight = 20.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        1 -> Column(Modifier.fillMaxWidth().padding(top = 120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(Modifier.size(44.dp))
                            Spacer(Modifier.height(24.dp))
                            Text("Pedindo seu código ao WhatsApp…", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(6.dp))
                            Text("Leva uns segundos.", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        2 -> {
                            Titulo("Digite este código no WhatsApp", "O WhatsApp deve mandar um aviso no celular pedindo o código.")
                            Spacer(Modifier.height(24.dp))
                            Codigo(Sync.codigo.value)
                            Spacer(Modifier.height(24.dp))
                            Text("O aviso não chegou?", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Passo(1, "No WhatsApp, toque em ⋮ e em ${wa("Dispositivos conectados", "Linked devices")}")
                            Passo(2, "Toque em ${wa("Conectar dispositivo", "Link a device")}")
                            Passo(3, "Toque em ${wa("Conectar com número de telefone", "Link with phone number instead")} e digite o código")
                        }
                        else -> Column(Modifier.fillMaxWidth().padding(top = 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(80.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Check, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            }
                            Spacer(Modifier.height(20.dp))
                            Text("WhatsApp conectado", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text(Sync.mensagem.value, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                }
                when (e) {
                    0 -> {
                        BotaoCheio("Continuar", ligado = valido, tocar = mandar)
                        if (st == Sync.Estado.Erro && valido) TextButton(onClick = { pagina = true; mandar() }, Modifier.align(Alignment.CenterHorizontally)) { Text("Conectar pela página do WhatsApp Web") }
                    }
                    1 -> TextButton(onClick = { pagina = true }, Modifier.align(Alignment.CenterHorizontally)) { Text("Conectar pela página do WhatsApp Web") }
                    2 -> BotaoCheio("Abrir o WhatsApp") { a.abrirWhatsAppSo() }
                    else -> BotaoCheio("Continuar") { sair() }
                }
            }
        }
    }
}

@Composable
private fun Codigo(c: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        c.forEachIndexed { i, l ->
            if (i == 4) Text("–", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text("$l", fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

// ---------- espera da sincronizacao ----------

private val FRASES_ESPERA = listOf(
    "Separando os memes bons…", "Contando figurinhas de gato…", "Tirando a poeira das antigas…",
    "Conferindo quem tá de óculos escuros…", "Desamassando as figurinhas…", "Lendo o que tá escrito em cada uma…"
)

@Composable
fun EsperaSync(a: MainActivity) {
    val ctx = LocalContext.current
    // uma fila embaralhada com todas as favoritas: cada uma que pula volta como outra
    val fila = remember { Store.figs(ctx).shuffled() }
    val vagas = minOf(4, fila.size)
    val nas = remember { mutableStateListOf<Fig>().apply { addAll(fila.take(vagas)) } }
    val pulos = remember { List(4) { Animatable(0f) } }
    LaunchedEffect(Unit) {
        if (vagas == 0) return@LaunchedEffect
        var prox = vagas; var k = 0
        while (true) {
            val i = k % vagas
            launch {
                pulos[i].animateTo(1f, tween(260, easing = FastOutSlowInEasing))
                if (fila.size > vagas) { nas[i] = fila[prox % fila.size]; prox++ }
                pulos[i].animateTo(0f, spring(dampingRatio = .42f, stiffness = 420f))
            }
            delay(420); k++
        }
    }
    var frase by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(2800); frase = (frase + 1) % FRASES_ESPERA.size } }
    val foco = LocalFocusManager.current
    LaunchedEffect(Unit) { foco.clearFocus() }
    val esperando = Sync.esperandoFavoritar.value
    val total = Sync.total.intValue
    val feitas = Sync.feitas.intValue
    val cores = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(cores.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .systemBarsPadding().padding(24.dp, 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.Center, Alignment.CenterHorizontally) {
            Row(Modifier.height(160.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                for (i in 0 until vagas) {
                    val p = pulos[i].value
                    Box(Modifier.size(72.dp).graphicsLayer {
                        translationY = -p * 180f; rotationZ = p * (if (i % 2 == 0) -16f else 16f); scaleX = 1f + p * .2f; scaleY = 1f + p * .2f
                    }.clip(RoundedCornerShape(20.dp)).background(cores.surfaceContainerHigh).padding(6.dp)) { key(nas[i].n) { Figura(nas[i].arquivo, Modifier.fillMaxSize()) } }
                }
            }
            Spacer(Modifier.height(32.dp))
            Text(if (esperando) "Falta só um toque seu" else "Buscando suas favoritas", fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Crossfade(if (esperando) -1 else frase, animationSpec = tween(300), label = "frase") { k ->
                Text(when {
                    k == -1 -> "O WhatsApp ainda não mandou suas favoritas."
                    Sync.estado.value == Sync.Estado.Processando -> Sync.mensagem.value
                    else -> FRASES_ESPERA[k]
                }, Modifier.fillMaxWidth(), fontSize = 16.sp, color = cores.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(24.dp))
            if (total > 0) {
                val prog by animateFloatAsState(feitas / total.toFloat(), label = "prog")
                LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth(.8f).height(6.dp).clip(CircleShape))
                Spacer(Modifier.height(8.dp))
                Text("$feitas de $total", fontSize = 14.sp, color = cores.onSurfaceVariant)
            } else if (!esperando) LinearProgressIndicator(Modifier.fillMaxWidth(.8f).height(6.dp).clip(CircleShape))
            AnimatedVisibility(esperando, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cores.primaryContainer).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Star, null, Modifier.size(36.dp), tint = cores.onPrimaryContainer)
                    Spacer(Modifier.height(8.dp))
                    Text("Favorite uma figurinha agora", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = cores.onPrimaryContainer)
                    Spacer(Modifier.height(4.dp))
                    Text("No WhatsApp, toque numa figurinha e em ${wa("Adicionar aos favoritos", "Add to favorites")}. O app continua sozinho.", fontSize = 15.sp, lineHeight = 21.sp,
                        textAlign = TextAlign.Center, color = cores.onPrimaryContainer)
                    Spacer(Modifier.height(16.dp))
                    BotaoCheio("Abrir o WhatsApp") { a.abrirWhatsAppSo() }
                }
            }
        }
        Text("Pode sair do app, isso continua sozinho.", fontSize = 14.sp, color = cores.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { Sync.cancelar() }) { Text("Cancelar") }
            FilledTonalButton(onClick = { Sync.manual = false; a.sairDeConectar() }) { Text("Usar o app enquanto isso") }
        }
    }
}
