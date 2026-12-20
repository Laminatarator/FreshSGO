package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.animation.AnimatorListenerAdapter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.Random;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Вкладка ToBe: маскот-пёс и личные долги, которые нужно исправить. */
public final class ToBeTab {

    private static final String KEY = "tobeDebts";

    private ToBeTab() {
    }

    public static void render(Activity a, LinearLayout list) {
        render(a, list, -1, null);
    }

    private static void render(Activity a, LinearLayout list, long animateId, String reaction) {
        if (a == null || list == null) return;
        list.removeAllViews();
        JSONArray debts = load(a);

        LinearLayout hero = Ui.card(a);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 18));

        MascotView dog = new MascotView(a);
        dog.setContentDescription("Тоби — пёс-маскот ToBe");
        // Тёмная акцентная сцена, чтобы белый пёс не сливался с белой карточкой.
        LinearLayout stage = new LinearLayout(a);
        stage.setGravity(Gravity.CENTER);
        stage.setBackground(Ui.round(a, ThemeManager.accent(a), 30));
        stage.setElevation(Ui.dp(a, 4));
        stage.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        stage.addView(dog, new LinearLayout.LayoutParams(Ui.dp(a, 176), Ui.dp(a, 176)));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(Ui.dp(a, 206), Ui.dp(a, 206));
        hero.addView(stage, slp);

        // Появление с пружинкой, затем лёгкое покачивание.
        dog.setScaleX(0.78f);
        dog.setScaleY(0.78f);
        dog.setAlpha(0f);
        AnimatorSet entrance = new AnimatorSet();
        entrance.playTogether(
                ObjectAnimator.ofFloat(dog, "scaleX", 0.78f, 1f),
                ObjectAnimator.ofFloat(dog, "scaleY", 0.78f, 1f),
                ObjectAnimator.ofFloat(dog, "alpha", 0f, 1f));
        entrance.setDuration(650);
        entrance.setInterpolator(new OvershootInterpolator(1.7f));
        entrance.start();
        ObjectAnimator bob = ObjectAnimator.ofFloat(dog, "translationY", 0f, -Ui.dp(a, 7));
        bob.setDuration(1200);
        bob.setStartDelay(700);
        bob.setRepeatCount(ValueAnimator.INFINITE);
        bob.setRepeatMode(ValueAnimator.REVERSE);
        bob.start();
        if (reaction != null) {
            ObjectAnimator cheer = ObjectAnimator.ofFloat(dog, "rotation", 0f, -8f, 8f, 0f);
            cheer.setDuration(520);
            cheer.setStartDelay(680);
            cheer.start();
        }

        TextView title = Ui.text(a, "ToBe", 25, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Ui.dp(a, 2), 0, 0);
        hero.addView(title);

        TextView speech = Ui.text(a,
                reaction == null ? "Привет! Я Тоби. Записывай сюда свои долги — и мы разберёмся с ними по одному." : reaction,
                13, reaction == null ? Ui.SECONDARY : ThemeManager.accent(a), reaction != null);
        speech.setGravity(Gravity.CENTER);
        speech.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), 0);
        speech.setLineSpacing(Ui.dp(a, 2), 1f);
        hero.addView(speech);
        sSpeech = speech;
        sDog = dog;
        sSpeechActivity = a;
        dog.setContentDescription("Тоби — пёс-маскот ToBe. Нажми, чтобы погладить.");
        dog.setClickable(true);
        dog.setFocusable(true);
        dog.setOnClickListener(v -> dogClicked(dog, speech, a));
        list.addView(hero);

        TobyReport.addSection(a, list);

        TextView add = Ui.text(a, "＋  Добавить долг", 15, ThemeManager.onAccent(a), true);
        add.setGravity(Gravity.CENTER);
        add.setBackground(Ui.round(a, ThemeManager.accent(a), 14));
        int ap = Ui.dp(a, 14);
        add.setPadding(ap, ap, ap, ap);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(a, 14);
        add.setLayoutParams(alp);
        add.setOnClickListener(v -> showAdd(a, list));
        Ui.pressFx(add);
        list.addView(add);

        TextView section = Ui.text(a, debts.length() == 0
                        ? "Долгов пока нет" : "Мои долги · " + debts.length(),
                12, Ui.SECONDARY, true);
        section.setPadding(Ui.dp(a, 4), Ui.dp(a, 18), 0, Ui.dp(a, 6));
        list.addView(section);

        if (debts.length() == 0) {
            LinearLayout empty = Ui.card(a);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.addView(Ui.text(a, "Чисто!", 16, Ui.TEXT, true));
            TextView h = Ui.text(a, "Пока здесь пусто. Добавь то, что давно хочешь исправить: несданное задание, долг по предмету или просто дело, до которого не доходят руки.",
                    13, Ui.SECONDARY, false);
            h.setPadding(0, Ui.dp(a, 6), 0, 0);
            h.setLineSpacing(Ui.dp(a, 2), 1f);
            empty.addView(h);
            list.addView(empty);
        } else {
            for (int i = 0; i < debts.length(); i++) {
                JSONObject d = debts.optJSONObject(i);
                if (d == null) continue;
                View card = debtCard(a, list, d, i);
                list.addView(card);
                if (d.optLong("id", 0) == animateId) animateIn(a, card);
            }
            TextView hint = Ui.text(a, "Нажми «Исправлено», когда закроешь долг. Запись рассыплется на пиксели и исчезнет. Данные хранятся только на этом устройстве.",
                    11, Ui.SECONDARY, false);
            hint.setPadding(Ui.dp(a, 4), Ui.dp(a, 12), Ui.dp(a, 4), 0);
            hint.setLineSpacing(Ui.dp(a, 2), 1f);
            list.addView(hint);
        }
    }

    private static TextView sSpeech;
    private static MascotView sDog;
    private static Activity sSpeechActivity;

    private static final String[] DOG_REACTIONS = {
            "Гав! Я Тоби. Рад тебя видеть!",
            "Хвост виляет — значит, всё получится.",
            "Погладь ещё раз — и я станцую.",
            "Долги? Не переживай, разберёмся по одному.",
            "Не забывай отдыхать между уроками."
    };
    private static int sDogReactionIndex = 0;

    /** Нажатие на самого Тоби: новая реплика и пружинистый «щеночий» подскок. */
    private static void dogClicked(View dog, TextView speech, Activity a) {
        String text = DOG_REACTIONS[sDogReactionIndex % DOG_REACTIONS.length];
        sDogReactionIndex++;
        speech.setText(text);
        speech.setTextColor(ThemeManager.accent(a));
        speech.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        dog.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        dog.animate().cancel();
        AnimatorSet set = new AnimatorSet();
        set.playTogether(
                ObjectAnimator.ofFloat(dog, "rotation", 0f, -13f, 13f, -6f, 0f),
                ObjectAnimator.ofFloat(dog, "scaleX", 1f, 1.16f, 0.96f, 1f),
                ObjectAnimator.ofFloat(dog, "scaleY", 1f, 1.16f, 0.96f, 1f));
        set.setDuration(650);
        set.setInterpolator(new OvershootInterpolator(2.1f));
        set.start();
    }

    /** Реакция Тоби на действия ИИ: thinking / happy / sad. */
    public static void aiSay(String text, String mood) {
        if (sSpeech == null || sSpeechActivity == null) return;
        sSpeech.setText(text);
        sSpeech.setTextColor(ThemeManager.accent(sSpeechActivity));
        sSpeech.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        if (sDog == null) return;
        sDog.animate().cancel();
        AnimatorSet set = new AnimatorSet();
        if ("happy".equals(mood)) {
            set.playTogether(
                    ObjectAnimator.ofFloat(sDog, "rotation", 0f, -10f, 9f, -4f, 0f),
                    ObjectAnimator.ofFloat(sDog, "scaleX", 1f, 1.12f, 0.98f, 1f),
                    ObjectAnimator.ofFloat(sDog, "scaleY", 1f, 1.12f, 0.98f, 1f));
            set.setDuration(650);
        } else if ("sad".equals(mood)) {
            set.playTogether(
                    ObjectAnimator.ofFloat(sDog, "rotation", 0f, 7f, -5f, 0f),
                    ObjectAnimator.ofFloat(sDog, "scaleX", 1f, 0.9f, 1f),
                    ObjectAnimator.ofFloat(sDog, "scaleY", 1f, 0.9f, 1f));
            set.setDuration(520);
        } else {
            set.playTogether(
                    ObjectAnimator.ofFloat(sDog, "rotation", 0f, -6f, 6f, -4f, 4f, 0f),
                    ObjectAnimator.ofFloat(sDog, "scaleX", 1f, 1.035f, 1f),
                    ObjectAnimator.ofFloat(sDog, "scaleY", 1f, 1.035f, 1f));
            set.setDuration(900);
        }
        set.setInterpolator(new OvershootInterpolator(1.6f));
        set.start();
    }

    private static View debtCard(Activity a, LinearLayout list, JSONObject d, int index) {
        final long id = d.optLong("id", 0);
        String text = d.optString("text", "");
        LinearLayout card = Ui.card(a);
        card.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView num = Ui.text(a, String.valueOf(index + 1), 13, ThemeManager.accent(a), true);
        num.setGravity(Gravity.CENTER);
        num.setBackground(Ui.round(a, ThemeManager.light(a), 12));
        top.addView(num, new LinearLayout.LayoutParams(Ui.dp(a, 34), Ui.dp(a, 34)));

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(a, 12), 0, 0, 0);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = Ui.text(a, text, 15, Ui.TEXT, false);
        t.setLineSpacing(Ui.dp(a, 2), 1f);
        col.addView(t);
        String subject = d.optString("subject", "");
        if (!subject.isEmpty()) {
            TextView sb = Ui.text(a, subject, 11, ThemeManager.accent(a), true);
            sb.setBackground(Ui.round(a, ThemeManager.light(a), 10));
            sb.setPadding(Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 8), Ui.dp(a, 4));
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sbLp.topMargin = Ui.dp(a, 6);
            sb.setLayoutParams(sbLp);
            col.addView(sb);
        }
        col.addView(Ui.text(a, "Долг ждёт решения", 10, Ui.SECONDARY, false));
        top.addView(col);
        card.addView(top);

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, Ui.dp(a, 12), 0, 0);

        TextView fix = Ui.text(a, "✓  Исправлено", 13, Ui.GREEN, true);
        fix.setGravity(Gravity.CENTER);
        fix.setBackground(Ui.round(a, 0x2242B883, 12));
        fix.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
        fix.setOnClickListener(v -> startPixelBurst(a, list, card, id));
        Ui.pressFx(fix);
        actions.addView(fix, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(actions);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(a, 10);
        card.setLayoutParams(lp);
        return card;
    }

    private static void showAdd(final Activity a, final LinearLayout list) {
        Toast.makeText(a, "Загружаем предметы…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final JSONArray subs = loadSubjectsFromSgo(a);
            a.runOnUiThread(() -> showAddDialog(a, list, subs));
        }).start();
    }

    private static JSONArray loadSubjectsFromSgo(Activity a) {
        JSONArray subs = null;
        final long sid = Store.getLong(a, "studentId", -1);
        try {
            String base = Store.base(a);
            String token = Store.get(a, "token", "");
            JSONArray edu = SgoApi.education(base, token, sid);
            long yearId = edu.optJSONObject(0) != null
                    ? edu.optJSONObject(0).optJSONObject("schoolyear").optLong("id", 0) : 0;
            subs = SgoApi.subjects(base, token, sid, yearId);
        } catch (Exception ignored) {
        }
        if (subs == null || subs.length() == 0) {
            try {
                subs = new JSONArray(Store.get(a, "subjects_" + sid, "[]"));
            } catch (Exception ignored) {
            }
        }
        return subs == null ? new JSONArray() : subs;
    }

    private static void showAddDialog(final Activity a, final LinearLayout list, final JSONArray subs) {
        final String[] names = new String[subs.length() + 1];
        final long[] ids = new long[subs.length() + 1];
        names[0] = "Без предмета";
        for (int i = 0; i < subs.length(); i++) {
            JSONObject s = subs.optJSONObject(i);
            String n = s == null ? "Предмет" : s.optString("name", s.optString("subjectName", "Предмет")).trim();
            names[i + 1] = n.isEmpty() ? "Предмет" : n;
            ids[i + 1] = s == null ? 0 : s.optLong("id", s.optLong("subjectId", 0));
        }
        final int[] chosen = {0};

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 22), Ui.dp(a, 10), Ui.dp(a, 22), Ui.dp(a, 4));

        final EditText input = new EditText(a);
        input.setHint("Например: сдать историю до пятницы");
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.SECONDARY);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        box.addView(input);

        TextView label = Ui.text(a, "Предмет (необязательно)", 11, Ui.SECONDARY, true);
        label.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 4));
        box.addView(label);

        final TextView pick = Ui.text(a, names[0], 13, Ui.TEXT, true);
        pick.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        pick.setBackground(Ui.round(a, 0xFFF0EAD8, 12));
        pick.setOnClickListener(v -> new AlertDialog.Builder(a)
                .setTitle("Предмет")
                .setSingleChoiceItems(names, chosen[0], (d, which) -> {
                    chosen[0] = which;
                    pick.setText(names[which]);
                    d.dismiss();
                })
                .setNegativeButton("Отмена", null)
                .show());
        box.addView(pick);

        final AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("Новый долг")
                .setView(box)
                .setPositiveButton("Добавить", null)
                .setNegativeButton("Отмена", null)
                .create();
        dlg.setOnShowListener(d -> {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String text = input.getText().toString().trim();
                if (text.isEmpty()) {
                    input.setError("Напиши, что нужно исправить");
                    return;
                }
                try {
                    JSONArray arr = load(a);
                    JSONObject item = new JSONObject();
                    final long newId = System.currentTimeMillis();
                    item.put("id", newId);
                    item.put("text", text);
                    if (chosen[0] > 0) {
                        item.put("subject", names[chosen[0]]);
                        item.put("subjectId", ids[chosen[0]]);
                    }
                    arr.put(item);
                    Store.set(a, KEY, arr.toString());
                    dlg.dismiss();
                    render(a, list, newId, "🎉 Записал! Ещё один долг — теперь не забудется.");
                } catch (Exception e) {
                    Toast.makeText(a, "Не получилось сохранить", Toast.LENGTH_SHORT).show();
                }
            });
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ThemeManager.accent(a));
            dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ThemeManager.accent(a));
            dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            input.requestFocus();
        });
        dlg.show();
    }

    private static void animateIn(Activity a, View v) {
        v.setAlpha(0f);
        v.setScaleX(0.88f);
        v.setScaleY(0.88f);
        v.setTranslationY(-Ui.dp(a, 18));
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(430).setInterpolator(new OvershootInterpolator(1.4f)).start();
    }

    private static void startPixelBurst(final Activity a, final LinearLayout list,
                                       final View card, final long id) {
        if (card == null) return;
        if (card.getWidth() <= 0 || card.getHeight() <= 0) {
            removeDebt(a, id);
            render(a, list, -1, "✨ Готово! Минус один долг.");
            return;
        }
        Bitmap src = Bitmap.createBitmap(card.getWidth(), card.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(src);
        card.draw(cv);
        final View content = a.findViewById(android.R.id.content);
        if (!(content instanceof FrameLayout)) {
            src.recycle();
            removeDebt(a, id);
            render(a, list, -1, "✨ Готово! Минус один долг.");
            return;
        }
        FrameLayout root = (FrameLayout) content;
        int[] loc = new int[2], rloc = new int[2];
        card.getLocationInWindow(loc);
        content.getLocationInWindow(rloc);
        final PixelBurstView burst = new PixelBurstView(a, src);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(card.getWidth(), card.getHeight());
        lp.leftMargin = loc[0] - rloc[0];
        lp.topMargin = loc[1] - rloc[1];
        burst.setEndAction(() -> {
            root.removeView(burst);
            src.recycle();
            removeDebt(a, id);
            Toast.makeText(a, "Долг исправлен", Toast.LENGTH_SHORT).show();
            render(a, list, -1, "✨ Готово! Минус один долг.");
        });
        root.addView(burst, lp);
        card.setVisibility(View.INVISIBLE);
        burst.start();
    }

    private static void removeDebt(Activity a, long id) {
        JSONArray old = load(a);
        JSONArray out = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject d = old.optJSONObject(i);
            if (d == null) continue;
            if (d.optLong("id", 0) == id) continue;
            out.put(d);
        }
        Store.set(a, KEY, out.toString());
    }

    private static JSONArray load(Activity a) {
        try {
            String raw = Store.get(a, KEY, "[]");
            if (raw != null && !raw.isEmpty()) return new JSONArray(raw);
        } catch (Exception ignored) {
        }
        return new JSONArray();
    }

    /** Оригинальный пиксельный пёс-маскот (не копия чужого спрайта). */
    static class MascotView extends View {
        private final Paint p = new Paint();
        private final int accent;
        private float tailPhase = 0f;
        private boolean blinking = false;
        private ValueAnimator tailAnim;

        private final Runnable blinkTask = new Runnable() {
            @Override
            public void run() {
                if (!isAttachedToWindow()) return;
                blinking = true;
                invalidate();
                postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        blinking = false;
                        invalidate();
                        postDelayed(blinkTask, 2800);
                    }
                }, 150);
            }
        };

        MascotView(Context c) {
            super(c);
            setWillNotDraw(false);
            p.setAntiAlias(false);
            accent = ThemeManager.accent(c);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (tailAnim == null) {
                tailAnim = ValueAnimator.ofFloat(-1f, 1f);
                tailAnim.setDuration(620);
                tailAnim.setRepeatCount(ValueAnimator.INFINITE);
                tailAnim.setRepeatMode(ValueAnimator.REVERSE);
                tailAnim.addUpdateListener(a -> {
                    tailPhase = (Float) a.getAnimatedValue();
                    invalidate();
                });
            }
            tailAnim.start();
            removeCallbacks(blinkTask);
            postDelayed(blinkTask, 2200);
        }

        @Override
        protected void onDetachedFromWindow() {
            if (tailAnim != null) tailAnim.cancel();
            removeCallbacks(blinkTask);
            blinking = false;
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float r = Math.min(w, h) * 0.48f;
            p.setColor(0xFFFFF0B5);
            p.setStyle(Paint.Style.FILL);
            canvas.drawCircle(w / 2f, h / 2f, r, p);

            float g = Math.min(w, h) / 20f;
            float ox = (w - 20 * g) / 2f, oy = (h - 20 * g) / 2f;

            p.setColor(0x22000000);
            canvas.drawRect(ox + 5 * g, oy + 19 * g, ox + 15 * g, oy + 20 * g, p);

            int white = 0xFFFFFFFF, ink = 0xFF2B2118;
            int cream = 0xFFE8D9AD;
            int wag = Math.round(tailPhase);
            // Чёрная обводка всего силуэта: рисуем её под белыми частями.
            rect(canvas, ox, oy, g, 15, 10 + wag, 4, 4, ink);
            rect(canvas, ox, oy, g, 16, 9 + wag, 4, 4, ink);
            rect(canvas, ox, oy, g, 5, 16, 5, 4, ink);
            rect(canvas, ox, oy, g, 10, 16, 5, 4, ink);
            rect(canvas, ox, oy, g, 4, 12, 12, 7, ink);
            rect(canvas, ox, oy, g, 1, 3, 5, 8, ink);
            rect(canvas, ox, oy, g, 14, 3, 5, 8, ink);
            rect(canvas, ox, oy, g, 3, 3, 14, 12, ink);
            // хвост и лапы (хвост виляет)
            rect(canvas, ox, oy, g, 16, 11 + wag, 2, 2, white);
            rect(canvas, ox, oy, g, 17, 10 + wag, 2, 2, white);
            rect(canvas, ox, oy, g, 6, 17, 3, 2, white);
            rect(canvas, ox, oy, g, 11, 17, 3, 2, white);
            // туловище
            rect(canvas, ox, oy, g, 5, 13, 10, 5, white);
            // висячие уши
            rect(canvas, ox, oy, g, 2, 4, 3, 6, white);
            rect(canvas, ox, oy, g, 15, 4, 3, 6, white);
            rect(canvas, ox, oy, g, 3, 6, 1, 3, cream);
            rect(canvas, ox, oy, g, 16, 6, 1, 3, cream);
            rect(canvas, ox, oy, g, 3, 7, 1, 1, 0xFFFFC4C9);
            rect(canvas, ox, oy, g, 16, 7, 1, 1, 0xFFFFC4C9);
            // голова
            rect(canvas, ox, oy, g, 4, 4, 12, 10, white);
            // внутренние тени — без изменения силуэта
            rect(canvas, ox, oy, g, 4, 12, 2, 1, cream);
            rect(canvas, ox, oy, g, 14, 12, 2, 1, cream);
            rect(canvas, ox, oy, g, 14, 15, 1, 2, cream);
            rect(canvas, ox, oy, g, 8, 17, 1, 2, cream);
            rect(canvas, ox, oy, g, 13, 17, 1, 2, cream);
            // щёчки
            rect(canvas, ox, oy, g, 5, 10, 1, 1, 0xFFFFC4C9);
            rect(canvas, ox, oy, g, 14, 10, 1, 1, 0xFFFFC4C9);
            // глаза (без бликов, чтобы морда была доброй); моргают
            int eh = blinking ? 1 : 2;
            rect(canvas, ox, oy, g, 7, blinking ? 9 : 8, 2, eh, ink);
            rect(canvas, ox, oy, g, 13, blinking ? 9 : 8, 2, eh, ink);
            // нос
            rect(canvas, ox, oy, g, 10, 11, 2, 1, ink);
            // улыбка и язык
            rect(canvas, ox, oy, g, 9, 12, 1, 1, ink);
            rect(canvas, ox, oy, g, 12, 12, 1, 1, ink);
            rect(canvas, ox, oy, g, 10, 12, 2, 3, 0xFFE86A6A);
            // ошейник с биркой
            rect(canvas, ox, oy, g, 5, 13, 10, 1, accent);
            rect(canvas, ox, oy, g, 10, 14, 2, 2, 0xFFFFD65A);
            rect(canvas, ox, oy, g, 10, 14, 1, 1, 0xFFFFF3B8);
        }

        private void rect(Canvas c, float ox, float oy, float g, int x, int y, int w, int h, int color) {
            p.setColor(color);
            c.drawRect(ox + x * g, oy + y * g, ox + (x + w) * g, oy + (y + h) * g, p);
        }
    }

    /** Карточка долга рассыпается на квадратные пиксели и разлетается. */
    static class PixelBurstView extends View {
        private static class P {
            float x, y, vx, vy, g, size, delay;
            int color;
        }

        private final ArrayList<P> particles = new ArrayList<>();
        private final Paint p = new Paint();
        private final ValueAnimator anim;
        private float progress = 0f;
        private Runnable endAction;

        PixelBurstView(Context c, Bitmap source) {
            super(c);
            p.setAntiAlias(false);
            setWillNotDraw(false);
            int w = source.getWidth(), h = source.getHeight();
            int cell = Math.max(8, Ui.dp(c, 7));
            Random rnd = new Random();
            for (int y = 0; y < h; y += cell) {
                for (int x = 0; x < w; x += cell) {
                    int cx = Math.min(w - 1, x + cell / 2);
                    int cy = Math.min(h - 1, y + cell / 2);
                    int color = source.getPixel(cx, cy);
                    if (Color.alpha(color) < 30) continue;
                    P part = new P();
                    part.x = x;
                    part.y = y;
                    part.size = cell + 1f;
                    part.color = color;
                    float dir = (x < w / 2) ? -1f : 1f;
                    part.vx = dir * (0.15f + rnd.nextFloat() * 0.75f) * w + (rnd.nextFloat() - 0.5f) * w * 0.35f;
                    part.vy = -(0.2f + rnd.nextFloat() * 0.9f) * h;
                    part.g = (1.2f + rnd.nextFloat() * 0.9f) * h;
                    part.delay = rnd.nextFloat() * 0.16f;
                    particles.add(part);
                }
            }
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(820);
            anim.addUpdateListener(v -> {
                progress = (Float) v.getAnimatedValue();
                invalidate();
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    if (endAction != null) endAction.run();
                }
            });
        }

        void setEndAction(Runnable r) {
            endAction = r;
        }

        void start() {
            anim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            for (P part : particles) {
                float tt = (progress - part.delay) / Math.max(0.01f, 1f - part.delay);
                if (tt < 0f) tt = 0f;
                if (tt > 1f) continue;
                float x = part.x + part.vx * tt;
                float y = part.y + part.vy * tt + 0.5f * part.g * tt * tt;
                float size = part.size * (1f - 0.78f * tt);
                p.setColor(part.color);
                p.setAlpha(Math.max(0, Math.round(255 * (1f - tt * tt))));
                canvas.drawRect(x, y, x + size, y + size, p);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim.isStarted()) anim.cancel();
            super.onDetachedFromWindow();
        }
    }
}
