package fr.parkguard.securite

import android.media.AudioManager
import android.media.ToneGenerator
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.flow.MutableSharedFlow

/** Écrans de l'application. */
sealed class Ecran {
    object Activation : Ecran()
    object Connexion : Ecran()
    object Choix : Ecran()
    object Tableau : Ecran()
    data class Cottage(val id: Int) : Ecran()
    /** Fiche d'un extincteur (bâtiments) : ouverte par le scan de son code-barres. code = code scanné, à associer s'il n'en a pas encore. */
    data class Extincteur(val cottage: Int, val appareil: Int, val code: String = "") : Ecran()
    data class Historique(val cottage: String = "") : Ecran()
    object Gestion : Ecran()
    object Pointeaux : Ecran()
    /** Tous les extincteurs avec leur code : la réserve et ceux en place. */
    object Parc : Ecran()
}

/** État global : pile d'écrans, utilisateur connecté, message à afficher. */
object App {
    val pile = mutableStateListOf<Ecran>()
    var message by mutableStateOf<String?>(null)
    var reglages by mutableStateOf<org.json.JSONObject?>(null)
    /** Partie choisie après la connexion : « cottage » (DAAF + extincteurs des cottages) ou « batiment » (Factory, Dôme, annexes). */
    var famille by mutableStateOf("")
    val bat get() = famille == "batiment"
    val ecran: Ecran get() = pile.lastOrNull() ?: Ecran.Connexion
    /** Fenêtre ouverte qui veut le prochain code-barres (ex. « Extincteur changé ») : l'écran derrière ne le reçoit pas. */
    var captureCode: ((String) -> Unit)? = null
    /** Mode téléphone : les codes-barres se lisent avec l'appareil photo (bouton « 📷 Scanner » mis en avant). Sinon, mode PDA (gâchette). */
    var photo by mutableStateOf(false)
    fun aller(e: Ecran) { pile.add(e) }
    fun remplacer(e: Ecran) { pile.clear(); pile.add(e) }
    fun retour(): Boolean { if (pile.size <= 1) return false; pile.removeAt(pile.size - 1); return true }
    val admin get() = Api.role == "admin"
    val lecture get() = Api.role == "lecture"

    /** Lance un appel ; en cas d'erreur, affiche le message (et revient à la connexion si la session a expiré). */
    suspend fun <T> essayer(bloc: suspend () -> T): T? = try { bloc() } catch (e: ErreurApi) {
        if (e.code == 401 && ecran != Ecran.Connexion && ecran != Ecran.Activation) { remplacer(Ecran.Connexion) }
        message = e.message
        null
    }
}

/** Lectures matérielles : tag ou badge NFC (UID en hexadécimal) et code-barres (gâchette du PDA). */
object Lecteurs {
    val nfc = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val codes = MutableSharedFlow<String>(extraBufferCapacity = 4)
}

class MainActivity : ComponentActivity() {
    private var nfc: NfcAdapter? = null
    private val bips by lazy { try { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80) } catch (e: Exception) { null } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Api.init(this)
        App.photo = Api.modeScan == "photo"
        nfc = NfcAdapter.getDefaultAdapter(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        pleinEcran()
        if (App.pile.isEmpty()) App.remplacer(if (Api.jeton.isNotEmpty()) Ecran.Choix else Ecran.Connexion)
        setContent { Racine(nfcDispo = nfc != null, nfcActif = { nfc?.isEnabled == true }) }
    }

    // ---------------------------------------------------------------- NFC : mode lecteur tant que l'appli est au premier plan
    override fun onResume() {
        super.onResume()
        nfc?.enableReaderMode(this, { tag ->
            val uid = tag.id.joinToString("") { "%02X".format(it) }
            Lecteurs.nfc.tryEmit(uid)
        }, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V, null)
    }
    override fun onPause() { super.onPause(); nfc?.disableReaderMode(this) }

    // ---------------------------------------------------------------- plein écran : barres d'Android cachées
    // (un glissement depuis le haut ou le bas les fait réapparaître un instant)
    private fun pleinEcran() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) pleinEcran() }

    // ---------------------------------------------------------------- lecteur de codes-barres du PDA (sortie « clavier »)
    // Les caractères arrivent très vite (moins de 60 ms d'écart), terminés par Entrée ou suivis d'un silence.
    private val tampon = StringBuilder()
    private var dernier = 0L
    private var rapides = 0
    private val attente = Handler(Looper.getMainLooper())
    private val finSansEntree = Runnable { emettre() }

    private fun emettre() {
        val c = tampon.toString().trim()
        if (c.length >= 3 && rapides >= c.length - 1) App.captureCode?.let { bip(true); it(c) } ?: Lecteurs.codes.tryEmit(c)
        tampon.clear(); rapides = 0
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val t = event.eventTime
            if (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                attente.removeCallbacks(finSansEntree)
                val estCode = tampon.length >= 3 && rapides >= tampon.length - 1 && t - dernier < 200
                if (estCode) { emettre(); return true }
                tampon.clear(); rapides = 0
            } else {
                val ch = event.unicodeChar
                if (ch != 0) {
                    if (t - dernier > 120) { tampon.clear(); rapides = 0 } else if (tampon.isNotEmpty()) rapides++
                    tampon.append(ch.toChar())
                    dernier = t
                    attente.removeCallbacks(finSansEntree)
                    attente.postDelayed(finSansEntree, 250)
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    fun bip(ok: Boolean) {
        try { bips?.startTone(if (ok) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK, if (ok) 120 else 350) } catch (e: Exception) {}
        val v = getSystemService(VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(if (ok) 60 else 250, VibrationEffect.DEFAULT_AMPLITUDE))
        else @Suppress("DEPRECATION") v.vibrate(if (ok) 60 else 250)
    }
}

@Composable
fun Racine(nfcDispo: Boolean, nfcActif: () -> Boolean) {
    Theme {
        BackHandler(enabled = App.pile.size > 1) { App.retour() }
        when (val e = App.ecran) {
            Ecran.Activation -> EcranActivation()
            Ecran.Connexion -> EcranConnexion(nfcDispo, nfcActif)
            Ecran.Choix -> EcranChoix()
            Ecran.Tableau -> EcranTableau(nfcDispo)
            is Ecran.Cottage -> EcranCottage(e.id)
            is Ecran.Extincteur -> EcranExtincteur(e.cottage, e.appareil, e.code)
            is Ecran.Historique -> EcranHistorique(e.cottage)
            Ecran.Gestion -> EcranGestion()
            Ecran.Pointeaux -> EcranPointeaux(nfcDispo)
            Ecran.Parc -> EcranParc()
        }
    }
}
