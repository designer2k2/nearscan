package at.designer2k2.nearscan.export

import at.designer2k2.nearscan.db.BtScanDao
import at.designer2k2.nearscan.db.CellScanDao
import at.designer2k2.nearscan.db.WifiScanDao
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * WiGLE-compatible CSV exporter. Writes the fixed WiGLE header followed by one row per
 * observation across all three scan tables (WiFi/BT/Cell), using WiGLE's Type column to
 * distinguish them. Tables are read page-by-page so memory use stays bounded regardless of
 * how many rows a multi-day session has accumulated.
 *
 * Follows the WigleWifi-1.6 spec (https://api.wigle.net/csvFormat-1_6.html): FirstSeen must be
 * "yyyy-MM-dd HH:mm:ss" in UTC, not a raw epoch value, or WiGLE's upload parser rejects the row.
 */
@Singleton
class WigleCsvExporter @Inject constructor(
    private val wifiScanDao: WifiScanDao,
    private val btScanDao: BtScanDao,
    private val cellScanDao: CellScanDao,
) {
    suspend fun export(outputDir: File): File {
        if (!outputDir.exists()) outputDir.mkdirs()
        val file = File(outputDir, "nearscan_wigle_${System.currentTimeMillis()}.csv")
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        file.bufferedWriter().use { w ->
            w.appendLine(PRE_HEADER)
            w.appendLine(COLUMN_HEADER)

            forEachPage({ limit, offset -> wifiScanDao.getPage(limit, offset) }) { r ->
                w.appendLine(
                    listOf(
                        r.bssid.csvField(),
                        r.ssid.csvField(),
                        r.capabilities.csvField(),
                        dateFormat.format(Date(r.timestamp)),
                        r.channel.toString(),
                        r.frequency.toString(),
                        r.rssi.toString(),
                        r.latitude?.toString() ?: "",
                        r.longitude?.toString() ?: "",
                        r.altitude?.toString() ?: "",
                        "", // accuracy
                        "", // RCOIs
                        "", // MfgrId
                        "WIFI",
                    ).joinToString(","),
                )
            }

            forEachPage({ limit, offset -> btScanDao.getPage(limit, offset) }) { r ->
                w.appendLine(
                    listOf(
                        r.address.csvField(),
                        r.name.csvField(),
                        "",
                        dateFormat.format(Date(r.timestamp)),
                        "",
                        "", // frequency
                        r.rssi.toString(),
                        r.latitude?.toString() ?: "",
                        r.longitude?.toString() ?: "",
                        r.altitude?.toString() ?: "",
                        "", // accuracy
                        "", // RCOIs
                        "", // MfgrId
                        if (r.isBle) "BLE" else "BT",
                    ).joinToString(","),
                )
            }

            forEachPage({ limit, offset -> cellScanDao.getPage(limit, offset) }) { r ->
                // Neighbour cells often come without MCC/MNC/CID from the modem; WiGLE keys cells by
                // those, so such a row would only produce an unusable MAC like "_-1_52637". They stay
                // in the custom CSV / GeoJSON / database exports.
                if (r.mcc == null || r.mnc == null || r.cid == null) return@forEachPage
                w.appendLine(
                    listOf(
                        cellMac(r.mcc, r.mnc, r.lac, r.cid).csvField(),
                        "", // SSID: operator name, which we don't collect
                        "",
                        dateFormat.format(Date(r.timestamp)),
                        "", // channel (ARFCN), which we don't collect
                        "", // frequency
                        r.rssi.toString(),
                        r.latitude?.toString() ?: "",
                        r.longitude?.toString() ?: "",
                        r.altitude?.toString() ?: "",
                        "", // accuracy
                        "", // RCOIs
                        "", // MfgrId
                        r.technology.csvField(),
                    ).joinToString(","),
                )
            }
        }
        return file
    }

    companion object {
        /**
         * WiGLE 1.6 cell identifier: `<MCC><MNC>_<LAC/TAC>_<CID>`, e.g. `310260_8514_47108`. The MNC
         * is zero-padded to two digits (a 2-digit MNC arrives from the modem as e.g. `1`).
         */
        internal fun cellMac(mcc: Int?, mnc: Int?, lac: Int?, cid: Long?): String =
            "${mcc ?: ""}${mnc?.toString()?.padStart(2, '0') ?: ""}_${lac?.takeIf { it >= 0 } ?: ""}_${cid ?: ""}"

        private const val PAGE_SIZE = 2_000

        /** Pages through [fetchPage] until a short (or empty) page signals the end. */
        private suspend fun <T> forEachPage(fetchPage: suspend (limit: Int, offset: Int) -> List<T>, action: (T) -> Unit) {
            var offset = 0
            while (true) {
                val page = fetchPage(PAGE_SIZE, offset)
                page.forEach(action)
                if (page.size < PAGE_SIZE) break
                offset += page.size
            }
        }

        private const val PRE_HEADER =
            "WigleWifi-1.6,appRelease=0.1.0,model=NearScan,release=0.1.0,device=NearScan,display=NearScan,board=NearScan,brand=NearScan"
        private const val COLUMN_HEADER =
            "MAC,SSID,AuthMode,FirstSeen,Channel,Frequency,RSSI,CurrentLatitude,CurrentLongitude,AltitudeMeters,AccuracyMeters,RCOIs,MfgrId,Type"
    }
}

/** Quotes a field for CSV output if it contains a comma, quote, or newline; escapes inner quotes. */
internal fun String?.csvField(): String {
    val s = this ?: return ""
    return if (s.contains(',') || s.contains('"') || s.contains('\n') || s.contains('\r')) {
        "\"" + s.replace("\"", "\"\"") + "\""
    } else {
        s
    }
}
