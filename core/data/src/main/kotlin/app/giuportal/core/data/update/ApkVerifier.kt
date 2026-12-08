package app.giuportal.core.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ApkVerdict {
    data class Accepted(
        val versionName: String,
        val versionCode: Long,
    ) : ApkVerdict

    data class Refused(
        val reason: String,
    ) : ApkVerdict
}

/** SHA-256 digests of signing certificates, as hex. */
internal fun Array<Signature>?.digests(): Set<String> =
    orEmpty()
        .map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()

/** The signer comparison, separate from PackageManager so it can be unit-tested. */
internal object SignerCheck {
    /**
     * [installed]: the certificates this app is signed with now. [apk]: the downloaded APK's current signers;
     * [apkLineage]: its v3 signing-certificate history (null without key rotation).
     *
     * Accepted when the APK has exactly the same signers, or, after a key rotation, a single new signer whose lineage
     * includes this app's (single) key. That is what Android itself requires for an update; checking it first gives a
     * clear refusal instead of a failed install, and refuses before anything is handed to the installer.
     */
    fun accepts(
        installed: Set<String>,
        apk: Set<String>,
        apkLineage: Set<String>?,
    ): Boolean =
        when {
            installed.isEmpty() || apk.isEmpty() -> false
            installed == apk -> true
            apk.size == 1 && installed.size == 1 && apkLineage != null -> installed.first() in apkLineage
            else -> false
        }
}

/**
 * Checks a downloaded APK before it may be installed: it must be this app (same package name), signed with the same
 * certificate as the installed app, and newer than it.
 */
@Singleton
class ApkVerifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        fun verify(apk: File): ApkVerdict {
            val pm = context.packageManager
            val archive =
                archiveInfo(pm, apk.absolutePath)
                    ?: return ApkVerdict.Refused("The download isn't a readable Android app.")
            if (archive.packageName != context.packageName) {
                return ApkVerdict.Refused(
                    "The download is a different app (${archive.packageName.take(MAX_NAME)}), so it wasn't installed.",
                )
            }
            val installed = installedInfo(pm)
            val ours = installed.signingInfo.currentSigners()
            val theirs = archive.signingInfo
            val lineage =
                theirs
                    ?.takeIf { !it.hasMultipleSigners() && it.hasPastSigningCertificates() }
                    ?.signingCertificateHistory
                    ?.digests()
            if (!SignerCheck.accepts(ours, theirs.currentSigners(), lineage)) {
                return ApkVerdict.Refused(
                    "The download isn't signed with the same key as this app, so it wasn't installed. " +
                        "It may have been tampered with.",
                )
            }
            if (archive.longVersionCode <= installed.longVersionCode) {
                return ApkVerdict.Refused("The download isn't newer than this app.")
            }
            return ApkVerdict.Accepted(archive.versionName.orEmpty(), archive.longVersionCode)
        }

        /** With one signer, the history runs oldest to current: the current key is the last entry. */
        private fun SigningInfo?.currentSigners(): Set<String> =
            when {
                this == null -> emptySet()
                hasMultipleSigners() -> apkContentsSigners.digests()
                else -> signingCertificateHistory?.lastOrNull()?.let { arrayOf(it) }.digests()
            }

        private fun archiveInfo(
            pm: PackageManager,
            path: String,
        ): PackageInfo? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(FLAGS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(path, FLAGS)
            }

        private fun installedInfo(pm: PackageManager): PackageInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(FLAGS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, FLAGS)
            }

        private companion object {
            // minSdk is 29, so the signing-certificate API (28+) is always there; the old GET_SIGNATURES isn't used.
            const val FLAGS = PackageManager.GET_SIGNING_CERTIFICATES
            const val MAX_NAME = 80
        }
    }
