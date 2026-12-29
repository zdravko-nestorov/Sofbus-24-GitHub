package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import bg.znestorov.sofbus24.TestSupport;

/**
 * Tests with the official Latin spelling of the Bulgarian Transliteration Act
 */
@RunWith(RobolectricTestRunner.class)
public class TranslatorCyrillicToLatinTest {

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivity();
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putString(Constants.PREFERENCE_KEY_APP_LANGUAGE, "en").commit();
    }

    @Test
    public void allLetters() {
        assertLatin("a b v g d e zh z i y k l m n o p r s t u f h ts ch sh sht a y yu ya",
                "а б в г д е ж з и й к л м н о п р с т у ф х ц ч ш щ ъ ь ю я");
        assertLatin("dzhob, dzin, shofyor, Yordan", "джоб, дзин, шофьор, Йордан");
    }

    @Test
    public void names() {
        assertLatin("Slaveykov", "Славейков");
        assertLatin("Slivnitsa", "Сливница");
        assertLatin("Iliyantsi", "Илиянци");
        assertLatin("Gotse Delchev", "Гоце Делчев");
        assertLatin("Katina", "Катина");
    }

    /**
     * "ия" is "ia" only at the end of a word
     */
    @Test
    public void endOfWord() {
        assertLatin("Sofia, Maria-Luiza (Mizia)", "София, Мария-Луиза (Мизия)");
        assertLatin("SOFIA.", "СОФИЯ.");
        assertLatin("Ilia Iliyantsi ILIYANTSI Sofiyska", "Илия Илиянци ИЛИЯНЦИ Софийска");
    }

    @Test
    public void country() {
        assertLatin("Bulgaria BULGARIA bul. Bulgaria", "България БЪЛГАРИЯ бул. България");
        assertLatin("Balgarska BALGARSKI Slavyanobalgarska", "Българска БЪЛГАРСКИ Славянобългарска");
    }

    @Test
    public void capitals() {
        assertLatin("Shtark Zhilishten Tsar Yug", "Щърк Жилищен Цар Юг");
        assertLatin("SHTARK ZHILISHTEN TSAR", "ЩЪРК ЖИЛИЩЕН ЦАР");
        assertLatin("ZH.K. MLADOST", "Ж.К. МЛАДОСТ");
        assertLatin("Zh.k.Obelya, zh.k. Druzhba", "Ж.к.Обеля, ж.к. Дружба");
        assertLatin("YU. GAGARIN, BLOK SHT", "Ю. ГАГАРИН, БЛОК Щ");
        assertLatin("12-TI DKTS 28-mi", "12-ТИ ДКЦ 28-ми");
    }

    /**
     * The numbers of the lines stay as before
     */
    @Test
    public void lineNumbers() {
        assertLatin("U1 U2 H9 H10 X43 N1 N4 M4 204", "У1 У2 Х9 Х10 X43 N1 N4 M4 204");
    }

    private void assertLatin(String expected, String cyrillic) {
        assertEquals(expected, TranslatorCyrillicToLatin.translate(activity, cyrillic));
    }
}
