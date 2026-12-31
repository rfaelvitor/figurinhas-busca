package br.rafael.figurinhas

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Ajustes(a: MainActivity) {
    val ctx = LocalContext.current
    var diag by remember { mutableStateOf<String?>(null) }
    var semRes by remember { mutableStateOf(false) }
    var refazer by remember { mutableStateOf(false) }
    val total = a.total.intValue
    BackHandler { a.tela.value = Tela.Busca }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Topo("Ajustes") { a.tela.value = Tela.Busca }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Resumo(a)

            Grupo("Busca inteligente")
            val feitas = a.iaFeitas.intValue
            if (!a.temChaveIA.value) Linha(Icons.Default.AutoAwesome, "Melhorar a busca com IA", "Acha até por quem aparece e pela piada. Grátis, leva 2 minutos", false) { a.tela.value = Tela.IA }
            else {
                Linha(Icons.Default.AutoAwesome, if (feitas >= total) "IA ligada" else "Descrevendo $feitas de $total",
                    a.iaErro.value.ifBlank { if (feitas >= total) "Descreve as figurinhas novas assim que chegam" else "Continua sozinha com o app fechado" },
                    if (feitas >= total) true else null) { a.tela.value = Tela.IA }
                if (feitas < total) LinearProgressIndicator(progress = { feitas / total.toFloat() }, modifier = Modifier.fillMaxWidth().padding(68.dp, 0.dp, 24.dp, 8.dp).clip(CircleShape))
                if (feitas > 0) Linha(Icons.Default.Refresh, "Descrever todas de novo") { refazer = true }
            }

            Grupo("No automático")
            Automatico(a)

            Grupo("Suas figurinhas")
            val quando = a.ultimoBackup.longValue
            Linha(Icons.Default.CloudUpload, "Backup no Google Drive", when {
                a.salvandoBackup.value -> "Salvando…"
                a.temBackup.value && quando > 0 -> "Salvo ${haQuanto(quando)}. Repete toda semana, no Wi-Fi"
                a.temBackup.value -> "O último não deu certo. Escolha o lugar de novo"
                else -> "Escolha o Drive uma vez e o app salva toda semana"
            }, a.temBackup.value && quando > 0) { if (a.temBackup.value && quando > 0) a.salvarBackup() else a.escolherBackup() }
            Linha(Icons.Default.FileOpen, "Trazer de um backup", "Junta com as que já estão aqui") { a.escolherArquivo() }
            if (a.lixeira.intValue > 0) Linha(Icons.Default.RestoreFromTrash, "Restaurar removidas", "${a.lixeira.intValue} saíram das suas favoritas") { a.restaurarRemovidas() }

            Grupo("WhatsApp")
            Linha(Icons.Default.AddCircleOutline, "Pacotes 🔍", if (a.pacotesOk.value) "Estão no seu WhatsApp" else "Faltam no seu WhatsApp", a.pacotesOk.value, "Adicionar") { a.adicionarPacotes {} }
            Linha(Icons.Default.Bolt, "Atalho na barra de notificações", "Abre a busca de qualquer conversa") { a.pedirAtalho() }
            if (a.conectado.value) Linha(Icons.Default.LinkOff, "Desconectar", "Suas figurinhas continuam no app") { a.desconectarWhatsApp() }

            Grupo("Ajuda")
            Linha(Icons.AutoMirrored.Filled.HelpOutline, "Ver o começo de novo") { a.tela.value = Tela.Comecar }
            if (a.recentes.value.isNotEmpty()) Linha(Icons.Default.History, "Limpar buscas recentes") { a.limparHistorico() }
            if (a.semResultado.value.isNotEmpty()) Linha(Icons.Default.SearchOff, "Buscas sem resultado", "${a.semResultado.value.size} guardadas só neste celular") { semRes = true }
            Linha(Icons.Default.BugReport, "Diagnóstico", "Pra mandar quando algo der errado") { diag = a.diagnostico() }
            Text("Versão ${Updater.versaoAtual(ctx)}", Modifier.padding(24.dp, 16.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (refazer) AlertDialog(onDismissRequest = { refazer = false }, title = { Text("Descrever todas de novo?") },
        text = { Text("Usa a cota grátis do dia e pode levar horas. A busca continua funcionando.") },
        confirmButton = { TextButton(onClick = { refazer = false; a.refazerIA() }) { Text("Descrever") } }, dismissButton = { TextButton(onClick = { refazer = false }) { Text("Cancelar") } })
    if (semRes) AlertDialog(onDismissRequest = { semRes = false }, title = { Text("Buscas sem resultado") },
        text = { Text(a.semResultado.value.joinToString("\n"), Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { semRes = false }) { Text("Fechar") } })
    diag?.let { d ->
        AlertDialog(onDismissRequest = { diag = null }, title = { Text("Diagnóstico") },
            text = { Text(d, Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), fontSize = 11.sp, lineHeight = 15.sp) },
            confirmButton = { TextButton(onClick = {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("diag", d)); diag = null
            }) { Text("Copiar") } },
            dismissButton = { TextButton(onClick = { diag = null }) { Text("Fechar") } })
    }
}

@Composable
private fun Resumo(a: MainActivity) {
    val cores = MaterialTheme.colorScheme
    Column(Modifier.padding(16.dp, 8.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cores.primaryContainer).padding(20.dp)) {
        Text("${a.total.intValue}", fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, color = cores.onPrimaryContainer)
        Text("figurinhas favoritas", fontSize = 16.sp, color = cores.onPrimaryContainer)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when {
                Sync.rodando() -> "Buscando novas agora…"
                !a.conectado.value -> "WhatsApp não conectado, novas não entram sozinhas"
                Prefs.ultimaSync(a) == 0L -> "Conectado"
                else -> "Última busca por novas ${haQuanto(Prefs.ultimaSync(a))}"
            }, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 19.sp, color = cores.onPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Button(onClick = { if (a.conectado.value) a.sincronizarAgora() else a.abrirConectar() }, enabled = !Sync.rodando()) { Text(if (a.conectado.value) "Buscar agora" else "Conectar") }
        }
    }
}

@Composable
private fun Grupo(t: String) = Text(t, Modifier.padding(24.dp, 24.dp, 24.dp, 4.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)

// chave do gemini em tres passos. sem ela o app funciona igual, so entende menos
@Composable
fun GuiaIA(a: MainActivity) {
    val ctx = LocalContext.current
    val teste = a.testeIA.value
    BackHandler { a.tela.value = Tela.Ajustes }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Topo("") { a.tela.value = Tela.Ajustes }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp, 8.dp)) {
            Titulo("Uma busca que entende a piada", "A IA do Google olha cada figurinha e anota quem aparece, o que está escrito e quando você mandaria ela.")
            Spacer(Modifier.height(24.dp))
            Passo(1, "Abra a página do Google e entre na sua conta")
            Passo(2, "Toque em Create API key e copie a chave")
            Passo(3, "Volte aqui e toque em Colar chave")
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }, Modifier.fillMaxWidth().height(52.dp)) {
                Text("Abrir a página do Google", fontSize = 16.sp)
            }
            AnimatedVisibility(teste != null) {
                val (ok, msg) = teste ?: (null to "")
                val cores = MaterialTheme.colorScheme
                Row(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(when (ok) { true -> cores.primaryContainer; false -> cores.errorContainer; null -> cores.surfaceContainerHigh }).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (ok == null) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)) }
                    Text(msg, fontSize = 15.sp, lineHeight = 21.sp, color = when (ok) { true -> cores.onPrimaryContainer; false -> cores.onErrorContainer; null -> cores.onSurface })
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("É grátis e não pede cartão. A chave fica só neste celular, e as imagens das figurinhas vão pro Google pra serem descritas.",
                fontSize = 14.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.padding(24.dp, 8.dp, 24.dp, 16.dp)) {
            if (teste?.first == true) BotaoCheio("Pronto") { a.tela.value = Tela.Busca }
            else BotaoCheio("Colar chave", carregando = teste != null && teste.first == null) { a.salvarChaveIA(a.colarTexto()) }
        }
    }
}
