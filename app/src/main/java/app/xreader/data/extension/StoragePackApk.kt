package app.xreader.data.extension

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import app.xreader.core.error.AppError
import app.xreader.core.error.AppResult
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * 1.9.6: the storage source-pack road. A source pack is a
 * signed APK with no code — `assets/xreader-pack.json`
 * carries the [ProviderPack] document, and the APK is
 * signed with the same key as Xreader itself. This object
 * is the only door a picked file takes:
 *
 *  1. size cap, written to a private temp file;
 *  2. the archive must parse as an APK whose package name
 *     sits under `app.xreader.sourcepack`;
 *  3. its signer certificate(s) must match the app's own
 *     signer exactly — another signer's pack, an unsigned
 *     pack, or a plain zip renamed .apk all refuse plainly
 *     and change nothing;
 *  4. the pack document is read from the asset with its
 *     own size cap and handed to
 *     [ProviderPackManager.installStoragePack], which
 *     validates it whole before applying anything.
 */
object StoragePackApk {

    const val PACK_ASSET = "assets/xreader-pack.json"
    const val PACK_PACKAGE_PREFIX = "app.xreader.sourcepack"

    /** A pack APK is a manifest + one JSON asset; anything
     * near this size is not a source pack. */
    const val MAX_PACK_APK_BYTES = 16 * 1024 * 1024

    private fun refuse(reason: String): AppResult<String> =
        AppResult.Err(AppError.BadFile(reason))

    fun extractPackJson(
        context: Context,
        apkBytes: ByteArray
    ): AppResult<String> {
        if (apkBytes.isEmpty() ||
            apkBytes.size > MAX_PACK_APK_BYTES
        ) {
            return refuse(
                "that file isn't an Xreader source pack"
            )
        }
        val tmp = File.createTempFile(
            "source-pack-", ".apk", context.cacheDir
        )
        try {
            tmp.writeBytes(apkBytes)
            val pm = context.packageManager
            val archive = archiveInfo(pm, tmp.absolutePath)
                ?: return refuse(
                    "that file isn't an Xreader source pack"
                )
            val pkg = archive.packageName ?: ""
            if (!pkg.startsWith(PACK_PACKAGE_PREFIX)) {
                return refuse(
                    "that file isn't an Xreader source pack"
                )
            }
            val packSigners = signerDigests(archive)
            val own = runCatching {
                archiveInfo(pm, context.packageCodePath)
            }.getOrNull()
            val ownSigners = own?.let { signerDigests(it) }
                ?: emptySet()
            if (packSigners.isEmpty() ||
                ownSigners.isEmpty() ||
                packSigners != ownSigners
            ) {
                return refuse(
                    "that source pack isn't signed by Xreader, " +
                        "so it wasn't installed"
                )
            }
            val raw = ZipFile(tmp).use { zip ->
                val entry = zip.getEntry(PACK_ASSET)
                    ?: return refuse(
                        "that file isn't an Xreader source pack"
                    )
                if (entry.size > ProviderPackManager.MAX_PACK_BYTES) {
                    return refuse("that source pack is too large")
                }
                zip.getInputStream(entry).use { input ->
                    // Bounded read: a crafted compressible
                    // entry must not expand unbounded.
                    val cap =
                        ProviderPackManager.MAX_PACK_BYTES
                    val buffer = ByteArray(cap + 1)
                    var total = 0
                    while (total <= cap) {
                        val read = input.read(
                            buffer, total, buffer.size - total
                        )
                        if (read < 0) break
                        total += read
                    }
                    if (total > cap) {
                        return refuse(
                            "that source pack is too large"
                        )
                    }
                    buffer.copyOf(total)
                        .toString(Charsets.UTF_8)
                }
            }
            return AppResult.Ok(raw)
        } catch (e: Exception) {
            return refuse(
                "that file isn't an Xreader source pack"
            )
        } finally {
            tmp.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(
        pm: PackageManager,
        path: String
    ): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return runCatching {
            pm.getPackageArchiveInfo(path, flags)
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val certs: List<ByteArray> = if (
            Build.VERSION.SDK_INT >= 28
        ) {
            info.signingInfo?.apkContentsSigners
                ?.map { it.toByteArray() }
                ?: emptyList()
        } else {
            info.signatures?.map { it.toByteArray() }
                ?: emptyList()
        }
        return certs.map { cert ->
            MessageDigest.getInstance("SHA-256")
                .digest(cert)
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}
