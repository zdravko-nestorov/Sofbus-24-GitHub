package bg.znestorov.sofbus24.utils;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Class which is used to transcode the <b>Cyrillic</b> text to a <b>Latin</b>
 * one with the official rules of the Bulgarian Transliteration Act (2009)
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class TranslatorCyrillicToLatin {

    // The table of the previous versions with the small letters. The official one is different only for
    // the letters in toOfficialSymbol()
    private static final Map<String, String> translatorMap;
    // The same table by the place of the letter after "а", because the search needs it for every letter
    private static final String[] smallLetters = new String['я' - 'а' + 1];

    static {
        translatorMap = new HashMap<String, String>();
        translatorMap.put("а", "a");
        translatorMap.put("б", "b");
        translatorMap.put("в", "v");
        translatorMap.put("г", "g");
        translatorMap.put("д", "d");
        translatorMap.put("е", "e");
        translatorMap.put("ж", "zh");
        translatorMap.put("з", "z");
        translatorMap.put("и", "i");
        translatorMap.put("й", "j");
        translatorMap.put("к", "k");
        translatorMap.put("л", "l");
        translatorMap.put("м", "m");
        translatorMap.put("н", "n");
        translatorMap.put("о", "o");
        translatorMap.put("п", "p");
        translatorMap.put("р", "r");
        translatorMap.put("с", "s");
        translatorMap.put("т", "t");
        translatorMap.put("у", "u");
        translatorMap.put("ф", "f");
        translatorMap.put("х", "h");
        translatorMap.put("ц", "c");
        translatorMap.put("ч", "ch");
        translatorMap.put("ш", "sh");
        translatorMap.put("щ", "sht");
        translatorMap.put("ъ", "y");
        translatorMap.put("ь", "j");
        translatorMap.put("ю", "yu");
        translatorMap.put("я", "ya");
        for (Map.Entry<String, String> letter : translatorMap.entrySet()) {
            smallLetters[letter.getKey().charAt(0) - 'а'] = letter.getValue();
        }
    }

    private TranslatorCyrillicToLatin() {
    }

    /**
     * @return the Latin letters for a small Cyrillic letter, or null for another symbol
     */
    private static String getLatinLetters(char symbol) {
        return symbol >= 'а' && symbol <= 'я' ? smallLetters[symbol - 'а'] : null;
    }

    /**
     * Turn a text with small letters into the official Latin spelling, only for the search
     */
    static String toLatin(String input) {
        StringBuilder output = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            output.append(toOfficialSymbol(input, i));
        }
        return output.toString();
    }

    /**
     * Turn a text with small letters into the Latin spelling of the previous versions, only for the
     * search
     */
    static String toOldLatin(String input) {
        StringBuilder output = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            String latinSymbol = getLatinLetters(input.charAt(i));
            if (latinSymbol == null) {
                output.append(input.charAt(i));
            } else {
                output.append(latinSymbol);
            }
        }
        return output.toString();
    }

    /**
     * Translate a text as the previous versions did. It is for a name that the user wrote, which has
     * to stay as it was shown
     */
    public static String translateAsBefore(String input) {
        StringBuilder output = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char symbol = input.charAt(i);
            String latinSymbol = translatorMap.get(String.valueOf(Character.toLowerCase(symbol)));
            if (latinSymbol == null) {
                output.append(symbol);
            } else if (Character.isUpperCase(symbol)) {
                // In a word with capital letters all letters are capital, for example "SH" and not "Sh"
                output.append(isAmongCapitals(input, i) ? latinSymbol.toUpperCase(Locale.ENGLISH)
                        : Character.toUpperCase(latinSymbol.charAt(0)) + latinSymbol.substring(1));
            } else {
                output.append(latinSymbol);
            }
        }
        return output.toString();
    }

    /**
     * Check if the letters next to this place are capital ones. A space is like a capital letter, but
     * not on both sides
     */
    private static boolean isAmongCapitals(String input, int i) {
        int last = input.length() - 1;
        if (i == 0) {
            return last > 0 && Character.isUpperCase(input.charAt(1));
        }

        char before = input.charAt(i - 1);
        if (i == last) {
            return Character.isUpperCase(before);
        }

        char after = input.charAt(i + 1);
        return (Character.isUpperCase(before) || before == ' ')
                && (Character.isUpperCase(after) || after == ' ')
                && !(before == ' ' && after == ' ');
    }

    /**
     * Get the official Latin letters for the symbol at this place, as small letters
     */
    private static String toOfficialSymbol(String input, int i) {
        char symbol = Character.toLowerCase(input.charAt(i));
        switch (symbol) {
            case 'й':
            case 'ь':
                return "y";
            case 'ц':
                return "ts";
            case 'ъ':
                // The name of the country is an exception in the law
                return isCountry(input, i - 1) ? "u" : "a";
            case 'я':
                // "ия" at the end of a word is "ia"
                if (i > 0 && Character.toLowerCase(input.charAt(i - 1)) == 'и'
                        && (i + 1 == input.length() || !Character.isLetter(input.charAt(i + 1)))) {
                    return "a";
                }
                return "ya";
            default:
                String latinSymbol = getLatinLetters(symbol);
                return latinSymbol == null ? String.valueOf(input.charAt(i)) : latinSymbol;
        }
    }

    private static boolean isCountry(String input, int start) {
        String country = "българия";
        return start >= 0 && input.regionMatches(true, start, country, 0, country.length())
                && (start == 0 || !Character.isLetter(input.charAt(start - 1)));
    }

    /**
     * Translate the input Cyrillic text to a Latin one. A word with capital letters stays with capital
     * letters, also where one letter becomes two or three
     *
     * @param context the current activity context
     * @param input   the input text in Cyrillic
     * @return the transcoded Cyrillic text in a Latin format
     */
    public static String translate(Context context, String input) {
        StringBuilder output = new StringBuilder("");
        Locale currentLocale = new Locale(LanguageChange.getUserLocale(context));

        if (input != null) {
            for (int i = 0; i < input.length(); i++) {
                String latinSymbol = toOfficialSymbol(input, i);

                if (Character.isUpperCase(input.charAt(i))
                        && translatorMap.containsKey(String.valueOf(Character.toLowerCase(input.charAt(i))))) {
                    int capitals = isInCapitals(input, i) ? latinSymbol.length() : 1;
                    latinSymbol = latinSymbol.substring(0, capitals).toUpperCase(currentLocale)
                            + latinSymbol.substring(capitals);
                }
                output.append(latinSymbol);
            }
        }

        return output.toString();
    }

    /**
     * Check if a capital letter is in a word with capital letters. It is decided by the next letter of
     * the word, or by the previous one for the last letter. A word of one letter ("Ж.К.") is decided
     * by the next letter of the text
     */
    private static boolean isInCapitals(String input, int i) {
        boolean isLastLetter = i + 1 == input.length() || !Character.isLetter(input.charAt(i + 1));
        if (isLastLetter && i > 0 && Character.isLetter(input.charAt(i - 1))) {
            return Character.isUpperCase(input.charAt(i - 1));
        }

        for (int next = i + 1; next < input.length(); next++) {
            if (Character.isLetter(input.charAt(next))) {
                return Character.isUpperCase(input.charAt(next));
            }
        }

        return true;
    }

    /**
     * Translate an array of String from Cyrillic to Latin
     *
     * @param arrayToTranslate the input array
     * @return the translated array
     */
    public static String[] translate(Context context, String[] arrayToTranslate) {
        String[] output = null;

        if (arrayToTranslate != null && arrayToTranslate.length != 0) {
            output = new String[arrayToTranslate.length];

            for (int i = 0; i < arrayToTranslate.length; i++) {
                output[i] = translate(context, arrayToTranslate[i]);
            }
        }

        return output;
    }

    /**
     * Translate a list of String from Cyrillic to Latin
     *
     * @param listToTranslate the input list
     * @return the translated list
     */
    public static ArrayList<String> translate(Context context,
                                              ArrayList<String> listToTranslate) {
        ArrayList<String> output = null;

        if (listToTranslate != null && listToTranslate.size() != 0) {
            output = new ArrayList<String>();

            for (int i = 0; i < listToTranslate.size(); i++) {
                output.add(translate(context, listToTranslate.get(i)));
            }
        }

        return output;
    }
}
