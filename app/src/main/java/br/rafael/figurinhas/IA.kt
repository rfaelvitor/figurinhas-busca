package br.rafael.figurinhas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.util.Base64
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

// descreve cada figurinha com o gemini: texto escrito, quem aparece e dezenas de palavras
// que alguem digitaria pra achar ela. roda em segundo plano, uma por vez, ate acabar
object IA {
    private val MODELOS = listOf("gemini-flash-latest", "gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-2.5-flash")

    private const val PEDIDO = """Você descreve figurinhas (stickers) de WhatsApp para um buscador. Olhe a imagem e responda só o JSON pedido, em português do Brasil, tudo em minúsculas.
- texto: exatamente o que está escrito na figurinha, ou vazio.
- descricao: uma frase curta do que aparece e do sentido da figurinha (piada, meme, reação).
- pessoas: nomes de pessoas conhecidas que aparecem (políticos, artistas, jogadores, apresentadores, influenciadores, gente de meme famoso). Use o nome mais conhecido. Lista vazia se não tiver.
- personagens: personagens, desenhos, filmes, séries, jogos, marcas ou memes conhecidos que aparecem.
- clima: emoções e intenções de quem manda (ironia, deboche, raiva, carinho, preguiça, comemoração...).
- palavras: de 40 a 70 palavras ou expressões curtas que alguém digitaria para achar essa figurinha. Inclua o que aparece (pessoas, animais, objetos, roupas, cores marcantes), ações, emoções, quando a pessoa mandaria, gírias e expressões do dia a dia, sinônimos e coisas relacionadas (exemplo: dinheiro, grana, pix, carteira, pagamento, salário, rico, pobre, conta). Coloque os nomes de pessoas e personagens também. Das mais importantes para as menos, sem repetir."""

    private val ESQUEMA = JSONObject("""{"type":"OBJECT","properties":{
        "texto":{"type":"STRING"},"descricao":{"type":"STRING"},
        "pessoas":{"type":"ARRAY","items":{"type":"STRING"}},
        "personagens":{"type":"ARRAY","items":{"type":"STRING"}},
        "clima":{"type":"ARRAY","items":{"type":"STRING"}},
        "palavras":{"type":"ARRAY","items":{"type":"STRING"}}},
        "required":["texto","descricao","pessoas","personagens","clima","palavras"]}""")

    class SemCota(val amanha: Boolean) : Exception()
    class ChaveRuim : Exception()

    fun pasta(ctx: Context) = File(ctx.filesDir, "ia").apply { mkdirs() }
    private fun arq(ctx: Context, f: Fig) = File(pasta(ctx), f.arquivo + ".json")
    fun feita(ctx: Context, f: Fig) = arq(ctx, f).exists()
    fun lida(ctx: Context, f: Fig): JSONObject? = arq(ctx, f).takeIf { it.exists() }?.let { JSONObject(it.readText()) }
    fun faltando(ctx: Context) = Store.figs(ctx).filter { !feita(ctx, it) }

    // primeiro quadro, 384px, fundo branco (transparencia confunde a leitura)
    private fun imagem(ctx: Context, f: Fig): String {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(Store.dir(ctx), f.arquivo))) { d, _, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetSize(384, 384)
        }
        val fundo = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        Canvas(fundo).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }
        val out = ByteArrayOutputStream()
        fundo.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun descrever(ctx: Context, f: Fig, chave: String): JSONObject {
        val corpo = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray()
                .put(JSONObject().put("text", PEDIDO))
                .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", imagem(ctx, f)))))))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseSchema", ESQUEMA).put("temperature", 0.4))
        var ultimo: Exception? = null
        for (m in listOf(Prefs.modeloIA(ctx)).filter { it.isNotBlank() } + MODELOS) {
            val (cod, txt) = post("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent", chave, corpo.toString())
            when {
                cod == 200 -> {
                    val r = JSONObject(txt).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                    Prefs.salvarModeloIA(ctx, m)
                    return JSONObject(r)
                }
                cod == 400 && txt.contains("API_KEY", true) || cod == 403 -> throw ChaveRuim()
                cod == 429 -> { if (txt.contains("PerDay", true)) ultimo = SemCota(true) else throw SemCota(false) }
                else -> ultimo = Exception("gemini $m: $cod ${txt.take(200)}")
            }
        }
        throw ultimo ?: Exception("gemini sem resposta")
    }

    private fun post(url: String, chave: String, corpo: String): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 20_000; c.readTimeout = 60_000
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("x-goog-api-key", chave)
        c.outputStream.use { it.write(corpo.toByteArray()) }
        val cod = c.responseCode
        val txt = (if (cod in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        c.disconnect()
        return cod to txt
    }

    // guarda a resposta e junta no indice: texto escrito no campo texto, o resto nas palavras
    fun aplicar(ctx: Context, f: Fig, r: JSONObject) {
        arq(ctx, f).writeText(r.toString())
        fun lista(k: String) = r.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it).trim() } } ?: emptyList()
        val escrito = r.optString("texto").trim()
        val partes = listOf(r.optString("descricao")) + lista("pessoas") + lista("personagens") + lista("clima") + lista("palavras")
        val vistas = mutableSetOf<String>()
        val novas = (partes + f.tags.split(" ")).map { it.lowercase().trim() }.filter { it.isNotBlank() && vistas.add(Store.norm(it)) }
        val texto = when {
            escrito.isBlank() -> f.texto
            Store.norm(f.texto).contains(Store.norm(escrito)) -> f.texto
            else -> escrito
        }
        Store.atualizar(ctx, f.arquivo) { it.copy(texto = texto, tags = novas.joinToString(" ")) }
    }

    // testa a chave com uma figurinha e devolve se deu certo e uma frase pra mostrar
    fun testar(ctx: Context, chave: String): Pair<Boolean, String> {
        val f = faltando(ctx).firstOrNull() ?: Store.figs(ctx).firstOrNull() ?: return true to "Chave guardada. As figurinhas são descritas assim que chegarem."
        return try {
            val r = descrever(ctx, f, chave)
            aplicar(ctx, f, r)
            Store.log(ctx, "ia: teste ok com ${Prefs.modeloIA(ctx)}")
            true to "Funcionou. A primeira que ela viu: \"${r.optString("descricao")}\". As outras vão sendo descritas com o app fechado."
        } catch (e: ChaveRuim) { false to "O Google recusou essa chave. Confira se copiou ela inteira."
        } catch (e: SemCota) { true to "A chave funciona, mas a cota grátis de agora acabou. O app continua sozinho mais tarde."
        } catch (e: IOException) { false to "Sem internet. Confira a conexão e tente de novo."
        } catch (e: Exception) { Store.log(ctx, "ia: teste falhou ${e.message?.take(200)}"); false to "O Google não respondeu direito. Tente de novo daqui a pouco." }
    }

    fun agendar(ctx: Context, depois: Long = 0) {
        if (Prefs.chaveIA(ctx).isBlank()) return
        val pedido = OneTimeWorkRequestBuilder<Trabalho>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(depois, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("descrever_ia", if (depois > 0) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, pedido)
    }

    class Trabalho(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
        override suspend fun doWork(): Result = try { rodar() } catch (e: Exception) {
            Store.log(applicationContext, "ia: parou com erro ${e.javaClass.simpleName} ${e.message?.take(150)}"); Result.retry()
        }

        private suspend fun rodar(): Result {
            val ctx = applicationContext
            val chave = Prefs.chaveIA(ctx)
            if (chave.isBlank()) return Result.success()
            var feitas = 0
            val fila = faltando(ctx)
            Store.log(ctx, "ia: comecou, ${fila.size} pra descrever")
            for (f in fila) {
                if (isStopped) break
                try {
                    val r = descrever(ctx, f, chave)
                    aplicar(ctx, f, r)
                    feitas++
                    if (feitas <= 3 || feitas % 25 == 0) Store.log(ctx, "ia: ${f.arquivo} ok, ${r.optJSONArray("palavras")?.length() ?: 0} palavras (${Prefs.modeloIA(ctx)})")
                    Prefs.marcarErroIA(ctx, "")
                } catch (e: SemCota) {
                    // cota do minuto: espera e segue; cota do dia: volta daqui a umas horas
                    if (e.amanha) {
                        Store.log(ctx, "ia: cota do dia acabou, $feitas feitas agora")
                        Prefs.marcarErroIA(ctx, "A cota grátis de hoje acabou. Continua sozinha amanhã")
                        agendar(ctx, 3 * 3600_000L); return Result.success()
                    }
                    delay(65_000); continue
                } catch (e: ChaveRuim) {
                    Prefs.marcarErroIA(ctx, "O Google recusou a chave. Toque pra colar outra")
                    Store.log(ctx, "ia: chave recusada"); return Result.success()
                } catch (e: IOException) {
                    // caiu a internet: o android chama de novo quando ela voltar
                    Store.log(ctx, "ia: sem internet, $feitas feitas"); return Result.retry()
                } catch (e: Exception) {
                    Store.log(ctx, "ia: ${f.arquivo} falhou ${e.javaClass.simpleName} ${e.message?.take(200)}")
                }
                delay(4_500)
            }
            Store.log(ctx, "ia: $feitas descritas, faltam ${faltando(ctx).size}")
            return Result.success()
        }
    }
}
