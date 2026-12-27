package com.anticonfusion.cinemahome;

import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/** Some TVs recognize HEIC but cannot decode the primary image via ImageDecoder. */
final class HeicPhoto {
    private HeicPhoto() {}

    static Bitmap decode(File file, int limit, BooleanSupplier cancelled) {
        if (Build.VERSION.SDK_INT < 29 || cancelled.getAsBoolean()) return null;
        MediaExtractor source = new MediaExtractor();
        try {
            source.setDataSource(file.getPath());
            int track = primary(source);
            if (track < 0) return null;
            MediaFormat image = source.getTrackFormat(track);
            int w = image.getInteger(MediaFormat.KEY_WIDTH), h = image.getInteger(MediaFormat.KEY_HEIGHT);
            HeicGrid grid = new HeicGrid(w, h, image.getInteger(MediaFormat.KEY_TILE_WIDTH,w),
                    image.getInteger(MediaFormat.KEY_TILE_HEIGHT,h),
                    image.getInteger(MediaFormat.KEY_GRID_COLUMNS,1), image.getInteger(MediaFormat.KEY_GRID_ROWS,1),
                    image.getInteger(MediaFormat.KEY_ROTATION,0), limit,
                    image.getInteger(MediaFormat.KEY_COLOR_RANGE,0) == MediaFormat.COLOR_RANGE_FULL,
                    image.getInteger(MediaFormat.KEY_COLOR_STANDARD,0) == MediaFormat.COLOR_STANDARD_BT709);
            ByteBuffer config = image.getByteBuffer("csd-0");
            if (config == null || cancelled.getAsBoolean()) return null;
            source.selectTrack(track);
            // Still image tracks can initially report end-of-stream until explicitly positioned.
            source.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            MediaFormat video = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC,
                    grid.tileWidth, grid.tileHeight);
            video.setByteBuffer("csd-0", config);
            video.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            String name = decoderName(video);
            if (name == null) return null;
            MediaCodec decoder = MediaCodec.createByCodecName(name);
            try {
                decoder.configure(video, null, null, 0);
                decoder.start();
                if (!read(source, decoder, grid, cancelled)) return null;
            } finally {
                decoder.release();
            }
            if (cancelled.getAsBoolean()) return null;
            return Bitmap.createBitmap(grid.pixels, grid.width, grid.height, Bitmap.Config.ARGB_8888);
        } catch (IOException | RuntimeException unavailable) {
            // An unsupported image, removed drive or unavailable codec leaves other photos usable.
            return null;
        } finally {
            source.release();
        }
    }

    // Leave hardware playback resources free when the system has a software HEVC decoder.
    private static String decoderName(MediaFormat video) {
        MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        if (Build.VERSION.SDK_INT >= 29) {
            for (MediaCodecInfo info : list.getCodecInfos()) {
                if (info.isEncoder() || !info.isSoftwareOnly() || info.isAlias()) continue;
                for (String type : info.getSupportedTypes())
                    if (MediaFormat.MIMETYPE_VIDEO_HEVC.equals(type)) return info.getName();
            }
        }
        return list.findDecoderForFormat(video);
    }

    private static int primary(MediaExtractor source) {
        int first = -1;
        for (int i = 0; i < source.getTrackCount(); i++) {
            MediaFormat f = source.getTrackFormat(i);
            if (!MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC.equals(f.getString(MediaFormat.KEY_MIME))) continue;
            if (f.containsKey(MediaFormat.KEY_IS_DEFAULT) && f.getInteger(MediaFormat.KEY_IS_DEFAULT) != 0) return i;
            if (first < 0) first = i;
        }
        return first;
    }

    private static boolean read(MediaExtractor source, MediaCodec decoder, HeicGrid grid, BooleanSupplier cancelled) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int sent = 0, received = 0;
        long deadline = SystemClock.elapsedRealtime() + 15000;
        while (received < grid.count) {
            if (cancelled.getAsBoolean() || SystemClock.elapsedRealtime() >= deadline) return false;
            int input = sent < grid.count ? decoder.dequeueInputBuffer(1000) : -1;
            if (input >= 0) {
                ByteBuffer bytes = decoder.getInputBuffer(input);
                if (bytes == null || (source.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_ENCRYPTED) != 0) return false;
                int size = source.readSampleData(bytes,0);
                if (size <= 0 || size > bytes.capacity()) return false;
                boolean last = sent + 1 == grid.count;
                decoder.queueInputBuffer(input,0,size,sent * 33333L,last ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                sent++;
                if (!last && !source.advance()) return false;
            }
            int output = decoder.dequeueOutputBuffer(info, input < 0 ? 10000 : 0);
            if (output < 0) continue;
            try (Image tile = decoder.getOutputImage(output)) {
                if (tile == null || tile.getFormat() != ImageFormat.YUV_420_888) return false;
                Image.Plane[] p = tile.getPlanes();
                Rect crop = tile.getCropRect();
                grid.put(received++, crop.left, crop.top, crop.width(), crop.height(),
                        plane(p[0]), plane(p[1]), plane(p[2]));
            } finally {
                decoder.releaseOutputBuffer(output,false);
            }
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
        }
        return received == grid.count;
    }

    private static HeicGrid.Plane plane(Image.Plane p) {
        return new HeicGrid.Plane(p.getBuffer(), p.getRowStride(), p.getPixelStride());
    }
}
