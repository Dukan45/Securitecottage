package fr.parkguard.securite

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

// ---------------------------------------------------------------- historique
@Composable
fun EcranHistorique(cottageInitial: String) {
    var cottage by remember { mutableStateOf(cottageInitial) }
    var du by remember { mutableStateOf("") }
    var au by remember { mutableStateOf(aujourdhui()) }
    var resultat by remember { mutableStateOf("") }
    var liste by remember { mutableStateOf<List<JSONObject>?>(null) }
    var recharge by remember { mutableIntStateOf(0) }
    LaunchedEffect(recharge) {
        liste = null
        val p = mutableMapOf("au" to au, "cottage" to cottage.trim(), "resultat" to resultat, "famille" to App.famille.ifEmpty { "cottage" })
        if (du.isNotEmpty()) p["du"] = du else if (cottage.isNotBlank()) p["du"] = "2000-01-01"
        App.essayer { Api.appel("historique", params = p) }?.let { r -> liste = r.getJSONArray("evenements").objets(); if (du.isEmpty()) du = r.texte("du") }
    }
    Column(Modifier.fillMaxSize()) {
        Barre(if (App.bat) "Historique · bâtiments" else "Historique · cottages", retour = true)
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ChampDate("Du", du, Modifier.weight(1f)) { du = it }
                ChampDate("Au", au, Modifier.weight(1f)) { au = it }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(cottage, { cottage = it }, label = { Text(if (App.bat) "Local" else "Cottage") }, singleLine = true, modifier = Modifier.width(if (App.bat) 170.dp else 120.dp))
                FilterChip(selected = resultat == "hs", onClick = { resultat = if (resultat == "hs") "" else "hs" }, label = { Text("HS seulement") })
                Button(onClick = { recharge++ }) { Text("Afficher") }
            }
        }
        val l = liste
        if (l == null) Chargement()
        else if (l.isEmpty()) Discret("   Aucun événement sur cette période.")
        else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) { items(l) { LigneEvenement(it, avecCottage = true) } }
    }
}

// ---------------------------------------------------------------- gestion (responsables)
@Composable
fun EcranGestion() {
    val ctx = LocalContext.current
    val portee = rememberCoroutineScope()
    val v = remember { mutableStateMapOf<String, String>() }
    var agents by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var numero by remember { mutableStateOf("") }
    var zone by remember { mutableStateOf("") }
    var nbDaaf by remember { mutableStateOf("1") }
    var nbExt by remember { mutableStateOf("1") }
    var dateRev by remember { mutableStateOf(aujourdhui()) }
    var zoneRev by remember { mutableStateOf("") }
    var comRev by remember { mutableStateOf("") }
    var confirmeRev by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        App.essayer { Api.appel("reglages") }?.getJSONObject("valeurs")?.let { o -> o.keys().forEach { k -> v[k] = o.texte(k) } }
        App.essayer { Api.appel("agents") }?.let { agents = it.getJSONArray("agents").objets() }
    }
    Column(Modifier.fillMaxSize()) {
        Barre("Gestion", retour = true)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
            Titre("Export")
            Carte {
                Discret("Tableau des contrôles, une ligne par DAAF, avec les mêmes colonnes que le fichier Excel du site.")
                Button(onClick = {
                    portee.launch {
                        val f = App.essayer { Api.telecharger("export", File(ctx.cacheDir, "exports"), "controles-daaf-cottages_" + aujourdhui() + ".csv") } ?: return@launch
                        val uri = FileProvider.getUriForFile(ctx, "fr.parkguard.securite.fichiers", f)
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Envoyer le tableau"))
                    }
                }) { Text("Exporter et envoyer (Excel)") }
            }

            Titre("Vérification de tous les extincteurs")
            Carte {
                Discret("Après le passage de la société de maintenance : la nouvelle date réglementaire est enregistrée pour tous les extincteurs (ou ceux d'une zone). Prochaine vérification 1 an après.")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChampDate("Date de vérification", dateRev, Modifier.weight(1f)) { dateRev = it }
                    OutlinedTextField(zoneRev, { zoneRev = it.take(40) }, label = { Text("Zone (vide = toutes)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(comRev, { comRev = it.take(200) }, label = { Text("Société, n° de rapport…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(enabled = dateRev.isNotEmpty(), onClick = {
                    portee.launch {
                        App.essayer { Api.appel("revision_globale", JSONObject().put("date", dateRev).put("zone", zoneRev.trim()).put("apercu", true)) }
                            ?.let { confirmeRev = it.optInt("nombre") }
                    }
                }) { Text("Appliquer à tous les extincteurs") }
            }
            confirmeRev?.let { n ->
                AlertDialog(onDismissRequest = { confirmeRev = null }, title = { Text("Confirmer") },
                    text = { Text("Mettre la date réglementaire du ${dateFr(dateRev)} sur $n extincteur${if (n > 1) "s" else ""}" + (if (zoneRev.isNotBlank()) " de la zone ${zoneRev.trim()}" else "") + " ?") },
                    confirmButton = { Button(enabled = n > 0, onClick = {
                        confirmeRev = null
                        portee.launch {
                            App.essayer { Api.appel("revision_globale", JSONObject().put("date", dateRev).put("zone", zoneRev.trim()).put("commentaire", comRev)) }
                                ?.let { App.message = it.texte("message") }
                        }
                    }) { Text("Confirmer") } },
                    dismissButton = { TextButton(onClick = { confirmeRev = null }) { Text("Annuler") } })
            }

            Titre("Ajouter un cottage")
            Carte {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(numero, { numero = it.take(20) }, label = { Text("Numéro") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(zone, { zone = it.take(40) }, label = { Text("Zone") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(nbDaaf, { nbDaaf = it.filter(Char::isDigit).take(1) }, label = { Text("DAAF") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(nbExt, { nbExt = it.filter(Char::isDigit).take(1) }, label = { Text("Extincteurs") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                Button(enabled = numero.isNotBlank(), onClick = {
                    portee.launch {
                        App.essayer { Api.appel("cottage_ajout", JSONObject().put("numero", numero.trim()).put("zone", zone.trim()).put("daaf", nbDaaf.toIntOrNull() ?: 1).put("extincteurs", nbExt.toIntOrNull() ?: 0)) }
                            ?.let { App.message = it.texte("message"); numero = "" }
                    }
                }) { Text("Ajouter") }
            }

            Titre("Réglages")
            Carte {
                @Composable fun nombre(cle: String, lib: String) = OutlinedTextField(v[cle] ?: "", { v[cle] = it.filter(Char::isDigit).take(4) }, label = { Text(lib) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                @Composable fun interrupteur(cle: String, lib: String) = Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(lib, modifier = Modifier.weight(1f)); Switch(checked = v[cle] == "1", onCheckedChange = { v[cle] = if (it) "1" else "0" })
                }
                nombre("freq_daaf", "Contrôle des DAAF tous les … jours")
                nombre("freq_ext", "Contrôle des extincteurs tous les … jours")
                nombre("revision_ext", "Contrôle annuel des extincteurs : tous les … mois")
                nombre("vie_ext", "Remplacer un extincteur … ans après sa mise en service")
                nombre("avance", "Orange … jours avant le contrôle")
                nombre("alerte_fin", "Prévenir … jours avant péremption, remplacement ou contrôle annuel")
                nombre("vie_daaf", "Durée de vie d'un DAAF (ans)")
                interrupteur("exiger_tag", "Contrôle seulement après le scan du tag NFC")
                nombre("presence_min", "Le tag scanné reste valable … minutes")
                interrupteur("exiger_code", "Extincteur « bon état » seulement après scan du code-barres")
                OutlinedTextField(v["modeles_daaf"] ?: "", { v["modeles_daaf"] = it }, label = { Text("Modèles de DAAF (un par ligne)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(v["alerte_mails"] ?: "", { v["alerte_mails"] = it }, label = { Text("Mails des alertes (un par ligne)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(v["alerte_sms"] ?: "", { v["alerte_sms"] = it }, label = { Text("Numéros pour les SMS (un par ligne)") }, modifier = Modifier.fillMaxWidth())
                interrupteur("alerte_hs", "Alerte immédiate quand un appareil est HS")
                interrupteur("resume_jour", "Résumé par mail chaque matin à 7 h")
                OutlinedTextField(v["nom_site"] ?: "", { v["nom_site"] = it }, label = { Text("Nom du site") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = {
                        portee.launch {
                            val o = JSONObject(); v.forEach { (k, x) -> o.put(k, x) }
                            App.essayer { Api.appel("reglages", JSONObject().put("valeurs", o)) }?.let { App.message = it.texte("message"); App.reglages = null }
                        }
                    }) { Text("Enregistrer") }
                    OutlinedButton(onClick = { portee.launch { App.essayer { Api.appel("essai_alerte", JSONObject()) }?.let { App.message = it.texte("message") } } }) { Text("Essai des alertes") }
                }
            }

            Titre("Agents")
            Carte {
                Discret("Comptes de ParkGuard (même nom, mot de passe et badge). Administrateur ParkGuard = responsable ici.")
                agents.forEach { a ->
                    Row { Text(a.texte("nom"), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                          Discret(mapOf("admin" to "Responsable", "agent" to "Agent", "lecture" to "Lecture")[a.texte("role")] + " · " + a.optInt("controles") + " contrôles") }
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

// ---------------------------------------------------------------- fenêtres de la fiche cottage
@Composable
fun DialogueGestion(type: String, a: JSONObject?, cottage: Int, fiche: JSONObject?, fini: (String?) -> Unit) {
    if (type == "remplacement" && a?.texte("type") == "extincteur") { DialogueEchange(a, cottage, fini); return }
    val portee = rememberCoroutineScope()
    val modeles = App.reglages?.optJSONArray("modeles")?.let { m -> (0 until m.length()).map { m.getString(it) } } ?: emptyList()
    val vieDaaf = App.reglages?.optInt("vie_daaf", 10) ?: 10
    val estDaaf = a?.texte("type") == "daaf"
    val estBat = fiche?.texte("famille") == "batiment"
    val champs = remember {
        mutableStateMapOf<String, String>().apply {
            when (type) {
                "remplacement" -> { put("date", aujourdhui()); put("modele", modeles.firstOrNull() ?: ""); put("date_revision", aujourdhui()); put("date_pose", aujourdhui())
                    val c = java.util.Calendar.getInstance(); c.add(java.util.Calendar.YEAR, vieDaaf); put("date_fin", "%04d-%02d-%02d".format(c.get(1), c.get(2) + 1, c.get(5))) }
                "revision" -> { put("date", a?.texte("date_revision") ?: ""); put("mes", a?.texte("date_pose") ?: ""); put("agent", a?.texte("agent") ?: ""); put("modele", a?.texte("modele") ?: "") }
                "modif" -> a?.let { x -> listOf("repere", "emplacement", "code", "modele", "agent", "date_pose", "date_fin", "date_revision").forEach { put(it, x.texte(it)) } }
                "ajout" -> if (estBat) put("type", "extincteur") else { put("type", "daaf"); put("modele", modeles.firstOrNull() ?: "") }
                "cottage" -> fiche?.let { put("zone", it.texte("zone")); put("note", it.texte("note")); put("extincteur", it.texte("extincteur")) }
            }
        }
    }
    val titres = mapOf("remplacement" to (if (estDaaf) "DAAF changé" else "Extincteur changé"), "revision" to "Type et dates", "modif" to "Corriger les informations",
        "retrait" to "Retirer cet appareil ?", "vers_reserve" to "Remettre dans le stock ?", "jeter" to "Mettre à jeter ?", "evacue" to "Parti à la poubelle ?", "ajout" to "Ajouter un appareil", "cottage" to "Cottage", "retirer_tag" to "Retirer le tag NFC ?", "retirer_cottage" to "Retirer ce cottage ?")
    val action = mapOf("remplacement" to "remplacement", "revision" to "revision", "modif" to "appareil_modif", "retrait" to "appareil_retrait", "vers_reserve" to "vers_reserve", "jeter" to "jeter", "evacue" to "evacues",
        "ajout" to "appareil_ajout", "cottage" to "cottage_modif", "retirer_tag" to "retirer_tag", "retirer_cottage" to "cottage_retrait")[type]!!
    @Composable fun texte(cle: String, lib: String) = OutlinedTextField(champs[cle] ?: "", { champs[cle] = it.take(60) }, label = { Text(lib) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    @Composable fun date(cle: String, lib: String) = ChampDate(lib, champs[cle] ?: "", Modifier.fillMaxWidth()) { champs[cle] = it }
    @Composable fun modele() {
        texte("modele", "Modèle")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { modeles.take(4).forEach { m -> FilterChip(selected = champs["modele"] == m, onClick = { champs["modele"] = m }, label = { Text(m.substringBefore(" ")) }) } }
    }

    AlertDialog(onDismissRequest = { fini(null) }, title = { Text((a?.texte("nom")?.let { "$it — " } ?: "") + titres[type]) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (type) {
                    "remplacement" -> { date("date", "Changé le"); if (estDaaf) { modele(); date("date_fin", "Péremption du nouveau DAAF") } else { date("date_pose", "Mise en service du nouvel extincteur"); date("date_revision", "Dernier contrôle annuel"); texte("code", "Code-barres du nouvel extincteur") }
                        texte("commentaire", "Commentaire") }
                    "revision" -> { ChoixType(champs["agent"] ?: "", champs["modele"] ?: "") { ag, m -> champs["agent"] = ag; champs["modele"] = m }
                        date("date", "Dernier contrôle annuel"); Text("Passage de la société de maintenance, tous les ans.", fontSize = 12.sp)
                        date("mes", "Mise en service"); Text("Alerte de remplacement ${App.reglages?.optInt("vie_ext", 10) ?: 10} ans après.", fontSize = 12.sp)
                        texte("commentaire", "Société, n° de rapport…") }
                    "modif" -> { if (estBat) texte("repere", "N° sur la fiche")
                        if (!estDaaf) ChoixType(champs["agent"] ?: "", champs["modele"] ?: "") { ag, m -> champs["agent"] = ag; champs["modele"] = m }
                        texte("emplacement", if (estBat) "Localisation" else "Emplacement"); if (estDaaf) modele(); texte("code", "Code-barres"); date("date_pose", if (estDaaf) "Posé le" else "Mise en service"); if (estDaaf) date("date_fin", "Péremption")
                        if (!estDaaf) date("date_revision", "Dernier contrôle annuel") }
                    "retrait" -> { Text("L'historique est conservé."); texte("commentaire", "Raison") }
                    "vers_reserve" -> { Text("Encore bon : il retourne dans le stock (réserve), avec son code, ses dates et son historique."); texte("commentaire", "Raison") }
                    "jeter" -> { Text("HS, périmé ou en fin de vie : il va dans « À jeter », sans remplaçant. Il sortira de la liste quand il sera parti à la poubelle."); texte("commentaire", "Raison") }
                    "evacue" -> { Text("Il sort de la liste. Son historique est gardé."); texte("commentaire", "Commentaire") }
                    "ajout" -> if (estBat) { texte("repere", "N° sur la fiche"); texte("emplacement", "Localisation"); ChoixType(champs["agent"] ?: "", champs["modele"] ?: "") { ag, m -> champs["agent"] = ag; champs["modele"] = m }; texte("code", "Code-barres"); Text("Un code de la réserve : l'extincteur de la réserve est placé ici (il garde ses dates).", fontSize = 12.sp)
                        date("date_pose", "Mise en service"); date("date_revision", "Dernier contrôle annuel") } else { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = champs["type"] == "daaf", onClick = { champs["type"] = "daaf" }, label = { Text("DAAF") })
                            FilterChip(selected = champs["type"] == "extincteur", onClick = { champs["type"] = "extincteur" }, label = { Text("Extincteur") }) }
                        texte("emplacement", "Emplacement")
                        if (champs["type"] == "daaf") { modele(); date("date_fin", "Péremption") } else { ChoixType(champs["agent"] ?: "", champs["modele"] ?: "") { ag, m -> champs["agent"] = ag; champs["modele"] = m }; texte("code", "Code-barres"); date("date_pose", "Mise en service"); date("date_revision", "Dernier contrôle annuel") } }
                    "cottage" -> { texte("zone", "Zone"); texte("note", "Note")
                        Text("Extincteur :")
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf("" to "Selon appareils", "non" to "Aucun", "na" to "NA").forEach { (k, l) ->
                            FilterChip(selected = (champs["extincteur"] ?: "") == k, onClick = { champs["extincteur"] = k }, label = { Text(l) }) } } }
                    "retirer_tag" -> Text("Le contrôle ne demandera plus de scan pour ce cottage, jusqu'à ce qu'un nouveau tag soit associé.")
                    "retirer_cottage" -> Text("Il disparaît de la liste (par exemple un cottage propriétaire, que l'on ne contrôle pas). Son historique est conservé ; on peut le rajouter plus tard avec le même numéro.")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val o = JSONObject().put("id", cottage)
                a?.let { o.put("appareil", it.getInt("id")) }
                if (type == "evacue") a?.let { o.put("appareils", org.json.JSONArray().put(it.getInt("id"))) }
                champs.forEach { (k, x) -> o.put(k, x) }
                if (type == "revision") {   // n'envoyer que les dates changées
                    if (champs["date"] == a?.texte("date_revision")) o.remove("date")
                    if (champs["mes"] == a?.texte("date_pose")) o.remove("mes")
                    if (champs["agent"] == a?.texte("agent") && champs["modele"] == a?.texte("modele")) { o.remove("agent"); o.remove("modele") }
                    if (!o.has("date") && !o.has("mes") && !o.has("agent")) { App.message = "Rien de modifié."; return@Button }
                }
                portee.launch { App.essayer { Api.appel(action, o) }?.let { fini(it.texte("message").ifEmpty { "Enregistré." }); if (type == "retirer_cottage") App.retour() } }
            }) { Text(if (type.startsWith("retir")) "Retirer" else "Enregistrer") }
        },
        dismissButton = { TextButton(onClick = { fini(null) }) { Text("Annuler") } })
}

/** Extincteur changé : le nouveau vient de la réserve (scanné ou choisi) ou il est neuf ; l'ancien retourne dans le stock ou va dans « À jeter » (choix obligatoire). */
@Composable
fun DialogueEchange(a: JSONObject, cottage: Int, fini: (String?) -> Unit) {
    val act = LocalContext.current as MainActivity
    val portee = rememberCoroutineScope()
    var reserve by remember { mutableStateOf<List<JSONObject>?>(null) }
    var date by remember { mutableStateOf(aujourdhui()) }
    var code by remember { mutableStateOf("") }
    var depuis by remember { mutableStateOf(0) }   // id de l'extincteur de la réserve, 0 = neuf
    var modele by remember { mutableStateOf(a.texte("modele")) }
    var agent by remember { mutableStateOf(a.texte("agent")) }
    var mes by remember { mutableStateOf(aujourdhui()) }
    var rev by remember { mutableStateOf(aujourdhui()) }
    var ancien by remember { mutableStateOf("") }   // reserve (stock) ou rebut (à jeter) : l'agent doit choisir
    var commentaire by remember { mutableStateOf("") }
    var envoi by remember { mutableStateOf(false) }
    fun prendCode(c: String) {
        code = c.trim()
        val x = reserve?.firstOrNull { it.texte("code").isNotEmpty() && it.texte("code") == code }
        val choisi = reserve?.firstOrNull { it.getInt("id") == depuis }
        if (x != null) depuis = x.getInt("id") else if (choisi != null && choisi.texte("code").isNotEmpty()) depuis = 0   // un extincteur du stock sans code choisi reste choisi : il recevra ce code
    }
    LaunchedEffect(Unit) {
        App.essayer { Api.appel("parc") }?.let { p -> reserve = p.getJSONArray("extincteurs").objets().filter { it.texte("famille") == "reserve" && !it.optBoolean("hs") } }
    }
    DisposableEffect(Unit) { App.captureCode = { prendCode(it) }; onDispose { App.captureCode = null } }
    AlertDialog(onDismissRequest = { fini(null) }, title = { Text(a.texte("nom") + " — changé") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ChampDate("Changé le", date, Modifier.fillMaxWidth()) { date = it }
                OutlinedTextField(code, { prendCode(it.take(60)) }, label = { Text("Code-barres du nouvel extincteur") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { TextButton(onClick = {
                        com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(act).startScan().addOnSuccessListener { b -> b.rawValue?.let { prendCode(it) } }
                    }) { Text("📷") } })
                if (App.photo) BoutonScan(Modifier.fillMaxWidth()) { prendCode(it) }
                else Text("Appuie sur la gâchette face au nouvel extincteur.", fontSize = 12.sp, color = Doux)
                Text("Nouvel extincteur", fontWeight = FontWeight.SemiBold)
                val r = reserve
                @Composable fun option(id: Int, titre: String, sous: String, agent: String = "") = Row(Modifier.fillMaxWidth().clickable { depuis = id; r?.firstOrNull { it.getInt("id") == id }?.texte("code")?.takeIf { it.isNotEmpty() }?.let { code = it } },
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = depuis == id, onClick = { depuis = id; r?.firstOrNull { it.getInt("id") == id }?.texte("code")?.takeIf { it.isNotEmpty() }?.let { code = it } })
                    if (agent.isNotEmpty()) { LogoExt(agent, 26.dp); androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp)) }
                    Column { Text(titre, fontSize = 14.sp, fontWeight = FontWeight.SemiBold); if (sous.isNotEmpty()) Text(sous, fontSize = 12.sp, color = Doux) }
                }
                if (r == null) Text("Chargement de la réserve…", fontSize = 12.sp, color = Doux)
                else {
                    r.filter { it.texte("code").isEmpty() }.groupBy { genreExt(it) }.toList().sortedBy { it.first != genreExt(a) }.forEach { (g, l) ->
                        option(l.first().getInt("id"), "📦 Stock : " + g.ifEmpty { "type à préciser" }, "${l.size} en réserve, sans code : il prendra le code scanné", l.first().texte("agent")) }
                    r.filter { it.texte("code").isNotEmpty() }.forEach { x -> option(x.getInt("id"), "📦 " + x.texte("code") + (genreExt(x).takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
                    listOfNotNull(x.texte("date_pose").takeIf { it.isNotEmpty() }?.let { "mis en service " + dateFr(it) },
                        x.optJSONArray("raisons")?.optJSONObject(0)?.texte("texte")).joinToString(" · ")) }
                }
                option(0, "Neuf, pas encore enregistré", "")
                if (depuis == 0) {
                    ChoixType(agent, modele) { ag, m -> agent = ag; modele = m }
                    ChampDate("Mise en service", mes, Modifier.fillMaxWidth()) { mes = it }
                    ChampDate("Dernier contrôle annuel", rev, Modifier.fillMaxWidth()) { rev = it }
                }
                Text("L'ancien extincteur" + (a.texte("code").takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""), fontWeight = FontWeight.SemiBold)
                FilterChip(selected = ancien == "reserve", onClick = { ancien = "reserve" }, label = { Text("📦 Retourne dans le stock (encore bon)") }, modifier = Modifier.fillMaxWidth())
                FilterChip(selected = ancien == "rebut", onClick = { ancien = "rebut" }, label = { Text("🗑 À jeter (HS, périmé, fin de vie)") }, modifier = Modifier.fillMaxWidth())
                if (ancien.isEmpty()) Text("Choisis où va l'ancien extincteur.", fontSize = 12.sp, color = Rouge)
                OutlinedTextField(commentaire, { commentaire = it.take(500) }, label = { Text("Commentaire") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(enabled = !envoi && ancien.isNotEmpty(), onClick = {
                val o = JSONObject().put("id", cottage).put("appareil", a.getInt("id")).put("date", date).put("ancien", ancien).put("commentaire", commentaire)
                if (depuis != 0) o.put("depuis", depuis).put("code", code) else o.put("code", code).put("agent", agent).put("modele", modele).put("date_pose", mes).put("date_revision", rev)
                envoi = true
                portee.launch { val x = App.essayer { Api.appel("remplacement", o) }; envoi = false; x?.let { fini(it.texte("message").ifEmpty { "Enregistré." }) } }
            }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = { fini(null) }) { Text("Annuler") } })
}
