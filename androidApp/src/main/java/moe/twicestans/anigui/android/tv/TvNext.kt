package moe.twicestans.anigui.android.tv

/** Do not silently choose a different language or omit the selected subtitle. */
internal fun tvNextOptions(options: TvOptions, media: TvMedia): TvOptions? {
    fun match(old: TvTrack?, tracks: List<TvTrack>): TvTrack? {
        if (old == null) return null
        val candidate = tracks.singleOrNull { it.ordinal == old.ordinal } ?: return null
        return candidate.takeIf { it.codec == old.codec && it.label.substringAfter(" · ") == old.label.substringAfter(" · ") }
    }
    val audio = match(options.audioTrack, media.audio)
    val subtitle = match(options.subtitle, media.subtitles)
    if ((options.audioTrack != null && audio == null) || (options.subtitle != null && subtitle == null)) return null
    if (options.sidecar != null) return null // A separate subtitle can belong to just one episode.
    if (options.profile == TvProfile.CopyVideo && !tvCanCopyVideo(media)) return null
    if (options.keepSourceBitrate && media.videoBitrateBps == null) return null
    if (options.keepAudioBitrate && audio?.bitrateBps == null &&
        !(options.audioFormat == TvAudioFormat.Source && options.audioChannels == 0)) return null
    val mapped = options.copy(audioTrack = audio, subtitle = subtitle)
    if (mapped.profile != TvProfile.Original && mapped.keepRecording && tvAudioProblem(mapped) != null) return null
    return mapped
}
