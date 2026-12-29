package bg.znestorov.sofbus24.utils;

import android.content.Context;

import java.util.Locale;

/**
 * Tell if the typed text finds a name. A name is found by its official Latin spelling, by the Latin
 * spelling of the previous versions and by the Cyrillic one
 */
public class NameSearch {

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
        String lowerName = name.toLowerCase(Locale.ROOT);
        return lowerName.contains(typed)
                || lowerName.contains(typedInCyrillic)
                || TranslatorCyrillicToLatin.toLatin(lowerName).contains(typed)
                || TranslatorCyrillicToLatin.toOldLatin(lowerName).contains(typedInOldLatin);
    }
}
