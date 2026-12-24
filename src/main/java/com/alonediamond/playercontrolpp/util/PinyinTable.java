package com.alonediamond.playercontrolpp.util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** 首次按拼音搜索时才读表。同音字共享同一个字符串，查表无需分词或转换声调。 */
final class PinyinTable {
    private static final String RESOURCE = "/assets/playercontrolpp/pinyin.txt";
    private static final String[] READINGS = load();

    private PinyinTable() {}

    static String reading(char character) {
        return READINGS[character];
    }

    private static String[] load() {
        String[] readings = new String[Character.MAX_VALUE + 1];
        try (InputStream input = PinyinTable.class.getResourceAsStream(RESOURCE)) {
            if (input == null) throw new IOException("Missing " + RESOURCE);
            BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("#")) continue;
                int separator = line.indexOf(' ');
                if (separator <= 0 || separator == line.length() - 1) {
                    throw new IOException("Invalid pinyin group in " + RESOURCE);
                }
                String syllable = line.substring(0, separator);
                for (int index = separator + 1; index < line.length(); index++) {
                    readings[line.charAt(index)] = syllable;
                }
            }
        } catch (IOException error) {
            Arrays.fill(readings, null);
            ModLog.warn("拼音表读取失败，仍可按显示名和英文键搜索", error);
        }
        return readings;
    }
}
