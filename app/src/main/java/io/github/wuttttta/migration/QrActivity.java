package io.github.wuttttta.migration;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Map;

/** Shows the export links as QR codes, one at a time, at full brightness. */
public class QrActivity extends Activity {
    static final String LINKS = "links";
    static final String REMOTE = "remote";
    private static final String PAGE = "page";

    private ArrayList<String> links;
    private int page;
    private ImageView qr;
    private TextView part;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.qr);
        links = getIntent().getStringArrayListExtra(LINKS);
        if (links == null || links.isEmpty()) {
            finish();
            return;
        }
        page = state == null ? 0 : state.getInt(PAGE, 0);

        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 1f;
        getWindow().setAttributes(lp);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        if (getIntent().getBooleanExtra(REMOTE, false)) {
            ((TextView) findViewById(R.id.hint)).setText(R.string.qr_hint_remote);
        }
        qr = findViewById(R.id.qr);
        part = findViewById(R.id.part);
        findViewById(R.id.prev).setOnClickListener(v -> show(page - 1));
        findViewById(R.id.next).setOnClickListener(v -> show(page + 1));
        qr.setOnClickListener(v -> show(page + 1));
        // Draw once the view has its size.
        qr.post(() -> show(page));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(PAGE, page);
    }

    private void show(int p) {
        page = Math.floorMod(p, links.size());
        part.setText(getString(R.string.part, page + 1, links.size()));
        findViewById(R.id.prev).setEnabled(links.size() > 1);
        findViewById(R.id.next).setEnabled(links.size() > 1);
        int size = Math.min(qr.getWidth(), qr.getHeight());
        if (size <= 0) size = getResources().getDisplayMetrics().widthPixels;
        try {
            qr.setImageBitmap(render(links.get(page), size));
        } catch (WriterException e) {
            part.setText(e.toString());
        }
    }

    /** Renders with whole pixels per module, so every module is the same size and edges stay sharp. */
    private static Bitmap render(String text, int size) throws WriterException {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.L);
        hints.put(EncodeHintType.MARGIN, 4);
        BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
        int n = m.getWidth();
        int scale = Math.max(1, size / n);
        int px = n * scale;
        int[] pixels = new int[px * px];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int c = m.get(x, y) ? Color.BLACK : Color.WHITE;
                for (int dy = 0; dy < scale; dy++) {
                    int row = (y * scale + dy) * px + x * scale;
                    for (int dx = 0; dx < scale; dx++) pixels[row + dx] = c;
                }
            }
        }
        return Bitmap.createBitmap(pixels, px, px, Bitmap.Config.ARGB_8888);
    }
}
