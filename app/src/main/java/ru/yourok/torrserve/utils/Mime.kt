package ru.yourok.torrserve.utils

import java.io.File
import java.util.Locale

/**
 * Created by yourok on 03.03.18.
 */
object Mime {

    fun getMimeType(filepath: String): String {
        val ext = File(filepath).extension.lowercase(Locale.getDefault())
        if (extVideo.contains(ext))
            return "video/*"
        if (extAudio.contains(ext))
            return "audio/*"
        return "*/*"
    }

    fun subtitleMimeType(extension: String): String {
        return when (extension) {
            "ssa", "ass" -> "text/x-ssa"
            "vtt" -> "text/x-vtt"
            "ttml", "xml", "dfxp" -> "application/ttml+xml"
            else -> "application/x-subrip"
        }
    }

    /** Sample MIME type of an audio track file, as media3's `MimeTypes` names it; null lets the player sniff. */
    fun audioMimeType(extension: String): String? {
        return when (extension) {
            "ac3" -> "audio/ac3"
            "eac3", "ec3" -> "audio/eac3"
            "aac", "m4a" -> "audio/mp4a-latm"
            "flac" -> "audio/flac"
            "mp3" -> "audio/mpeg"
            "opus" -> "audio/opus"
            "wav" -> "audio/wav"
            else -> null
        }
    }

    val extVideo = listOf(
        "3g2",
        "3gp",
        "aaf",
        "asf",
        "avchd",
        "avi",
        "drc",
        "flv",
        "iso",
        "m2ts",
        "m2v",
        "m4p",
        "m4v",
        "mkv",
        "mng",
        "mov",
        "mp2",
        "mp4",
        "mpe",
        "mpeg",
        "mpg",
        "mpv",
        "mts",
        "mxf",
        "nsv",
        "ogg",
        "ogv",
        "qt",
        "rm",
        "rmvb",
        "roq",
        "svi",
        "ts",
        "vob",
        "webm",
        "wmv",
        "yuv"
    )

    val extAudio = listOf(
        "aac",
        "ac3",
        "aiff",
        "ape",
        "au",
        "dff",
        "dsf",
        "eac3",
        "ec3",
        "flac",
        "gsm",
        "it",
        "m3u",
        "m4a",
        "mid",
        "mka",
        "mod",
        "mp3",
        "mpa",
        "oga",
        "ogg",
        "opus",
        "pls",
        "ra",
        "s3m",
        "sid",
        "wav",
        "weba",
        "wma",
        "wv",
        "wvc",
        "xm",
    )

    val extSub = listOf(
        "srt",
        "ssa",
        "ass",
        "vtt",
        "ttml",
        "xml",
        "dfxp"
    )
}