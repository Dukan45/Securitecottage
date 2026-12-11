package fr.parkguard.securite

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Connexion avec le compte ParkGuard : badge NFC, ou nom de famille + mot de passe. */
@Composable
fun EcranConnexion(nfcDispo: Boolean, nfcActif: () -> Boolean) {
    val act = LocalContext.current as MainActivity
    val portee = rememberCoroutineScope()
    var nom by remember { mutableStateOf("") }
    var mdp by remember { mutableStateOf("") }
    var occupe by remember { mutableStateOf(false) }

    fun connecter(corps: JSONObject) {
        if (occupe) return
        occupe = true
        portee.launch {
            val r = App.essayer { Api.appel("connexion", corps.put("appareil", Api.appareil)) }
            occupe = false
            if (r == null) { act.bip(false); return@launch }
            act.bip(true)
            Api.jeton = r.getString("jeton"); Api.nom = r.texte("nom"); Api.role = r.texte("role")
            App.message = null
            App.famille = ""
            App.remplacer(Ecran.Choix)
        }
    }
    // badge présenté au téléphone
    LaunchedEffect(Unit) { Lecteurs.nfc.collect { uid -> connecter(JSONObject().put("uid", uid)) } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Spacer(Modifier.height(30.dp))
        Text("🔥", fontSize = 44.sp)
        Text("Sécurité cottages", fontWeight = FontWeight.Bold, fontSize = 24.sp)
        Discret("Connexion avec ton compte ParkGuard")
        Column(Modifier.fillMaxWidth().border(2.dp, Color(0xFFF0A37A), RoundedCornerShape(12.dp)).background(Color.White, RoundedCornerShape(12.dp)).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("📶", fontSize = 34.sp)
            Text(when {
                !nfcDispo -> "Pas de lecteur NFC sur cet appareil"
                !nfcActif() -> "NFC désactivé : active-le dans les réglages Android"
                occupe -> "Connexion…"
                else -> "Approche ton badge de l'appareil"
            }, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
        Discret("ou")
        OutlinedTextField(nom, { nom = it }, label = { Text("Nom de famille") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
        OutlinedTextField(mdp, { mdp = it }, label = { Text("Mot de passe") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Button(onClick = { if (nom.isNotBlank() && mdp.isNotEmpty()) connecter(JSONObject().put("nom", nom.trim()).put("mdp", mdp)) else App.message = "Badge, ou nom et mot de passe." },
            enabled = !occupe, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Se connecter", fontSize = 16.sp) }
        Spacer(Modifier.height(8.dp))
        Discret(if (Api.appareil.isEmpty()) "Cet appareil n'est pas encore autorisé dans ParkGuard." else "Appareil autorisé dans ParkGuard.")
        TextButton(onClick = { App.aller(Ecran.Activation) }) { Text(if (Api.appareil.isEmpty()) "Autoriser cet appareil" else "Autoriser à nouveau cet appareil") }
    }
}

/** Autorisation de l'appareil dans ParkGuard avec le code à 6 chiffres d'un administrateur. */
@Composable
fun EcranActivation() {
    val portee = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var nomApp by remember { mutableStateOf("PDA " + Build.MODEL) }
    var occupe by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Barre("Autoriser cet appareil", retour = true)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Comme dans ParkGuard, on ne peut se connecter que sur un appareil autorisé.")
            Discret("Un administrateur génère un code dans ParkGuard : Administration → Appareils badge → Générer un code (valable 15 minutes, une seule fois).")
            OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, label = { Text("Code à 6 chiffres") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            OutlinedTextField(nomApp, { nomApp = it.take(60) }, label = { Text("Nom de l'appareil") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(enabled = !occupe && code.length == 6, modifier = Modifier.fillMaxWidth().height(50.dp), onClick = {
                occupe = true
                portee.launch {
                    val ok = App.essayer { Api.activerAppareil(code, nomApp) } != null
                    occupe = false
                    if (ok) { App.message = "Appareil autorisé : tu peux te connecter (badge ou mot de passe)."; App.retour() }
                }
            }) { Text("Autoriser") }
        }
    }
}
