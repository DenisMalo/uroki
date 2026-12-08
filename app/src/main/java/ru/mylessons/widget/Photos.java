package ru.mylessons.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.UUID;

/** Фото к домашке: хранятся внутри приложения, уменьшенные до ~2000px. */
public final class Photos {
    private Photos() {}

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "hw_photos");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File file(Context c, String name) {
        return new File(dir(c), name);
    }

    public static void delete(Context c, String name) {
        //noinspection ResultOfMethodCallIgnored
        file(c, name).delete();
    }

    /** Копирует картинку к себе. Возвращает имя файла или null. */
    public static String importUri(Context c, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2;

            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, o);
            }
            if (bmp == null) return null;

            int rot = 0;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    int or = new ExifInterface(in).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                    if (or == ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
                    else if (or == ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
                    else if (or == ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
                }
            } catch (Exception ignored) {
            }
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            }

            String name = UUID.randomUUID() + ".jpg";
            try (FileOutputStream out = new FileOutputStream(file(c, name))) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out);
            }
            return name;
        } catch (Exception e) {
            return null;
        }
    }

    /** Загрузить фото не крупнее maxPx по большей стороне. */
    public static Bitmap load(Context c, String name, int maxPx) {
        return loadFile(file(c, name), maxPx);
    }

    public static Bitmap loadFile(File f, int maxPx) {
        String path = f.getAbsolutePath();
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, b);
        int sample = 1;
        while (Math.max(b.outWidth, b.outHeight) / (sample * 2) >= maxPx) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        return BitmapFactory.decodeFile(path, o);
    }
}
