package com.dataespresso.squarechess

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The Play Store app can also be installed from squarechess.org/get (the same Google-signed APK).
 * Google Play updates its own installs; an install from the website hears about a newer version
 * here. The check only happens while the player is signed in (the app talks to squarechess.org
 * then anyway) or when they ask for it in Help & About: otherwise the app sends nothing by itself.
 */
data class WebsiteRelease(val version: String, val versionCode: Int)

const val WEBSITE_DOWNLOADS = "${SignInConfig.server}/get/#apk"
private const val LATEST_URL = "${SignInConfig.server}/download/latest.json"

/** Installed by Google Play, which keeps it up to date (and then no website check is needed). */
fun installedFromPlay(context: Context): Boolean = runCatching {
    val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
    else @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(context.packageName)
    installer == "com.android.vending"
}.getOrDefault(false)

/** Whether this build looks for website updates at all: the Play Store app, not installed by Play. */
fun checksWebsiteUpdates(context: Context): Boolean = ONLINE && !installedFromPlay(context)

/** The version in squarechess.org/download/latest.json, from its "version" and "versionCode". */
fun parseWebsiteRelease(json: String): WebsiteRelease? = runCatching {
    val o = JSONObject(json)
    WebsiteRelease(o.getString("version"), o.getInt("versionCode"))
}.getOrNull()

/** The newest version on the website, or null when it cannot be reached. */
suspend fun latestWebsiteRelease(): WebsiteRelease? = withContext(Dispatchers.IO) {
    runCatching {
        val c = URL(LATEST_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        c.setRequestProperty("Accept", "application/json")
        try { if (c.responseCode == 200) parseWebsiteRelease(c.inputStream.bufferedReader().readText()) else null }
        finally { c.disconnect() }
    }.getOrNull()
}

fun openWebsiteDownloads(context: Context) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(WEBSITE_DOWNLOADS))) }
}

/** On Home: a newer version is on the website, with a button to the downloads page. */
@Composable fun UpdateNotice(release: WebsiteRelease) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().card(palette).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.update_available, release.version), modifier = Modifier.weight(1f), color = palette.text)
        TextButton(onClick = { openWebsiteDownloads(context) }) { Text(stringResource(R.string.update_download)) }
    }
}
