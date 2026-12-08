package com.tvsettings.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns

// Installs through PackageInstaller under REQUEST_INSTALL_PACKAGES. Shizuku can grant that app-op once.
object ApkInstaller {
    // Null when the install was handed to the system, else why it wasn't
    fun prepareAndInstall(context: Context, uri: Uri): String? {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls() && ShizukuManager.isReady) {
            Shell.appOpsSet(context.packageName, "REQUEST_INSTALL_PACKAGES", "allow")
        }
        // without the install permission there is no screen to send the user to on this device: say so
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            return if (ShizukuManager.isReady) "Android didn't allow installs from this app" else "Needs Shizuku once, to allow installs from this app"
        }
        val input = context.contentResolver.openInputStream(uri) ?: return "Couldn't open the file"
        input.use { apkInput ->
            val pi = context.packageManager.packageInstaller
            val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
            pi.openSession(id).use { session ->
                session.openWrite("base.apk", 0, -1).use { out ->
                    apkInput.copyTo(out)
                    session.fsync(out)
                }
                val result = Intent(context, InstallResultReceiver::class.java)
                val pending = PendingIntent.getBroadcast(
                    context, id, result, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pending.intentSender)
            }
        }
        return null
    }

    fun displayName(context: Context, uri: Uri): String = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: uri.lastPathSegment ?: context.getString(R.string.choose_apk_title)
    } catch (_: Exception) {
        uri.lastPathSegment ?: context.getString(R.string.choose_apk_title)
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> context.toast("Installed")
            else -> context.toast("Install failed: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        }
    }
}

private fun installed(r: ShellResult) = r.ok && r.output.contains("Success", ignoreCase = true)

// pm's own words for what went wrong: its last line
private fun reason(r: ShellResult) = r.lines.lastOrNull()?.take(160) ?: "exit ${r.exitCode}"

private fun installFile(path: String): String? {
    var result = Shell.installApk(path)
    // Not an install failure but an access one (the shell can't read the file where it is): install from a copy it owns
    if (!installed(result) && !result.output.contains("INSTALL_", ignoreCase = true)) {
        val copy = "/data/local/tmp/tvsettings_install.apk"
        if (Shell.copy(path, copy).ok) {
            result = Shell.installApk(copy)
            Shell.removeFile(copy)
        }
    }
    return if (installed(result)) null else reason(result)
}

// A file from our browser is installed through the shell (Shizuku can read all of shared storage); the document picker's
// content Uri carries its own temporary read access and goes through a PackageInstaller session.
// Returns null when the install went through, else the reason.
fun ApkInstaller.installFromUri(context: Context, uri: Uri): String? = try {
    if (uri.scheme == "file" && ShizukuManager.isReady) installFile(uri.path.orEmpty())
    else prepareAndInstall(context, uri)
} catch (e: Throwable) {
    e.message ?: e.javaClass.simpleName
}
