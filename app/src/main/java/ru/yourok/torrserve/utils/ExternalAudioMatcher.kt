package ru.yourok.torrserve.utils

import ru.yourok.torrserve.server.models.torrent.FileStat
import java.io.File

/** An audio track in a file of its own, played next to the video. */
data class AudioMediaItem(
    val uri: String,
    val mimeType: String?,
    val language: String?,
    val label: String?
)

/** Finds the audio tracks a release ships as files of their own: `Sound/Studio/Video.ac3`. */
object ExternalAudioMatcher {

    /**
     * Splits [files] into the audio files that belong to the video at [videoPath] (resolved to
     * [AudioMediaItem]s, in a stable order) and the files that remain for the next video.
     */
    fun findAudio(
        videoPath: String,
        files: List<FileStat>,
        playLinkResolver: (Int) -> String
    ): Pair<List<AudioMediaItem>, List<FileStat>> {
        val base = fileName(videoPath).substringBeforeLast('.')
        val (matching, remaining) = files.partition {
            SubtitlesMatcher.isSubtitleMatch(base, fileName(it.path).substringBeforeLast('.'))
        }
        val videoFolder = parentName(videoPath)
        return matching.sortedBy { it.path }
            .map { toAudioItem(it, base, videoFolder, playLinkResolver(it.id)) } to remaining
    }

    private fun toAudioItem(
        file: FileStat,
        videoBase: String,
        videoFolder: String?,
        uri: String
    ): AudioMediaItem {
        val name = fileName(file.path)
        // Only what follows the video's name tags the track: "Video.rus.Kubik.ac3".
        val tags = name.substringBeforeLast('.').substring(videoBase.length).drop(1)
        val (language, tagLabel) = if (tags.isBlank()) null to SubtitlesMatcher.UNKNOWN_LABEL
        else SubtitlesMatcher.extractSubtitleTags(tags)
        // Studios usually name the folder the track sits in: "RUS Sound/LostFilm/".
        val label = tagLabel.takeUnless { it == SubtitlesMatcher.UNKNOWN_LABEL }
            ?: parentName(file.path)?.takeUnless { it == videoFolder }
        return AudioMediaItem(
            uri = uri,
            mimeType = Mime.audioMimeType(name.substringAfterLast('.', "").lowercase()),
            language = language?.lowercase(),
            label = label
        )
    }

    private fun fileName(path: String) = path.substringAfterLast(File.separatorChar)

    private fun parentName(path: String) =
        path.substringBeforeLast(File.separatorChar, "").substringAfterLast(File.separatorChar)
            .takeIf { it.isNotBlank() }
}
