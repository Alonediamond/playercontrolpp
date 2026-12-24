package com.alonediamond.playercontrolpp.util;

import net.sourceforge.pinyin4j.PinyinHelper;
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat;
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType;
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType;
import net.sourceforge.pinyin4j.format.exception.BadHanyuPinyinOutputFormatCombination;

import java.util.Objects;

/** 对比旧搜索实际读取的首音，未收录的字也必须保持空值。 */
public final class PinyinTableRegression {
    private PinyinTableRegression() {}

    public static void verify() {
        HanyuPinyinOutputFormat format = new HanyuPinyinOutputFormat();
        format.setToneType(HanyuPinyinToneType.WITHOUT_TONE);
        format.setVCharType(HanyuPinyinVCharType.WITH_V);
        int mapped = 0;
        try {
            for (int code = 0; code <= Character.MAX_VALUE; code++) {
                char character = (char) code;
                String expected = null;
                if (Character.UnicodeScript.of(character) == Character.UnicodeScript.HAN) {
                    String[] readings = PinyinHelper.toHanyuPinyinStringArray(character, format);
                    if (readings != null && readings.length > 0 && !readings[0].isEmpty()) {
                        expected = readings[0];
                        mapped++;
                    }
                }
                String actual = PinyinTable.reading(character);
                if (!Objects.equals(expected, actual)) {
                    throw new AssertionError("首音不符 U+%04X %s / %s".formatted(code, expected, actual));
                }
            }
        } catch (BadHanyuPinyinOutputFormatCombination error) {
            throw new AssertionError(error);
        }
        if (mapped != 20378) throw new AssertionError("pinyin4j 2.5.1 首音覆盖数变化 " + mapped);
    }
}
