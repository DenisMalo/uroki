package ru.mylessons.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;

/** Фото на фон виджета: исходник и готовые кадры для 2×2, 3×2, 4×2 (со скруглёнными углами). */
public final class BgImages {
    public static final String[] NAMES = {"2×2", "3×2", "4×2"};
    private static final int[] OUT_W = {500, 750, 1000};

    private BgImages() {}

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "widget_bg");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File src(Context c) {
        return new File(dir(c), "src.jpg");
    }

    public static File crop(Context c, int cat) {
        return new File(dir(c), "crop_" + cat + ".png");
    }

    /** Вариант по ширине виджета в dp. */
    public static int category(int widthDp) {
        if (widthDp < 240) return 0;
        if (widthDp < 345) return 1;
        return 2;
    }

    public static float aspect(Context c, int cat) {
        int[] m = Store.getMeasured(c, cat);
        return m[0] / (float) Math.max(1, m[1]);
    }

    /** Радиус скругления как доля ширины (у виджета 24dp). */
    public static float radiusFrac(Context c, int cat) {
        return 24f / Math.max(1, Store.getMeasured(c, cat)[0]);
    }

    public static Uri uri(Context c, int cat, long ver) {
        return Uri.parse("content://" + c.getPackageName() + ".bg/" + cat + "?v=" + ver);
    }

    /** Кадр по центру, если его не двигали: {l, t, w, h} — доли картинки. */
    public static float[] centered(int bw, int bh, float aspect) {
        float ia = bw / (float) bh;
        if (ia > aspect) {
            float w = aspect / ia;
            return new float[]{(1 - w) / 2f, 0f, w, 1f};
        } else {
            float h = ia / aspect;
            return new float[]{0f, (1 - h) / 2f, 1f, h};
        }
    }

    /** Нарезать кадр и сохранить PNG со скруглёнными углами. */
    public static void render(Context c, Bitmap src, float[] crop, int cat) throws Exception {
        float aspect = aspect(c, cat);
        int outW = OUT_W[cat];
        int outH = Math.max(1, Math.round(outW / aspect));
        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);

        float r = outW * radiusFrac(c, cat);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColor(0xFFFFFFFF);
        RectF dst = new RectF(0, 0, outW, outH);
        cv.drawRoundRect(dst, r, r, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));

        int bw = src.getWidth(), bh = src.getHeight();
        Rect s = new Rect(Math.round(crop[0] * bw), Math.round(crop[1] * bh),
                Math.round((crop[0] + crop[2]) * bw), Math.round((crop[1] + crop[3]) * bh));
        cv.drawBitmap(src, s, dst, p);

        try (FileOutputStream f = new FileOutputStream(crop(c, cat))) {
            out.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
        out.recycle();
    }

    /** Есть готовый кадр: нужный, иначе любой другой. -1 — нет ни одного. */
    public static int available(Context c, int cat) {
        if (crop(c, cat).exists()) return cat;
        for (int i = 2; i >= 0; i--) if (crop(c, i).exists()) return i;
        return -1;
    }
}
