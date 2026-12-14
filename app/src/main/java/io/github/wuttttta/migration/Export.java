package io.github.wuttttta.migration;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.Deflater;

/**
 * Reads the installed apps and packs a selection of them into codes, one per QR code.
 *
 * Code format (Payload decodes it):
 *   MIG1.&lt;export id&gt;.&lt;part&gt;.&lt;total parts&gt;.&lt;data&gt;
 * where data is base64url (no padding) of raw-deflated UTF-8 text, one app per line:
 *   package \t label [\t installer]
 * The installer is left out when it is the Play Store. Codes stay on the phones: no URL,
 * nothing goes over the network.
 */
final class Export {
    static final String PLAY = "com.android.vending";

    /** Most base64 characters per code: keeps each QR code small enough to scan off a screen. */
    private static final int MAX_DATA = 800;

    static final class App {
        final String pkg;
        final String label;
        final String installer; // null when unknown
        boolean selected = true;

        App(String pkg, String label, String installer) {
            this.pkg = pkg;
            this.label = label;
            this.installer = installer;
        }

        boolean fromPlay() {
            return PLAY.equals(installer);
        }
    }

    private Export() {}

    /** Apps the user installed that have a launcher icon, sorted by name. Excludes this app. */
    static List<App> installedApps(PackageManager pm, String self) {
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = pm.queryIntentActivities(launcher, 0);
        Set<String> seen = new HashSet<>();
        List<App> apps = new ArrayList<>();
        for (ResolveInfo ri : found) {
            ApplicationInfo ai = ri.activityInfo.applicationInfo;
            String pkg = ai.packageName;
            if (pkg.equals(self) || !seen.add(pkg)) continue;
            // Preinstalled apps (even updated ones) come with the new phone anyway.
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            String label = String.valueOf(ai.loadLabel(pm)).replaceAll("[\\t\\r\\n]+", " ").trim();
            if (label.isEmpty()) label = pkg;
            apps.add(new App(pkg, label, installerOf(pm, pkg)));
        }
        Collator c = Collator.getInstance();
        c.setStrength(Collator.PRIMARY);
        apps.sort((a, b) -> c.compare(a.label, b.label));
        return apps;
    }

    @SuppressWarnings("deprecation")
    private static String installerOf(PackageManager pm, String pkg) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return pm.getInstallSourceInfo(pkg).getInstallingPackageName();
            }
            return pm.getInstallerPackageName(pkg);
        } catch (Exception e) {
            return null;
        }
    }

    /** Splits the apps into as few codes as fit within MAX_DATA each. */
    static ArrayList<String> codes(List<App> apps) {
        List<List<App>> chunks = new ArrayList<>();
        List<App> cur = new ArrayList<>();
        for (App a : apps) {
            cur.add(a);
            if (cur.size() > 1 && encode(cur).length() > MAX_DATA) {
                cur.remove(cur.size() - 1);
                chunks.add(cur);
                cur = new ArrayList<>();
                cur.add(a);
            }
        }
        if (!cur.isEmpty()) chunks.add(cur);

        String id = newId();
        ArrayList<String> codes = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            codes.add(Payload.PREFIX + id + "." + (i + 1) + "." + chunks.size() + "." + encode(chunks.get(i)));
        }
        return codes;
    }

    static String encode(List<App> apps) {
        return Base64.encodeToString(deflate(apps), Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
    }

    /** The list as raw-deflated UTF-8 text, one app per line. */
    static byte[] deflate(List<App> apps) {
        StringBuilder sb = new StringBuilder();
        for (App a : apps) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(a.pkg).append('\t').append(a.label);
            if (a.installer != null && !a.fromPlay()) sb.append('\t').append(a.installer);
        }
        byte[] in = sb.toString().getBytes(StandardCharsets.UTF_8);
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION, true);
        d.setInput(in);
        d.finish();
        byte[] buf = new byte[in.length + 64];
        int n = 0;
        while (!d.finished()) {
            if (n == buf.length) buf = java.util.Arrays.copyOf(buf, buf.length * 2);
            n += d.deflate(buf, n, buf.length - n);
        }
        d.end();
        return java.util.Arrays.copyOf(buf, n);
    }

    /** Short random id, so the importing phone can tell this export's codes from an older one's. */
    private static String newId() {
        String abc = "abcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(abc.charAt(r.nextInt(abc.length())));
        return sb.toString();
    }
}
