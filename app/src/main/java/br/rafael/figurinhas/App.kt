package br.rafael.figurinhas

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun App(a: MainActivity) = Tema {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box {
            // as telas de dentro entram pela direita e a busca volta pela esquerda
            AnimatedContent(a.tela.value, label = "tela", transitionSpec = {
                val lado = if (targetState == Tela.Busca) -1 else 1
                (slideInHorizontally(tween(260)) { lado * it / 6 } + fadeIn(tween(220))) togetherWith fadeOut(tween(120))
            }) { t ->
                when (t) {
                    Tela.Comecar -> Comecar(a)
                    Tela.Busca -> Busca(a)
                    Tela.Sugerir -> Sugerir(a)
                    Tela.Conectar -> Conectar(a)
                    Tela.Ajustes -> Ajustes(a)
                    Tela.IA -> GuiaIA(a)
                }
            }
            AnimatedVisibility(Sync.manual && Sync.rodando() && Sync.estado.value != Sync.Estado.Conectando, enter = fadeIn(tween(250)), exit = fadeOut(tween(300))) { EsperaSync(a) }
            Barra(a, Modifier.align(Alignment.TopCenter))
        }
        a.aviso.value?.let { msg ->
            fun fechar() { a.aviso.value = null; a.avisoFechado() }
            AlertDialog(onDismissRequest = { fechar() }, confirmButton = { TextButton(onClick = { fechar() }) { Text("Entendi") } }, text = { Text(msg, fontSize = 16.sp) })
        }
    }
}

data class Recado(val texto: String, val erro: Boolean = false, val acao: String? = null, val tocar: () -> Unit = {})

// recado rapido no topo, some sozinho
@Composable
private fun Barra(a: MainActivity, modifier: Modifier) {
    val r = a.recado.value
    var mostrado by remember { mutableStateOf<Recado?>(null) }
    if (r != null) mostrado = r
    LaunchedEffect(r) { if (r != null) { delay(if (r.erro) 9000 else 4000); a.recado.value = null } }
    AnimatedVisibility(r != null, modifier = modifier.statusBarsPadding().padding(16.dp, 4.dp),
        enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        val m = mostrado ?: return@AnimatedVisibility
        val cores = MaterialTheme.colorScheme
        val letra = if (m.erro) cores.onErrorContainer else cores.onPrimaryContainer
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (m.erro) cores.errorContainer else cores.primaryContainer)
                .clickable { a.recado.value = null }.padding(start = 16.dp, end = 8.dp).heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(if (m.erro) Icons.Default.ErrorOutline else Icons.Default.CheckCircle, null, tint = letra)
            Spacer(Modifier.width(12.dp))
            Text(m.texto, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = letra)
            if (m.acao != null) TextButton(onClick = { a.recado.value = null; m.tocar() }) { Text(m.acao) }
        }
    }
}
