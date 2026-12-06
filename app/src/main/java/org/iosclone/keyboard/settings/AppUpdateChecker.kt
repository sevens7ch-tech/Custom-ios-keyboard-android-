package org.iosclone.keyboard.settings

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Checks GitHub releases for new versions and installs them.
 *
 * Install path (1.3.0+): Android's PackageInstaller session API instead of the old
 * ACTION_VIEW intent. That gives us a real result code, so a signature conflict
 * ("package conflicts with an existing package") is detected and handled with a
 * remove-and-reinstall flow instead of a dead-end error. On Android 12+ updates can
 * install silently once this app is the installer of record.
 */
object AppUpdateChecker {

    private const val TAG = "AppUpdateChecker"
    // Updates come from this fork (sevens7ch-tech), never from the original project:
    // its APKs are signed with another key, and installing one replaced this build.
    private const val GITHUB_LATEST_RELEASE_URL =
        "https://api.github.com/repos/sevens7ch-tech/Custom-ios-keyboard-android-/releases/latest"
    /** Debug builds also look at test pre-releases (newest first). */
    private const val GITHUB_RELEASES_URL =
        "https://api.github.com/repos/sevens7ch-tech/Custom-ios-keyboard-android-/releases?per_page=15"

    /** The debug build (separate app, ".debug"): it updates only from debug APKs. */
    fun isDebugBuild(context: Context): Boolean = context.packageName.endsWith(".debug")
    const val RELEASES_PAGE_URL = "https://github.com/sevens7ch-tech/Custom-ios-keyboard-android-/releases/latest"

    data class UpdateInfo(
        val hasUpdate: Boolean,
        val latestVersion: String,
        val releaseNotes: String,
        val apkDownloadUrl: String?,
        /** Size of the APK for this phone, in bytes (0 = unknown). */
        val apkSizeBytes: Long = 0
    )

    /** Installed versionName, e.g. "1.3.0" (debug builds report the same name). */
    fun currentVersionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    } catch (e: Exception) {
        "0"
    }

    /** Tests: answers [check] instead of GitHub. */
    @Volatile var checkForTest: ((String) -> UpdateInfo)? = null

    fun check(
        currentVersion: String,
        onResult: (UpdateInfo) -> Unit,
        onError: (String) -> Unit,
        debug: Boolean = false
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val info = checkForTest?.invoke(currentVersion) ?: checkBlocking(currentVersion, debug)
                withContext(Dispatchers.Main) { onResult(info) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onError(e.message ?: "Failed to connect to update server")
                }
            }
        }
    }

    /** Synchronous check; call from a background thread. */
    @Throws(IOException::class)
    fun checkBlocking(currentVersion: String, debug: Boolean = false): UpdateInfo {
        val conn = (URL(if (debug) GITHUB_RELEASES_URL else GITHUB_LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "iOS-Keyboard-Android")
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Server returned response code ${conn.responseCode}")
            }
            val response = conn.inputStream.bufferedReader().use { it.readText() }
            return if (debug) parseDebugReleases(response, currentVersion) else parseRelease(response, currentVersion)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Debug builds: the newest release (test pre-releases included) that has a debug APK.
     * Releases without one are skipped; nothing found means no update.
     */
    fun parseDebugReleases(json: String, currentVersion: String): UpdateInfo {
        val arr = org.json.JSONArray(json)
        for (i in 0 until arr.length()) {
            val rel = arr.getJSONObject(i)
            if (rel.optBoolean("draft")) continue
            val info = parseRelease(rel.toString(), currentVersion, debug = true)
            if (info.apkDownloadUrl != null) return info
        }
        return UpdateInfo(hasUpdate = false, latestVersion = "v$currentVersion", releaseNotes = "", apkDownloadUrl = null, apkSizeBytes = 0L)
    }

    fun parseRelease(json: String, currentVersion: String, debug: Boolean = false): UpdateInfo {
        val obj = JSONObject(json)
        val tagName = obj.optString("tag_name", "").trim()
        val cleanTag = tagName.removePrefix("v").trim()
        val body = obj.optString("body", "").ifBlank { "Bug fixes and performance enhancements." }

        val list = ArrayList<Pair<String, String>>()
        val sizes = HashMap<String, Long>()
        val assets = obj.optJSONArray("assets")
        if (assets != null) for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val url = asset.optString("browser_download_url", "").ifBlank { null } ?: continue
            list += asset.optString("name", "") to url
            sizes[url] = asset.optLong("size", 0L)
        }
        val picked = pickApk(list, android.os.Build.SUPPORTED_ABIS ?: emptyArray(), debug)
        return UpdateInfo(
            hasUpdate = compareVersions(cleanTag, currentVersion) > 0,
            latestVersion = if (tagName.isNotEmpty()) tagName else "v$cleanTag",
            releaseNotes = body,
            apkDownloadUrl = picked,
            apkSizeBytes = picked?.let { sizes[it] } ?: 0L
        )
    }

    /**
     * The APK for this phone: the release build for its CPU ("…-arm64.apk" / "…-armv7.apk"),
     * else a universal release APK, else any APK.
     */
    fun pickApk(assets: List<Pair<String, String>>, abis: Array<String>, debug: Boolean = false): String? {
        val all = assets.filter { it.first.endsWith(".apk", ignoreCase = true) }
        // A debug build installs only debug APKs and the normal app only normal ones (they're
        // different apps on the phone: the wrong one would install as a second keyboard).
        val apks = all.filter { it.first.contains("debug", ignoreCase = true) == debug }
        val release = apks
        val tag = when {
            abis.any { it == "arm64-v8a" } -> "arm64"
            abis.any { it.startsWith("armeabi") } -> "armv7"
            else -> null
        }
        val tagged = { n: String -> n.contains("arm64", true) || n.contains("armv7", true) }
        return (tag?.let { t -> release.firstOrNull { it.first.contains(t, ignoreCase = true) } }
            ?: release.firstOrNull { !tagged(it.first) }
            ?: release.firstOrNull { it.first.contains("armv7", true) && tag == null }
            ?: apks.firstOrNull())?.second
    }

    private fun openConnectionWithRedirects(initialUrl: String, rangeBytes: Long = 0L): Pair<HttpURLConnection, Long> {
        var currentUrl = initialUrl
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 30000
                readTimeout = 60000
                setRequestProperty("User-Agent", "iOS-Keyboard-Android")
                setRequestProperty("Accept-Encoding", "identity")
                if (rangeBytes > 0L) {
                    setRequestProperty("Range", "bytes=$rangeBytes-")
                }
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == 307 || code == 308) {
                val loc = conn.getHeaderField("Location") ?: throw IOException("HTTP redirect without Location header")
                conn.disconnect()
                currentUrl = loc
                redirects++
                continue
            }
            if (code >= 400) {
                conn.disconnect()
                throw IOException("Download failed: HTTP $code")
            }
            val totalLength = if (code == HttpURLConnection.HTTP_PARTIAL) {
                val contentRange = conn.getHeaderField("Content-Range")
                contentRange?.substringAfterLast('/')?.toLongOrNull() ?: (rangeBytes + conn.contentLengthLong)
            } else {
                conn.contentLengthLong
            }
            return Pair(conn, totalLength)
        }
        throw IOException("Too many redirects: $redirects")
    }

    private fun updateFileFor(context: Context, downloadUrl: String): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val hash = MessageDigest.getInstance("SHA-1").digest(downloadUrl.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(12)
        // Clean up APKs from older versions.
        dir.listFiles()?.forEach { if (!it.name.contains(hash)) it.delete() }
        return File(dir, "iOSKeyboard-$hash.apk")
    }

    /**
     * Downloads (with resume + retries) and returns the APK file. Blocking, call off the main thread.
     * Already-complete downloads are reused, so background checks don't re-download 40 MB.
     */
    @Throws(IOException::class)
    suspend fun downloadApk(context: Context, downloadUrl: String, onProgress: suspend (Int) -> Unit = {}): File {
        val targetFile = updateFileFor(context, downloadUrl)
        val doneMarker = File(targetFile.path + ".done")
        if (targetFile.exists() && doneMarker.exists()) {
            onProgress(100)
            return targetFile
        }

        var totalExpectedLength = -1L
        var lastReportedProgress = -1
        var attempts = 0
        val maxAttempts = 5
        var lastException: Exception? = null

        while (attempts < maxAttempts) {
            attempts++
            var conn: HttpURLConnection? = null
            try {
                val existingBytes = if (targetFile.exists()) targetFile.length() else 0L
                if (totalExpectedLength > 0L && existingBytes >= totalExpectedLength) break

                val (activeConn, totalLength) = openConnectionWithRedirects(downloadUrl, existingBytes)
                conn = activeConn
                if (totalLength > 0L) totalExpectedLength = totalLength

                val isAppend = conn.responseCode == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
                if (!isAppend && targetFile.exists()) targetFile.delete()

                var totalRead = if (isAppend) existingBytes else 0L
                conn.inputStream.use { input ->
                    FileOutputStream(targetFile, isAppend).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n == -1) break
                            output.write(buffer, 0, n)
                            totalRead += n
                            if (totalExpectedLength > 0L) {
                                val progress = ((totalRead * 100) / totalExpectedLength).toInt().coerceIn(0, 99)
                                if (progress != lastReportedProgress) {
                                    lastReportedProgress = progress
                                    onProgress(progress)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (totalExpectedLength <= 0L || totalRead >= totalExpectedLength) {
                    doneMarker.createNewFile()
                    onProgress(100)
                    return targetFile
                }
            } catch (e: Exception) {
                lastException = e
                Log.w(TAG, "Download attempt $attempts failed: ${e.message}, retrying...")
                delay(1000L * attempts)
            } finally {
                conn?.disconnect()
            }
        }
        if (targetFile.exists() && totalExpectedLength > 0 && targetFile.length() >= totalExpectedLength) {
            doneMarker.createNewFile()
            return targetFile
        }
        throw (lastException as? IOException) ?: IOException("Failed to download APK after $maxAttempts attempts", lastException)
    }

    /**
     * Foreground flow used by the Settings screen.
     * [onConflict] fires when the downloaded APK is signed with a different key than the
     * installed app (Android would reject it with a package-conflict error).
     */
    fun downloadAndInstall(
        context: Context,
        downloadUrl: String,
        onProgress: (Int) -> Unit,
        onError: (String) -> Unit,
        onConflict: (File) -> Unit = { apk -> startConflictResolution(context, apk) },
        /** "Install unknown apps" isn't allowed yet: the caller asks for it, then calls [installDownloaded]. */
        onNeedsPermission: ((File) -> Unit)? = null,
        /** The download is done and Android's installer is opening. */
        onInstalling: () -> Unit = {}
    ) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val apk = downloadApk(appContext, downloadUrl) { p ->
                    withContext(Dispatchers.Main) { onProgress(p) }
                }
                if (signaturesMatch(appContext, apk) == false) {
                    withContext(Dispatchers.Main) { onConflict(apk) }
                    return@launch
                }
                if (needsInstallPermission(appContext)) {
                    withContext(Dispatchers.Main) {
                        if (onNeedsPermission != null) onNeedsPermission(apk)
                        else {
                            openInstallPermissionSettings(context)
                            onError("Allow \"Install unknown apps\" for iOS Keyboard, then tap Update again.")
                        }
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) { onInstalling() }
                installWithSession(appContext, apk, background = false)
            } catch (e: Exception) {
                Log.e(TAG, "Update failed", e)
                withContext(Dispatchers.Main) { onError(e.message ?: "Failed to download update") }
            }
        }
    }

    /** Installs an already downloaded update (after the install permission was granted). */
    fun installDownloaded(context: Context, apk: File, onError: (String) -> Unit) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try { installWithSession(appContext, apk, background = false) }
            catch (e: Exception) { withContext(Dispatchers.Main) { onError(e.message ?: "Install failed") } }
        }
    }

    fun needsInstallPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Log.e(TAG, "Cannot open install-permission settings", e)
        }
    }

    /**
     * Installs [apk] through a PackageInstaller session. The outcome is delivered to
     * [UpdateInstallReceiver] (user confirmation, success, or conflict handling).
     */
    @Throws(IOException::class)
    fun installWithSession(context: Context, apk: File, background: Boolean) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Silent self-update when Android allows it (we're the installer of record).
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
            }
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apk.length()).use { out ->
                        input.copyTo(out, 64 * 1024)
                        session.fsync(out)
                    }
                }
                val statusIntent = Intent(context, UpdateInstallReceiver::class.java).apply {
                    action = UpdateInstallReceiver.ACTION_INSTALL_STATUS
                    putExtra(UpdateInstallReceiver.EXTRA_APK_PATH, apk.absolutePath)
                    putExtra(UpdateInstallReceiver.EXTRA_BACKGROUND, background)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(context, sessionId, statusIntent, flags)
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            try { installer.abandonSession(sessionId) } catch (_: Exception) {}
            throw (e as? IOException) ?: IOException(e.message, e)
        }
    }

    /**
     * true = same signer, false = different signer (install would conflict),
     * null = couldn't tell (let the installer decide).
     */
    fun signaturesMatch(context: Context, apk: File): Boolean? {
        return try {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val archive = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return null
            if (archive.packageName != context.packageName) return null
            archive.applicationInfo?.apply {
                sourceDir = apk.absolutePath
                publicSourceDir = apk.absolutePath
            }
            val installed = pm.getPackageInfo(context.packageName, flags)
            val a = signerDigests(archive)
            val b = signerDigests(installed)
            if (a.isEmpty() || b.isEmpty()) null else a.intersect(b).isNotEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Signature check failed", e)
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = info.signingInfo ?: return emptySet()
            if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        } else {
            info.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { s -> md.digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    /**
     * The installed copy is signed with a different key, so Android can't update it in place.
     * Save the new APK to Downloads, then ask Android to uninstall the old copy. After that
     * the user opens the saved APK (or the download link) to install the new version.
     * (An app can't silently uninstall itself and then reinstall — Android requires a tap.)
     * Returns where the APK was saved, or null if it couldn't be saved.
     */
    fun startConflictResolution(context: Context, apk: File): String? {
        // Keep everything the user set up: it is restored from Settings after reinstalling.
        FullBackup.saveToDownloads(context)
        val saved = saveToDownloads(context, apk)
        try {
            @Suppress("DEPRECATION")
            context.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Log.e(TAG, "Cannot launch uninstaller", e)
            try {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {}
        }
        return saved
    }

    /** Copies [apk] into the public Downloads folder. Returns a display path or null. */
    fun saveToDownloads(context: Context, apk: File): String? {
        val version = context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)?.versionName ?: "update"
        val name = "iOSKeyboard-$version.apk"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
                resolver.openOutputStream(uri)?.use { out -> apk.inputStream().use { it.copyTo(out) } }
                "Downloads/$name"
            } else {
                // Pre-Android 10 would need storage permission; app-private files are wiped on
                // uninstall, so the user re-downloads from the releases page instead.
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save APK to Downloads", e)
            null
        }
    }

    fun openInBrowser(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open browser", e)
        }
    }

    fun compareVersions(v1: String, v2: String): Int {
        val parts1 = v1.split(".").mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
        val parts2 = v2.split(".").mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
        val length = maxOf(parts1.size, parts2.size)
        for (i in 0 until length) {
            val num1 = parts1.getOrElse(i) { 0 }
            val num2 = parts2.getOrElse(i) { 0 }
            if (num1 != num2) return num1.compareTo(num2)
        }
        return 0
    }
}
