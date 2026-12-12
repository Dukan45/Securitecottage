package fr.parkguard.securite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Tous les extincteurs avec leur code : le stock (réserve, prêts à remplacer), ceux à jeter, et ceux en place dans les cottages et les locaux. */
@Composable
fun EcranParc() {
    val act = LocalContext.current as MainActivity
    var donnees by remember { mutableStateOf<JSONObject?>(null) }
    var recharge by remember { mutableIntStateOf(0) }
    var vue by rememberSaveable { mutableStateOf("reserve") }
    var texte by rememberSaveable { mutableStateOf("") }
    var agentF by rememberSaveable { mutableStateOf("") }
    var ajout by remember { mutableStateOf<String?>(null) }   // code à ajouter à la réserve
    var evacTout by remember { mutableStateOf(false) }
    val portee = rememberCoroutineScope()
    val garde = remember { mutableStateMapOf<String, String>() }   // type et dates gardés d'un ajout au suivant

    LaunchedEffect(recharge) { App.essayer { Api.appel("parc") }?.let { donnees = it } }
    fun codeLu(brut: String) {
        val c = brut.trim(); val d = donnees ?: return
        if (c.isEmpty()) return
        val x = d.getJSONArray("extincteurs").objets().firstOrNull { it.texte("code") == c }
        when {
            x != null -> { act.bip(true); App.aller(Ecran.Extincteur(x.getInt("cottage_id"), x.getInt("id"))) }
            App.admin -> { act.bip(true); ajout = c }
            else -> { act.bip(false); App.message = "Le code $c n'est associé à aucun extincteur. Préviens le responsable pour l'ajouter à la réserve." }
        }
    }
    LaunchedEffect(Unit) { Lecteurs.codes.collect { codeLu(it) } }

    Column(Modifier.fillMaxSize()) {
        Barre("Extincteurs", retour = true) { TextButton(onClick = { recharge++ }) { Text("⟳", color = Color.White, fontSize = 20.sp) } }
        val d = donnees
        if (d == null) { Chargement(); return@Column }
        val tous = d.getJSONArray("extincteurs").objets()
        val nRes = tous.count { it.texte("famille") == "reserve" }
        val nJet = tous.count { it.texte("famille") == "rebut" }
        val special = { x: JSONObject -> x.texte("famille") == "reserve" || x.texte("famille") == "rebut" }
        val t = texte.trim()
        val liste = tous.filter { x ->
            (vue == "" || (if (vue == "place") !special(x) else x.texte("famille") == vue)) && (agentF.isEmpty() || x.texte("agent") == agentF) &&
            (t.isEmpty() || listOf("code", "genre", "lieu", "nom").any { x.texte(it).contains(t, ignoreCase = true) })
        }
        Column(Modifier.padding(horizontal = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).border(2.dp, Orange, RoundedCornerShape(10.dp)).background(Color(0xFFFFF6F0), RoundedCornerShape(10.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Scanne le code-barres d'un extincteur", fontWeight = FontWeight.Bold)
                    Discret(if (App.admin) "Il s'ouvre. S'il est inconnu, tu peux l'ajouter à la réserve." else "Sa fiche s'ouvre.")
                }
                OutlinedButton(onClick = {
                    GmsBarcodeScanning.getClient(act).startScan().addOnSuccessListener { b -> b.rawValue?.let { codeLu(it) } }
                        .addOnFailureListener { App.message = "Appareil photo indisponible pour lire le code." }
                }) { Text("📷 Photo") }
            }
            OutlinedTextField(texte, { texte = it }, label = { Text("Code, type, cottage ou local") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                trailingIcon = { if (texte.isNotEmpty()) TextButton(onClick = { texte = "" }) { Text("✕") } })
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = vue == "reserve", onClick = { vue = "reserve" }, label = { Text("📦 Stock  $nRes") })
                FilterChip(selected = vue == "rebut", onClick = { vue = "rebut" }, label = { Text("🗑 À jeter  $nJet") })
                FilterChip(selected = vue == "place", onClick = { vue = "place" }, label = { Text("En place  ${tous.size - nRes - nJet}") })
                FilterChip(selected = vue == "", onClick = { vue = "" }, label = { Text("Tous  ${tous.size}") })
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                typesExt().forEach { (k, l, _) -> FilterChip(selected = agentF == k, onClick = { agentF = if (agentF == k) "" else k }, label = { Text("$l  " + tous.count { it.texte("agent") == k }) }, leadingIcon = { LogoExt(k, 22.dp) }) }
            }
            if (App.admin && vue == "rebut" && nJet > 0) OutlinedButton(onClick = { evacTout = true }, modifier = Modifier.fillMaxWidth()) { Text("✔ Tout est parti à la poubelle ($nJet)") }
            else if (App.admin) OutlinedButton(onClick = { ajout = "" }, modifier = Modifier.fillMaxWidth()) { Text("+ Ajouter à la réserve") }
            if (liste.isEmpty()) Discret(if (vue == "rebut") "Rien à jeter." else if (vue == "reserve" && nRes == 0) "Le stock est vide." + (if (App.admin) " Scanne un extincteur pour l'ajouter." else "") else "Aucun extincteur.")
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
            items(liste, key = { it.getInt("id") }) { x -> LigneParc(x) }
        }
    }
    if (evacTout) AlertDialog(onDismissRequest = { evacTout = false }, title = { Text("Tout est parti à la poubelle ?") },
        text = { Text("Les extincteurs à jeter sortent de la liste. Leur historique est gardé.") },
        confirmButton = { Button(onClick = {
            val ids = org.json.JSONArray(); donnees?.getJSONArray("extincteurs")?.objets()?.filter { it.texte("famille") == "rebut" }?.forEach { ids.put(it.getInt("id")) }
            evacTout = false
            portee.launch { App.essayer { Api.appel("evacues", JSONObject().put("appareils", ids)) }?.let { App.message = it.texte("message"); recharge++ } }
        }) { Text("Oui, évacués") } },
        dismissButton = { TextButton(onClick = { evacTout = false }) { Text("Annuler") } })
    ajout?.let { c -> DialogueAjoutReserve(c, donnees?.optInt("reserve") ?: 0, garde) { msg -> ajout = null; if (msg != null) { App.message = msg; recharge++ } } }
}

@Composable
private fun LigneParc(x: JSONObject) {
    val res = x.texte("famille") == "reserve"
    val jet = x.texte("famille") == "rebut"
    Column(Modifier.padding(vertical = 3.dp).fillMaxWidth().background(Color.White, RoundedCornerShape(8.dp)).border(1.dp, Color(0xFFE2E5EA), RoundedCornerShape(8.dp))
        .clickable { App.aller(Ecran.Extincteur(x.getInt("cottage_id"), x.getInt("id"))) }.padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoExt(x.texte("agent"), 30.dp)
            Text((if (x.texte("agent").isNotEmpty()) "  " else "") + x.texte("code").ifEmpty { "sans code" } + (genreExt(x).takeIf { it.isNotEmpty() }?.let { "  ·  $it" } ?: ""), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (jet) Discret("à évacuer") else if (x.optBoolean("hs")) Pastille("retard", "HS") else Pastille(x.texte("etat"))
        }
        Text(if (jet) "🗑 À jeter" else if (res) "📦 En stock" else x.texte("lieu") + (x.texte("repere").takeIf { it.isNotEmpty() }?.let { " · n°$it" } ?: "") + (x.texte("emplacement").takeIf { it.isNotEmpty() }?.let { " — $it" } ?: ""), fontSize = 14.sp)
        Discret(listOfNotNull(x.texte("date_pose").takeIf { it.isNotEmpty() }?.let { "mis en service " + dateFr(it) },
            x.texte("date_revision").takeIf { it.isNotEmpty() }?.let { "contrôle annuel " + dateFr(it) },
            x.optJSONArray("raisons")?.optJSONObject(0)?.texte("texte")).joinToString(" · "))
    }
}

/** Ajout d'un extincteur à la réserve (responsable) : code scanné, type, mise en service, dernier contrôle annuel. */
@Composable
private fun DialogueAjoutReserve(codeInitial: String, reserve: Int, garde: MutableMap<String, String>, fini: (String?) -> Unit) {
    val portee = rememberCoroutineScope()
    var code by remember { mutableStateOf(codeInitial) }
    var modele by remember { mutableStateOf(garde["modele"] ?: "") }
    var agent by remember { mutableStateOf(garde["agent"] ?: "") }
    var mes by remember { mutableStateOf(garde["date_pose"] ?: "") }
    var rev by remember { mutableStateOf(garde["date_revision"] ?: "") }
    var envoi by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(Unit) { App.captureCode = { code = it.trim() }; onDispose { App.captureCode = null } }
    AlertDialog(onDismissRequest = { fini(null) }, title = { Text("Ajouter à la réserve") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(code, { code = it.take(60) }, label = { Text("Code-barres") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ChoixType(agent, modele) { ag, m -> agent = ag; modele = m }
                ChampDate("Mise en service", mes, Modifier.fillMaxWidth()) { mes = it }
                ChampDate("Dernier contrôle annuel", rev, Modifier.fillMaxWidth()) { rev = it }
                Discret("Le type et les dates restent remplis pour l'extincteur suivant.")
            }
        },
        confirmButton = {
            Button(enabled = !envoi && code.isNotBlank(), onClick = {
                envoi = true
                portee.launch {
                    val r = App.essayer { Api.appel("appareil_ajout", JSONObject().put("id", reserve).put("code", code.trim()).put("agent", agent).put("modele", modele).put("date_pose", mes).put("date_revision", rev)) }
                    envoi = false
                    if (r != null) { garde["modele"] = modele; garde["agent"] = agent; garde["date_pose"] = mes; garde["date_revision"] = rev; fini(r.texte("message").ifEmpty { "Ajouté." }) }
                }
            }) { Text("Ajouter") }
        },
        dismissButton = { TextButton(onClick = { fini(null) }) { Text("Annuler") } })
}
