package fr.parkguard.securite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Un cottage dans la liste d'encodage. */
private class CottagePointeau(val id: Int, val numero: String, val zone: String, tag: Boolean) { var tag by mutableStateOf(tag) }

/**
 * Encodage des pointeaux : on choisit un cottage (par défaut le prochain sans pointeau), on approche le tag NFC,
 * il est associé au cottage et l'écran passe tout seul au suivant.
 */
@Composable
fun EcranPointeaux(nfcDispo: Boolean) {
    val act = LocalContext.current as MainActivity
    val portee = rememberCoroutineScope()
    val cottages = remember { mutableStateListOf<CottagePointeau>() }
    var charge by remember { mutableStateOf(false) }
    var sansSeulement by remember { mutableStateOf(true) }
    var courant by remember { mutableStateOf<CottagePointeau?>(null) }
    var saisie by remember { mutableStateOf("") }
    var envoi by remember { mutableStateOf(false) }
    var dernier by remember { mutableStateOf("") }

    fun suivant(apres: CottagePointeau?): CottagePointeau? {
        val i = if (apres == null) -1 else cottages.indexOf(apres)
        return (cottages.drop(i + 1) + cottages.take(i + 1)).firstOrNull { !it.tag }
    }

    LaunchedEffect(Unit) {
        App.essayer { Api.appel("tableau") }?.let { r ->
            cottages.clear()
            cottages.addAll(r.getJSONArray("cottages").objets()
                .map { CottagePointeau(it.getInt("id"), it.texte("numero"), it.texte("zone"), it.optBoolean("tag")) }
                .sortedWith(compareBy({ it.zone.toIntOrNull() ?: Int.MAX_VALUE }, { it.zone }, { it.numero.toIntOrNull() ?: Int.MAX_VALUE }, { it.numero })))
            courant = suivant(null)
            charge = true
        }
    }

    // tag approché : associé au cottage affiché
    LaunchedEffect(Unit) {
        Lecteurs.nfc.collect { uid ->
            val c = courant
            if (c == null || envoi) { act.bip(false); App.message = "Choisis d'abord le cottage à encoder."; return@collect }
            if (c.tag && !App.admin) { act.bip(false); App.message = "Le cottage ${c.numero} a déjà un pointeau : seul un responsable peut le changer."; return@collect }
            envoi = true
            val r = App.essayer { Api.appel("lier_tag", JSONObject().put("id", c.id).put("uid", uid)) }
            envoi = false
            if (r == null) { act.bip(false); return@collect }
            act.bip(true)
            c.tag = true
            dernier = c.numero
            courant = suivant(c)
            if (courant == null) App.message = "Tous les cottages ont un pointeau."
        }
    }

    fun choisir() {
        val t = saisie.trim()
        val c = cottages.firstOrNull { it.numero.equals(t, ignoreCase = true) }
        if (c == null) App.message = "Cottage $t introuvable." else { courant = c; saisie = "" }
    }

    Column(Modifier.fillMaxSize()) {
        Barre("Encoder les pointeaux", retour = true)
        if (!charge) { Chargement(); return@Column }
        val faits = cottages.count { it.tag }
        Column(Modifier.padding(horizontal = 10.dp)) {
            Discret("$faits / ${cottages.size} cottages ont un pointeau · reste ${cottages.size - faits}")
            if (!nfcDispo) Text("Pas de NFC sur cet appareil : l'encodage est impossible ici.", color = Rouge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))

            // cottage en cours
            val c = courant
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).border(2.dp, Orange, RoundedCornerShape(10.dp)).background(Color(0xFFFFF6F0), RoundedCornerShape(10.dp)).padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (c == null) {
                    Text("✓ Tous les cottages ont un pointeau", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Vert)
                    Discret("Pour en changer un, choisis son numéro ci-dessous.")
                } else {
                    Text("Cottage", color = Doux)
                    Text(c.numero, fontWeight = FontWeight.Bold, fontSize = 40.sp)
                    if (c.zone.isNotEmpty()) Discret("Zone ${c.zone}")
                    Text(if (envoi) "Enregistrement…" else "📶  Approche le pointeau de ce cottage", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                    if (c.tag) Text(if (App.admin) "Il a déjà un pointeau : le nouveau le remplacera." else "Il a déjà un pointeau (seul un responsable peut le changer).", color = Ambre, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        OutlinedButton(onClick = { courant = suivant(c) ?: c }) { Text("Passer ce cottage") }
                    }
                }
                if (dernier.isNotEmpty()) Text("✓ Dernier encodé : $dernier", color = Vert, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }

            OutlinedTextField(saisie, { saisie = it }, label = { Text("Aller au cottage n°") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { choisir() }))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                FilterChip(selected = sansSeulement, onClick = { sansSeulement = true }, label = { Text("Sans pointeau  ${cottages.size - faits}") })
                FilterChip(selected = !sansSeulement, onClick = { sansSeulement = false }, label = { Text("Tous  ${cottages.size}") })
            }
        }
        val liste = cottages.filter { !sansSeulement || !it.tag }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
            items(liste, key = { it.id }) { x ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).background(if (x == courant) Color(0xFFFFF6F0) else Color.White, RoundedCornerShape(8.dp))
                    .clickable { courant = x }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(x.numero, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (x.zone.isNotEmpty()) Text("Zone ${x.zone}   ", color = Doux, fontSize = 13.sp)
                    Text(if (x.tag) "📶 encodé" else "— à faire", color = if (x.tag) Vert else Doux, fontSize = 13.sp)
                }
            }
        }
    }
}
