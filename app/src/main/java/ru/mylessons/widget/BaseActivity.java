package ru.mylessons.widget;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Общее для экранов: красивые диалоги, редактор ДЗ, выбор фото. */
public abstract class BaseActivity extends Activity {
    protected static final Locale RU = Locale.forLanguageTag("ru");
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("EE, d MMM", RU);
    private static final DateTimeFormatter CREATED = DateTimeFormatter.ofPattern("d MMM, HH:mm", RU);

    private static final int REQ_GALLERY = 41;
    private static final int REQ_CAMERA = 42;

    public interface PhotoCallback {
        void onPhoto(String name);
    }

    private PhotoCallback photoCallback;
    private File cameraFile;

    protected AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, R.style.AppDialog);
    }

    protected int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    protected void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ---------- подписи дат ----------

    public static String dayLabel(LocalDate d) {
        if (d == null) return "урока нет в расписании";
        LocalDate today = LocalDate.now();
        if (d.equals(today)) return "сегодня";
        if (d.equals(today.plusDays(1))) return "завтра";
        if (d.equals(today.plusDays(2))) return "послезавтра";
        return d.format(SHORT);
    }

    public static String createdLabel(long ms) {
        return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(CREATED);
    }

    // ---------- редактор ДЗ ----------

    /**
     * Открыть окно ДЗ. isNew — ещё не сохранено (пустое не сохраняется).
     * onClose вызывается при закрытии окна в любом случае.
     */
    public void openHomework(HwLogic.Homework h, boolean isNew, Runnable onClose) {
        View v = getLayoutInflater().inflate(R.layout.dialog_hw, null);
        TextView subject = v.findViewById(R.id.hwSubject);
        TextView meta = v.findViewById(R.id.hwMeta);
        EditText text = v.findViewById(R.id.hwText);
        LinearLayout photosRow = v.findViewById(R.id.hwPhotos);
        CheckBox done = v.findViewById(R.id.hwDone);

        subject.setText(h.subject);
        String m = "на " + dayLabel(h.due);
        if (h.due == null) m = "Следующего урока по предмету нет в расписании";
        if (!isNew) m += " · записано " + createdLabel(h.created);
        meta.setText(m);
        text.setText(h.text);

        List<String> photos = new ArrayList<>(h.photos);
        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        boolean[] saved = {false};

        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            photosRow.removeAllViews();
            for (String p : photos) {
                ImageView iv = new ImageView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), dp(76));
                lp.setMarginEnd(dp(8));
                iv.setLayoutParams(lp);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundResource(R.drawable.thumb_bg);
                iv.setClipToOutline(true);
                Bitmap b = Photos.load(this, p, dp(152));
                if (b != null) iv.setImageBitmap(b);
                iv.setOnClickListener(x -> showPhoto(p));
                iv.setOnLongClickListener(x -> {
                    dialog().setMessage("Убрать это фото?")
                            .setPositiveButton("Убрать", (d, w) -> {
                                photos.remove(p);
                                if (added.remove(p)) Photos.delete(this, p);
                                else removed.add(p);
                                render[0].run();
                            })
                            .setNegativeButton("Отмена", null)
                            .show();
                    return true;
                });
                photosRow.addView(iv);
            }
            TextView add = new TextView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), dp(76));
            add.setLayoutParams(lp);
            add.setGravity(Gravity.CENTER);
            add.setText("＋\nФото");
            add.setTextColor(0xFF0A84FF);
            add.setTextSize(13);
            add.setBackgroundResource(R.drawable.btn_secondary);
            add.setOnClickListener(x -> pickPhoto(name -> {
                photos.add(name);
                added.add(name);
                render[0].run();
            }));
            photosRow.addView(add);
        };
        render[0].run();

        done.setVisibility(isNew ? View.GONE : View.VISIBLE);
        done.setChecked(!isNew && HwStore.isDone(this, h));

        AlertDialog.Builder b = dialog()
                .setView(v)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String t = text.getText().toString().trim();
                    if (isNew && t.isEmpty() && photos.isEmpty()) return;
                    saved[0] = true;
                    h.text = t;
                    h.photos.clear();
                    h.photos.addAll(photos);
                    for (String r : removed) Photos.delete(this, r);
                    HwStore.save(this, h);
                    if (!isNew) HwStore.setDone(this, h, done.isChecked());
                    toast("ДЗ сохранено: " + dayLabel(h.due));
                })
                .setNegativeButton("Отмена", null);
        if (!isNew) {
            b.setNeutralButton("Удалить", (d, w) -> {
                saved[0] = true;
                for (String a : added) Photos.delete(this, a);
                HwStore.delete(this, h);
                toast("ДЗ удалено");
            });
        }
        AlertDialog dlg = b.create();
        dlg.setCanceledOnTouchOutside(false);
        dlg.setOnDismissListener(d -> {
            if (!saved[0]) for (String a : added) Photos.delete(this, a);
            if (onClose != null) onClose.run();
        });
        dlg.show();
        if (isNew) {
            text.requestFocus();
            dlg.getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
    }

    protected void showPhoto(String name) {
        Dialog d = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(0xFF000000);
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap b = Photos.load(this, name, 2000);
        if (b != null) iv.setImageBitmap(b);
        box.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.setOnClickListener(x -> d.dismiss());
        iv.setOnClickListener(x -> d.dismiss());
        d.setContentView(box);
        d.show();
    }

    // ---------- выбор фото ----------

    public void pickPhoto(PhotoCallback cb) {
        photoCallback = cb;
        dialog().setTitle("Добавить фото")
                .setItems(new String[]{"Сфотографировать", "Выбрать из галереи"}, (d, w) -> {
                    if (w == 0) openCamera();
                    else openGallery();
                })
                .show();
    }

    private void openGallery() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT)
                .setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(i, REQ_GALLERY);
        } catch (ActivityNotFoundException e) {
            toast("Не нашёл галерею");
        }
    }

    private void openCamera() {
        cameraFile = new File(Photos.dir(this), "camera_tmp.jpg");
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", cameraFile);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                .putExtra(MediaStore.EXTRA_OUTPUT, uri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_CAMERA);
        } catch (ActivityNotFoundException e) {
            toast("Не нашёл камеру");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_GALLERY && req != REQ_CAMERA) return;
        PhotoCallback cb = photoCallback;
        if (res != RESULT_OK || cb == null) return;

        Uri src = null;
        File tmp = null;
        if (req == REQ_GALLERY && data != null) {
            src = data.getData();
        } else if (req == REQ_CAMERA && cameraFile != null) {
            src = Uri.fromFile(cameraFile);
            tmp = cameraFile;
        }
        if (src == null) return;

        Uri u = src;
        File t = tmp;
        new Thread(() -> {
            String name = Photos.importUri(getApplicationContext(), u);
            if (t != null) //noinspection ResultOfMethodCallIgnored
                t.delete();
            runOnUiThread(() -> {
                if (name != null) cb.onPhoto(name);
                else toast("Не получилось добавить фото");
            });
        }).start();
    }
}
