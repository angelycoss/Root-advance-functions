package com.claude.rootcam

import android.media.MediaExtractor
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Pone un clip ya grabado a cámara rápida, sin volver a codificar el vídeo:
 * copia las mismas imágenes pero con marcas de tiempo más juntas, dividiendo
 * cada una entre el factor elegido. El audio se descarta (al acelerarlo así
 * quedaría distorsionado).
 */
object VideoTools {

    fun speedUp(src: File, factor: Int): File? {
        if (factor <= 1) return null
        val out = File(src.parentFile, src.nameWithoutExtension + "_x${factor}.mp4")
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        try {
            extractor = MediaExtractor()
            extractor.setDataSource(src.absolutePath)

            var videoTrack = -1
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(android.media.MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) { videoTrack = i; break }
            }
            if (videoTrack < 0) return null

            extractor.selectTrack(videoTrack)
            val format = extractor.getTrackFormat(videoTrack)

            muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outTrack = muxer.addTrack(format)
            muxer.start()

            val buffer = ByteBuffer.allocate(2 * 1024 * 1024)
            val info = android.media.MediaCodec.BufferInfo()
            var lastOutPts = -1L

            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val origPts = extractor.sampleTime
                var newPts = origPts / factor
                if (newPts <= lastOutPts) newPts = lastOutPts + 1
                lastOutPts = newPts

                info.offset = 0
                info.size = size
                info.presentationTimeUs = newPts
                info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                    android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME else 0

                muxer.writeSampleData(outTrack, buffer, info)
                extractor.advance()
            }
            return out
        } catch (e: Exception) {
            out.delete()
            return null
        } finally {
            try { muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            try { extractor?.release() } catch (_: Exception) {}
        }
    }
}
