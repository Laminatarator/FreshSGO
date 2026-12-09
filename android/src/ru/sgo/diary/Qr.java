package ru.sgo.diary;

import android.graphics.Bitmap;
import android.graphics.Color;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;

import java.util.EnumMap;
import java.util.Map;

/** QR-коды профиля: freshsgo:<userId>. */
public final class Qr {

    public static final String PREFIX = "freshsgo:";

    private Qr() {
    }

    public static String payload(long userId) {
        return PREFIX + userId;
    }

    public static Bitmap make(String text, int size) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    pixels[y * size + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
                }
            }
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            bmp.setPixels(pixels, 0, size, 0, 0, size, size);
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Строгий разбор отсканированного QR: принимается только канонический формат
     * {@code freshsgo:<userId>} — без посторонних символов и без «любой строки с цифрами»
     * (раньше произвольный QR/текст с числом трактовался как чужой профиль).
     */
    public static long parseScanned(String raw) {
        if (raw == null) {
            return 0;
        }
        String s = raw.trim();
        if (s.length() <= PREFIX.length()
                || !s.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            return 0;
        }
        String digits = s.substring(PREFIX.length());
        if (!isDigits(digits)) {
            return 0;
        }
        return toUserId(digits);
    }

    /** Ручной ввод ID: цифры или {@code freshsgo:<userId>}. */
    public static long parse(String raw) {
        if (raw == null) {
            return 0;
        }
        String s = raw.trim();
        if (s.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            s = s.substring(PREFIX.length()).trim();
        }
        if (!isDigits(s)) {
            return 0;
        }
        return toUserId(s);
    }

    private static boolean isDigits(String s) {
        if (s == null || s.length() > 18) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return !s.isEmpty();
    }

    private static long toUserId(String digits) {
        try {
            return Long.parseLong(digits);
        } catch (Exception e) {
            return 0;
        }
    }
}
