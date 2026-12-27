package com.anticonfusion.cinemahome;

import android.net.Uri;

final class MovieEntry {
    enum Kind { VIDEO, PHOTO, ALBUM, MOVIE_FOLDER }
    final Kind kind;
    final String id;
    final String title;
    final Uri uri;
    final Uri sourceFile;
    final long durationMs;

    MovieEntry(String id, String title, Uri uri, Uri sourceFile, long durationMs) {
        this(id, title, uri, sourceFile, durationMs, Kind.VIDEO);
    }

    MovieEntry(String id, String title, Uri uri, Uri sourceFile, long durationMs, Kind kind) {
        this.kind = kind;
        this.id = id;
        this.title = title;
        this.uri = uri;
        this.sourceFile = sourceFile;
        this.durationMs = durationMs;
    }
}
