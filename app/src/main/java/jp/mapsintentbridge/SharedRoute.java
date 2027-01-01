package jp.mapsintentbridge;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;

final class SharedRoute {
    private SharedRoute() {}

    static String read(Intent intent) {
        if (Intent.ACTION_VIEW.equals(intent.getAction())) {
            return webUri(intent.getData());
        }
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return null;

        // MapsRoutes validates each candidate before making any network request.
        StringBuilder candidates = new StringBuilder();
        add(candidates, intent.getCharSequenceExtra(Intent.EXTRA_TEXT));
        add(candidates, webUri(intent.getData()));
        ClipData clip = intent.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                ClipData.Item item = clip.getItemAt(i);
                // Never coerce a content URI to text or launch a nested intent.
                add(candidates, webUri(item.getUri()));
                add(candidates, item.getText());
                addHtml(candidates, item.getHtmlText());
            }
        }
        addHtml(candidates, intent.getStringExtra(Intent.EXTRA_HTML_TEXT));
        return candidates.length() == 0 ? null : candidates.toString();
    }

    private static String webUri(Uri uri) {
        if (uri == null) return null;
        String scheme = uri.getScheme();
        return "https".equals(scheme) || "http".equals(scheme) ? uri.toString() : null;
    }

    private static void add(StringBuilder out, CharSequence value) {
        if (value != null && value.length() > 0) out.append(value).append('\n');
    }

    private static void addHtml(StringBuilder out, String html) {
        if (html != null) add(out, html.replace("&amp;", "&").replace('\'', '"'));
    }
}
