package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.res.Resources;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words that must not be in a text of the application
 */
@RunWith(RobolectricTestRunner.class)
public class AppTextsTest {

    private static final List<Pattern> ENGLISH_MISTAKES = Arrays.asList(
            mistake("subway"),
            mistake("favorite"),
            mistake("\\b(kilo)?meters\\b"),
            mistake("\\bcenter"),
            mistake("\\bSKGT\\b"),
            mistake("\\bCUM\\b"),
            mistake("virtual boards?"));

    // "във" goes before a word that starts with "в" or "ф", "със" before "с" or "з"
    private static final List<Pattern> BULGARIAN_MISTAKES = Arrays.asList(
            mistake("СКГТ"),
            mistake("\\bSKGT\\b"),
            mistake("виртуалн\\p{L}* табл\\p{L}*"),
            mistake("(?<!\\p{L})кеш"),
            mistake("офлайн"),
            mistake("локално(то)? разписание"),
            mistake("(?<!\\p{L})в[\\s\"„“(]+[вф]\\p{L}*"),
            mistake("(?<!\\p{L})с[\\s\"„“(]+[сз]\\p{L}*"),
            mistake("(?<!\\p{L})във[\\s\"„“(]+(?![вф])\\p{L}+"),
            mistake("(?<!\\p{L})със[\\s\"„“(]+(?![сз])\\p{L}+"));

    @Test
    @Config(qualifiers = "en")
    public void englishTexts_haveNoWrongWord() throws Exception {
        assertNoMistake(ENGLISH_MISTAKES);
    }

    @Test
    @Config(qualifiers = "bg")
    public void bulgarianTexts_haveNoWrongWord() throws Exception {
        assertNoMistake(BULGARIAN_MISTAKES);
    }

    @Test
    @Config(qualifiers = "en")
    public void englishPhone_theNameOfTheApplicationIsInLatinLetters() {
        assertEquals("Sofbus 24", RuntimeEnvironment.getApplication().getString(R.string.app_name));
    }

    @Test
    @Config(qualifiers = "bg")
    public void bulgarianPhone_theNameOfTheApplicationIsInCyrillicLetters() {
        assertEquals("Софбус 24", RuntimeEnvironment.getApplication().getString(R.string.app_name));
    }

    private static void assertNoMistake(List<Pattern> mistakes) throws Exception {
        List<String> found = new ArrayList<>();
        for (Map.Entry<String, String> text : getTexts().entrySet()) {
            for (Pattern mistake : mistakes) {
                Matcher matcher = mistake.matcher(text.getValue());
                if (matcher.find()) {
                    found.add(text.getKey() + ": \"" + matcher.group() + "\"");
                }
            }
        }

        assertEquals("", String.join("\n", found));
    }

    /**
     * All strings and arrays of the application without the tags. The texts of the libraries are skipped
     */
    private static Map<String, String> getTexts() throws Exception {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        Map<String, String> texts = new LinkedHashMap<>();

        for (String name : getNames("strings.xml")) {
            Field field = R.string.class.getField(name);
            texts.put(name, removeTags(resources.getString(field.getInt(null))));
        }

        for (String name : getNames("arrays.xml")) {
            Field field = R.array.class.getField(name);
            texts.put(name, removeTags(String.join("\n", resources.getStringArray(field.getInt(null)))));
        }

        assertTrue("Texts: " + texts.size(), texts.size() > 300);
        return texts;
    }

    private static List<String> getNames(String file) throws IOException {
        String xml = new String(Files.readAllBytes(Paths.get("src/main/res/values", file)), StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile("<(?:string|string-array) name=\"(\\w+)\"").matcher(xml);
        List<String> names = new ArrayList<>();
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    private static String removeTags(String text) {
        return text.replaceAll("<br\\s*/?>|\\[img [^\\]]*]", " ").replaceAll("<[^>]*>", "");
    }

    private static Pattern mistake(String regex) {
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    /**
     * A tag that is opened last is closed first
     */
    @Test
    public void tags_areClosedInTheRightOrder() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String folder : new String[]{"values", "values-en"}) {
            String xml = new String(Files.readAllBytes(Paths.get("src/main/res", folder, "strings.xml")),
                    StandardCharsets.UTF_8);
            Matcher texts = Pattern.compile("<string name=\"(\\w+)\"[^>]*>\\s*<!\\[CDATA\\[(.*?)]]>", Pattern.DOTALL)
                    .matcher(xml);
            int count = 0;
            while (texts.find()) {
                count++;
                Deque<String> open = new ArrayDeque<>();
                Matcher tags = Pattern.compile("<(/?)(\\w+)[^>]*>").matcher(texts.group(2));
                boolean isRight = true;
                while (tags.find()) {
                    if (tags.group(1).isEmpty()) {
                        if (!"br".equals(tags.group(2))) {
                            open.push(tags.group(2));
                        }
                    } else {
                        isRight &= tags.group(2).equals(open.poll());
                    }
                }
                if (!isRight || !open.isEmpty()) {
                    wrong.add(folder + " " + texts.group(1));
                }
            }
            assertTrue(folder + ": " + count, count > 40);
        }

        assertEquals("", String.join("\n", wrong));
    }

    /**
     * The same thing has one name in both languages and on all screens
     */
    @Test
    @Config(qualifiers = "bg")
    public void bulgarianTexts_sayTheSameAsTheOthers() {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        assertEquals("Началният екран беше променен.", resources.getString(R.string.edit_tabs_toast));
        assertEquals("Часове на пристигане", resources.getStringArray(R.array.timeType)[1]);
        assertEquals("Оставащо време или часове на пристигане",
                resources.getString(R.string.pref_category_stations_timeType_summary));
        assertTrue(resources.getString(R.string.vb_time_item_time_of_arrival).contains("Часове на пристигане:"));
    }

    @Test
    @Config(qualifiers = "en")
    public void englishTexts_sayTheSameAsTheOthers() {
        Resources resources = RuntimeEnvironment.getApplication().getResources();
        assertEquals("Times of arrival", resources.getStringArray(R.array.timeType)[1]);
        assertEquals("Remaining time or times of arrival",
                resources.getString(R.string.pref_category_stations_timeType_summary));
        assertTrue(resources.getString(R.string.vb_time_item_time_of_arrival).contains("Times of arrival:"));
        // In Bulgarian it is about the chosen line too
        assertTrue(resources.getString(R.string.droid_trans_no_info).contains("for the chosen line."));
    }
}
