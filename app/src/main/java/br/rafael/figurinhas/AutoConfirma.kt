package br.rafael.figurinhas

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

// confirma o "Update" do pacote que o whatsapp mostra quando o app reenvia o pacote
// so toca nos segundos logo depois que o proprio app pediu. tambem percebe quando a pessoa favorita uma figurinha
class AutoConfirma : AccessibilityService() {

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.packageName != "com.whatsapp") return
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val t = (e.text.joinToString(" ") + " " + (e.contentDescription ?: "")).trim()
            // favoritou ou desfavoritou: busca a novidade daqui a pouco, com o whatsapp ja avisado
            if (FAVORITOU.containsMatchIn(t) && Prefs.conectado(this)) {
                Store.log(this, "favorita: tocou em \"${t.take(40)}\"")
                Sync.pedir(manual = false, espera = 20_000)
            }
            return
        }
        if (System.currentTimeMillis() - pedidoEm > 12_000) return
        val raiz = rootInActiveWindow ?: return
        for (t in TEXTOS) {
            for (n in raiz.findAccessibilityNodeInfosByText(t)) {
                if (n.text?.toString()?.trim()?.equals(t, ignoreCase = true) != true) continue
                var c: AccessibilityNodeInfo? = n
                while (c != null && !c.isClickable) c = c.parent
                if (c?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                    pedidoEm = 0
                    Store.log(this, "confirmacao automatica: tocou em \"$t\"")
                    return
                }
            }
        }
    }

    override fun onInterrupt() {}

    companion object {
        @Volatile var pedidoEm = 0L
        private val FAVORITOU = Regex("(add|remove|adicionar|remover|tirar).{0,12}favou?rit", RegexOption.IGNORE_CASE)
        private val TEXTOS = listOf("Update", "Atualizar", "Actualizar", "Add", "Adicionar", "Agregar", "Add to WhatsApp", "Adicionar ao WhatsApp")

        fun ativo(ctx: Context): Boolean {
            val lista = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val eu = ComponentName(ctx, AutoConfirma::class.java)
            return lista.split(':').any { ComponentName.unflattenFromString(it) == eu }
        }
    }
}
