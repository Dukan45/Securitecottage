package fr.parkguard.securite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun EcranTableau(nfcDispo: Boolean) {
    val act = LocalContext.current as MainActivity
    val portee = rememberCoroutineScope()
    var donnees by remember { mutableStateOf<JSONObject?>(null) }
    var recharge by remember { mutableIntStateOf(0) }
    var filtreEtat by rememberSaveable { mutableStateOf("") }
    var zone by rememberSaveable { mutableStateOf("") }
    var texte by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }

    LaunchedEffect(recharge) {
        if (App.reglages == null) App.essayer { Api.appel("moi") }?.let { App.reglages = it.getJSONObject("reglages"); Api.role = it.texte("role"); Api.nom = it.texte("nom") }
        App.essayer { Api.appel("tableau") }?.let { donnees = it }
    }
    // tag NFC d'un cottage : ouvre sa fiche, prête pour le contrôle
    LaunchedEffect(Unit) {
        Lecteurs.nfc.collect { uid ->
            val r = App.essayer { Api.appel("tag", JSONObject().put("uid", uid)) } ?: return@collect
            if (r.optBoolean("ok")) { act.bip(true); App.aller(Ecran.Cottage(r.getInt("id"))) }
            else { act.bip(false); App.message = r.optString("erreur", "Tag non reconnu.") + (if (App.admin) " Encode-le avec ☰ → Encoder les pointeaux." else " Préviens le gestionnaire.") }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Barre("Sécurité cottages") {
            TextButton(onClick = { recharge++ }) { Text("⟳", color = Color.White, fontSize = 20.sp) }
            Box {
                TextButton(onClick = { menu = true }) { Text("☰", color = Color.White, fontSize = 20.sp) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Historique") }, onClick = { menu = false; App.aller(Ecran.Historique()) })
                    if (App.admin) DropdownMenuItem(text = { Text("Encoder les pointeaux") }, onClick = { menu = false; App.aller(Ecran.Pointeaux) })
                    if (App.admin) DropdownMenuItem(text = { Text("Gestion (responsable)") }, onClick = { menu = false; App.aller(Ecran.Gestion) })
                    DropdownMenuItem(text = { Text("Se déconnecter (" + Api.nom + ")") }, onClick = {
                        menu = false
                        portee.launch { App.essayer { Api.appel("deconnexion", JSONObject()) }; Api.jeton = ""; App.reglages = null; App.remplacer(Ecran.Connexion) }
                    })
                }
            }
        }
        val d = donnees
        if (d == null) { Chargement(); return@Column }
        val tous = d.getJSONArray("cottages").objets()
        val zones = tous.map { it.texte("zone") }.filter { it.isNotEmpty() }.distinct().sortedWith(compareBy({ it.toIntOrNull() ?: Int.MAX_VALUE }, { it }))
        val liste = tous.filter {
            (filtreEtat.isEmpty() || (if (filtreEtat == "afaire") it.texte("etat") != "ok" else it.texte("etat") == filtreEtat)) &&
            (zone.isEmpty() || it.texte("zone") == zone) &&
            (texte.isBlank() || it.texte("numero").contains(texte.trim(), ignoreCase = true))
        }
        val cpt = d.getJSONObject("compte")

        Column(Modifier.padding(horizontal = 10.dp)) {
            if (!App.lecture) Row(Modifier.fillMaxWidth().padding(top = 10.dp).border(2.dp, Orange, RoundedCornerShape(10.dp)).background(Color(0xFFFFF6F0), RoundedCornerShape(10.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("📶", fontSize = 26.sp)
                Column(Modifier.padding(start = 10.dp)) {
                    Text("Scanne le tag NFC d'un cottage", fontWeight = FontWeight.Bold)
                    Discret(if (nfcDispo) "Le cottage s'ouvre directement, prêt pour le contrôle." else "Pas de NFC sur cet appareil : ouvre le cottage par son numéro.")
                }
            }
            OutlinedTextField(texte, { texte = it }, label = { Text("N° de cottage") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { liste.firstOrNull { it.texte("numero").equals(texte.trim(), true) }?.let { App.aller(Ecran.Cottage(it.getInt("id"))) } }))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((cle, lib) in listOf("ok" to "✓ À jour", "bientot" to "! Bientôt", "retard" to "✕ En retard / HS", "jamais" to "? Jamais")) {
                    FilterChip(selected = filtreEtat == cle, onClick = { filtreEtat = if (filtreEtat == cle) "" else cle }, label = { Text("$lib  " + cpt.optInt(cle)) })
                }
                FilterChip(selected = filtreEtat == "afaire", onClick = { filtreEtat = if (filtreEtat == "afaire") "" else "afaire" }, label = { Text("À faire") })
            }
            if (zones.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = zone.isEmpty(), onClick = { zone = "" }, label = { Text("Toutes zones") })
                zones.forEach { z -> FilterChip(selected = zone == z, onClick = { zone = if (zone == z) "" else z }, label = { Text("Zone $z") }) }
            }
            Discret("${liste.size} / ${tous.size} cottages · ${cpt.optInt("hs")} appareil(s) HS")
        }
        LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize().padding(horizontal = 8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
            items(liste, key = { it.getInt("id") }) { c -> TuileCottage(c) }
        }
    }
}

@Composable
private fun TuileCottage(c: JSONObject) {
    val s = styleEtat(c.texte("etat"))
    Column(Modifier.padding(3.dp).fillMaxWidth().height(82.dp).background(if (c.texte("etat") == "ok") Color.White else s.f.copy(alpha = .45f), RoundedCornerShape(8.dp))
        .border(1.dp, Color(0xFFE2E5EA), RoundedCornerShape(8.dp)).clickable { App.aller(Ecran.Cottage(c.getInt("id"))) }) {
        Box(Modifier.fillMaxWidth().height(5.dp).background(s.c, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)))
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.texte("numero"), fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (c.optBoolean("tag")) Text("📶", fontSize = 11.sp)
                Box(Modifier.padding(start = 2.dp).size(19.dp).background(s.c, CircleShape), contentAlignment = Alignment.Center) { Text(s.icone, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
            Text(c.texte("resume"), fontSize = 11.sp, lineHeight = 13.sp, color = if (c.texte("etat") == "ok") Doux else s.c, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(200.dp))
        }
    }
}
