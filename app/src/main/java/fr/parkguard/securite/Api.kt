package fr.parkguard.securite

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Erreur renvoyée par le serveur, avec un message lisible par l'agent. */
class ErreurApi(message: String, val code: Int = 0, val donnees: JSONObject? = null) : Exception(message)

/**
 * Échanges avec le serveur : API de Sécurité cottages (JSON) et activation de l'appareil dans ParkGuard.
 * Le jeton de session et le jeton d'appareil ParkGuard sont gardés dans les préférences de l'application.
 */
object Api {
    const val SERVEUR = "https://parkguard.fr"
    private const val API = "$SERVEUR/securite/api.php"
    private const val PARKGUARD = "$SERVEUR/parkguard/api.php"

    private lateinit var prefs: SharedPreferences
    fun init(c: Context) { prefs = c.getSharedPreferences("securite", Context.MODE_PRIVATE) }

    var jeton: String
        get() = prefs.getString("jeton", "") ?: ""
        set(v) = prefs.edit().putString("jeton", v).apply()
    /** Jeton « appareil autorisé » de ParkGuard (même règle que l'appli ParkGuard). */
    var appareil: String
        get() = prefs.getString("appareil", "") ?: ""
        set(v) = prefs.edit().putString("appareil", v).apply()
    var nom: String
        get() = prefs.getString("nom", "") ?: ""
        set(v) = prefs.edit().putString("nom", v).apply()
    var role: String
        get() = prefs.getString("role", "") ?: ""
        set(v) = prefs.edit().putString("role", v).apply()
    /** Lecture des codes-barres sur cet appareil : « pda » (gâchette) ou « photo » (téléphone : appareil photo). */
    var modeScan: String
        get() = prefs.getString("mode_scan", "pda") ?: "pda"
        set(v) = prefs.edit().putString("mode_scan", v).apply()

    /** Appel de l'API : GET si corps == null, sinon POST JSON. Lève ErreurApi si le serveur refuse. */
    suspend fun appel(action: String, corps: JSONObject? = null, params: Map<String, String> = emptyMap()): JSONObject =
        withContext(Dispatchers.IO) {
            val q = params.entries.joinToString("") { "&" + it.key + "=" + URLEncoder.encode(it.value, "UTF-8") }
            val (code, texte) = requete("$API?a=$action$q", corps, true)
            val j = try { JSONObject(texte) } catch (e: Exception) { throw ErreurApi("Réponse illisible du serveur ($code).", code) }
            if (code == 401 && action != "connexion") { jeton = "" }
            if (code >= 400) throw ErreurApi(j.optString("erreur", "Erreur $code"), code, j)
            j
        }

    /** Télécharge l'export (CSV) dans le cache et renvoie le fichier. */
    suspend fun telecharger(action: String, dossier: File, nomFichier: String): File = withContext(Dispatchers.IO) {
        val c = URL("$API?a=$action").openConnection() as HttpURLConnection
        c.setRequestProperty("Authorization", "Bearer $jeton")
        c.setRequestProperty("X-Jeton", jeton)
        c.connectTimeout = 15000; c.readTimeout = 60000
        if (c.responseCode >= 400) throw ErreurApi("Export impossible (${c.responseCode}).", c.responseCode)
        dossier.mkdirs()
        val f = File(dossier, nomFichier)
        c.inputStream.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        f
    }

    /** Active cet appareil dans ParkGuard avec le code à 6 chiffres donné par un administrateur. */
    suspend fun activerAppareil(code: String, nomAppareil: String) = withContext(Dispatchers.IO) {
        val (c, texte) = requete("$PARKGUARD?endpoint=appareils&action=activer",
            JSONObject().put("code", code).put("nom", nomAppareil), false)
        val j = try { JSONObject(texte) } catch (e: Exception) { throw ErreurApi("Réponse illisible de ParkGuard ($c).") }
        if (!j.optBoolean("success")) throw ErreurApi(j.optString("error", "Activation impossible."))
        appareil = j.getString("jeton")
    }

    private fun requete(url: String, corps: JSONObject?, avecJeton: Boolean): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("Accept", "application/json")
            if (avecJeton && jeton.isNotEmpty()) { c.setRequestProperty("Authorization", "Bearer $jeton"); c.setRequestProperty("X-Jeton", jeton) }
            if (corps != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(corps.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val flux = if (code >= 400) c.errorStream else c.inputStream
            return code to (flux?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
        } catch (e: java.io.IOException) {
            throw ErreurApi("Serveur injoignable : vérifie le Wi-Fi ou la 4G.")
        } finally { c.disconnect() }
    }
}

// petites aides JSON
fun JSONArray.objets(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
fun JSONObject.texte(k: String): String = if (isNull(k)) "" else optString(k, "")
