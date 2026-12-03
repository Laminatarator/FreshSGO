package ru.sgo.diary;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Проверка, что объявление относится к школе/организации, к которой привязан аккаунт.
 *
 * Сравниваем несколько источников:
 *  - числовые id (schoolId / organizationId / orgId / author.*), с сохранёнными schoolId и orgId;
 *  - названия школы (schoolName / organizationName / author.*), с сохранённым названием
 *    и организациями из профиля.
 *
 * Название сравнивается строго: сначала нормализованное равенство, затем совпадение номера
 * школы и типа учреждения (школа / лицей / гимназия). Это исключает ложные совпадения
 * вроде «МОУ СШ № 3» ⊂ «МОУ СШ № 30».
 */
public final class SchoolFilter {

    private static final String TAG = "SGO";

    private static final Pattern NUMBER_PATTERN = Pattern.compile("(?:№|N|#)\\s*(\\d{1,4})");
    private static final Pattern TRAILING_NUMBER = Pattern.compile("(\\d{1,4})\\s*$");

    private SchoolFilter() {
    }

    /** true — объявление показываем; false — это объявление другой школы. */
    public static boolean matches(Context c, JSONObject a) {
        if (a == null) {
            return false;
        }
        long schoolId = Store.getInt(c, "schoolId", 0);
        long orgId = Store.getLong(c, "orgId", 0);
        Set<Long> myIds = new LinkedHashSet<>();
        if (schoolId > 0) {
            myIds.add(schoolId);
        }
        if (orgId > 0) {
            myIds.add(orgId);
        }

        Set<String> myNames = new LinkedHashSet<>();
        addName(myNames, Store.get(c, "schoolOrgName", ""));
        addName(myNames, Store.get(c, "schoolName", ""));
        collectProfileNames(c, myNames);
        collectProfileIds(c, myIds);

        // 1. Числовые id из объявления.
        Set<Long> annIds = new LinkedHashSet<>();
        collectIds(a, annIds);
        boolean idMatch = false;
        for (Long id : annIds) {
            if (myIds.contains(id)) {
                idMatch = true;
                break;
            }
        }
        if (idMatch) {
            return true;
        }

        // 2. Названия школы (могут быть единственным признаком).
        Set<String> annNames = new LinkedHashSet<>();
        collectNames(a, annNames);
        boolean nameMatch = false;
        if (!myNames.isEmpty()) {
            for (String ann : annNames) {
                for (String mine : myNames) {
                    if (sameSchool(ann, mine)) {
                        nameMatch = true;
                        break;
                    }
                }
                if (nameMatch) {
                    break;
                }
            }
        }
        if (nameMatch) {
            return true;
        }

        boolean hasEvidence = !annIds.isEmpty() || !annNames.isEmpty();
        boolean weKnowSchool = !myIds.isEmpty() || !myNames.isEmpty();
        if (!hasEvidence || !weKnowSchool) {
            // Сервер не отдал организацию объявления или мы ещё не знаем свою —
            // скрывать нечего проверять, оставляем.
            return true;
        }
        Log.d(TAG, "announcement skipped: " + describe(a)
                + " | mine ids=" + myIds + " names=" + myNames);
        return false;
    }

    private static void collectIds(JSONObject a, Set<Long> out) {
        String[] keys = {"schoolId", "schoolID", "organizationId", "organizationID",
                "orgId", "educationOrganizationId", "educationOrganizationID"};
        for (String key : keys) {
            long v = a.optLong(key, 0);
            if (v > 0) {
                out.add(v);
            }
        }
        addNestedId(a.optJSONObject("school"), out);
        addNestedId(a.optJSONObject("organization"), out);
        JSONObject author = a.optJSONObject("author");
        if (author != null) {
            // id автора — это id пользователя, а не школы! Берём только организацию.
            addAuthorOrganizationId(author, out);
            addNestedId(author.optJSONObject("school"), out);
            addNestedId(author.optJSONObject("organization"), out);
        }
    }

    private static void addAuthorOrganizationId(JSONObject author, java.util.Set<Long> out) {
        for (String key : new String[]{"schoolId", "organizationId", "orgId"}) {
            long v = author.optLong(key, 0);
            if (v > 0) {
                out.add(v);
            }
        }
    }

    private static void addNestedId(JSONObject o, Set<Long> out) {
        if (o == null) {
            return;
        }
        String[] keys = {"id", "schoolId", "organizationId", "orgId"};
        for (String key : keys) {
            long v = o.optLong(key, 0);
            if (v > 0) {
                out.add(v);
            }
        }
    }

    private static void collectNames(JSONObject a, Set<String> out) {
        String[] keys = {"schoolName", "organizationName", "schoolTitle",
                "organizationTitle", "educationOrganizationName"};
        for (String key : keys) {
            addName(out, a.optString(key, ""));
        }
        addNestedName(a.optJSONObject("school"), out);
        addNestedName(a.optJSONObject("organization"), out);
        JSONObject author = a.optJSONObject("author");
        if (author != null) {
            addNestedName(author.optJSONObject("school"), out);
            addNestedName(author.optJSONObject("organization"), out);
            addName(out, author.optString("schoolName", ""));
            addName(out, author.optString("organizationName", ""));
        }
    }

    private static void addNestedName(JSONObject o, Set<String> out) {
        if (o == null) {
            return;
        }
        for (String key : new String[]{"name", "shortName", "fullName", "title"}) {
            addName(out, o.optString(key, ""));
        }
    }

    private static void addName(Set<String> out, String name) {
        String n = normalize(name);
        if (n.length() < 3 || "null".equals(n) || "undefined".equals(n) || "none".equals(n)) {
            return;
        }
        if (!out.contains(n)) {
            out.add(n);
        }
    }

    private static void collectProfileNames(Context c, Set<String> out) {
        try {
            JSONObject profile = new JSONObject(Store.get(c, "profileJson", ""));
            JSONArray orgs = profile.optJSONArray("organizations");
            if (orgs == null) {
                return;
            }
            for (int i = 0; i < orgs.length(); i++) {
                JSONObject item = orgs.optJSONObject(i);
                JSONObject org = item == null ? null : item.optJSONObject("organization");
                if (org == null) {
                    continue;
                }
                addName(out, org.optString("name", ""));
                addName(out, org.optString("shortName", ""));
            }
        } catch (Exception ignored) {
        }
    }

    private static void collectProfileIds(Context c, Set<Long> out) {
        try {
            JSONObject profile = new JSONObject(Store.get(c, "profileJson", ""));
            JSONArray orgs = profile.optJSONArray("organizations");
            if (orgs == null) {
                return;
            }
            for (int i = 0; i < orgs.length(); i++) {
                JSONObject item = orgs.optJSONObject(i);
                JSONObject org = item == null ? null : item.optJSONObject("organization");
                if (org != null) {
                    long id = org.optLong("id", 0);
                    if (id > 0) {
                        out.add(id);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    // ─────────────── сравнение названий ───────────────

    /**
     * true, если это одна и та же школа. Порядок проверок:
     *  1) нормализованные названия совпадают;
     *  2) совпадают номер и тип (школа/лицей/гимназия);
     *  3) одно название целиком содержит другое по словам (для длинных названий).
     */
    static boolean sameSchool(String a, String b) {
        String na = normalize(a);
        String nb = normalize(b);
        if (na.isEmpty() || nb.isEmpty()) {
            return false;
        }
        if (na.equals(nb)) {
            return true;
        }
        int numA = schoolNumber(na);
        int numB = schoolNumber(nb);
        String typeA = schoolType(na);
        String typeB = schoolType(nb);
        if (numA > 0 && numB > 0) {
            if (numA != numB) {
                return false;
            }
            if (!typeA.isEmpty() && !typeB.isEmpty() && !typeA.equals(typeB)) {
                return false;
            }
            return true;
        }
        if (!typeA.isEmpty() && !typeB.isEmpty() && !typeA.equals(typeB)) {
            return false;
        }
        return containsTokens(na, nb) || containsTokens(nb, na);
    }

    static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String n = s.toLowerCase(Locale.ROOT).replace('ё', 'е');
        n = n.replace('«', ' ').replace('»', ' ').replace('"', ' ')
                .replace('\'', ' ').replace('№', ' ');
        n = n.replaceAll("[^a-zа-я0-9]+", " ").trim();
        return n.replaceAll("\\s+", " ");
    }

    /** Номер школы: «№ 30», «N30», либо число в конце названия. */
    static int schoolNumber(String normalized) {
        Matcher m = NUMBER_PATTERN.matcher(normalized);
        if (m.find()) {
            return parseInt(m.group(1));
        }
        m = TRAILING_NUMBER.matcher(normalized);
        if (m.find()) {
            return parseInt(m.group(1));
        }
        return 0;
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;
        }
    }

    /** Тип учреждения: school / lyceum / gymnasium / college; пусто — неизвестно. */
    static String schoolType(String normalized) {
        if (normalized.contains("лицей") || normalized.contains("lyceum")) {
            return "lyceum";
        }
        if (normalized.contains("гимназ") || normalized.contains("gymnasium")) {
            return "gymnasium";
        }
        if (normalized.contains("школ") || normalized.contains("сош")
                || normalized.contains("сш") || normalized.contains("оош")
                || normalized.contains("school")) {
            return "school";
        }
        return "";
    }

    private static boolean containsTokens(String outer, String inner) {
        List<String> o = tokens(outer);
        List<String> i = tokens(inner);
        if (o.isEmpty() || i.isEmpty()) {
            return false;
        }
        if (o.size() < i.size()) {
            return false;
        }
        for (int start = 0; start + i.size() <= o.size(); start++) {
            boolean ok = true;
            for (int k = 0; k < i.size(); k++) {
                if (!o.get(start + k).equals(i.get(k))) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                return true;
            }
        }
        return false;
    }

    private static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        for (String part : s.split(" ")) {
            if (!part.isEmpty()) {
                out.add(part);
            }
        }
        return out;
    }

    /** Короткое описание для логов (без ФИО). */
    static String describe(JSONObject a) {
        Set<Long> ids = new LinkedHashSet<>();
        collectIds(a, ids);
        Set<String> names = new LinkedHashSet<>();
        collectNames(a, names);
        return "ids=" + ids + " names=" + names;
    }
}
