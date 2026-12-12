package fr.parkguard.securite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Ce que l'agent a saisi pour un appareil. */
data class Saisie(val r: String = "", val c: String = "", val code: String = "", val daterev: String = "", val datemes: String = "",
                  val present: Boolean = true, val plombe: Boolean = true, val pression: Boolean = true, val scanne: Boolean = false, val info: String = "",
                  // bâtiments : les 6 points de la fiche de vérification
                  val picto: Boolean = true, val datectl: Boolean = true, val fixation: Boolean = true, val etatGen: Boolean = true) {
    fun nonConforme(bat: Boolean) = !present || !plombe || (if (bat) !picto || !datectl || !fixation || !etatGen else !pression)
    /** Saisie envoyée à l'API (action « controle »). */
    fun json(cle: String, bat: Boolean): JSONObject {
        val o = JSONObject().put("id", cle).put("r", r).put("c", c).put("code", code).put("daterev", daterev).put("datemes", datemes).put("present", present).put("plombe", plombe)
        if (bat) o.put("picto", picto).put("datectl", datectl).put("fixation", fixation).put("etat_gen", etatGen) else o.put("pression", pression)
        return o
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EcranCottage(id: Int) {
    val act = LocalContext.current as MainActivity
    val portee = rememberCoroutineScope()
    var f by remember(id) { mutableStateOf<JSONObject?>(null) }
    var recharge by remember { mutableIntStateOf(0) }
    val saisies = remember(id) { mutableStateMapOf<String, Saisie>() }
    val points = remember(id) { mutableStateMapOf<String, String>() }
    var nouveau by remember(id) { mutableStateOf<Saisie?>(null) }
    var lier by remember { mutableStateOf(false) }
    var proposeTag by remember { mutableStateOf<String?>(null) }
    var proposeExt by remember { mutableStateOf<String?>(null) }
    var dialogue by remember { mutableStateOf<Pair<String, JSONObject?>?>(null) }   // (type, appareil)
    var filtreExt by remember(id) { mutableStateOf("") }          // bâtiments : n° ou localisation de l'extincteur cherché
    var codeAAssocier by remember(id) { mutableStateOf<String?>(null) }   // bâtiments : code inconnu, à associer à l'extincteur choisi
    var envoi by remember { mutableStateOf(false) }
    val exigeCode = App.reglages?.optBoolean("exiger_code", true) ?: true

    LaunchedEffect(id, recharge) {
        App.essayer { Api.appel("cottage", params = mapOf("id" to id.toString())) }?.let { j ->
            f = j
            j.getJSONArray("appareils").objets().filter { it.texte("type") == "extincteur" }.forEach { a ->
                val k = a.getInt("id").toString()
                if (saisies[k]?.daterev.isNullOrEmpty()) saisies[k] = (saisies[k] ?: Saisie()).copy(daterev = a.texte("date_revision"))
            }
        }
    }
    fun lierTag(uid: String) = portee.launch {
        val r = App.essayer { Api.appel("lier_tag", JSONObject().put("id", id).put("uid", uid)) } ?: run { act.bip(false); return@launch }
        act.bip(true); App.message = r.texte("message"); recharge++
    }
    // NFC : tag de ce cottage (présence), d'un autre cottage (on y va), ou tag à associer
    LaunchedEffect(id) {
        Lecteurs.nfc.collect { uid ->
            if (lier) { lier = false; lierTag(uid); return@collect }
            val r = App.essayer { Api.appel("tag", JSONObject().put("uid", uid)) } ?: return@collect
            when {
                r.optBoolean("ok") && r.getInt("id") == id -> { act.bip(true); recharge++ }
                r.optBoolean("ok") -> { act.bip(true); App.retour(); App.aller(Ecran.Cottage(r.getInt("id"))) }
                else -> {
                    act.bip(false)
                    val fiche = f
                    if (fiche != null && App.admin) proposeTag = uid
                    else App.message = r.optString("erreur", "Tag non reconnu.")
                }
            }
        }
    }
    // code-barres d'un extincteur (gâchette du PDA ou appareil photo)
    fun codeLu(brut: String) {
        val c = brut.trim()
        val fiche = f ?: return
        if (c.isEmpty()) return
        if (!fiche.optBoolean("present")) { act.bip(false); App.message = "Scanne d'abord le tag NFC du cottage."; return }
        val exts = fiche.getJSONArray("appareils").objets().filter { it.texte("type") == "extincteur" }
        val bat = fiche.texte("famille") == "batiment"
        exts.firstOrNull { it.texte("code") == c }?.let { a ->
            val k = a.getInt("id").toString()
            act.bip(true)
            saisies[k] = (saisies[k] ?: Saisie()).let { s -> s.copy(code = c, scanne = true, r = if (s.r.isEmpty()) "ok" else s.r, info = "✓ Code $c : c'est bien " + (if (bat) "l'extincteur n°" + a.texte("repere") else "l'extincteur de ce cottage")) }
            if (bat) { App.aller(Ecran.Extincteur(id, a.getInt("id"), c)); return }
            return
        }
        portee.launch {
            val r = App.essayer { Api.appel("code", params = mapOf("code" to c)) }
            if (r != null && r.optBoolean("ok") && r.texte("famille") == "rebut") { act.bip(false); App.message = "Le code $c est celui d'un extincteur mis à jeter. S'il est encore bon, un responsable peut le remettre dans le stock (🧯 Extincteurs)."; return@launch }
            if (r != null && r.optBoolean("ok") && r.texte("famille") == "reserve") {
                if (!bat) { act.bip(true); proposeExt = c; return@launch }   // extincteur de la réserve trouvé dans ce cottage : il y sera placé
                act.bip(false); App.message = "Le code $c est celui d'un extincteur de la réserve. Pour le mettre à la place d'un extincteur : ouvre celui-ci, « Extincteur changé », puis scanne ce code."; return@launch
            }
            if (r != null && r.optBoolean("ok")) { act.bip(false); App.message = "Le code $c est celui d'un extincteur " + (if (bat) "de « ${r.texte("cottage")} »" else "du cottage ${r.texte("cottage")}") + " : ce n'est pas le bon extincteur, ou il a été déplacé."; return@launch }
            if (bat) { act.bip(true); codeAAssocier = c; return@launch }   // plusieurs extincteurs dans le local : l'agent choisit lequel
            val libre = exts.firstOrNull { it.texte("code").isEmpty() && saisies[it.getInt("id").toString()]?.scanne != true }
            if (libre != null) {
                val k = libre.getInt("id").toString()
                act.bip(true)
                saisies[k] = (saisies[k] ?: Saisie()).let { s -> s.copy(code = c, scanne = true, r = if (s.r.isEmpty()) "ok" else s.r, info = "✓ Nouveau code $c : il sera associé à cet extincteur") }
            } else { act.bip(false); proposeExt = c }
        }
    }
    LaunchedEffect(id) { Lecteurs.codes.collect { codeLu(it) } }

    val fiche = f
    Column(Modifier.fillMaxSize()) {
        Barre((if (fiche?.texte("famille") == "batiment") "" else "Cottage ") + (fiche?.texte("numero") ?: ""), retour = true) {
            TextButton(onClick = { App.aller(Ecran.Historique(fiche?.texte("numero") ?: "")) }) { Text("Historique", color = Color.White) }
        }
        if (fiche == null) { Chargement(); return@Column }
        val apps = fiche.getJSONArray("appareils").objets()
        val daafs = apps.filter { it.texte("type") == "daaf" }
        val exts = apps.filter { it.texte("type") == "extincteur" }
        val present = fiche.optBoolean("present")
        val actif = present && !App.lecture
        val bat = fiche.texte("famille") == "batiment"

        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pastille(fiche.texte("etat"))
                Discret(listOfNotNull(fiche.texte("zone").takeIf { it.isNotEmpty() }?.let { if (bat) it else "Zone $it" }, if (bat) "${exts.size} extincteurs" else null,                     fiche.texte("note").takeIf { it.isNotEmpty() }).joinToString(" · "))
            }
            // bandeau du tag NFC (cottages)
            if (!App.lecture && !bat) {
                val (bord, fond) = when { !fiche.optBoolean("tag") -> Color(0xFFC9CED6) to Color.White; present -> Vert to VertF; else -> Orange to Color(0xFFFFF6F0) }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).border(2.dp, bord, RoundedCornerShape(10.dp)).background(fond, RoundedCornerShape(10.dp)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("📶", fontSize = 26.sp)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        when {
                            lier -> { Text("Approche le tag à associer…", fontWeight = FontWeight.Bold) }
                            !fiche.optBoolean("tag") -> { Text("Aucun tag NFC sur ce cottage", fontWeight = FontWeight.Bold); Discret(if (App.admin) "Contrôle possible sans scan. Pose un pointeau puis associe-le." else "Contrôle possible sans scan. Le gestionnaire doit encoder son pointeau.") }
                            present -> { Text("Tag du cottage scanné", fontWeight = FontWeight.Bold); Discret("Tu peux faire le contrôle.") }
                            else -> { Text("Scanne le tag NFC du cottage", fontWeight = FontWeight.Bold); Discret("Approche l'appareil du tag, à l'entrée du cottage.") }
                        }
                    }
                    if (App.admin) OutlinedButton(onClick = { lier = !lier }) { Text(if (lier) "Annuler" else if (fiche.optBoolean("tag")) "Changer" else "Associer") }
                }
            }

            // ------------------------------------------------ DAAF
            if (!bat) Row(verticalAlignment = Alignment.CenterVertically) {
                Titre("DAAF"); Spacer(Modifier.weight(1f))
                if (actif && daafs.isNotEmpty()) OutlinedButton(onClick = { daafs.forEach { a -> val k = a.getInt("id").toString(); saisies[k] = (saisies[k] ?: Saisie()).copy(r = "ok") } }) { Text("Tous les DAAF OK") }
            }
            if (daafs.isEmpty() && !bat) Discret("Aucun DAAF enregistré dans ce cottage.")
            daafs.forEach { a ->
                val k = a.getInt("id").toString(); val s = saisies[k] ?: Saisie()
                CarteAppareil(a) {
                    Discret(listOf(a.texte("modele"), "péremption " + dateFr(a.texte("date_fin")), if (a.texte("dernier_controle").isEmpty()) "jamais contrôlé" else "contrôlé le " + dateFr(a.texte("dernier_controle"))).filter { it.isNotEmpty() }.joinToString(" · "))
                    if (!App.lecture) {
                        Choix(listOf("ok" to "Test OK", "hs" to "HS", "absent" to "Non présent"), s.r, actif) { saisies[k] = s.copy(r = it) }
                        OutlinedTextField(s.c, { saisies[k] = s.copy(c = it.take(500)) }, label = { Text("Commentaire") }, singleLine = true, enabled = actif, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            // ------------------------------------------------ extincteurs
            Titre(if (exts.size > 1) "Extincteurs" else "Extincteur")
            when (fiche.texte("extincteur")) { "non" -> if (exts.isEmpty()) Discret("Pas d'extincteur dans ce cottage. S'il y en a un, scanne son code-barres pour l'ajouter."); "na" -> if (exts.isEmpty()) Discret("Extincteur : non applicable.") }
            if (actif) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Appuie sur la gâchette face au code-barres", fontWeight = FontWeight.SemiBold, fontSize = 14.sp); Discret("L'extincteur scanné s'ouvre pour le contrôle.") }
                OutlinedButton(onClick = {
                    GmsBarcodeScanning.getClient(act).startScan().addOnSuccessListener { b -> b.rawValue?.let { codeLu(it) } }
                        .addOnFailureListener { App.message = "Appareil photo indisponible pour lire le code." }
                }) { Text("📷 Photo") }
            }
            val filtre = filtreExt.trim()
            if (bat) {
                OutlinedTextField(filtreExt, { filtreExt = it }, label = { Text("N° ou localisation de l'extincteur") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { if (filtreExt.isNotEmpty()) TextButton(onClick = { filtreExt = "" }) { Text("Tous") } })
                Discret("Scanne un extincteur : il s'affiche seul. Les extincteurs déjà saisis restent visibles.")
            }
            val visibles = if (!bat || filtre.isEmpty()) exts else exts.filter { a ->
                a.texte("repere").equals(filtre, true) || a.texte("emplacement").contains(filtre, true) || (saisies[a.getInt("id").toString()]?.r ?: "").isNotEmpty()
            }
            visibles.forEach { a ->
                val k = a.getInt("id").toString(); val s = saisies[k] ?: Saisie()
                BlocExtincteur(a, s, actif, exigeCode, bat) { saisies[k] = it }
            }
            if (bat && visibles.isEmpty()) Discret("Aucun extincteur « $filtre » dans ce local.")
            nouveau?.let { s ->
                BlocExtincteur(null, s, actif, exigeCode, bat) { nouveau = it }
                TextButton(onClick = { nouveau = null }) { Text("Ne pas ajouter cet extincteur") }
            }

            // ------------------------------------------------ points du cottage (pas pour les bâtiments)
            if (!App.lecture) {
                if (!bat) {
                Titre("Points du cottage")
                val avant = fiche.optJSONObject("derniere_visite") ?: JSONObject()
                val defs = App.reglages?.optJSONArray("points")?.objets() ?: emptyList()
                Carte {
                    defs.forEach { p ->
                        val cle = p.texte("cle"); val choix = p.optJSONArray("choix")
                        Text(p.texte("libelle") + (avant.texte(cle).takeIf { it.isNotEmpty() }?.let { "   (avant : $it)" } ?: ""), fontSize = 14.sp, color = Doux)
                        if (choix == null) OutlinedTextField(points[cle] ?: "", { points[cle] = it.take(5) }, label = { Text("°C") }, singleLine = true, enabled = actif,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.width(120.dp))
                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (0 until choix.length()).map { choix.getString(it) }.forEach { v ->
                                FilterChip(selected = points[cle] == v, enabled = actif, onClick = { points[cle] = if (points[cle] == v) "" else v }, label = { Text(v) })
                            }
                        }
                    }
                    OutlinedTextField(points["actions"] ?: "", { points["actions"] = it.take(500) }, label = { Text("Actions menées si anomalie") }, enabled = actif, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(points["commentaire"] ?: "", { points["commentaire"] = it.take(500) }, label = { Text("Commentaires") }, enabled = actif, modifier = Modifier.fillMaxWidth())
                }
                }
                Button(enabled = actif && !envoi, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(54.dp), onClick = envoyer@{
                    val liste = JSONArray()
                    fun ajoute(cle: String, s: Saisie) {
                        if (s.r.isEmpty()) return
                        liste.put(s.json(cle, bat))
                    }
                    apps.forEach { a -> saisies[a.getInt("id").toString()]?.let { ajoute(a.getInt("id").toString(), it) } }
                    nouveau?.let { ajoute("new", it) }
                    val pts = JSONObject(); points.forEach { (cle, v) -> if (v.isNotBlank()) pts.put(cle, v) }
                    if (liste.length() == 0 && pts.length() == 0) { App.message = "Choisis un résultat pour au moins un appareil."; return@envoyer }
                    envoi = true
                    portee.launch {
                        val r = App.essayer { Api.appel("controle", JSONObject().put("id", id).put("appareils", liste).put("points", pts)) }
                        envoi = false
                        if (r != null) {
                            val err = r.optJSONArray("erreurs")?.let { e -> (0 until e.length()).map { e.getString(it) } } ?: emptyList()
                            act.bip(err.isEmpty())
                            App.message = (listOf(r.texte("message")) + err + listOf(r.texte("alerte"))).filter { it.isNotEmpty() }.joinToString("\n")
                            if (r.optInt("enregistres") > 0) { saisies.clear(); points.clear(); nouveau = null; filtreExt = ""; recharge++ }
                        }
                    }
                }) { Text(if (envoi) "Envoi…" else "Enregistrer le contrôle", fontSize = 16.sp) }
            }

            // ------------------------------------------------ changement, informations
            Titre("Changement et informations")
            (if (bat) visibles else apps).forEach { a ->
                Carte {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.texte("nom"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Pastille(a.texte("etat"))
                    }
                    if (a.texte("type") == "daaf") Discret(a.texte("modele")) else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LogoExt(a.texte("agent"), 24.dp); Discret(listOf(genreExt(a), if (a.texte("code").isEmpty()) "sans code-barres" else "code " + a.texte("code")).filter { it.isNotEmpty() }.joinToString(" · ")) }
                    if (!App.lecture) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { dialogue = "remplacement" to a }) { Text(if (a.texte("type") == "daaf") "DAAF changé" else "Extincteur changé") }
                        if (a.texte("type") == "extincteur") OutlinedButton(onClick = { dialogue = "revision" to a }) { Text("📅 Type et dates") }
                        if (bat) OutlinedButton(onClick = { App.aller(Ecran.Extincteur(id, a.getInt("id"))) }) { Text("Fiche") }
                        if (App.admin) OutlinedButton(onClick = { dialogue = "modif" to a }) { Text("Corriger") }
                        if (App.admin && a.texte("type") == "extincteur") OutlinedButton(onClick = { dialogue = "vers_reserve" to a }) { Text("↩ Réserve") }
                        if (App.admin && a.texte("type") == "extincteur") OutlinedButton(onClick = { dialogue = "jeter" to a }) { Text("🗑 À jeter") }
                        if (App.admin) TextButton(onClick = { dialogue = "retrait" to a }) { Text("Retirer", color = Rouge) }
                    }
                }
            }
            if (App.admin) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { dialogue = "ajout" to null }) { Text("Ajouter un appareil") }
                if (!bat) OutlinedButton(onClick = { dialogue = "cottage" to null }) { Text("Zone, note, extincteur") }
                if (fiche.optBoolean("tag")) TextButton(onClick = { dialogue = "retirer_tag" to null }) { Text("Retirer le tag", color = Rouge) }
                TextButton(onClick = { dialogue = "retirer_cottage" to null }) { Text(if (bat) "Retirer ce local" else "Retirer ce cottage", color = Rouge) }
            }

            // ------------------------------------------------ historique récent
            Titre("Derniers événements")
            fiche.getJSONArray("historique").objets().take(15).forEach { LigneEvenement(it, avecCottage = false) }
            Spacer(Modifier.height(30.dp))
        }
    }

    // ---------------------------------------------------------------- fenêtres
    proposeTag?.let { uid ->
        AlertDialog(onDismissRequest = { proposeTag = null }, title = { Text("Tag inconnu") },
            text = { Text("Ce tag n'est associé à aucun cottage. L'associer au cottage ${fiche?.texte("numero")} ?") },
            confirmButton = { Button(onClick = { proposeTag = null; lierTag(uid) }) { Text("Associer") } },
            dismissButton = { TextButton(onClick = { proposeTag = null }) { Text("Non") } })
    }
    proposeExt?.let { c ->
        AlertDialog(onDismissRequest = { proposeExt = null }, title = { Text("Code inconnu") },
            text = { Text("Le code $c n'est encore associé à aucun extincteur de ce cottage (code inconnu ou extincteur de la réserve). L'ajouter comme extincteur de ce cottage ?") },
            confirmButton = { Button(onClick = { proposeExt = null; act.bip(true); nouveau = Saisie(r = "ok", code = c, scanne = true, info = "✓ Code $c : nouvel extincteur") }) { Text("Ajouter") } },
            dismissButton = { TextButton(onClick = { proposeExt = null }) { Text("Ignorer") } })
    }
    codeAAssocier?.let { c ->
        val libres = fiche?.getJSONArray("appareils")?.objets()?.filter { it.texte("type") == "extincteur" && it.texte("code").isEmpty() && saisies[it.getInt("id").toString()]?.scanne != true } ?: emptyList()
        AlertDialog(onDismissRequest = { codeAAssocier = null }, title = { Text("Nouveau code $c") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(if (libres.isEmpty()) "Tous les extincteurs de ce local ont déjà un code. Préviens le responsable." else "Quel extincteur porte ce code ?")
                    libres.forEach { a ->
                        TextButton(onClick = {
                            val k = a.getInt("id").toString()
                            codeAAssocier = null
                            App.aller(Ecran.Extincteur(id, a.getInt("id"), c))   // le code sera associé à l'enregistrement du contrôle
                        }, modifier = Modifier.fillMaxWidth()) { Text("n°" + a.texte("repere") + " — " + a.texte("emplacement"), modifier = Modifier.fillMaxWidth()) }
                    }
                }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { codeAAssocier = null }) { Text("Annuler") } })
    }
    dialogue?.let { (type, a) ->
        DialogueGestion(type, a, id, fiche) { msg -> dialogue = null; if (msg != null) { App.message = msg; recharge++ } }
    }
}

@Composable
internal fun CarteAppareil(a: JSONObject?, contenu: @Composable () -> Unit) {
    val etat = a?.texte("etat") ?: "jamais"
    val s = styleEtat(etat)
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).background(Color.White, RoundedCornerShape(10.dp))) {
        Column(Modifier.fillMaxWidth().border(1.dp, Color(0xFFE2E5EA), RoundedCornerShape(10.dp)).padding(start = 0.dp)) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(s.c, RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)))
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a?.texte("nom") ?: "Nouvel extincteur", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (a != null) Pastille(etat) else Pastille("jamais", "À ajouter")
                }
                a?.optJSONArray("raisons")?.objets()?.forEach { r ->
                    Text(r.texte("texte"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = styleEtat(r.texte("niveau")).c)
                }
                contenu()
            }
        }
    }
}

@Composable
internal fun BlocExtincteur(a: JSONObject?, s: Saisie, actif: Boolean, exigeCode: Boolean, bat: Boolean, change: (Saisie) -> Unit) {
    CarteAppareil(a) {
        if (a != null && genreExt(a).isNotEmpty()) GenreAvecLogo(a, 13.sp)
        Text(if (s.scanne) s.info else if (a != null && a.texte("code").isNotEmpty()) "Code ${a.texte("code")} — pas encore scanné" else "Pas encore de code-barres : le premier code scanné sera associé à cet extincteur",
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (s.scanne) Vert else Doux)
        if (a != null) {
            Discret("Mise en service : " + (if (a.texte("date_pose").isEmpty()) "à renseigner" else dateFr(a.texte("date_pose")) +
                (a.texte("remplacer_le").takeIf { it.isNotEmpty() }?.let { " · à remplacer avant le " + dateFr(it) } ?: "")))
            Discret("Dernier contrôle annuel : " + (if (a.texte("date_revision").isEmpty()) "à renseigner" else dateFr(a.texte("date_revision")) +
                (a.texte("rev_suivante").takeIf { it.isNotEmpty() }?.let { " · prochain avant le " + dateFr(it) } ?: "")) +
                " · " + (if (a.texte("dernier_controle").isEmpty()) "jamais visité" else "visité le " + dateFr(a.texte("dernier_controle"))))
        }
        if (App.lecture) return@CarteAppareil
        ChampDate("Dernier contrôle annuel (étiquette)", s.daterev, Modifier.fillMaxWidth()) { change(s.copy(daterev = it)) }
        if (a == null || a.texte("date_pose").isEmpty()) ChampDate("Mise en service", s.datemes, Modifier.fillMaxWidth()) { change(s.copy(datemes = it)) }
        val cases = if (bat) listOf(Triple("Présence", s.present) { b: Boolean -> s.copy(present = b) },
                                    Triple("Pictogramme", s.picto) { b: Boolean -> s.copy(picto = b) },
                                    Triple("Plombage", s.plombe) { b: Boolean -> s.copy(plombe = b) },
                                    Triple("Date de contrôle", s.datectl) { b: Boolean -> s.copy(datectl = b) },
                                    Triple("Fixation murale", s.fixation) { b: Boolean -> s.copy(fixation = b) },
                                    Triple("État général", s.etatGen) { b: Boolean -> s.copy(etatGen = b) })
                    else listOf(Triple("Présent et accessible", s.present) { b: Boolean -> s.copy(present = b) },
                                Triple("Goupille et plomb", s.plombe) { b: Boolean -> s.copy(plombe = b) },
                                Triple("Aiguille dans le vert", s.pression) { b: Boolean -> s.copy(pression = b) })
        for ((lib, v, maj) in cases) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(enabled = actif) {
                val n = maj(!v); change(if (n.nonConforme(bat)) n.copy(r = "hs") else n)
            }) {
                Checkbox(checked = v, enabled = actif, onCheckedChange = { b -> val n = maj(b); change(if (n.nonConforme(bat)) n.copy(r = "hs") else n) })
                Text(lib)
            }
        }
        Choix(listOf("ok" to "Bon état", "hs" to "À changer", "absent" to "Absent"), s.r, actif, desactives = if (exigeCode && !s.scanne) setOf("ok") else emptySet()) { change(s.copy(r = it)) }
        OutlinedTextField(s.c, { change(s.copy(c = it.take(500))) }, label = { Text("Commentaire") }, singleLine = true, enabled = actif, modifier = Modifier.fillMaxWidth())
    }
}

/** Gros boutons de choix (OK / HS / absent), faciles à toucher avec des gants. */
@Composable
fun Choix(options: List<Pair<String, String>>, valeur: String, actif: Boolean, desactives: Set<String> = emptySet(), change: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (cle, lib) ->
            val choisi = valeur == cle
            val c = if (cle == "ok") Vert else Rouge
            OutlinedButton(onClick = { change(cle) }, enabled = actif && cle !in desactives, modifier = Modifier.weight(1f).height(50.dp),
                border = androidx.compose.foundation.BorderStroke(2.dp, if (choisi) c else Color(0xFFE2E5EA)),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = if (choisi) (if (cle == "ok") VertF else RougeF) else Color.White, contentColor = if (choisi) c else Color(0xFF1B2330)),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) {
                Text(lib, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun LigneEvenement(e: JSONObject, avecCottage: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).background(Color.White, RoundedCornerShape(8.dp)).padding(10.dp)
        .let { if (avecCottage) it.clickable { App.aller(Ecran.Cottage(e.getInt("cottage_id"))) } else it }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(dateFr(e.texte("quand"), true) + (if (!avecCottage) "" else if (App.bat) "  ·  " + e.texte("lieu") else "  ·  cottage " + e.texte("cottage")), fontSize = 12.sp, color = Doux, modifier = Modifier.weight(1f))
            when (e.texte("resultat")) { "ok" -> Pastille("ok", "OK"); "hs" -> Pastille("retard", "HS") }
        }
        Text(listOf(e.texte("type"), e.texte("appareil")).filter { it.isNotEmpty() }.joinToString(" — "), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        if (e.texte("details").isNotEmpty()) Text(e.texte("details"), fontSize = 13.sp)
        if (e.texte("agent").isNotEmpty()) Discret(e.texte("agent"))
    }
}
