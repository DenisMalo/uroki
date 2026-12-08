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

        Store.Look v = Store.getLook(this, cat == 0);
        int[] m = Store.getMeasured(this, cat);
        float u = fr.width() / m[0];
        WidgetRenderer.drawContent(this, c, fr, u, WidgetRenderer.sample(this, v), v, cat != 0);
    }
}
