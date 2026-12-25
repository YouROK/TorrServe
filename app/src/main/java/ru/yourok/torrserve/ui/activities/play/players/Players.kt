package ru.yourok.torrserve.ui.activities.play.players

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import androidx.core.net.toUri
import ru.yourok.torrserve.R
import ru.yourok.torrserve.app.App
import ru.yourok.torrserve.app.Consts.PLAYERS_BLACKLIST
import ru.yourok.torrserve.server.api.Viewed
import ru.yourok.torrserve.server.models.torrent.Torrent
import ru.yourok.torrserve.settings.Settings
import ru.yourok.torrserve.utils.Mime
import ru.yourok.torrserve.utils.TorrentHelper
import java.util.Locale

object Players {

    fun getRequestedPlayerIntent(torrent: Torrent, index: Int, player: String): Intent? {
        if (player.isEmpty() || player == App.context.packageName) return null
        val intent = streamIntent(torrent, index)?.setPackage(player) ?: return null
        return intent.takeIf { it.resolveActivity(App.context.packageManager) != null }
    }

    private fun streamIntent(torrent: Torrent, index: Int): Intent? {
        val file = TorrentHelper.findFile(torrent, index) ?: return null
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(TorrentHelper.getTorrentPlayLink(torrent, index).toUri(), Mime.getMimeType(file.path))
            .putExtra("title", torrent.title)
            .putExtra("poster", torrent.poster)
    }

    /**
     * [callback]: playback result callback provided by the app that called TorrServe, if any.
     * [viewed]: viewed files of [torrent] with stored playback positions, for players that can resume.
     */
    fun getIntent(
        torrent: Torrent,
        index: Int,
        selectedPlayer: String?,
        callback: PendingIntent? = null,
        viewed: List<Viewed> = emptyList()
    ): Intent? {
        val intent = streamIntent(torrent, index) ?: throw Exception("file in torrent not found")
        var player = Settings.getPlayer()
        if (!selectedPlayer.isNullOrEmpty()) {
            player = selectedPlayer
        }
        // default os player
        if (player == "0" && intent.resolveActivity(App.context.packageManager) != null)
            return intent
        // ViMu player
        if (player == "net.gtvbox.videoplayer" || player == "net.gtvbox.vimuhd") {
            val vimuIntent = Vimu.getIntent(player, torrent, index)
            if (vimuIntent.resolveActivity(App.context.packageManager) != null)
                return vimuIntent
        }
        // DDD player
        if (player == "top.rootu.dddplayer") {
            val dddIntent = DDD.getIntent(player, torrent, index)
            if (dddIntent.resolveActivity(App.context.packageManager) != null)
                return dddIntent
        }
        // Just+ player
        if (JustPlus.isJustPlus(player)) {
            val jpIntent = JustPlus.getIntent(player, torrent, index, callback, viewed)
            if (jpIntent.resolveActivity(App.context.packageManager) != null)
                return jpIntent
        }
        // MX player
        if (player.contains("com.mxtech.videoplayer", true)) {
            val mxIntent = MX.getIntent(player, torrent, index)
            if (mxIntent.resolveActivity(App.context.packageManager) != null)
                return mxIntent
        }
        // UPlayer
        if (player.contains("com.uapplication.uplayer", true)) {
            val uIntent = UPlayer.getIntent(player, torrent, index)
            if (uIntent.resolveActivity(App.context.packageManager) != null)
                return uIntent
        }
        // Kodi player
        if (player.contains("org.xbmc.kodi", true) ||
            player.contains("net.kodinerds.maven.kodi", true) ||
            player.contains("org.xbmc.fandangos", true)) {
            val kodiIntent = Kodi.getIntent(player, torrent, index)
            if (kodiIntent.resolveActivity(App.context.packageManager) != null)
                return kodiIntent
        }
        // Magnet Series player
        if (player == MagnetSeries.PACKAGE) {
            val msIntent = MagnetSeries.getIntent(player, torrent, index, callback, viewed)
            if (msIntent.resolveActivity(App.context.packageManager) != null)
                return msIntent
        }
        // user defined player
        if (player.isNotEmpty()) {
            intent.`package` = player
            if (intent.resolveActivity(App.context.packageManager) != null)
                return intent
            intent.`package` = null
        }
        // always ask / wrong package set
        return Intent.createChooser(intent, "")
    }

    fun getList(): List<Pair<String, String>> {
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType("http://localhost/file.mp4".toUri(), "video/*")
        var apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            App.context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        } else {
            App.context.packageManager.queryIntentActivities(intent, 0)
        } // PackageManager.MATCH_DEFAULT_ONLY
        val list = mutableListOf<Pair<String, String>>()
        list.add("" to App.context.getString(R.string.choose_player))
        list.add("0" to App.context.getString(R.string.default_player))
        for (a in apps) {
            val name = a.loadLabel(App.context.packageManager).toString() // ?: a.activityInfo.packageName
            if (!PLAYERS_BLACKLIST.contains(a.activityInfo.packageName.lowercase(Locale.getDefault()))) {
                list.add(a.activityInfo.packageName to name)
            }
        }

        intent.setDataAndType("http://localhost/file.mp3".toUri(), "audio/*")
        apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            App.context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        } else {
            App.context.packageManager.queryIntentActivities(intent, 0)
        } // PackageManager.MATCH_DEFAULT_ONLY
        for (a in apps) {
            val name = a.loadLabel(App.context.packageManager).toString() // ?: a.activityInfo.packageName
            if (!PLAYERS_BLACKLIST.contains(a.activityInfo.packageName.lowercase(Locale.getDefault()))) {
                list.add(a.activityInfo.packageName to name)
            }
        }

        return list.distinctBy { it.first }
    }

    fun getResolveInfoList(): List<ResolveInfo> {
        val pm = App.context.packageManager
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType("http://localhost/file.mp4".toUri(), "video/*")
        val videoApps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        else
            pm.queryIntentActivities(intent, 0)

        intent.setDataAndType("http://localhost/file.mp3".toUri(), "audio/*")
        val audioApps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        else
            pm.queryIntentActivities(intent, 0)

        return (videoApps + audioApps)
            .filter { !PLAYERS_BLACKLIST.contains(it.activityInfo.packageName.lowercase(Locale.getDefault())) }
            .distinctBy { it.activityInfo.packageName }
    }

}
