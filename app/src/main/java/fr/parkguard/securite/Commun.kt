package fr.parkguard.securite

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import com.google.mlkit.vision.barcode.common.Barcode
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.drawText
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

val Orange = Color(0xFFC2410C)
val Nuit = Color(0xFF1F2A37)
val Fond = Color(0xFFF4F5F7)
val Doux = Color(0xFF5D6878)
val Vert = Color(0xFF15803D); val VertF = Color(0xFFE8F5EC)
val Ambre = Color(0xFFB45309); val AmbreF = Color(0xFFFDF3E2)
val Rouge = Color(0xFFC62828); val RougeF = Color(0xFFFDECEC)
val Gris = Color(0xFF5D6878); val GrisF = Color(0xFFECEEF1)

/** Couleur, fond, symbole et libellé de chaque état (jamais la couleur seule). */
data class Style(val c: Color, val f: Color, val icone: String, val texte: String)
fun styleEtat(e: String) = when (e) {
    "ok" -> Style(Vert, VertF, "✓", "À jour")
    "bientot" -> Style(Ambre, AmbreF, "!", "Bientôt")
    "retard" -> Style(Rouge, RougeF, "✕", "En retard ou HS")
    else -> Style(Gris, GrisF, "?", "Jamais contrôlé")
}

@Composable
fun Theme(contenu: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(primary = Orange, onPrimary = Color.White, secondary = Nuit, background = Fond, surface = Color.White)) {
        Surface(Modifier.fillMaxSize(), color = Fond) {
            // clavier : le contenu remonte au-dessus (les barres d'Android étant cachées, la fenêtre ne se redimensionne plus seule)
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).imePadding()) {
                contenu()
                // message (erreur ou confirmation) en bas de l'écran
                App.message?.let { m ->
                    LaunchedEffect(m) { delay(6000); if (App.message == m) App.message = null }
                    Snackbar(Modifier.align(Alignment.BottomCenter).padding(12.dp),
                        action = { TextButton(onClick = { App.message = null }) { Text("OK", color = Color.White) } }) { Text(m) }
                }
            }
        }
    }
}

@Composable
fun Pastille(etat: String, texte: String? = null) {
    val s = styleEtat(etat)
    Row(Modifier.background(s.f, RoundedCornerShape(50)).padding(start = 3.dp, end = 9.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(18.dp).background(s.c, CircleShape), contentAlignment = Alignment.Center) { Text(s.icone, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        Text(" " + (texte ?: s.texte), color = s.c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Barre du haut sombre avec titre et actions. */
@Composable
fun Barre(titre: String, retour: Boolean = false, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().background(Nuit).padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (retour) TextButton(onClick = { App.retour() }) { Text("←", color = Color.White, fontSize = 20.sp) }
        else Text("🔥", fontSize = 20.sp, modifier = Modifier.padding(start = 8.dp, end = 4.dp))
        Text(titre, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
        actions()
    }
}

@Composable
fun Chargement() { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Orange) } }

@Composable
fun Titre(t: String) { Text(t, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)) }

@Composable
fun Discret(t: String) { Text(t, color = Doux, fontSize = 13.sp) }

/** Champ de date (AAAA-MM-JJ) avec le calendrier Android. */
@Composable
fun ChampDate(libelle: String, valeur: String, modifier: Modifier = Modifier, change: (String) -> Unit) {
    val ctx = LocalContext.current
    Box(modifier) {
        OutlinedTextField(value = dateFr(valeur), onValueChange = {}, readOnly = true, label = { Text(libelle) }, modifier = Modifier.fillMaxWidth())
        Box(Modifier.matchParentSize().clickable {
            val c = Calendar.getInstance()
            if (valeur.length == 10) runCatching { c.time = SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).parse(valeur)!! }
            DatePickerDialog(ctx, { _, a, m, j -> change("%04d-%02d-%02d".format(a, m + 1, j)) }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
        })
    }
}

fun aujourdhui(): String = SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).format(java.util.Date())
fun dateFr(d: String?, heure: Boolean = false): String {
    if (d.isNullOrBlank() || d == "null") return "—"
    return try {
        val e = SimpleDateFormat(if (d.length > 10) "yyyy-MM-dd HH:mm:ss" else "yyyy-MM-dd", Locale.FRANCE).parse(d)!!
        SimpleDateFormat(if (heure && d.length > 10) "dd/MM/yyyy HH:mm" else "dd/MM/yyyy", Locale.FRANCE).format(e)
    } catch (x: Exception) { d }
}

@Composable
fun Carte(modifier: Modifier = Modifier, contenu: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(vertical = 5.dp).background(Color.White, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) { contenu() }
}

/** Types d'extincteur (agent) et leurs contenances, donnés par le serveur : (clé, libellé, contenances). */
fun typesExt(): List<Triple<String, String, List<String>>> = App.reglages?.optJSONArray("agents")?.let { a ->
    (0 until a.length()).map { a.getJSONObject(it) }.map { t -> Triple(t.optString("cle"), t.optString("libelle"), t.optJSONArray("contenances")?.let { c -> (0 until c.length()).map { i -> c.getString(i) } } ?: emptyList()) }
} ?: emptyList()
/** « CO2 · 5kg » (ou la contenance seule si le type n'est pas précisé) */
fun genreExt(a: org.json.JSONObject?): String = a?.optString("genre").orEmpty().ifEmpty { a?.optString("modele").orEmpty() }

/** Petit logo du type d'extincteur : un extincteur aux couleurs de la légende du fichier (bleu eau, vert clair sans fluor, jaune poudre, gris CO2, vert foncé lithium) avec un sigle. Même dessin que sur le site. */
private val LOGOS_EXT = mapOf("eau" to Triple(0xFF00A6E6, "EAU", 0xFFFFFFFF), "eau_sf" to Triple(0xFF9BE07A, "SF", 0xFF1F3A0B), "co2" to Triple(0xFF4B5563, "CO2", 0xFFFFFFFF),
    "poudre" to Triple(0xFFF5C400, "P", 0xFF3D3000), "lithium" to Triple(0xFF1B6B30, "Li", 0xFFFFFFFF))
@Composable
fun LogoExt(agent: String, haut: androidx.compose.ui.unit.Dp = 26.dp) {
    val t = LOGOS_EXT[agent] ?: return
    val mesure = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.Canvas(Modifier.size(haut * 0.8f, haut)) {
        val k = size.height / 25f
        fun o(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * k, y * k)
        fun t2(w: Float, h: Float) = androidx.compose.ui.geometry.Size(w * k, h * k)
        val gris = Color(0xFF374151)
        drawRect(gris, o(7f, 1.5f), t2(5f, 4f))
        drawLine(gris, o(7.5f, 2.5f), o(3f, 2.5f), strokeWidth = 1.8f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val tuyau = androidx.compose.ui.graphics.Path().apply { moveTo(12f * k, 3.5f * k); cubicTo(16.5f * k, 3.5f * k, 18.5f * k, 6f * k, 18.5f * k, 11.5f * k) }
        drawPath(tuyau, Color(0xFF1F2937), style = androidx.compose.ui.graphics.drawscope.Stroke(1.7f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        val coin = androidx.compose.ui.geometry.CornerRadius(4.5f * k)
        drawRoundRect(Color(t.first), o(2.5f, 5.5f), t2(14f, 19f), coin)
        drawRoundRect(Color(0x59000000), o(2.5f, 5.5f), t2(14f, 19f), coin, style = androidx.compose.ui.graphics.drawscope.Stroke(1f * k))
        val txt = mesure.measure(t.second, androidx.compose.ui.text.TextStyle(color = Color(t.third), fontWeight = FontWeight.Bold, fontSize = ((if (t.second.length > 2) 5.6f else 7.5f) * k).toSp()))
        drawText(txt, topLeft = androidx.compose.ui.geometry.Offset(9.5f * k - txt.size.width / 2f, 15.2f * k - txt.size.height / 2f))
    }
}
/** Logo + « CO2 · 5kg » */
@Composable
fun GenreAvecLogo(a: org.json.JSONObject?, taille: androidx.compose.ui.unit.TextUnit = 14.sp, gras: Boolean = false) {
    val g = genreExt(a); if (g.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LogoExt(a?.optString("agent").orEmpty(), 24.dp); Text(g, fontSize = taille, fontWeight = if (gras) FontWeight.Bold else FontWeight.Normal)
    }
}

/** Change le mode de lecture des codes-barres (gardé sur l'appareil). */
fun choisirModeScan(photo: Boolean) { App.photo = photo; Api.modeScan = if (photo) "photo" else "pda" }

/** Consigne de scan selon le mode de l'appareil. */
fun consigneScan(): String = if (App.photo) "Touche « 📷 Scanner » et vise le code-barres" else "Appuie sur la gâchette face au code-barres"

/** Codes-barres classiques (à barres) seulement : les QR codes et autres codes 2D sont ignorés. Zoom auto pour les codes lus de loin. */
private val optionsScan by lazy {
    com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39, Barcode.FORMAT_CODE_93, Barcode.FORMAT_CODABAR,
            Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_ITF, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
        .enableAutoZoom()
        .build()
}

/** Lit un code-barres avec l'appareil photo. Sans `code`, le résultat suit le même chemin qu'un scan de la gâchette. */
fun scannerPhoto(ctx: android.content.Context, code: ((String) -> Unit)? = null) {
    com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(ctx, optionsScan).startScan()
        .addOnSuccessListener { b ->
            val c = b.rawValue?.trim() ?: ""
            if (c.isNotEmpty()) { val cc = code ?: App.captureCode; if (cc != null) cc(c) else Lecteurs.codes.tryEmit(c) }
        }
        .addOnFailureListener { App.message = "Appareil photo indisponible pour lire le code." }
}

/** Bouton de scan par l'appareil photo : mis en avant en mode téléphone, simple secours en mode PDA. */
@Composable
fun BoutonScan(modifier: Modifier = Modifier, code: ((String) -> Unit)? = null) {
    val ctx = LocalContext.current
    if (App.photo) Button(onClick = { scannerPhoto(ctx, code) }, modifier = modifier, colors = ButtonDefaults.buttonColors(containerColor = Orange)) { Text("📷 Scanner", fontWeight = FontWeight.Bold) }
    else OutlinedButton(onClick = { scannerPhoto(ctx, code) }, modifier = modifier) { Text("📷 Photo") }
}

/** Choix du mode de lecture des codes-barres : PDA (gâchette) ou téléphone (appareil photo). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoixModeScan() {
    Text("Codes-barres sur cet appareil", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = !App.photo, onClick = { choisirModeScan(false) }, label = { Text("📟 PDA (gâchette)") })
        FilterChip(selected = App.photo, onClick = { choisirModeScan(true) }, label = { Text("📱 Téléphone (appareil photo)") })
    }
}

/** Choix du type d'extincteur puis de sa contenance (selon le type). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoixType(agent: String, modele: String, change: (String, String) -> Unit) {
    val types = typesExt()
    Text("Type d'extincteur", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        types.forEach { (k, l, cs) -> FilterChip(selected = agent == k, onClick = { change(k, if (modele in cs) modele else cs.firstOrNull() ?: modele) }, label = { Text(l) }, leadingIcon = { LogoExt(k, 22.dp) }) }
    }
    val cs = types.firstOrNull { it.first == agent }?.third ?: emptyList()
    if (cs.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        cs.forEach { c -> FilterChip(selected = modele == c, onClick = { change(agent, c) }, label = { Text(c) }) }
    }
    OutlinedTextField(modele, { change(agent, it.take(20)) }, label = { Text("Contenance (6L, 2kg…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
}
