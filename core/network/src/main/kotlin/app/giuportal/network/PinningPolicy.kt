package app.giuportal.network

import okhttp3.CertificatePinner
import java.time.Instant

/**
 * SPKI pins for the GIU chain (inspected 2026-10-18):
 *
 * - leaf `*.giu-uni.de` expires 2026-11-24, so it is deliberately **not** pinned;
 * - intermediate "Sectigo Public Server Authentication CA DV R36" (expires 2036);
 * - backup: root "Sectigo Public Server Authentication Root R46". Its key is the same in the self-signed root and in
 *   every cross-signed copy, so the pin holds whichever path the platform builds.
 *
 * After [expires] pinning switches off and plain system-CA validation remains, so a CA change the app wasn't updated
 * for degrades to "normal HTTPS" instead of bricking the app. The same pins and date are in
 * app/src/main/res/xml/network_security_config.xml; keep them in sync.
 */
class PinningPolicy(
    val pins: Map<String, List<String>>,
    val expires: Instant,
) {
    fun pinner(now: Instant = Instant.now()): CertificatePinner {
        if (now >= expires) return CertificatePinner.DEFAULT
        val builder = CertificatePinner.Builder()
        pins.forEach { (host, hostPins) -> builder.add(host, *hostPins.toTypedArray()) }
        return builder.build()
    }

    companion object {
        const val SECTIGO_DV_R36 = "sha256/a9khLOZJxlnJyrxstg/P+seiDCm+Yf3OsrXyFocBaI0="
        const val SECTIGO_ROOT_R46 = "sha256/Douxi77vs4G+Ib/BogbTFymEYq0QSFXwSgVCaZcI09Q="

        val Giu =
            PinningPolicy(
                pins =
                    mapOf(
                        GiuHosts.PORTAL to listOf(SECTIGO_DV_R36, SECTIGO_ROOT_R46),
                        GiuHosts.CMS to listOf(SECTIGO_DV_R36, SECTIGO_ROOT_R46),
                    ),
                expires = Instant.parse("2027-10-01T00:00:00Z"),
            )
    }
}
