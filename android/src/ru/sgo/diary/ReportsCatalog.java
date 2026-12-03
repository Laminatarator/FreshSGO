package ru.sgo.diary;

import java.util.ArrayList;
import java.util.List;

/** Официальные отчёты «Сетевого города» (те же PDF, что на сайте). */
public final class ReportsCatalog {

    private static final String[] IDS = {
            "studenttotalmarks",
            "studentaveragemark",
            "studentaveragemarkdyn",
            "studentgrades",
            "studenttotal",
            "studentattendancegrades",
            "journalaccess",
            "parentinfoletter",
            "dopeducstudent"
    };

    private static final String[] TITLES = {
            "Итоговые отметки",
            "Средний балл",
            "Динамика среднего балла",
            "Отчёт об успеваемости ученика",
            "Отчёт об успеваемости и посещаемости",
            "Отчёт об успеваемости и посещаемости ученика",
            "Отчёт о доступе к классному журналу",
            "Информационное письмо для родителей",
            "Дополнительное образование ученика"
    };

    private static final String[] DESCRIPTIONS = {
            "Официальный PDF: отметки за учебные периоды и год",
            "Официальный PDF: средний балл за выбранный период",
            "Официальный PDF: динамика среднего балла по периодам",
            "Официальный PDF: все оценки с датами и заданиями",
            "Официальный PDF: успеваемость, пропуски, посещаемость",
            "Официальный PDF: оценки и посещаемость по предметам",
            "Официальный PDF: кто и когда открывал журнал",
            "Официальный PDF: готовое письмо родителям",
            "Официальный PDF: занятия дополнительного образования"
    };

    private ReportsCatalog() {
    }

    public static String[] ids() {
        return IDS.clone();
    }

    public static String[] titles() {
        return TITLES.clone();
    }

    public static String title(String id) {
        int i = indexOf(id);
        return i < 0 ? id : TITLES[i];
    }

    public static String description(String id) {
        int i = indexOf(id);
        return i < 0 ? "" : DESCRIPTIONS[i];
    }

    public static boolean isAvailable(String id) {
        return indexOf(id) >= 0;
    }

    public static List<String> availableIds() {
        List<String> out = new ArrayList<>();
        for (String id : IDS) {
            out.add(id);
        }
        return out;
    }

    public static int availableCount() {
        return IDS.length;
    }

    private static int indexOf(String id) {
        if (id == null) {
            return -1;
        }
        for (int i = 0; i < IDS.length; i++) {
            if (IDS[i].equals(id)) {
                return i;
            }
        }
        return -1;
    }
}
