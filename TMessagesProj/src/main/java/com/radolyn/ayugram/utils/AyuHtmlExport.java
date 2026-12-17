package com.radolyn.ayugram.utils;

import java.util.List;

/**
 * Writes a kept chat as one self-contained HTML page: day headers and bubbles on each side,
 * as the archive shows it, readable in any browser. Media files sit next to the page in a
 * {@code media} folder and are referenced by relative path. Pure, tested on the JVM.
 */
public final class AyuHtmlExport {

    /** A line of the page: a day header, or a bubble. */
    public static final class Entry {
        public final boolean day;
        /** Day header text, or the bubble's text. */
        public final String text;
        public final boolean out;
        /** Shown above the bubble when not null. */
        public final String author;
        /** Forward line, or null. */
        public final String forward;
        /** File name inside the media folder, or null. */
        public final String mediaFile;
        /** True when the media file is a photo, drawn inline. */
        public final boolean mediaIsImage;
        /** What the media is, for a link or when the file was not kept. */
        public final String mediaLabel;
        public final String footer;
        /** An earlier version: drawn faded. */
        public final boolean faded;

        private Entry(boolean day, String text, boolean out, String author, String forward,
                      String mediaFile, boolean mediaIsImage, String mediaLabel, String footer, boolean faded) {
            this.day = day;
            this.text = text;
            this.out = out;
            this.author = author;
            this.forward = forward;
            this.mediaFile = mediaFile;
            this.mediaIsImage = mediaIsImage;
            this.mediaLabel = mediaLabel;
            this.footer = footer;
            this.faded = faded;
        }

        public static Entry day(String text) {
            return new Entry(true, text, false, null, null, null, false, null, null, false);
        }

        public static Entry bubble(boolean out, String author, String forward, String text,
                                   String mediaFile, boolean mediaIsImage, String mediaLabel,
                                   String footer, boolean faded) {
            return new Entry(false, text, out, author, forward, mediaFile, mediaIsImage, mediaLabel, footer, faded);
        }
    }

    private AyuHtmlExport() {
    }

    public static String build(String title, String subtitle, List<Entry> entries) {
        final StringBuilder html = new StringBuilder(4096 + entries.size() * 256);
        html.append("<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
                .append("<title>").append(escape(title)).append("</title>")
                .append("<style>")
                .append("body{margin:0;background:#0e1621;color:#e9eef3;font:15px/1.4 system-ui,sans-serif}")
                .append("header{position:sticky;top:0;background:#17212b;padding:12px 16px}")
                .append("header h1{margin:0;font-size:17px}header p{margin:2px 0 0;color:#8a99a8;font-size:13px}")
                .append("main{max-width:720px;margin:0 auto;padding:8px 10px 24px}")
                .append(".day{text-align:center;margin:12px 0 6px}")
                .append(".day span{background:#1e2c3a;color:#c5d1dc;border-radius:12px;padding:3px 10px;font-size:13px}")
                .append(".row{display:flex;margin:3px 0}.row.out{justify-content:flex-end}")
                .append(".b{max-width:80%;border-radius:16px;padding:7px 11px 6px;background:#182533;word-wrap:break-word;white-space:pre-wrap}")
                .append(".out .b{background:#2b5278}.faded{opacity:.75}")
                .append(".a{font-weight:600;font-size:14px;color:#6ab2f2;margin-bottom:2px}")
                .append(".f{font-size:13px;color:#7fb6e8;margin-bottom:2px}")
                .append(".m img{max-width:100%;border-radius:10px;display:block;margin:2px 0 4px}")
                .append(".m a{color:#7fb6e8}")
                .append(".t{font-size:12px;color:#8a99a8;text-align:right;margin-top:3px}")
                .append("</style></head><body>\n<header><h1>").append(escape(title)).append("</h1>");
        if (subtitle != null && !subtitle.isEmpty()) {
            html.append("<p>").append(escape(subtitle)).append("</p>");
        }
        html.append("</header>\n<main>\n");
        for (Entry entry : entries) {
            if (entry.day) {
                html.append("<div class=\"day\"><span>").append(escape(entry.text)).append("</span></div>\n");
                continue;
            }
            html.append("<div class=\"row").append(entry.out ? " out" : "").append("\"><div class=\"b")
                    .append(entry.faded ? " faded" : "").append("\">");
            if (entry.author != null) {
                html.append("<div class=\"a\">").append(escape(entry.author)).append("</div>");
            }
            if (entry.forward != null) {
                html.append("<div class=\"f\">").append(escape(entry.forward)).append("</div>");
            }
            if (entry.mediaFile != null) {
                final String href = "media/" + escapeAttribute(entry.mediaFile);
                html.append("<div class=\"m\">");
                if (entry.mediaIsImage) {
                    html.append("<a href=\"").append(href).append("\"><img src=\"").append(href)
                            .append("\" alt=\"\"></a>");
                } else {
                    html.append("<a href=\"").append(href).append("\">▶ ")
                            .append(escape(entry.mediaLabel != null ? entry.mediaLabel : entry.mediaFile))
                            .append("</a>");
                }
                html.append("</div>");
            } else if (entry.mediaLabel != null) {
                html.append("<div class=\"m\">").append(escape(entry.mediaLabel)).append("</div>");
            }
            if (entry.text != null && !entry.text.isEmpty()) {
                html.append("<div>").append(escape(entry.text)).append("</div>");
            }
            if (entry.footer != null) {
                html.append("<div class=\"t\">").append(escape(entry.footer)).append("</div>");
            }
            html.append("</div></div>\n");
        }
        html.append("</main></body></html>\n");
        return html.toString();
    }

    /** Text content: the characters HTML would read as markup. */
    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        final StringBuilder out = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            switch (c) {
                case '&': out.append("&amp;"); break;
                case '<': out.append("&lt;"); break;
                case '>': out.append("&gt;"); break;
                case '"': out.append("&quot;"); break;
                case '\'': out.append("&#39;"); break;
                default: out.append(c);
            }
        }
        return out.toString();
    }

    /** An attribute value that is also a relative URL: spaces and markup made safe. */
    static String escapeAttribute(String value) {
        return escape(value).replace(" ", "%20");
    }

    /** A file name safe on every file system and inside a zip. */
    public static String safeFileName(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "chat";
        }
        final String cleaned = value.trim().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_");
        return cleaned.length() > 60 ? cleaned.substring(0, 60) : cleaned;
    }
}
