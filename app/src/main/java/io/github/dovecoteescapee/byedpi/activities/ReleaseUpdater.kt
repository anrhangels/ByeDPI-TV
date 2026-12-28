package io.github.dovecoteescapee.byedpi.activities

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.lifecycleScope
import io.github.dovecoteescapee.byedpi.BuildConfig
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

class ReleaseUpdater(private val screen: MainActivity, private val button: Button) {
    private val repo = "anrhangels/ByeDPI-TV"
    private val apk = "ByeDPI-TV.apk"
    private data class Release(val tag: String, val code: Int, val digest: String)

    private fun <T> read(url: String, block: (InputStream) -> T): T {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.setRequestProperty("User-Agent", "ByeDPI-TV")
            check(connection.responseCode == 200)
            return connection.inputStream.use(block)
        } finally {
            connection.disconnect()
        }
    }

    private fun latest(): Release? {
        val json = read("https://api.github.com/repos/$repo/releases/latest") {
            JSONObject(it.bufferedReader().readText())
        }
        val tag = json.getString("tag_name")
        val code = newerVersion(tag, BuildConfig.VERSION_CODE) ?: return null
        val assets = json.getJSONArray("assets")
        val asset = (0 until assets.length()).map { assets.getJSONObject(it) }
            .single { it.getString("name") == apk }
        val digest = asset.getString("digest")
        require(digest.matches(Regex("sha256:[a-f0-9]{64}")))
        return Release(tag, code, digest.substringAfter(':'))
    }

    @Suppress("DEPRECATION")
    private fun download(release: Release): File {
        val dir = File(screen.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }
            ?.forEach { it.delete() }
        val file = File.createTempFile("update", ".apk", dir)
        try {
            val hash = MessageDigest.getInstance("SHA-256")
            read("https://github.com/$repo/releases/download/${release.tag}/$apk") { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    var size = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        require(size <= 100 * 1024 * 1024)
                        hash.update(buffer, 0, count)
                        out.write(buffer, 0, count)
                    }
                }
            }
            require(hash.digest().joinToString("") { "%02x".format(it) } == release.digest)
            val pm = screen.packageManager
            val flags = PackageManager.GET_SIGNATURES
            val installed = pm.getPackageInfo(screen.packageName, flags)
            val update = requireNotNull(pm.getPackageArchiveInfo(file.path, flags))
            require(update.packageName == screen.packageName)
            require(PackageInfoCompat.getLongVersionCode(update) == release.code.toLong())
            require(!installed.signatures.isNullOrEmpty() &&
                installed.signatures.contentEquals(update.signatures))
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    fun checkRelease() = run(null)

    private fun run(confirmed: Release?) {
        val releaseCheckOnly = confirmed == null
        if (!button.isEnabled) return
        button.isEnabled = false
        button.text = if (releaseCheckOnly) "Проверка…" else "Загрузка…"
        screen.lifecycleScope.launch {
            try {
                val release = confirmed ?: withContext(Dispatchers.IO) { latest() }
                when {
                    release == null -> notice("Установлена последняя версия.")
                    releaseCheckOnly -> AlertDialog.Builder(screen)
                        .setTitle("Доступна сборка ${release.code}")
                        .setMessage("Скачать обновление ByeDPI TV из GitHub Releases?")
                        .setPositiveButton("Скачать") { _, _ -> run(release) }
                        .setNegativeButton("Отмена", null).show()
                    Build.VERSION.SDK_INT >= 26 && !screen.packageManager.canRequestPackageInstalls() ->
                        AlertDialog.Builder(screen)
                            .setMessage("Разрешите установку из этого источника и снова выберите «Обновления».")
                            .setPositiveButton("Настройки") { _, _ ->
                                runCatching {
                                    screen.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${screen.packageName}")))
                                }.onFailure { notice("Откройте настройки безопасности телевизора.") }
                            }.setNegativeButton("Отмена", null).show()
                    else -> {
                        val file = withContext(Dispatchers.IO) { download(release) }
                        val uri = FileProvider.getUriForFile(screen, "${screen.packageName}.updates", file)
                        screen.startActivity(Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("ReleaseUpdater", "Update failed", e)
                notice(if (releaseCheckOnly) "Не удалось получить релиз. Проверьте подключение к GitHub."
                    else "Не удалось загрузить, проверить или открыть APK. Установка отменена.")
            } finally {
                button.text = "Обновления"
                button.isEnabled = true
                button.requestFocus()
            }
        }
    }

    private fun notice(message: String) {
        AlertDialog.Builder(screen).setMessage(message).setPositiveButton("OK", null).show()
    }
}
