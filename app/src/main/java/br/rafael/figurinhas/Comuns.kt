package br.rafael.figurinhas

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// nome de um botao de fora do app, no idioma do celular
fun wa(pt: String, en: String) = if (java.util.Locale.getDefault().language == "pt") pt else en

@Composable
fun BotaoCheio(texto: String, modifier: Modifier = Modifier, ligado: Boolean = true, carregando: Boolean = false, tocar: () -> Unit) {
    Button(onClick = tocar, enabled = ligado && !carregando, modifier = modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
        if (carregando) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
        Text(texto, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Topo(titulo: String, voltar: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(4.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = voltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
        Spacer(Modifier.width(4.dp))
        Text(titulo, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Titulo(t: String, sub: String) {
    Text(t, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text(sub, fontSize = 16.sp, lineHeight = 23.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Secao(t: String, modifier: Modifier = Modifier) {
    Text(t, modifier, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Passo(n: Int, texto: String) {
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Text("$n", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.width(14.dp))
        Text(texto, fontSize = 16.sp, lineHeight = 22.sp)
    }
}

// feito: true mostra o visto, false mostra a acao em verde, null nao mostra nada
@Composable
fun Linha(icone: ImageVector, titulo: String, sub: String? = null, feito: Boolean? = null, acao: String = "Ligar", tocar: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = tocar).padding(24.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icone, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, fontSize = 16.sp)
            if (sub != null) Text(sub, fontSize = 14.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (feito != null) Spacer(Modifier.width(12.dp))
        if (feito == true) Icon(Icons.Default.CheckCircle, "Pronto", Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        if (feito == false) Text(acao, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun Pilula(t: String, ligada: Boolean = false, icone: ImageVector? = null, tocar: () -> Unit) {
    val cores = MaterialTheme.colorScheme
    val fundo by androidx.compose.animation.animateColorAsState(if (ligada) cores.primaryContainer else cores.surface, label = "pilula")
    val letra = if (ligada) cores.onPrimaryContainer else cores.onSurface
    Row(
        Modifier.height(36.dp).clip(CircleShape).background(fundo)
            .border(1.dp, if (ligada) Color.Transparent else cores.outline, CircleShape)
            .clickable(onClick = tocar).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icone != null) { Icon(icone, null, Modifier.size(16.dp), tint = if (ligada) letra else cores.onSurfaceVariant); Spacer(Modifier.width(6.dp)) }
        Text(t, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = letra, maxLines = 1)
    }
}

@Composable
fun Vazio(icone: ImageVector, t: String, sub: String, modifier: Modifier = Modifier, botao: String? = null, tocar: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(32.dp, 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icone, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.height(16.dp))
        Text(t, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(sub, fontSize = 15.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (botao != null) { Spacer(Modifier.height(20.dp)); BotaoCheio(botao, tocar = tocar) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bloco(f: Fig, modifier: Modifier, tocar: (Fig) -> Unit, segurar: (Fig) -> Unit, tamanho: Dp? = null) {
    val toque = remember { MutableInteractionSource() }
    val apertado by toque.collectIsPressedAsState()
    val escala by animateFloatAsState(if (apertado) .88f else 1f, spring(dampingRatio = .5f, stiffness = 600f), label = "aperto")
    val vibra = LocalHapticFeedback.current
    Box(
        modifier.then(if (tamanho != null) Modifier.size(tamanho) else Modifier.aspectRatio(1f))
            .graphicsLayer { scaleX = escala; scaleY = escala }
            .clip(RoundedCornerShape(16.dp)).background(if (apertado) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
            .combinedClickable(interactionSource = toque, indication = null,
                onClick = { vibra.performHapticFeedback(HapticFeedbackType.TextHandleMove); tocar(f) },
                onLongClick = { vibra.performHapticFeedback(HapticFeedbackType.LongPress); segurar(f) })
            .padding(6.dp)
    ) {
        Figura(f.arquivo, Modifier.fillMaxSize())
        if (f.animada) Text("GIF", Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = .92f)).padding(5.dp, 1.dp),
            fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun haQuanto(quando: Long): String {
    val min = (System.currentTimeMillis() - quando) / 60_000
    return when {
        min < 2 -> "agora há pouco"
        min < 60 -> "há $min min"
        min < 48 * 60 -> "há ${min / 60} h"
        else -> "há ${min / 1440} dias"
    }
}

// ---------- imagens (inclusive animadas) ----------

object ImgCache {
    private val cache = LruCache<String, Drawable>(120)
    private val emTela = java.util.IdentityHashMap<Drawable, Int>()
    fun get(k: String): Drawable? = cache.get(k)
    fun limpar() = cache.evictAll()
    fun carregar(ctx: Context, arquivo: String): Drawable? = try {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(File(Store.dir(ctx), arquivo))) { d, _, _ -> d.setTargetSize(256, 256) }
            .also { it.setBounds(0, 0, it.intrinsicWidth.coerceAtLeast(1), it.intrinsicHeight.coerceAtLeast(1)); cache.put(arquivo, it) }
    } catch (e: Exception) { null }

    // a mesma figurinha pode estar em dois lugares (mais usadas e grade): so para quando sair de todos
    fun apareceu(d: Drawable) { val n = (emTela[d] ?: 0) + 1; emTela[d] = n; if (n == 1) (d as? AnimatedImageDrawable)?.start() }
    fun sumiu(d: Drawable) { val n = (emTela[d] ?: 1) - 1; if (n <= 0) { emTela.remove(d); (d as? AnimatedImageDrawable)?.stop() } else emTela[d] = n }
}

@Composable
fun Figura(arquivo: String, modifier: Modifier) {
    val ctx = LocalContext.current
    var d by remember(arquivo) { mutableStateOf(ImgCache.get(arquivo)) }
    LaunchedEffect(arquivo) { if (d == null) d = withContext(Dispatchers.IO) { ImgCache.carregar(ctx, arquivo) } }
    val dr = d
    // so anima enquanto esta na tela; fora dela a grade descarta o item e a animacao para
    DisposableEffect(dr) {
        if (dr != null) ImgCache.apareceu(dr)
        onDispose { if (dr != null) ImgCache.sumiu(dr) }
    }
    val opac by animateFloatAsState(if (dr != null) 1f else 0f, tween(160), label = "opac")
    Canvas(modifier.graphicsLayer { alpha = opac }) {
        val dd = dr ?: return@Canvas
        val w = dd.bounds.width().toFloat(); val h = dd.bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return@Canvas
        val esc = minOf(size.width / w, size.height / h)
        drawContext.canvas.nativeCanvas.apply {
            save()
            translate((size.width - w * esc) / 2f, (size.height - h * esc) / 2f)
            scale(esc, esc)
            dd.draw(this)
            restore()
        }
    }
}
