package com.alonediamond.playercontrolpp.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 每个列表持有一份搜索缓存，换语言或关闭界面后可随列表释放。 */
public final class PinyinTextSearch {
    private record Term(String text, String normalized) {}
    private record Spelling(String full, String initials) {}

    private final Map<String, Spelling> spellings = new HashMap<>();
    private final List<Term> terms = new ArrayList<>();
    private String lastQuery;

    public boolean matches(String query, String displayName, String englishKey) {
        if (query == null || query.isBlank()) return true;
        if (!query.equals(lastQuery)) prepareQuery(query);
        if (terms.isEmpty()) return true;

        String name = displayName == null ? "" : displayName;
        String lowerName = name.toLowerCase(Locale.ROOT);
        String key = englishKey == null ? "" : englishKey.toLowerCase(Locale.ROOT);
        for (Term term : terms) {
            if (lowerName.contains(term.text()) || key.contains(term.text())) return true;
            if (!term.normalized().isEmpty()) {
                Spelling pinyin = spellings.computeIfAbsent(name, PinyinTextSearch::toPinyin);
                if (pinyin.full().contains(term.normalized()) || pinyin.initials().contains(term.normalized())) return true;
            }
        }
        return false;
    }

    // malilib 逐行调用匹配函数，同一查询只拆分一次“或”条件。
    private void prepareQuery(String query) {
        lastQuery = query;
        terms.clear();
        if (normalize(query).isEmpty()) return;
        for (String alternative : query.split("\\|")) {
            String text = alternative.strip().toLowerCase(Locale.ROOT);
            if (!text.isEmpty()) terms.add(new Term(text, normalize(text)));
        }
    }

    private static Spelling toPinyin(String name) {
        StringBuilder full = new StringBuilder();
        StringBuilder initials = new StringBuilder();
        for (char c : name.toCharArray()) {
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                String reading = PinyinTable.reading(c);
                if (reading != null) {
                    full.append(reading);
                    initials.append(reading.charAt(0));
                }
            } else if (Character.isLetterOrDigit(c)) {
                String part = String.valueOf(c).toLowerCase(Locale.ROOT);
                full.append(part);
                initials.append(part);
            }
        }
        return new Spelling(full.toString(), initials.toString());
    }

    private static String normalize(String text) {
        StringBuilder result = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (Character.isLetterOrDigit(c)) result.append(c);
        }
        return result.toString();
    }
}
