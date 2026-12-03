package ru.sgo.diary;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Туториал поверх экрана: затемнение, «подсветка» нужного элемента
 * скруглённым вырезом (с мягким свечением) и карточка-подсказка.
 */
public class TutorialOverlay extends FrameLayout {

    private static class Step {
        final String title;
        final String text;
        final int targetId;

        Step(String title, String text, int targetId) {
            this.title = title;
            this.text = text;
            this.targetId = targetId;
        }
    }

    private final Activity activity;
    private final List<Step> steps = new ArrayList<>();
    private int index = 0;

    private final RectF hole = new RectF();
    private final Paint dim = new Paint();
    private final Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

    private LinearLayout card;
    private TextView titleView;
    private TextView textView;
    private TextView progressView;
    private TextView nextButton;
    private int accent;

    public static void show(Activity activity) {
        new TutorialOverlay(activity).attach();
    }

    private TutorialOverlay(Activity activity) {
        super(activity);
        this.activity = activity;
        accent = ThemeManager.accent(activity);
        setWillNotDraw(false);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setClickable(true);
        setBackgroundColor(Color.TRANSPARENT);

        steps.add(new Step("Добро пожаловать в FreshSGO",
                "Это ваш школьный дневник. Неделя листается стрелками или свайпом, "
                        + "а день можно свернуть тапом по заголовку.", R.id.navDiary));
        steps.add(new Step("Оценки и их вес",
                "Нажмите на оценку в дневнике — откроется её вес, дата, тип задания и само "
                        + "задание. Средний балл считается с учётом веса.", R.id.navMarks));
        steps.add(new Step("Калькулятор прогноза",
                "В разделе «Оценки» нажмите на предмет: прогноз, песочница с выбором веса "
                        + "и матрица исходов до следующей оценки.", R.id.navMarks));
        steps.add(new Step("Объявления",
                "Здесь объявления только вашей школы: новые сверху, раскрываются тапом.",
                R.id.navAnn));
        steps.add(new Step("Почта",
                "В почте можно читать письма и писать учителям и одноклассникам.",
                R.id.navMail));
        steps.add(new Step("Профиль и темы",
                "Тап по аватару открывает профиль: смена темы, сообщение об ошибке, "
                        + "справка и повторный запуск туториала.", R.id.avatar));

        buildCard();
    }

    private void buildCard() {
        card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(activity, 0xFFFFFFFF, 22));
        int pad = Ui.dp(activity, 18);
        card.setPadding(pad, pad, pad, Ui.dp(activity, 10));

        titleView = Ui.text(activity, "", 17, Ui.TEXT, true);
        card.addView(titleView);

        textView = Ui.text(activity, "", 14, Ui.TEXT, false);
        textView.setPadding(0, Ui.dp(activity, 8), 0, 0);
        textView.setLineSpacing(Ui.dp(activity, 2), 1f);
        card.addView(textView);

        progressView = Ui.text(activity, "", 11, ThemeManager.dark(activity), true);
        progressView.setPadding(0, Ui.dp(activity, 10), 0, 0);
        card.addView(progressView);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 10), 0, 0);

        TextView skip = Ui.text(activity, "Пропустить", 14, Ui.SECONDARY, true);
        skip.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 10), Ui.dp(activity, 8), Ui.dp(activity, 10));
        skip.setOnClickListener(v -> dismiss());
        row.addView(skip);

        nextButton = Ui.text(activity, "Далее", 14, ThemeManager.dark(activity), true);
        nextButton.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10));
        nextButton.setOnClickListener(v -> {
            if (index >= steps.size() - 1) {
                dismiss();
            } else {
                index++;
                showStep();
            }
        });
        row.addView(nextButton);
        card.addView(row);

        addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void attach() {
        activity.addContentView(this, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        post(() -> {
            card.setAlpha(0f);
            showStep();
        });
    }

    private void showStep() {
        final Step step = steps.get(index);
        titleView.setText(step.title);
        textView.setText(step.text);
        progressView.setText((index + 1) + " из " + steps.size());
        nextButton.setText(index == steps.size() - 1 ? "Понятно" : "Далее");

        View target = activity.findViewById(step.targetId);
        RectF to = targetRect(target);

        card.animate().alpha(0f).setDuration(120).start();
        final RectF from = new RectF(hole);
        final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f).setDuration(320);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            hole.left = from.left + (to.left - from.left) * t;
            hole.top = from.top + (to.top - from.top) * t;
            hole.right = from.right + (to.right - from.right) * t;
            hole.bottom = from.bottom + (to.bottom - from.bottom) * t;
            layoutCard();
            invalidate();
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                card.animate().alpha(1f).setDuration(180).start();
            }
        });
        if (hole.isEmpty()) {
            hole.set(to);
            layoutCard();
            card.animate().alpha(1f).setDuration(200).start();
            invalidate();
        } else {
            animator.start();
        }

        card.setTranslationY(Ui.dp(activity, 6));
        card.animate().translationY(0f).setDuration(220).start();
    }

    private RectF targetRect(View target) {
        if (target == null) {
            return new RectF(getWidth() / 4f, getHeight() / 2f - 60,
                    getWidth() * 3 / 4f, getHeight() / 2f + 60);
        }
        int[] loc = new int[2];
        int[] own = new int[2];
        target.getLocationOnScreen(loc);
        getLocationOnScreen(own);
        float left = loc[0] - own[0];
        float top = loc[1] - own[1];
        float pad = Ui.dp(activity, 6);
        return new RectF(left - pad, top - pad,
                left + target.getWidth() + pad, top + target.getHeight() + pad);
    }

    private void layoutCard() {
        int margin = Ui.dp(activity, 20);
        int width = getWidth() - margin * 2;
        if (width <= 0) {
            return;
        }
        card.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int cardHeight = card.getMeasuredHeight();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
        lp.width = width;
        lp.leftMargin = margin;
        lp.gravity = Gravity.TOP;
        float y;
        if (hole.centerY() < getHeight() / 2f) {
            y = hole.bottom + Ui.dp(activity, 16);
        } else {
            y = hole.top - cardHeight - Ui.dp(activity, 16);
        }
        y = Math.max(Ui.dp(activity, 16), Math.min(y, getHeight() - cardHeight - Ui.dp(activity, 16)));
        lp.topMargin = (int) y;
        card.setLayoutParams(lp);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (hole.isEmpty()) {
            return;
        }
        float radius = Ui.dp(activity, 20);

        dim.setColor(0x99000000);
        canvas.drawColor(0x99000000);
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        canvas.drawRoundRect(hole, radius, radius, clear);
        clear.setXfermode(null);

        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeWidth(Ui.dp(activity, 10));
        glow.setColor((accent & 0x00FFFFFF) | 0x33000000);
        canvas.drawRoundRect(hole, radius, radius, glow);
        glow.setStrokeWidth(Ui.dp(activity, 4));
        glow.setColor((accent & 0x00FFFFFF) | 0x88000000);
        canvas.drawRoundRect(hole, radius, radius, glow);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Ui.dp(activity, 2));
        stroke.setColor(accent);
        canvas.drawRoundRect(hole, radius, radius, stroke);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return true;
    }

    private void dismiss() {
        if (getParent() instanceof ViewGroup) {
            ((ViewGroup) getParent()).removeView(this);
        }
    }
}
