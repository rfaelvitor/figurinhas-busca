package br.rafael.figurinhas

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun Sugerir(a: MainActivity) {
    var texto by rememberSaveable { mutableStateOf(a.demoTexto) }
    var intencao by rememberSaveable { mutableStateOf<String?>(if (a.demoTexto.isNotEmpty()) "Ironia" else null) }
    var res by remember { mutableStateOf<List<Fig>>(emptyList()) }
    val cores = MaterialTheme.colorScheme
    BackHandler { a.tela.value = Tela.Busca }
    LaunchedEffect(texto, intencao) {
        delay(250)
        res = withContext(Dispatchers.Default) { a.sugerir(texto, intencao) }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Topo("Responder mensagem") { a.tela.value = Tela.Busca }
            TextField(
                value = texto, onValueChange = { texto = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 104.dp, max = 180.dp),
                placeholder = { Text("Cole aqui a mensagem que você recebeu", color = cores.onSurfaceVariant) },
                shape = RoundedCornerShape(20.dp),
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = cores.surfaceContainerHigh, unfocusedContainerColor = cores.surfaceContainerHigh)
            )
            Row(Modifier.padding(horizontal = 12.dp)) {
                TextButton(onClick = { texto = a.colarTexto() }) { Text("Colar") }
                if (texto.isNotEmpty()) TextButton(onClick = { texto = "" }) { Text("Apagar") }
            }
            Secao("O que você quer passar?", Modifier.padding(20.dp, 4.dp, 20.dp, 8.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Store.INTENCOES.keys.toList()) { k -> Pilula(k, intencao == k) { intencao = if (intencao == k) null else k } }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    texto.isBlank() && intencao == null -> Vazio(Icons.AutoMirrored.Filled.Chat, "Cole a mensagem ou escolha um clima", "O app mostra quais das suas favoritas combinam.", Modifier.align(Alignment.Center))
                    res.isEmpty() -> Vazio(Icons.Default.SearchOff, "Nada que combine", "Tente outro clima ou cole mais da conversa.", Modifier.align(Alignment.Center))
                    else -> Grade(res, rememberLazyGridState(), { a.enviar(texto.take(40), res, it, conversa = true) }, {}) {}
                }
            }
        }
        Enviando(a)
    }
}
