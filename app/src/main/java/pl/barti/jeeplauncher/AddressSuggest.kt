package pl.barti.jeeplauncher

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Podpowiedzi adresów przez wbudowany Geocoder Androida. Nie wymaga klucza API ani
 * uprawnienia INTERNET w naszej aplikacji (zapytanie wykonuje usługa systemowa).
 * Wyniki zawsze wracają na wątek główny.
 */
object AddressSuggest {

    class Hit(val label: String, val lat: Double, val lng: Double)

    // Tylko zapis z kropką dziesiętną ("51.7592,19.4560"): przecinek jako separator
    // dziesiętny byłby niejednoznaczny.
    private val COORDS = Regex("""^\s*(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)\s*$""")

    private val pool = Executors.newSingleThreadExecutor()

    fun parseCoords(s: String): Hit? {
        val m = COORDS.find(s) ?: return null
        val la = m.groupValues[1].toDouble()
        val lo = m.groupValues[2].toDouble()
        if (la < -90.0 || la > 90.0 || lo < -180.0 || lo > 180.0) return null
        return Hit(s.trim(), la, lo)
    }

    /** onResult: lista trafień (może być pusta) albo null, gdy podpowiedzi są niedostępne. */
    fun search(ctx: Context, query: String, onResult: (List<Hit>?) -> Unit) {
        try {
            startSearch(ctx.applicationContext, query, onResult)
        } catch (_: RuntimeException) {
            // Usługa systemowa może odrzucić również samo rozpoczęcie zapytania.
            onResult(null)
        }
    }

    private fun startSearch(app: Context, query: String, onResult: (List<Hit>?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        if (!Geocoder.isPresent()) {
            onResult(null)
            return
        }
        val geocoder = Geocoder(app, Locale.forLanguageTag("pl-PL"))
        if (Build.VERSION.SDK_INT >= 33) {
            geocoder.getFromLocationName(query, 5, object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) {
                    val hits = unique(addresses.mapNotNull { toHit(it) })
                    main.post { onResult(hits) }
                }

                override fun onError(errorMessage: String?) {
                    main.post { onResult(null) }
                }
            })
        } else {
            pool.execute {
                val hits: List<Hit>? = try {
                    @Suppress("DEPRECATION")
                    val list = geocoder.getFromLocationName(query, 5)
                    unique((list ?: emptyList()).mapNotNull { toHit(it) })
                } catch (e: Exception) {
                    null
                }
                main.post { onResult(hits) }
            }
        }
    }

    private fun unique(list: List<Hit>): List<Hit> = list.distinctBy { it.label }

    private fun toHit(a: Address): Hit? {
        if (!a.hasLatitude() || !a.hasLongitude()) return null
        val lines = (0..a.maxAddressLineIndex).mapNotNull { a.getAddressLine(it) }
        var label = lines.joinToString(", ")
        if (label.isBlank()) {
            label = listOfNotNull(a.thoroughfare, a.subThoroughfare, a.locality).joinToString(" ")
        }
        if (label.isBlank()) return null
        return Hit(label, a.latitude, a.longitude)
    }
}
