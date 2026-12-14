package io.github.wuttttta.migration;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

/** Reads the codes made by Export and keeps the imported list on this phone. */
final class Payload {
    static final String PREFIX = "MIG1.";
    private static final Pattern CODE =
            Pattern.compile("MIG1\\.([a-z0-9]+)\\.(\\d+)\\.(\\d+)\\.([A-Za-z0-9_-]+)");

    /** One scanned code. */
    static final class Part {
        final String id;
        final int part;
        final int total;
        final String raw;

        Part(String id, int part, int total, String raw) {
            this.id = id;
            this.part = part;
            this.total = total;
            this.raw = raw;
        }
    }

    private Payload() {}

    /** Every valid code in the text (one from a scan, or several from pasted text). */
    static List<Part> find(String text) {
        List<Part> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = CODE.matcher(text);
        while (m.find()) {
            try {
                int part = Integer.parseInt(m.group(2));
                int total = Integer.parseInt(m.group(3));
                if (part < 1 || part > total || total > 999) continue;
                decode(m.group(4)); // reject damaged codes now, not when listing
                out.add(new Part(m.group(1), part, total, m.group()));
            } catch (Exception ignored) {
                // not one of ours
            }
        }
        return out;
    }

    /** A downloaded list, as a one-code export with the paste code as its id. */
    static Part fromDownload(String pasteCode, byte[] deflated) throws Exception {
        String data = Base64.encodeToString(deflated, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        List<Part> parts = find(PREFIX + pasteCode.toLowerCase(java.util.Locale.ROOT) + ".1.1." + data);
        if (parts.isEmpty()) throw new IllegalStateException("unreadable list");
        return parts.get(0);
    }

    static List<Export.App> decode(String data) throws Exception {
        byte[] in = Base64.decode(data, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        Inflater inf = new Inflater(true);
        // Raw inflate wants one spare byte after the data.
        byte[] padded = java.util.Arrays.copyOf(in, in.length + 1);
        inf.setInput(padded);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!inf.finished()) {
            int n = inf.inflate(buf);
            if (n == 0) break;
            out.write(buf, 0, n);
            if (out.size() > 1 << 20) throw new IllegalStateException("too big");
        }
        boolean ok = inf.finished();
        inf.end();
        if (!ok) throw new IllegalStateException("truncated");
        List<Export.App> apps = new ArrayList<>();
        for (String line : new String(out.toByteArray(), StandardCharsets.UTF_8).split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 2 || f[0].isEmpty()) continue;
            String installer = f.length > 2 && !f[2].isEmpty() ? f[2] : Export.PLAY;
            apps.add(new Export.App(f[0], f[1].isEmpty() ? f[0] : f[1], installer));
        }
        return apps;
    }

    /** The imported list, saved in this app's private storage. */
    static final class Store {
        private final SharedPreferences prefs;

        Store(Context c) {
            prefs = c.getSharedPreferences("import", Context.MODE_PRIVATE);
        }

        String id() { return prefs.getString("id", null); }
        int total() { return prefs.getInt("total", 0); }

        /** Adds a code. A code from a different export replaces the old list. Returns true if new. */
        boolean add(Part p) {
            SharedPreferences.Editor e = prefs.edit();
            if (!p.id.equals(id()) || p.total != total()) {
                e.clear().putString("id", p.id).putInt("total", p.total);
            } else if (prefs.contains("part" + p.part)) {
                return false;
            }
            e.putString("part" + p.part, p.raw).apply();
            return true;
        }

        TreeMap<Integer, List<Export.App>> parts() {
            TreeMap<Integer, List<Export.App>> out = new TreeMap<>();
            for (int i = 1; i <= total(); i++) {
                String raw = prefs.getString("part" + i, null);
                if (raw == null) continue;
                List<Part> found = find(raw);
                if (found.isEmpty()) continue;
                try {
                    out.put(i, decode(found.get(0).raw.substring(found.get(0).raw.lastIndexOf('.') + 1)));
                } catch (Exception ignored) {
                    // checked when added
                }
            }
            return out;
        }

        /** Apps the user opened in the store or ticked by hand. */
        boolean done(String pkg) { return prefs.getBoolean("done:" + pkg, false); }
        void markDone(String pkg) { prefs.edit().putBoolean("done:" + pkg, true).apply(); }
        void unmarkDone(String pkg) { prefs.edit().remove("done:" + pkg).apply(); }

        void clear() {
            prefs.edit().clear().apply();
        }
    }
}
