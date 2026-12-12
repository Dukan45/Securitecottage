package fr.parkguard.securite

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Fiche d'un extincteur des bâtiments : toutes ses informations, son contrôle et son historique. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EcranExtincteur(cid: Int, aid: Int, codeScanne: String) {
    val act = LocalContext.current as MainActivity
    val portee = rememberCoroutineScope()
    var fiche by remember(cid, aid) { mutableStateOf<JSONObject?>(null) }
    var histo by remember(cid, aid) { mutableStateOf<List<JSONObject>?>(null) }
    var recharge by remember { mutableIntStateOf(0) }
    var s by remember(cid, aid, codeScanne) {
        mutableStateOf(if (codeScanne.isEmpty()) Saisie() else Saisie(code = codeScanne, scanne = true, r = "ok", info = "✓ Code $codeScanne scanné"))
    }
    var envoi by remember { mutableStateOf(false) }
    var dialogue by remember { mutableStateOf<String?>(null) }
    val exigeCode = App.reglages?.optBoolean("exiger_code", true) ?: true

    LaunchedEffect(cid, aid, recharge) {
        App.essayer { Api.appel("cottage", params = mapOf("id" to cid.toString())) }?.let { j ->
            fiche = j
            j.getJSONArray("appareils").objets().firstOrNull { it.getInt("id") == aid }?.let { a ->
                if (s.daterev.isEmpty()) s = s.copy(daterev = a.texte("date_revision"))
                if (codeScanne.isNotEmpty() && a.texte("code").isEmpty()) s = s.copy(info = "✓ Nouveau code $codeScanne : il sera associé à cet extincteur à l'enregistrement")
                else if (codeScanne.isNotEmpty()) s = s.copy(info = "✓ Code $codeScanne : c'est bien cet extincteur")
            }
        }
        App.essayer { Api.appel("historique", params = mapOf("appareil" to aid.toString(), "du" to "2000-01-01", "au" to aujourdhui())) }?.let { histo = it.getJSONArray("evenements").objets() }
    }
    // autre code scanné depuis cette fiche
    LaunchedEffect(cid, aid) {
        Lecteurs.codes.collect { brut ->
            val c = brut.trim(); if (c.isEmpty()) return@collect
            val a = fiche?.getJSONArray("appareils")?.objets()?.firstOrNull { it.getInt("id") == aid } ?: return@collect
            if (a.texte("code") == c || (a.texte("code").isEmpty() && s.code == c)) { act.bip(true); s = s.copy(code = c, scanne = true, r = if (s.r.isEmpty()) "ok" else s.r, info = "✓ Code $c : c'est bien cet extincteur"); return@collect }
            val r = App.essayer { Api.appel("code", params = mapOf("code" to c)) } ?: return@collect
            if (r.optBoolean("ok")) {
                act.bip(true); App.retour()
                App.aller(if (r.texte("famille") != "cottage") Ecran.Extincteur(r.getInt("cottage_id"), r.getInt("appareil"), c) else Ecran.Cottage(r.getInt("cottage_id")))
            } else if (a.texte("code").isEmpty()) {
                act.bip(true); s = s.copy(code = c, scanne = true, r = if (s.r.isEmpty()) "ok" else s.r, info = "✓ Nouveau code $c : il sera associé à cet extincteur à l'enregistrement")
            } else { act.bip(false); App.message = "Le code $c n'est associé à aucun extincteur. Ouvre le local de cet extincteur pour l'associer." }
        }
    }

    val f = fiche
    val a = f?.getJSONArray("appareils")?.objets()?.firstOrNull { it.getInt("id") == aid }
    Column(Modifier.fillMaxSize()) {
        Barre(if (a != null) "Extincteur" + (a.texte("repere").takeIf { it.isNotEmpty() }?.let { " n°$it" } ?: "") else "Extincteur", retour = true)
        if (f == null) { Chargement(); return@Column }
        if (a == null) { Discret("   Cet extincteur n'existe plus (retiré)."); return@Column }
        val bat = f.texte("famille") == "batiment"
        val jet = f.texte("famille") == "rebut"
        val res = f.texte("famille") == "reserve" || jet   // hors place : ni contrôle ni changement
        val actif = f.optBoolean("present") && !App.lecture
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp)) {
            // ------------------------------------------------ informations
            Carte {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LogoExt(a.texte("agent"), 40.dp)
                    Text(a.texte("emplacement").ifEmpty { "Extincteur" }, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    Pastille(a.texte("etat"))
                }
                val lignes = listOf(
                    (if (res) "Où" else if (bat) "Local" else "Cottage") to if (jet) "🗑 À jeter" else if (res) "📦 En stock (réserve)" else (f.texte("numero") + (f.texte("zone").takeIf { it.isNotEmpty() }?.let { if (bat) " · $it" else " · zone $it" } ?: "")),
                    "N° sur la fiche" to a.texte("repere"),
                    "Type" to genreExt(a).ifEmpty { "à préciser (📅 Type et dates)" },
                    "Code-barres" to a.texte("code").ifEmpty { "pas encore associé" },
                    "Mise en service" to (if (a.texte("date_pose").isEmpty()) "à renseigner" else dateFr(a.texte("date_pose"))),
                    "À remplacer avant" to dateFr(a.texte("remplacer_le")).takeIf { a.texte("remplacer_le").isNotEmpty() }.orEmpty(),
                    "Dernier contrôle annuel" to (if (a.texte("date_revision").isEmpty()) "à renseigner" else dateFr(a.texte("date_revision"))),
                    "Prochain contrôle annuel" to dateFr(a.texte("rev_suivante")).takeIf { a.texte("rev_suivante").isNotEmpty() }.orEmpty(),
                    "Dernière visite" to (if (a.texte("dernier_controle").isEmpty()) "jamais" else dateFr(a.texte("dernier_controle"), true)),
                    "Prochaine visite" to dateFr(a.texte("prochain")).takeIf { a.texte("prochain").isNotEmpty() }.orEmpty(),
                ).filter { it.second.isNotEmpty() }
                lignes.forEach { (k, v) ->
                    Row(Modifier.padding(vertical = 1.dp)) {
                        Text(k, color = Doux, fontSize = 14.sp, modifier = Modifier.width(170.dp))
                        Text(v, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (jet) {
                Discret("Retiré : il attend la poubelle. S'il est encore bon, remets-le dans le stock.")
                if (App.admin) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { dialogue = "vers_reserve" }) { Text("↩ Stock") }
                    OutlinedButton(onClick = { dialogue = "evacue" }) { Text("✔ Parti à la poubelle") }
                }
            } else if (res) {
                Discret("Pour le mettre en place : ouvre l'extincteur qu'il remplace, « Extincteur changé », puis scanne ce code. Pour un nouvel emplacement : « Ajouter » dans le local (responsable) avec ce code.")
                if (!App.lecture) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { dialogue = "revision" }) { Text("📅 Type et dates") }
                    if (App.admin) OutlinedButton(onClick = { dialogue = "modif" }) { Text("Corriger") }
                    if (App.admin) OutlinedButton(onClick = { dialogue = "jeter" }) { Text("🗑 À jeter") }
                }
            }
            // ------------------------------------------------ contrôle
            if (!App.lecture && !res) {
                Titre("Contrôle")
                if (!actif) Discret("Scanne d'abord le tag NFC du cottage (depuis la fiche du cottage).")
                BlocExtincteur(a, s, actif, exigeCode, bat) { s = it }
                Button(enabled = actif && !envoi && s.r.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(54.dp), onClick = {
                    envoi = true
                    portee.launch {
                        val r = App.essayer { Api.appel("controle", JSONObject().put("id", cid).put("appareils", JSONArray().put(s.json(aid.toString(), bat))).put("points", JSONObject())) }
                        envoi = false
                        if (r != null) {
                            val err = r.optJSONArray("erreurs")?.let { e -> (0 until e.length()).map { e.getString(it) } } ?: emptyList()
                            act.bip(err.isEmpty())
                            App.message = (listOf(r.texte("message")) + err + listOf(r.texte("alerte"))).filter { it.isNotEmpty() }.joinToString("\n")
                            if (r.optInt("enregistres") > 0) { s = Saisie(); recharge++ }
                        }
                    }
                }) { Text(if (envoi) "Envoi…" else "Enregistrer le contrôle", fontSize = 16.sp) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { dialogue = "remplacement" }) { Text("Extincteur changé") }
                    OutlinedButton(onClick = { dialogue = "revision" }) { Text("📅 Type et dates") }
                    if (App.admin) OutlinedButton(onClick = { dialogue = "modif" }) { Text("Corriger") }
                    if (App.admin) OutlinedButton(onClick = { dialogue = "vers_reserve" }) { Text("↩ Réserve") }
                    if (App.admin) OutlinedButton(onClick = { dialogue = "jeter" }) { Text("🗑 À jeter") }
                    if (App.admin) TextButton(onClick = { dialogue = "retrait" }) { Text("Retirer", color = Rouge) }
                }
            }
            if (!res) TextButton(onClick = { val prec = App.pile.getOrNull(App.pile.size - 2); App.retour(); if (prec != Ecran.Cottage(cid)) App.aller(Ecran.Cottage(cid)) }) { Text(if (bat) "Voir tout le local « ${f.texte("numero")} »" else "Voir tout le cottage") }

            // ------------------------------------------------ historique
            Titre("Historique de l'extincteur")
            val h = histo
            if (h == null) Discret("Chargement…") else if (h.isEmpty()) Discret("Aucun événement.") else h.take(50).forEach { LigneEvenement(it, avecCottage = false) }
            Spacer(Modifier.height(30.dp))
        }
    }
    dialogue?.let { type ->
        DialogueGestion(type, a, cid, f) { msg -> dialogue = null; if (msg != null) { App.message = msg; if (type in listOf("retrait", "vers_reserve", "remplacement", "jeter", "evacue")) App.retour() else recharge++ } }
    }
}
