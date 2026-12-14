package io.github.wuttttta.migration;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * New phone: scans the codes from the old phone and lists the apps, each with a button that
 * opens its page in the Play Store app. Apps that are already installed get ticked by themselves.
 */
public class ImportActivity extends Activity {
    private static final int SCAN = 1;

    private Payload.Store store;
    private final List<Export.App> apps = new ArrayList<>();
    private Adapter adapter;
    private TextView status;
    private TextView empty;
    private Button scan;
    private CheckBox hideDone;
    private ListView list;
    private int installedCount;
    private boolean downloading;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.importer);
        store = new Payload.Store(this);
        status = findViewById(R.id.status);
        empty = findViewById(R.id.empty);
        scan = findViewById(R.id.scan);
        hideDone = findViewById(R.id.hide_done);
        list = findViewById(R.id.list);
        adapter = new Adapter();
        list.setAdapter(adapter);

        scan.setOnClickListener(v -> startActivityForResult(new Intent(this, ScanActivity.class), SCAN));
        findViewById(R.id.paste).setOnClickListener(v -> paste());
        findViewById(R.id.forget).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage(R.string.forget_confirm)
                .setPositiveButton(R.string.forget, (d, w) -> { store.clear(); refresh(); })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
        hideDone.setOnCheckedChangeListener((b, on) -> refresh());

        // Text shared from another app (the old phone's "Share as text").
        Intent in = getIntent();
        if (Intent.ACTION_SEND.equals(in.getAction())) {
            add(in.getStringExtra(Intent.EXTRA_TEXT));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh(); // picks up apps installed meanwhile
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SCAN && result == RESULT_OK && data != null) {
            add(data.getStringExtra(ScanActivity.RESULT));
        }
    }

    private void paste() {
        ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData clip = cb.getPrimaryClip();
        StringBuilder sb = new StringBuilder();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                CharSequence t = clip.getItemAt(i).coerceToText(this);
                if (t != null) sb.append(t).append('\n');
            }
        }
        add(sb.toString());
    }

    private void add(String text) {
        java.util.regex.Matcher remote = Pastebox.find(text);
        if (remote != null) {
            download(remote.group(1), remote.group(2));
            return;
        }
        List<Payload.Part> parts = Payload.find(text);
        if (parts.isEmpty()) {
            Toast.makeText(this, R.string.not_ours, Toast.LENGTH_LONG).show();
            return;
        }
        int added = 0;
        for (Payload.Part p : parts) if (store.add(p)) added++;
        Payload.Part last = parts.get(parts.size() - 1);
        Toast.makeText(this, added == 0
                ? getString(R.string.already_have, last.part, last.total)
                : getString(R.string.added, last.part, last.total), Toast.LENGTH_SHORT).show();
        refresh();
    }

    /** Fetches the encrypted list from pastebox and decrypts it here. */
    private void download(String code, String key) {
        downloading = true;
        scan.setEnabled(false);
        status.setText(R.string.downloading);
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            String error = null;
            Payload.Part part = null;
            try {
                part = Payload.fromDownload(code, Pastebox.download(code, key));
            } catch (java.io.IOException e) {
                error = "expired".equals(e.getMessage())
                        ? getString(R.string.expired)
                        : getString(R.string.download_failed, e.getMessage());
            } catch (Exception e) {
                error = getString(R.string.decrypt_failed);
            }
            Payload.Part got = part;
            String err = error;
            main.post(() -> {
                if (isDestroyed()) return;
                downloading = false;
                scan.setEnabled(true);
                if (got != null) {
                    store.add(got);
                    Toast.makeText(this, R.string.downloaded, Toast.LENGTH_SHORT).show();
                    refresh();
                } else {
                    refresh();
                    new AlertDialog.Builder(this).setMessage(err).setPositiveButton(android.R.string.ok, null).show();
                }
            });
        }).start();
    }

    private boolean installed(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void refresh() {
        TreeMap<Integer, List<Export.App>> parts = store.parts();
        int total = store.total();
        apps.clear();
        installedCount = 0;
        int all = 0;
        for (List<Export.App> p : parts.values()) {
            for (Export.App a : p) {
                all++;
                a.selected = installed(a.pkg) || store.done(a.pkg);
                if (a.selected) installedCount++;
                if (!(hideDone.isChecked() && a.selected)) apps.add(a);
            }
        }
        adapter.notifyDataSetChanged();

        boolean any = !parts.isEmpty();
        empty.setVisibility(any ? View.GONE : View.VISIBLE);
        list.setVisibility(any ? View.VISIBLE : View.GONE);
        hideDone.setVisibility(any ? View.VISIBLE : View.GONE);
        findViewById(R.id.forget).setVisibility(any ? View.VISIBLE : View.GONE);
        if (!any) {
            status.setText(downloading ? R.string.downloading : R.string.import_title);
            scan.setText(R.string.scan);
            return;
        }
        StringBuilder missing = new StringBuilder();
        for (int i = 1; i <= total; i++) {
            if (parts.containsKey(i)) continue;
            if (missing.length() > 0) missing.append(", ");
            missing.append(i);
        }
        String head = getString(R.string.progress, installedCount, all);
        if (missing.length() > 0) {
            head += "\n" + getString(R.string.missing, parts.size(), total, missing);
            scan.setText(R.string.scan_next);
        } else {
            scan.setText(R.string.scan);
        }
        status.setText(downloading ? getString(R.string.downloading) : head);
    }

    private void install(Export.App a) {
        store.markDone(a.pkg);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + a.pkg)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_store, Toast.LENGTH_LONG).show();
        }
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int pos) { return apps.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View view, ViewGroup parent) {
            if (view == null) view = LayoutInflater.from(ImportActivity.this).inflate(R.layout.import_row, parent, false);
            Export.App a = apps.get(pos);
            boolean isInstalled = installed(a.pkg);
            ((TextView) view.findViewById(R.id.label)).setText(a.label);
            String detail = a.fromPlay() ? a.pkg : a.pkg + " · " + MainActivity.source(a);
            ((TextView) view.findViewById(R.id.detail)).setText(detail);
            CheckBox box = view.findViewById(R.id.check);
            box.setOnCheckedChangeListener(null);
            box.setChecked(a.selected);
            box.setEnabled(!isInstalled);
            box.setOnCheckedChangeListener((b, on) -> {
                if (on) store.markDone(a.pkg); else store.unmarkDone(a.pkg);
                refresh();
            });
            Button btn = view.findViewById(R.id.install);
            if (isInstalled) {
                btn.setText(R.string.installed);
                btn.setEnabled(false);
            } else {
                btn.setText(a.fromPlay() ? R.string.install : R.string.find);
                btn.setEnabled(true);
                btn.setOnClickListener(v -> install(a));
            }
            return view;
        }
    }
}
