import net.sourceforge.pinyin4j.PinyinHelper;
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat;
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType;
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** 保留原搜索逐个 Java char 取首音的规则，覆盖资源包和其他模组提供的显示名。 */
public final class GeneratePinyinTable {
    public static void main(String[] args) throws Exception {
        HanyuPinyinOutputFormat format = new HanyuPinyinOutputFormat();
        format.setToneType(HanyuPinyinToneType.WITHOUT_TONE);
        format.setVCharType(HanyuPinyinVCharType.WITH_V);

        Map<String, StringBuilder> groups = new TreeMap<>();
        for (int code = 0; code <= Character.MAX_VALUE; code++) {
            if (Character.UnicodeScript.of(code) != Character.UnicodeScript.HAN) continue;
            String[] readings = PinyinHelper.toHanyuPinyinStringArray((char) code, format);
            if (readings != null && readings.length > 0 && !readings[0].isEmpty()) {
                groups.computeIfAbsent(readings[0], ignored -> new StringBuilder()).append((char) code);
            }
        }
        if (groups.isEmpty()) throw new IllegalStateException("Empty pinyin dictionary");

        Path output = Path.of(args[0]);
        Files.createDirectories(output.getParent());
        try (BufferedWriter writer = Files.newBufferedWriter(output)) {
            writer.write("# Generated with pinyin4j 2.5.1 (https://github.com/belerweb/pinyin4j)\n");
            for (Map.Entry<String, StringBuilder> group : groups.entrySet()) {
                writer.write(group.getKey() + " " + group.getValue() + "\n");
            }
        }
    }
}
