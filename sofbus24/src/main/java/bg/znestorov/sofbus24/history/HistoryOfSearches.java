package bg.znestorov.sofbus24.history;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;

import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.TranslatorCyrillicToLatin;
import bg.znestorov.sofbus24.utils.TranslatorLatinToCyrillic;
import bg.znestorov.sofbus24.utils.Utils;

/**
 * Singleton used to make modifications to the history of searches, which are
 * saved in a shared preferences file
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class HistoryOfSearches {

    private static HistoryOfSearches instance = null;

    private final SharedPreferences historyPreferences;
    private int nextSearchNumber;

    private HistoryOfSearches(Activity context) {
        this.historyPreferences = context.getSharedPreferences(
                Constants.HISTORY_PREFERENCES_NAME, Context.MODE_PRIVATE);
        this.nextSearchNumber = historyPreferences.getInt(
                Constants.HISTORY_PREFERENCES_NEXT_SEARCH_NUMBER, 1);
    }

    public static HistoryOfSearches getInstance(Activity context) {
        if (instance == null) {
            instance = new HistoryOfSearches(context);
        }

        return instance;
    }

    /**
     * Get the next search number from the preferences file and set it to the
     * object value
     *
     * @return the next search number
     */
    public int getNextSearchNumber() {
        nextSearchNumber = historyPreferences.getInt(
                Constants.HISTORY_PREFERENCES_NEXT_SEARCH_NUMBER, 1);

        return nextSearchNumber;
    }

    /**
     * Get the last search number from the preferences file
     *
     * @return the current search number
     */
    public int getLastSearchNumber() {
        int lastSearchNumber = getNextSearchNumber() - 1;
        lastSearchNumber = lastSearchNumber == 0 ? Constants.TOTAL_HISTORY_COUNT : lastSearchNumber;

        return lastSearchNumber;
    }

    /**
     * Change the next search number in the History object and put the new value
     * in the editor of the shared preferences file
     *
     * @param editor           the editor of the preferences
     * @param nextSearchNumber the next search number
     */
    private void putNextSearchNumberInPreferences(Editor editor, int nextSearchNumber) {
        if (nextSearchNumber > Constants.TOTAL_HISTORY_COUNT) {
            nextSearchNumber = nextSearchNumber % Constants.TOTAL_HISTORY_COUNT;
        }

        this.nextSearchNumber = nextSearchNumber;

        // Put the value in the shared preferences
        editor.putInt(Constants.HISTORY_PREFERENCES_NEXT_SEARCH_NUMBER,
                nextSearchNumber);
    }

    /**
     * Put a String value in the editor of the preferences. The caller saves all
     * values together, because each save writes the whole file
     *
     * @param context          the current Activity context
     * @param editor           the editor of the preferences
     * @param preferenceKey    the name of the preference to modify
     * @param preferenceNumber the number of the item to add
     * @param preferenceValue  The new value for the preference
     * @param hasToTranslate   indicates if the number in the brackets is saved with Cyrillic
     *                         letters
     */
    private void putFiledInPreferences(Activity context, Editor editor, String preferenceKey,
                                       int preferenceNumber, String preferenceValue, boolean hasToTranslate) {
        if (preferenceNumber > Constants.TOTAL_HISTORY_COUNT) {
            preferenceNumber = preferenceNumber % Constants.TOTAL_HISTORY_COUNT;
        }

        preferenceValue = getValueToSave(context, preferenceValue, hasToTranslate);

        editor.putString(
                preferenceKey + preferenceNumber,
                preferenceValue);

        // Check if the value is not already set (it will be set if a field for
        // this search is set - value or date). This way we prevent to increase
        // the next search number multiple times
        if (nextSearchNumber == preferenceNumber) {
            putNextSearchNumberInPreferences(editor, preferenceNumber + 1);
        }
    }

    /**
     * The name is saved as it is given. Translate only the number, but not in case of Nx buses
     */
    private String getValueToSave(Activity context, String value, boolean hasToTranslate) {
        if (!value.contains("(") || !value.contains(")")) {
            return value;
        }

        String name = Utils.getValueBeforeLast(value, "(").trim();
        String number = Utils.getValueBetweenLast(value, "(", ")");
        number = hasToTranslate && !number.contains("N")
                ? TranslatorLatinToCyrillic.translate(context, number)
                : number;
        return String.format("%s (%s)", name, number);
    }

    /**
     * Check if a search is the same as a saved one, on the screen or in the file. The letter of the lines
     * "M1" to "M4" is saved as a Cyrillic one
     */
    public boolean isSameSearch(Activity context, HistoryEntity saved, HistoryEntity search) {
        return saved.equals(search) || saved.getHistoryType() == search.getHistoryType()
                && saved.getOriginalValue().equals(getValueToSave(context, search.getOriginalValue(), true));
    }

    public void putHistoryEntityInPreferences(Activity context, int preferenceNumber,
                                              HistoryEntity historyEntity) {

        Editor editor = historyPreferences.edit();
        putFiledInPreferences(context, editor, Constants.HISTORY_PREFERENCES_SEARCH_VALUE, preferenceNumber,
                historyEntity.getOriginalValue(), true);
        putFiledInPreferences(context, editor, Constants.HISTORY_PREFERENCES_SEARCH_DATE, preferenceNumber,
                historyEntity.getHistoryDate(), true);
        putFiledInPreferences(context, editor, Constants.HISTORY_PREFERENCES_SEARCH_TYPE, preferenceNumber,
                historyEntity.getHistoryType().name(), false);
        editor.apply();
    }

    /**
     * Remove all values from the preferences
     */
    public void clearHistoryOfSearches() {
        Editor editor = historyPreferences.edit();
        editor.clear();

        // Set the nextSearchNumber to the default value
        putNextSearchNumberInPreferences(editor, 1);
        editor.apply();
    }

    /**
     * Get the last history entity from the History preferences file
     *
     * @param context the current Activity context
     * @return the last history entity from the History preferences file
     */
    public HistoryEntity getLastHistoryEntity(Activity context) {

        String language = LanguageChange.getUserLocale(context);
        int lastSearchNumber = getLastSearchNumber();

        if (historyPreferences.contains(Constants.HISTORY_PREFERENCES_SEARCH_VALUE + lastSearchNumber)) {

            // Get the history search name
            String historyName = historyPreferences.getString(
                    Constants.HISTORY_PREFERENCES_SEARCH_VALUE + lastSearchNumber, null);
            String originalName = historyName;
            if (!"bg".equals(language)) {
                historyName = TranslatorCyrillicToLatin.translate(context,
                        getWithLatinPlatform(historyName));
            }

            // Get the history search date
            String historyDate = historyPreferences.getString(
                    Constants.HISTORY_PREFERENCES_SEARCH_DATE + lastSearchNumber, null);

            // Get the history search type
            String historyTypeString = historyPreferences.getString(
                    Constants.HISTORY_PREFERENCES_SEARCH_TYPE + lastSearchNumber, null);

            // Strange case when the vehicle type written in the preferences
            // file is empty or not a valid one (GooglePlay bug:
            // IllegalArgumentException)
            VehicleTypeEnum historyType;
            try {
                historyType = VehicleTypeEnum.valueOf(
                        TranslatorCyrillicToLatin.translateAsBefore(historyTypeString));
            } catch (Exception e) {
                historyType = VehicleTypeEnum.BTT;
            }

            HistoryEntity historyEntity = new HistoryEntity(historyName, historyDate, historyType);
            historyEntity.setOriginalValue(originalName);
            return historyEntity;
        }

        return null;
    }

    /**
     * Get the whole history of searches and sort it by date
     *
     * @param context the current Activity context
     * @return an ArrayList with a history of searches
     */
    public ArrayList<HistoryEntity> getHistoryOfSearches(Activity context) {
        String language = LanguageChange.getUserLocale(context);
        ArrayList<HistoryEntity> historyList = new ArrayList<HistoryEntity>();

        int i = 1;
        while (historyPreferences
                .contains(Constants.HISTORY_PREFERENCES_SEARCH_VALUE + i)) {
            // Get the history search name
            String historyName = historyPreferences.getString(
                    Constants.HISTORY_PREFERENCES_SEARCH_VALUE + i, null);
            String originalName = historyName;
            if (!"bg".equals(language)) {
                historyName = TranslatorCyrillicToLatin.translate(context,
                        getWithLatinPlatform(historyName));
            }

            // Get the history search date
            String historyDate = historyPreferences.getString(
                    Constants.HISTORY_PREFERENCES_SEARCH_DATE + i, null);

            // Get the history search type
            String historyTypeString = historyPreferences.getString(
                    Constants.HISTORY_PREFERENCES_SEARCH_TYPE + i, null);

            // Strange case when the vehicle type written in the preferences
            // file is empty or not a valid one (GooglePlay bug:
            // IllegalArgumentException)
            VehicleTypeEnum historyType;
            try {
                historyType = VehicleTypeEnum.valueOf(
                        TranslatorCyrillicToLatin.translateAsBefore(historyTypeString));
            } catch (Exception e) {
                historyType = VehicleTypeEnum.BTT;
            }

            HistoryEntity historyEntity = new HistoryEntity(historyName, historyDate, historyType);
            historyEntity.setOriginalValue(originalName);
            historyList.add(historyEntity);
            i++;
        }

        // Sort the history list via the date of search
        Collections.sort(historyList, new Comparator<HistoryEntity>() {

            @Override
            @SuppressLint("SimpleDateFormat")
            public int compare(HistoryEntity history1, HistoryEntity history2) {
                SimpleDateFormat formatter = new SimpleDateFormat(
                        "dd.MM.yyyy, kk:mm:ss");

                try {
                    Date vehicle1Date = formatter.parse(history1
                            .getHistoryDate());
                    Date vehicle2Date = formatter.parse(history2
                            .getHistoryDate());

                    return vehicle2Date.compareTo(vehicle1Date);
                } catch (ParseException e) {
                    // This case never has to be reached
                    return 0;
                }
            }
        });

        return historyList;
    }

    /**
     * The previous versions turned the Latin platform "C" of a metro station into the Cyrillic "Ц",
     * which is now "TS"
     */
    private String getWithLatinPlatform(String historyName) {
        return historyName.replace("(\u0426)", "(C)");
    }
}
