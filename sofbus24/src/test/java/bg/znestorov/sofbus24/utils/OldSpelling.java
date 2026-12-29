package bg.znestorov.sofbus24.utils;

/**
 * The Latin spelling of the previous versions with small letters. It is written here again, so the
 * tests do not use the code that they check
 */
public final class OldSpelling {

    private static final String CYRILLIC = "абвгдежзийклмнопрстуфхцчшщъьюя";
    private static final String[] LATIN = {"a", "b", "v", "g", "d", "e", "zh", "z", "i", "j", "k",
            "l", "m", "n", "o", "p", "r", "s", "t", "u", "f", "h", "c", "ch", "sh", "sht", "y", "j",
            "yu", "ya"};

    private OldSpelling() {
    }

    public static String of(String name) {
        StringBuilder result = new StringBuilder();
        for (char symbol : name.toLowerCase().toCharArray()) {
            int i = CYRILLIC.indexOf(symbol);
            result.append(i < 0 ? String.valueOf(symbol) : LATIN[i]);
        }
        return result.toString();
    }
}
