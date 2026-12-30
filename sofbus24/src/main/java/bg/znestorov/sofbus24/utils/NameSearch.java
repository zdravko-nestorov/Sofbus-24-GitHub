package bg.znestorov.sofbus24.utils;

import android.content.Context;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tell if the typed text finds a name. A name is found by its official Latin spelling, by the Latin
 * spelling of the previous versions and by the Cyrillic one
 */
public class NameSearch {

    // The spellings of each name: with small letters, the official Latin one and the previous Latin one.
    // Every search asks for all names, so they are made only once
    private static final Map<String, String[]> SPELLINGS = new ConcurrentHashMap<>();

    private final String typed;
    private final String typedInCyrillic;
    private final String typedInOldLatin;

    public NameSearch(Context context, String text) {
        typed = text.toLowerCase(Locale.ROOT);
        typedInCyrillic = TranslatorLatinToCyrillic.translate(context, typed);
        // The English application found also the Cyrillic text that is turned into Latin
        typedInOldLatin = "bg".equals(LanguageChange.getUserLocale(context))
                ? typed : TranslatorCyrillicToLatin.toOldLatin(typed);
    }

    /**
     * @return if the typed text has Latin letters. Otherwise the query of the database is enough
     */
    public boolean hasLatinLetters() {
        return typed.matches("(?s).*[a-z].*");
    }

    /**
     * @param name the name as it is saved, before it is turned into Latin letters
     * @return if the typed text is inside the name
     */
    public boolean finds(String name) {
        // Map.computeIfAbsent() does the same, but Android 7.0 may crash while it compiles its caller
        String[] spellings = SPELLINGS.get(name);
        if (spellings == null) {
            spellings = getSpellings(name);
            SPELLINGS.put(name, spellings);
        }
        return spellings[0].contains(typed)
                || spellings[0].contains(typedInCyrillic)
                || spellings[1].contains(typed)
                || spellings[2].contains(typedInOldLatin);
    }

    private static String[] getSpellings(String name) {
        String lowerName = name.toLowerCase(Locale.ROOT);
        return new String[]{lowerName, TranslatorCyrillicToLatin.toLatin(lowerName),
                TranslatorCyrillicToLatin.toOldLatin(lowerName)};
    }
}
