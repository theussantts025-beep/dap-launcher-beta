package br.daplauncher;

import android.net.Uri;
import java.util.Locale;

final class Track {
    final long id, albumId, duration;
    final String title, artist, album, format;
    final Uri uri;

    Track(long id, long albumId, long duration, String title, String artist, String album, Uri uri) {
        this(id, albumId, duration, title, artist, album, uri, "");
    }

    Track(long id, long albumId, long duration, String title, String artist, String album, Uri uri, String format) {
        this.id = id;
        this.albumId = albumId;
        this.duration = duration;
        this.title = clean(title, "Faixa sem título");
        this.artist = clean(artist, "Artista desconhecido");
        this.album = clean(album, "Álbum desconhecido");
        this.uri = uri;
        this.format = format;
    }

    static String audioFormat(String mime, String name) {
        if (name != null) {
            int dot = name.lastIndexOf('.');
            if (dot >= 0) {
                String extension = name.substring(dot + 1).toUpperCase(Locale.ROOT);
                if (extension.equals("MP3") || extension.equals("FLAC") || extension.equals("WAV")
                        || extension.equals("AAC") || extension.equals("M4A") || extension.equals("OGG")
                        || extension.equals("OPUS")) return extension;
            }
        }
        if ("audio/mpeg".equals(mime) || "audio/mp3".equals(mime) || "audio/x-mp3".equals(mime)) return "MP3";
        return "";
    }

    private static String clean(String value, String fallback) {
        return value == null || value.trim().isEmpty() || "<unknown>".equals(value) ? fallback : value;
    }
}
