package br.rafael.figurinhas

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val EXEMPLOS = listOf("gato comendo", "segunda-feira", "aguardando o pix", "tô com sono", "rindo de nervoso", "bom dia", "não sei")

@Composable
fun Busca(a: MainActivity) {
    var q by rememberSaveable { mutableStateOf(a.demoBusca) }
    var res by remember { mutableStateOf<List<Fig>>(emptyList()) }
    var detalhe by remember { mutableStateOf<Fig?>(null) }
    var filtro by rememberSaveable { mutableStateOf("Todas") }
    // na primeira busca a ia ainda pode estar carregando: nao mostra "nada" antes da hora
    var buscou by remember { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    val grade = rememberLazyGridState()
    val teclado = LocalSoftwareKeyboardController.current

    // enquanto a ia descreve em segundo plano, a busca vai ficando melhor sozinha
    LaunchedEffect(Unit) { while (true) { delay(8000); a.lerIA() } }
    LaunchedEffect(q, a.total.intValue, a.iaFeitas.intValue) {
        delay(60)
        res = withContext(Dispatchers.Default) { a.buscar(q) }
        buscou = q
        // guarda a busca que nao achou nada (so depois de parar de digitar)
        if (res.isEmpty() && q.trim().length >= 3) { delay(1800); a.registrarSemResultado(q) }
    }
    LaunchedEffect(q, filtro) { grade.scrollToItem(0) }
    LaunchedEffect(a.total.intValue > 0) { if (a.total.intValue > 0) foco.requestFocus() }
    // rolar a grade abaixa o teclado, pra ver mais figurinhas
    LaunchedEffect(grade.isScrollInProgress) { if (grade.isScrollInProgress) teclado?.hide() }

    val visiveis = when (filtro) { "GIFs" -> res.filter { it.animada }; "Paradas" -> res.filter { !it.animada }; else -> res }
    val digitando = q.isNotBlank()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Cabecalho(a)
            Pendencia(a)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    a.total.intValue == 0 -> Vazio(Icons.Default.EmojiEmotions, "Suas favoritas vão morar aqui",
                        "Conecte seu WhatsApp e o app traz as figurinhas que você favoritou.", Modifier.align(Alignment.Center), "Conectar meu WhatsApp") { a.abrirConectar() }
                    visiveis.isEmpty() && buscou != q -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp), strokeWidth = 3.dp)
                    visiveis.isEmpty() && digitando -> Vazio(Icons.Default.SearchOff, "Nada com \"${q.trim()}\"",
                        "Tente o que aparece na figurinha, quem está nela ou o que você quer dizer.", Modifier.align(Alignment.Center))
                    else -> Grade(visiveis, grade, { a.enviar(q, visiveis, it) }, { detalhe = it }) {
                        if (!digitando) {
                            if (a.maisUsadas.value.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                                Column {
                                    Secao("Mais usadas", Modifier.padding(6.dp, 8.dp, 6.dp, 4.dp))
                                    LazyRow(Modifier.ateABorda(14.dp), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        items(a.maisUsadas.value, key = { it.n }) { f -> Bloco(f, Modifier, { a.enviar("", listOf(f), f) }, { detalhe = it }, 84.dp) }
                                    }
                                }
                            }
                            item(span = { GridItemSpan(maxLineSpan) }) { Secao("Todas as favoritas · ${a.total.intValue}", Modifier.padding(6.dp, 12.dp, 6.dp, 4.dp)) }
                        } else item(span = { GridItemSpan(maxLineSpan) }) {
                            Secao("${visiveis.size} ${if (visiveis.size == 1) "figurinha" else "figurinhas"} · toque pra mandar", Modifier.padding(6.dp, 8.dp, 6.dp, 4.dp))
                        }
                    }
                }
            }
            // busca embaixo, colada no teclado e perto do dedo
            if (a.total.intValue > 0) Column(Modifier.background(MaterialTheme.colorScheme.surface).navigationBarsPadding().imePadding()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(10.dp))
                AnimatedContent(digitando, label = "pilulas", transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) }) { d ->
                    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (d) items(listOf("Todas", "GIFs", "Paradas")) { f -> Pilula(f, filtro == f) { filtro = f } }
                        else {
                            item { Pilula("Responder mensagem", true, Icons.AutoMirrored.Filled.Chat) { a.tela.value = Tela.Sugerir } }
                            items(a.recentes.value.take(4)) { r -> Pilula(r, icone = Icons.Default.History) { q = r } }
                            items(Store.INTENCOES.keys.toList()) { k -> Pilula(k) { q = k } }
                        }
                    }
                }
                Campo(q, { q = it; if (it.isBlank()) filtro = "Todas" }, foco) { if (q.isNotBlank()) a.enviar(q, res, null) }
            }
        }
        Enviando(a)
    }

    detalhe?.let { f ->
        Detalhe(f, { detalhe = null }, { detalhe = null; q = it }) { detalhe = null; a.enviar(q, if (q.isBlank()) listOf(f) else res, f) }
    }
}

// a fileira passa por cima da margem da grade e rola ate a borda da tela
private fun Modifier.ateABorda(margem: Dp) = layout { item, c ->
    val m = margem.roundToPx()
    val p = item.measure(c.copy(minWidth = c.maxWidth + 2 * m, maxWidth = c.maxWidth + 2 * m))
    layout(c.maxWidth, p.height) { p.place(-m, 0) }
}

@Composable
private fun Cabecalho(a: MainActivity) {
    Row(Modifier.fillMaxWidth().padding(20.dp, 8.dp, 8.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Figurinhas", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            AnimatedVisibility(Sync.rodando() && !Sync.manual) { Secao("Buscando favoritas novas…") }
        }
        IconButton(onClick = { a.tela.value = Tela.Ajustes }) { Icon(Icons.Outlined.Settings, "Ajustes", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

// uma coisa por vez, a mais importante que a pessoa precisa resolver
@Composable
private fun Pendencia(a: MainActivity) {
    data class P(val texto: String, val acao: String, val tocar: () -> Unit)
    val p = when {
        a.atualizacaoPendente.value -> P("Tem uma versão nova do app.", "Instalar") { a.atualizarApp() }
        a.caiu.value -> P("O WhatsApp desconectou. Favoritas novas não entram até reconectar.", "Reconectar") { a.abrirConectar() }
        a.autoCaiu.value -> P("O celular desligou a confirmação automática.", "Ligar") { a.abrirAcessibilidade() }
        a.total.intValue > 0 && !a.pacotesOk.value -> P("Falta adicionar os pacotes 🔍 no WhatsApp.", "Adicionar") { a.adicionarPacotes {} }
        else -> null
    }
    AnimatedVisibility(p != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        if (p == null) return@AnimatedVisibility
        Row(
            Modifier.padding(16.dp, 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp, 4.dp, 4.dp, 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(p.texto, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 19.sp)
            TextButton(onClick = p.tocar) { Text(p.acao, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun Campo(q: String, mudar: (String) -> Unit, foco: FocusRequester, mandar: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    TextField(
        value = q, onValueChange = mudar,
        modifier = Modifier.fillMaxWidth().padding(16.dp, 10.dp, 16.dp, 12.dp).focusRequester(foco),
        placeholder = {
            var i by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { while (true) { delay(2600); i = (i + 1) % EXEMPLOS.size } }
            AnimatedContent(EXEMPLOS[i], label = "dica",
                transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }) { t ->
                Text("Buscar \"$t\"", maxLines = 1, color = cores.onSurfaceVariant)
            }
        },
        leadingIcon = { Icon(Icons.Default.Search, null, tint = cores.onSurfaceVariant) },
        trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { mudar("") }) { Icon(Icons.Default.Close, "Limpar busca", tint = cores.onSurfaceVariant) } },
        singleLine = true, shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = cores.surfaceContainerHigh, unfocusedContainerColor = cores.surfaceContainerHigh, cursorColor = cores.primary
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { mandar() })
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Grade(lista: List<Fig>, estado: LazyGridState, tocar: (Fig) -> Unit, segurar: (Fig) -> Unit, topo: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(84.dp), state = estado, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp, 0.dp, 14.dp, 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        topo()
        items(lista, key = { it.n }) { f -> Bloco(f, Modifier.animateItemPlacement(), tocar, segurar) }
    }
}

// a figurinha escolhida pula pro centro enquanto vai pro whatsapp
@Composable
fun Enviando(a: MainActivity) {
    AnimatedVisibility(a.enviando.value, enter = fadeIn(tween(150)), exit = fadeOut(tween(200))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .5f)), contentAlignment = Alignment.Center) {
            var cheio by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { cheio = true }
            val esc by animateFloatAsState(if (cheio) 1f else .4f, spring(dampingRatio = .5f, stiffness = 320f), label = "pulo")
            Column(
                Modifier.graphicsLayer { scaleX = esc; scaleY = esc }.clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surface).padding(28.dp, 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                a.enviandoFig.value?.let { Figura(it.arquivo, Modifier.size(150.dp)) }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Abrindo no WhatsApp", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Detalhe(f: Fig, fechar: () -> Unit, buscar: (String) -> Unit, mandar: () -> Unit) {
    val ctx = LocalContext.current
    val ia = remember(f) { IA.lida(ctx, f) }
    val palavras = remember(f) {
        val lista = ia?.optJSONArray("palavras")
        if (lista != null) (0 until lista.length()).map { lista.getString(it) }.take(10)
        else f.tags.split(" ").filter { it.length > 2 }.distinct().take(8)
    }
    ModalBottomSheet(onDismissRequest = fechar, containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Column(Modifier.padding(24.dp, 0.dp, 24.dp, 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Figura(f.arquivo, Modifier.size(180.dp))
            Spacer(Modifier.height(16.dp))
            if (f.texto.isNotBlank()) Text("\"${f.texto}\"", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            ia?.optString("descricao")?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, fontSize = 15.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            if (Store.audio(ctx, f) != null) {
                DisposableEffect(f) { onDispose { Ouvir.parar() } }
                TextButton(onClick = { Ouvir.tocar(ctx, f) }) { Icon(Icons.Default.VolumeUp, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Ouvir o som") }
            }
            Spacer(Modifier.height(16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                palavras.forEach { p -> Pilula(p) { buscar(p) } }
            }
            Spacer(Modifier.height(24.dp))
            BotaoCheio("Mandar no WhatsApp", tocar = mandar)
        }
    }
}
