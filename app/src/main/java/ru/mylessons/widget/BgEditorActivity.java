package ru.mylessons.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;

/** Редактор фото на фон: рамка 2×2 / 3×2 / 4×2, двигать и увеличивать, затемнение. */
public class BgEditorActivity extends BaseActivity {
    private CropView cropView;
    private TextView[] sizeTabs;
    private TextView dimLabel;
    private TextView empty;
    private final float[][] crops = new float[3][];
    private int cat = 2;
    private Bitmap src;
    private Store.Look look;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_bg);
        look = Store.getLook(this);

        cropView = findViewById(R.id.crop);
        empty = findViewById(R.id.bgEmpty);
        dimLabel = findViewById(R.id.dimLabel);
        sizeTabs = new TextView[]{findViewById(R.id.size0), findViewById(R.id.size1), findViewById(R.id.size2)};
        for (int i = 0; i < 3; i++) {
            int c = i;
            sizeTabs[i].setText(BgImages.NAMES[i]);
            sizeTabs[i].setOnClickListener(v -> switchSize(c));
        }

        SeekBar dim = findViewById(R.id.dim);
        dim.setMax(85);
        dim.setProgress(look.dim);
        dimLabel.setText("Затемнение: " + look.dim + "%");
        dim.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int value, boolean fromUser) {
                look.dim = value;
                dimLabel.setText("Затемнение: " + value + "%");
                cropView.invalidate();
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });

        findViewById(R.id.bgPick).setOnClickListener(v -> pick());
        findViewById(R.id.bgRemove).setOnClickListener(v -> {
            look.photo = false;
            Store.saveLook(this, look);
            WidgetUpdater.updateAll(this);
            toast("Фото убрано");
            finish();
        });
        findViewById(R.id.bgSave).setOnClickListener(v -> save());
        findViewById(R.id.bgRemove).setVisibility(look.photo ? View.VISIBLE : View.GONE);

        cropView.setOverlay(this::drawPreview);
        switchSize(2);

        File f = BgImages.src(this);
        if (f.exists()) {
            loadSource(f);
        } else {
            pick();
        }
    }

    private void pick() {
        pickPhoto(name -> {
            File from = Photos.file(this, name);
            File to = BgImages.src(this);
            //noinspection ResultOfMethodCallIgnored
            to.delete();
            if (!from.renameTo(to)) {
                toast("Не получилось открыть фото");
                return;
            }
            for (int i = 0; i < 3; i++) crops[i] = null;
            loadSource(to);
        });
    }

    private void loadSource(File f) {
        Bitmap b = Photos.loadFile(f, 2000);
        if (b == null) {
            toast("Не получилось открыть фото");
            return;
        }
        src = b;
        empty.setVisibility(View.GONE);
        cropView.setBitmap(b);
        cropView.setCrop(crops[cat]);
    }

    private void switchSize(int c) {
        if (cropView.hasBitmap()) crops[cat] = cropView.getCrop();
        cat = c;
        for (int i = 0; i < 3; i++) {
            sizeTabs[i].setBackgroundResource(i == c ? R.drawable.tab_selected : 0);
            sizeTabs[i].setTextColor(i == c ? 0xFF0A84FF : 0xFF8E8E93);
        }
        cropView.setAspect(BgImages.aspect(this, c), BgImages.radiusFrac(this, c));
        cropView.setCrop(crops[c]);
    }

    private void save() {
        if (src == null) {
            toast("Сначала выбери фото");
            return;
        }
        crops[cat] = cropView.getCrop();
        View btn = findViewById(R.id.bgSave);
        btn.setEnabled(false);
        Bitmap s = src;
        float[][] cr = new float[3][];
        for (int i = 0; i < 3; i++) {
            cr[i] = crops[i] != null ? crops[i]
                    : BgImages.centered(s.getWidth(), s.getHeight(), BgImages.aspect(this, i));
        }
        new Thread(() -> {
            boolean ok = true;
            try {
                for (int i = 0; i < 3; i++) BgImages.render(getApplicationContext(), s, cr[i], i);
            } catch (Exception e) {
                ok = false;
            }
            boolean done = ok;
            runOnUiThread(() -> {
                btn.setEnabled(true);
                if (!done) {
                    toast("Не получилось сохранить фон");
                    return;
                }
                look.photo = true;
                look.photoVer = System.currentTimeMillis();
                Store.saveLook(this, look);
                WidgetUpdater.updateAll(this);
                toast("Фон сохранён");
                finish();
            });
        }).start();
    }

    // ---------- примерный вид виджета внутри рамки ----------

    private void drawPreview(Canvas c, RectF fr) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.argb(Math.round(look.dim * 2.55f), 0, 0, 0));
        c.drawRect(fr, p);

        int[] m = Store.getMeasured(this, cat);
        float u = fr.width() / m[0];             // 1dp виджета в пикселях превью
        boolean wide = cat != 0;
        int title = look.darkText ? 0xFF000000 : 0xFFFFFFFF;
        int sub = look.darkText ? 0xFF6C6C70 : 0xFF8E8E93;
        int text = look.darkText ? 0xFF1C1C1E : 0xFFE5E5EA;

        List<Lesson> lessons = Store.getSchedule(this, LocalDate.now());
        List<String> names = new ArrayList<>();
        if (lessons != null) for (Lesson l : lessons) names.add(l.isEmpty() ? "—" : l.label());
        if (names.isEmpty()) {
            names.add("Алгебра (210)");
            names.add("Физика (209)");
            names.add("Литература (312)");
            names.add("Англ. яз (305)");
            names.add("История (201)");
        }
        int curIdx = Math.min(2, names.size() - 1);
        String curName = names.get(curIdx).replaceAll("\\s*\\(.*\\)$", "");
        String nextName = curIdx + 1 < names.size() ? names.get(curIdx + 1) : "Последний урок";

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        float pad = (wide ? 16 : 14) * u;
        float x = fr.left + pad;
        float leftW = (wide ? fr.width() * 0.55f : fr.width()) - pad * 1.5f;
        float y = fr.top + (wide ? 14 : 14) * u;

        tp.setTypeface(Typeface.DEFAULT_BOLD);
        tp.setTextSize((wide ? 11 : 10) * u);
        tp.setColor(sub);
        y += tp.getTextSize();
        String day = LocalDate.now().getDayOfWeek().getDisplayName(TextStyle.FULL_STANDALONE, RU).toUpperCase(RU);
        c.drawText(day, x, y, tp);

        tp.setTextSize((wide ? 12 : 11) * u);
        tp.setColor(look.accent);
        y += 6 * u + tp.getTextSize();
        c.drawText("УРОК " + (curIdx + 1), x, y, tp);

        tp.setTextSize((wide ? 24 : 20) * u);
        tp.setColor(title);
        y += 2 * u + tp.getTextSize();
        c.drawText(TextUtils.ellipsize(curName, tp, leftW, TextUtils.TruncateAt.END).toString(), x, y, tp);

        // кольцо
        float d = (wide ? 54 : 46) * u;
        float top = y + 10 * u;
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(d * 0.1f);
        RectF rr = new RectF(x, top, x + d, top + d);
        rr.inset(d * 0.05f, d * 0.05f);
        ring.setColor(look.darkText ? 0x33000000 : 0x40FFFFFF);
        c.drawOval(rr, ring);
        ring.setColor(look.accent);
        ring.setStrokeCap(Paint.Cap.ROUND);
        c.drawArc(rr, -90, 230, false, ring);
        tp.setTextSize((wide ? 13 : 11) * u);
        tp.setColor(title);
        String timer = "17:42";
        c.drawText(timer, rr.centerX() - tp.measureText(timer) / 2f, rr.centerY() + tp.getTextSize() * 0.35f, tp);

        float cx = x + d + 10 * u;
        float capW = leftW - d - 10 * u;
        tp.setTypeface(Typeface.DEFAULT);
        tp.setTextSize((wide ? 11 : 10) * u);
        tp.setColor(sub);
        c.drawText("Далее:", cx, top + d / 2f - 2 * u, tp);
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        tp.setTextSize((wide ? 15 : 13) * u);
        tp.setColor(title);
        c.drawText(TextUtils.ellipsize(nextName, tp, capW, TextUtils.TruncateAt.END).toString(),
                cx, top + d / 2f + tp.getTextSize(), tp);

        // список уроков справа (широкий виджет)
        if (wide) {
            int n = Math.min(9, names.size());
            float size = (n <= 6 ? 13 : (n <= 8 ? 12 : 11)) * u;
            float lineH = size * 1.25f;
            float lx = fr.left + fr.width() * 0.55f + 10 * u;
            float lw = fr.right - 14 * u - lx;
            float ly = fr.centerY() - lineH * n / 2f + size;
            for (int i = 0; i < n; i++) {
                boolean cur = i == curIdx;
                tp.setTypeface(cur ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                tp.setTextSize(size);
                tp.setColor(cur ? look.accent : (i < curIdx ? (look.darkText ? 0xFFAEAEB2 : 0xFF636366) : text));
                String line = (i + 1) + "." + names.get(i);
                c.drawText(TextUtils.ellipsize(line, tp, lw, TextUtils.TruncateAt.END).toString(), lx, ly, tp);
                ly += lineH;
            }
        }
    }
}
