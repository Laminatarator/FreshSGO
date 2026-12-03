package ru.sgo.diary;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Формирование PDF-отчётов по успеваемости и посещаемости. */
public final class PdfReports {

    private static final int W = 595;
    private static final int H = 842;
    private static final int M = 40;

    private PdfReports() {
    }

    public static Uri build(Context c, String period, String mode,
                            Map<String, List<ReportActivity.MarkRec>> bySubject,
                            List<ReportActivity.AbsRec> absences,
                            int lessons, int marks, double avg) throws Exception {
        android.graphics.pdf.PdfDocument doc = new android.graphics.pdf.PdfDocument();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        SimpleDateFormat fmt = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US);

        android.graphics.pdf.PdfDocument.Page page =
                doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(W, H, 1).create());
        Canvas canvas = page.getCanvas();
        int y = M + 10;

        String title;
        if ("avg".equals(mode)) {
            title = "Средний балл по предметам";
        } else if ("quality".equals(mode)) {
            title = "Итоги успеваемости и качества знаний";
        } else if ("letter".equals(mode)) {
            title = "Информационное письмо для родителей";
        } else if ("marks".equals(mode)) {
            title = "Отчёт об успеваемости ученика";
        } else {
            title = "Отчёт об успеваемости и посещаемости";
        }

        paint.setColor(Color.BLACK);
        paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        paint.setTextSize(17);
        canvas.drawText(title, M, y, paint);
        y += 22;
        paint.setTextSize(11);
        paint.setTypeface(android.graphics.Typeface.DEFAULT);
        canvas.drawText(Store.get(c, "studentName", "Ученик") + " · "
                + Store.get(c, "className", "") + " · " + Store.get(c, "schoolOrgName", ""), M, y, paint);
        y += 15;
        canvas.drawText("Период: " + period, M, y, paint);
        y += 15;
        canvas.drawText("Сформировано: " + fmt.format(new Date()) + " · FreshSGO", M, y, paint);
        y += 8;
        canvas.drawLine(M, y, W - M, y, paint);
        y += 22;

        int pages = 1;
        if ("letter".equals(mode)) {
            paint.setTextSize(11);
            String text = "Уважаемые родители!\n\n"
                    + "По итогам периода «" + period + "» средневзвешенный балл учащегося "
                    + Store.get(c, "studentName", "") + " (" + Store.get(c, "className", "") + ") составляет "
                    + String.format(Locale.US, "%.2f", avg) + ".\n"
                    + "Выставлено оценок: " + marks + ". Уроков: " + lessons + ", пропусков: "
                    + absences.size() + ".\n\n"
                    + "Просим обратить внимание на предметы с наиболее низким средним баллом:\n";
            y = drawMultiline(canvas, paint, text, M, y, W - 2 * M);
            for (Map.Entry<String, List<ReportActivity.MarkRec>> e : bySubject.entrySet()) {
                double s = 0;
                int n = 0;
                for (ReportActivity.MarkRec r : e.getValue()) {
                    try {
                        s += Double.parseDouble(r.mark.replace(",", "."));
                        n++;
                    } catch (Exception ignored) {
                    }
                }
                if (n > 0 && s / n < 4.0) {
                    canvas.drawText("• " + e.getKey() + " — " + String.format(Locale.US, "%.2f", s / n),
                            M + 10, y, paint);
                    y += 13;
                }
            }
        } else {
            paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            paint.setTextSize(12);
            canvas.drawText("Сводка", M, y, paint);
            y += 17;
            paint.setTypeface(android.graphics.Typeface.DEFAULT);
            paint.setTextSize(11);
            canvas.drawText(String.format(Locale.US, "Средневзвешенный балл: %.2f · оценок: %d", avg, marks), M, y, paint);
            y += 15;
            String att = "Уроков: " + lessons + " · пропусков: " + absences.size();
            if (lessons > 0) {
                att += " · посещаемость " + Math.round((lessons - absences.size()) * 100f / lessons) + "%";
            }
            canvas.drawText(att, M, y, paint);
            y += 24;

            if ("avg".equals(mode) || "quality".equals(mode)) {
                int excellent = 0;
                int good = 0;
                int total = 0;
                for (List<ReportActivity.MarkRec> list : bySubject.values()) {
                    for (ReportActivity.MarkRec r : list) {
                        try {
                            int v = (int) Double.parseDouble(r.mark.replace(",", "."));
                            total++;
                            if (v == 5) {
                                excellent++;
                            }
                            if (v >= 4) {
                                good++;
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
                paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                paint.setTextSize(12);
                canvas.drawText("Средний балл по предметам", M, y, paint);
                y += 16;
                paint.setTypeface(android.graphics.Typeface.DEFAULT);
                paint.setTextSize(10);
                for (Map.Entry<String, List<ReportActivity.MarkRec>> e : bySubject.entrySet()) {
                    double s = 0;
                    int n = 0;
                    for (ReportActivity.MarkRec r : e.getValue()) {
                        try {
                            s += Double.parseDouble(r.mark.replace(",", "."));
                            n++;
                        } catch (Exception ignored) {
                        }
                    }
                    canvas.drawText(trim(e.getKey(), 60) + "  —  "
                            + (n > 0 ? String.format(Locale.US, "%.2f", s / n) : "—")
                            + "  (" + n + ")", M, y, paint);
                    y += 13;
                }
                if ("quality".equals(mode) && total > 0) {
                    y += 10;
                    canvas.drawText("Качество знаний (4 и 5): " + Math.round(good * 100f / total) + "%", M, y, paint);
                    y += 13;
                    canvas.drawText("На «5»: " + Math.round(excellent * 100f / total) + "%", M, y, paint);
                    y += 13;
                }
                y += 10;
            }

            if (!"avg".equals(mode) && !"quality".equals(mode)) {
                paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                paint.setTextSize(12);
                canvas.drawText("Оценки по предметам", M, y, paint);
                y += 16;
                paint.setTypeface(android.graphics.Typeface.DEFAULT);
                paint.setTextSize(9);
                for (Map.Entry<String, List<ReportActivity.MarkRec>> e : bySubject.entrySet()) {
                    if (y > H - 80) {
                        doc.finishPage(page);
                        pages++;
                        page = doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(W, H, pages).create());
                        canvas = page.getCanvas();
                        y = M;
                    }
                    paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                    paint.setTextSize(10);
                    canvas.drawText(trim(e.getKey(), 95), M, y, paint);
                    y += 13;
                    paint.setTypeface(android.graphics.Typeface.DEFAULT);
                    paint.setTextSize(9);
                    for (ReportActivity.MarkRec r : e.getValue()) {
                        if (y > H - 45) {
                            doc.finishPage(page);
                            pages++;
                            page = doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(W, H, pages).create());
                            canvas = page.getCanvas();
                            y = M;
                        }
                        canvas.drawText(trim("• " + r.mark + " · " + safe(r.date) + " · " + safe(r.type)
                                + " · " + safe(r.name), 120), M + 10, y, paint);
                        y += 12;
                    }
                    y += 8;
                }
            }

            if ("all".equals(mode)) {
                if (y > H - 80) {
                    doc.finishPage(page);
                    pages++;
                    page = doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(W, H, pages).create());
                    canvas = page.getCanvas();
                    y = M;
                }
                paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                paint.setTextSize(12);
                canvas.drawText("Пропуски уроков", M, y, paint);
                y += 16;
                paint.setTypeface(android.graphics.Typeface.DEFAULT);
                paint.setTextSize(9);
                if (absences.isEmpty()) {
                    canvas.drawText("Пропусков нет", M + 10, y, paint);
                } else {
                    for (ReportActivity.AbsRec a : absences) {
                        if (y > H - 45) {
                            doc.finishPage(page);
                            pages++;
                            page = doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(W, H, pages).create());
                            canvas = page.getCanvas();
                            y = M;
                        }
                        canvas.drawText(trim("• " + safe(a.date) + " · " + safe(a.subject) + " · " + safe(a.type), 120),
                                M + 10, y, paint);
                        y += 12;
                    }
                }
            }
        }
        doc.finishPage(page);

        String name = "freshsgo_" + mode + "_"
                + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date()) + ".pdf";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/FreshSGO");
            Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) {
                throw new Exception("Не удалось создать файл");
            }
            OutputStream os = c.getContentResolver().openOutputStream(uri);
            doc.writeTo(os);
            os.close();
            doc.close();
            return uri;
        }
        File dir = c.getExternalFilesDir("reports");
        if (dir != null && !dir.exists()) {
            dir.mkdirs();
        }
        File out = new File(dir, name);
        FileOutputStream fos = new FileOutputStream(out);
        doc.writeTo(fos);
        fos.close();
        doc.close();
        return Uri.fromFile(out);
    }

    private static int drawMultiline(Canvas canvas, Paint paint, String text, int x, int y, int maxWidth) {
        for (String line : text.split("\n")) {
            if (line.isEmpty()) {
                y += 14;
                continue;
            }
            for (String part : wrap(line, paint, maxWidth)) {
                canvas.drawText(part, x, y, paint);
                y += 14;
            }
        }
        return y + 8;
    }

    private static java.util.List<String> wrap(String text, Paint paint, int width) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (paint.measureText(candidate) > width && line.length() > 0) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (line.length() > 0) {
            out.add(line.toString());
        }
        return out;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String trim(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
