package ru.sgo.diary;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;

import java.io.File;
import java.io.FileOutputStream;

/** Аватар пользователя: скачивание и круглая обрезка. */
public final class Avatar {

    private Avatar() {
    }

    private static File file(Context c, long userId) {
        return new File(c.getCacheDir(), "avatar_" + userId + ".img");
    }

    public static Bitmap load(Context c, long userId) {
        try {
            File f = file(c, userId);
            if (!f.exists() || f.length() == 0) {
                return null;
            }
            return circle(BitmapFactory.decodeFile(f.getAbsolutePath()));
        } catch (Throwable t) {
            return null;
        }
    }

    public static void sync(Context c, String base, String token, long userId) {
        try {
            File f = file(c, userId);
            if (f.exists() && f.length() > 0
                    && System.currentTimeMillis() - f.lastModified() < 6L * 3600L * 1000L) {
                return;
            }
            byte[] data = SgoApi.photo(base, token, userId);
            android.util.Log.d("FreshSGO", "avatar bytes=" + (data == null ? -1 : data.length));
            if (data == null || data.length < 100) {
                return;
            }
            File tmp = new File(c.getCacheDir(), "avatar_tmp_" + userId);
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(data);
            out.close();
            if (f.exists()) {
                f.delete();
            }
            tmp.renameTo(f);
        } catch (Throwable t) {
            android.util.Log.w("FreshSGO", "avatar failed", t);
        }
    }

    public static Bitmap circle(Bitmap src) {
        if (src == null) {
            return null;
        }
        int size = Math.min(src.getWidth(), src.getHeight());
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        BitmapShader shader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(shader);
        int left = (src.getWidth() - size) / 2;
        int top = (src.getHeight() - size) / 2;
        canvas.save();
        canvas.translate(-left, -top);
        canvas.drawCircle(left + size / 2f, top + size / 2f, size / 2f, paint);
        canvas.restore();
        return out;
    }
}
