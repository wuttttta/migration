package io.github.wuttttta.migration;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lists the installed apps; the user picks which to take along, then shows them as QR codes. */
public class MainActivity extends Activity {
    private final List<Export.App> apps = new ArrayList<>();
    private final Map<String, Drawable> icons = new HashMap<>();
    private Adapter adapter;
    private TextView count;
    private Button share;
    private Button showQr;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        count = findViewById(R.id.count);
        share = findViewById(R.id.share);
        showQr = findViewById(R.id.show_qr);
        ListView list = findViewById(R.id.list);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, pos, id) -> {
            Export.App a = apps.get(pos);
            a.selected = !a.selected;
            ((CheckBox) view.findViewById(R.id.check)).setChecked(a.selected);
            updateCount();
        });

        findViewById(R.id.open_import).setOnClickListener(v -> startActivity(new Intent(this, ImportActivity.class)));
        findViewById(R.id.all).setOnClickListener(v -> selectAll(true));
        findViewById(R.id.none).setOnClickListener(v -> selectAll(false));
        showQr.setOnClickListener(v -> upload());
        share.setOnClickListener(v -> {
            String text = String.join("\n\n", Export.codes(selected()));
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, getString(R.string.share)));
        });

        count.setText(R.string.loading);
        share.setEnabled(false);
        showQr.setEnabled(false);
        PackageManager pm = getPackageManager();
        String self = getPackageName();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            List<Export.App> found = Export.installedApps(pm, self);
            main.post(() -> {
                if (isDestroyed()) return;
                apps.clear();
                apps.addAll(found);
                adapter.notifyDataSetChanged();
                updateCount();
            });
        }).start();
    }

    /** Encrypts the list, puts it on pastebox and shows one QR code; offline codes if that fails. */
    private void upload() {
        List<Export.App> chosen = selected();
        showQr.setEnabled(false);
        showQr.setText(R.string.uploading);
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String code = null, error = null;
            try {
                code = Pastebox.upload(Export.deflate(chosen));
            } catch (Exception e) {
                error = String.valueOf(e.getMessage());
            }
            String got = code, err = error;
            main.post(() -> {
                if (isDestroyed()) return;
                showQr.setText(R.string.show_qr);
                updateCount();
                if (got != null) {
                    ArrayList<String> one = new ArrayList<>();
                    one.add(got);
                    startActivity(new Intent(this, QrActivity.class)
                            .putStringArrayListExtra(QrActivity.LINKS, one)
                            .putExtra(QrActivity.REMOTE, true));
                } else {
                    new AlertDialog.Builder(this)
                            .setMessage(getString(R.string.upload_failed, err))
                            .setPositiveButton(R.string.offline_codes, (d, w) -> startActivity(
                                    new Intent(this, QrActivity.class)
                                            .putStringArrayListExtra(QrActivity.LINKS, Export.codes(chosen))))
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                }
            });
        }).start();
    }

    private List<Export.App> selected() {
        List<Export.App> out = new ArrayList<>();
        for (Export.App a : apps) if (a.selected) out.add(a);
        return out;
    }

    private void selectAll(boolean on) {
        for (Export.App a : apps) a.selected = on;
        adapter.notifyDataSetChanged();
        updateCount();
    }

    private void updateCount() {
        int n = selected().size();
        count.setText(getString(R.string.count, n, apps.size()));
        share.setEnabled(n > 0);
        showQr.setEnabled(n > 0);
    }

    static String source(Export.App a) {
        String i = a.installer;
        if (i == null) return "sideloaded";
        if (a.fromPlay()) return "Play Store";
        if (i.startsWith("org.fdroid.") || i.equals("com.looker.droidify") || i.startsWith("com.machiav3lli.fdroid")) return "F-Droid";
        if (i.startsWith("dev.imranr.obtainium")) return "Obtainium";
        if (i.equals("com.sec.android.app.samsungapps")) return "Galaxy Store";
        if (i.equals("com.aurora.store")) return "Aurora Store";
        if (i.equals("com.google.android.packageinstaller") || i.equals("com.android.packageinstaller")) return "sideloaded";
        return i;
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int pos) { return apps.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View view, ViewGroup parent) {
            if (view == null) view = LayoutInflater.from(MainActivity.this).inflate(R.layout.app_row, parent, false);
            Export.App a = apps.get(pos);
            ((TextView) view.findViewById(R.id.label)).setText(a.label);
            ((TextView) view.findViewById(R.id.detail)).setText(a.pkg + " · " + source(a));
            ((CheckBox) view.findViewById(R.id.check)).setChecked(a.selected);
            Drawable icon = icons.get(a.pkg);
            if (icon == null) {
                try {
                    icon = getPackageManager().getApplicationIcon(a.pkg);
                } catch (PackageManager.NameNotFoundException e) {
                    icon = getPackageManager().getDefaultActivityIcon();
                }
                icons.put(a.pkg, icon);
            }
            ((ImageView) view.findViewById(R.id.icon)).setImageDrawable(icon);
            return view;
        }
    }
}
