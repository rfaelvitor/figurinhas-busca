package br.rafael.figurinhas

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// quatro passos, um botao grande em cada
@Composable
fun Comecar(a: MainActivity) {
    var passo by rememberSaveable { mutableIntStateOf(a.demoPasso) }
    val temFigs = a.total.intValue > 0
    BackHandler(passo > 0) { passo-- }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (passo > 0) {
                IconButton(onClick = { passo-- }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                val quanto by animateFloatAsState(passo / 3f, label = "passo")
                LinearProgressIndicator(progress = { quanto }, modifier = Modifier.weight(1f).padding(8.dp, 0.dp, 20.dp, 0.dp).height(6.dp).clip(CircleShape))
            }
        }
        AnimatedContent(passo, Modifier.weight(1f), label = "passos", transitionSpec = {
            val lado = if (targetState > initialState) 1 else -1
            (slideInHorizontally(tween(280)) { lado * it / 4 } + fadeIn(tween(240))) togetherWith (slideOutHorizontally(tween(280)) { -lado * it / 4 } + fadeOut(tween(120)))
        }) { p ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                when (p) {
                    0 -> Ola()
                    1 -> Column(Modifier.padding(horizontal = 24.dp)) {
                        Titulo("Traga suas favoritas", "O app conecta no seu WhatsApp e copia as figurinhas que você já favoritou.")
                        Spacer(Modifier.height(24.dp))
                        if (temFigs) Feito("${a.total.intValue} figurinhas prontas") else {
                            Passo(1, "Digite seu número de WhatsApp")
                            Passo(2, "O app mostra um código de 8 letras")
                            Passo(3, "Digite o código no WhatsApp")
                        }
                    }
                    2 -> Column(Modifier.padding(horizontal = 24.dp)) {
                        Titulo("Coloque a busca no WhatsApp", "São dois pacotes de figurinhas. É por eles que o app manda o que você achou.")
                        Spacer(Modifier.height(24.dp))
                        if (a.pacotesOk.value) Feito("Pacotes no WhatsApp") else {
                            Passo(1, "O WhatsApp abre uma janela: toque em ${wa("Adicionar", "Add")}")
                            Passo(2, "Abre outra igual: toque em ${wa("Adicionar", "Add")} de novo")
                        }
                    }
                    else -> {
                        Column(Modifier.padding(horizontal = 24.dp)) { Titulo("Deixe no automático", "Tudo aqui é opcional e dá pra mudar depois nos Ajustes.") }
                        Spacer(Modifier.height(16.dp))
                        Automatico(a)
                    }
                }
            }
        }
        Column(Modifier.padding(24.dp, 8.dp, 24.dp, 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val seguir = { passo++; Unit }
            when (passo) {
                0 -> BotaoCheio("Começar", tocar = seguir)
                1 -> {
                    if (temFigs) BotaoCheio("Continuar", tocar = seguir) else BotaoCheio("Conectar meu WhatsApp") { a.abrirConectar() }
                    if (!temFigs) TextButton(onClick = { a.escolherArquivo() }) { Text(if (a.importando.value) "Lendo o arquivo…" else "Já tenho um backup") }
                }
                2 -> {
                    if (a.pacotesOk.value) BotaoCheio("Continuar", tocar = seguir) else BotaoCheio("Adicionar ao WhatsApp", carregando = a.enviando.value) { a.adicionarPacotes {} }
                    if (!a.pacotesOk.value) TextButton(onClick = seguir) { Text("Agora não") }
                }
                else -> BotaoCheio("Começar a usar") { a.concluirConfiguracao() }
            }
        }
    }
}

@Composable
private fun Feito(t: String) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(20.dp, 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Text(t, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

// a busca de exemplo digita sozinha e a figurinha aparece
@Composable
private fun Ola() {
    val cenas = listOf(Triple("gato comendo", "😹", Color(0xFFFFC83D)), Triple("aguardando o pix", "💸", Color(0xFF53BDEB)), Triple("tô com sono", "😴", Color(0xFF7BD3B5)))
    var cena by remember { mutableIntStateOf(0) }
    var letras by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            val t = cenas[cena].first
            for (i in 0..t.length) { letras = i; delay(70) }
            delay(2000)
            letras = 0; cena = (cena + 1) % cenas.size
        }
    }
    val (texto, emoji, cor) = cenas[cena]
    val achou by animateFloatAsState(if (letras == texto.length) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = .5f, stiffness = 380f), label = "achou")
    Column(Modifier.padding(horizontal = 24.dp)) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(20.dp))) {
            Image(painterResource(R.drawable.ic_fundo), null, Modifier.fillMaxSize())
            Image(painterResource(R.drawable.ic_frente), null, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(24.dp))
        Titulo("Digitou, achou, mandou.", "Ache suas figurinhas favoritas pelo que elas mostram, dizem ou sentem.")
        Spacer(Modifier.height(32.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(156.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(120.dp).graphicsLayer { scaleX = achou; scaleY = achou; rotationZ = (1 - achou) * -20f }
                    .clip(RoundedCornerShape(30.dp)).background(cor), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 62.sp) }
            }
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surface).padding(18.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(texto.take(letras) + "|", fontSize = 18.sp)
            }
        }
    }
}

// o que faz o app se virar sozinho. usado no comeco e nos ajustes
@Composable
fun Automatico(a: MainActivity) {
    Linha(Icons.Default.TouchApp, "Confirmar no WhatsApp", "Toca em Atualizar por você e percebe quando você favorita uma figurinha", a.autoOk.value) { a.abrirAcessibilidade() }
    // o android trava essa permissao em app de fora da loja: so explica pra quem tentou e nao conseguiu
    val travou = a.tentouAuto.value && !a.autoOk.value
    if (travou) Text("Apareceu \"${wa("configuração restrita", "restricted setting")}\"? Abra as informações do app, toque em ⋮ e em ${wa("Permitir configurações restritas", "Allow restricted settings")}. Depois ligue de novo.",
        Modifier.padding(68.dp, 0.dp, 24.dp, 0.dp), fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (travou) TextButton(onClick = { a.abrirInfoDoApp() }, Modifier.padding(start = 56.dp)) { Text("Abrir informações do app") }
    Linha(Icons.Default.BatteryChargingFull, "Funcionar em segundo plano", "Favoritas novas entram com o app fechado", a.bateriaOk.value) { a.pedirBateria() }
    if (a.xiaomi) Linha(Icons.Default.RestartAlt, "Início automático", "Sem isso, a Xiaomi pode fechar o app e desligar a confirmação", a.autostartVisto.value, "Abrir") { a.abrirAutostart() }
    Linha(Icons.Default.Notifications, "Avisos", "Só quando precisar de você, como reconectar o WhatsApp", a.avisosOk.value) { a.pedirAvisos() }
    Linha(Icons.Default.SystemUpdate, "Atualizar sozinho", "Instala as versões novas com o app fechado", a.instalarOk.value) { Updater.pedirPermissao(a) }
}
