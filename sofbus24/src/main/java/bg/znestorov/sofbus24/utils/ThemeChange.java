package bg.znestorov.sofbus24.utils;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.os.Build;
import android.preference.PreferenceManager;
import android.util.TypedValue;

import bg.znestorov.sofbus24.entity.AppThemeEnum;
import bg.znestorov.sofbus24.main.R;

public class ThemeChange {

    private static final String AMOLED_RED = "#FF6056";

    /**
     * Check if the selected application theme is LIGHT one
     *
     * @param context the Context of the current activity
     * @return if the theme is light
     */
    public static boolean isLightTheme(Context context) {
        return getAppTheme(context) == AppThemeEnum.LIGHT;
    }

    /**
     * Check the type of the selected theme for the application
     *
     * @param context the Context of the current activity
     * @return the type of the application theme
     */
    public static AppThemeEnum getAppTheme(Context context) {

        String chosenTheme = PreferenceManager.getDefaultSharedPreferences(
                context).getString(Constants.PREFERENCE_KEY_APP_THEME,
                Constants.PREFERENCE_DEFAULT_VALUE_APP_THEME);

        if (Constants.PREFERENCE_DEFAULT_VALUE_APP_THEME.equals(chosenTheme)) {
            return AppThemeEnum.LIGHT;
        } else if (Constants.PREFERENCE_AMOLED_VALUE_APP_THEME.equals(chosenTheme)) {
            return AppThemeEnum.AMOLED;
        } else if (Constants.PREFERENCE_PHONE_VALUE_APP_THEME.equals(chosenTheme) && !isPhoneDark(context)) {
            return AppThemeEnum.LIGHT;
        } else {
            return AppThemeEnum.DARK;
        }
    }

    /**
     * Android has a switch for the dark mode from version 10 on. Before that the theme of the phone is
     * always the light one
     */
    public static boolean hasPhoneDarkMode() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
    }

    private static boolean isPhoneDark(Context context) {
        int mode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return hasPhoneDarkMode() && mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * Set the selected theme as a default for the application
     *
     * @param context the Context of the current activity
     */
    public static void selectTheme(Activity context) {

        AppThemeEnum appTheme = getAppTheme(context);
        switch (appTheme) {
            case LIGHT:
                context.setTheme(R.style.AppThemeLight);
                break;
            case AMOLED:
                context.setTheme(R.style.AppThemeAmoled);
                break;
            default:
                context.setTheme(R.style.AppThemeDark);
                break;
        }
    }

    /**
     * Check if the AMOLED theme is chosen
     *
     * @param context the Context of the current activity
     * @return if the application has the AMOLED theme
     */
    public static boolean isAmoledTheme(Context context) {
        return getAppTheme(context) == AppThemeEnum.AMOLED;
    }

    /**
     * Get a text with HTML tags in the colors of the theme. The bright red of the other themes is hard
     * to read on black, so the AMOLED one has a softer red
     *
     * @param context the Context of the current activity
     * @param textId  the text with the tags
     * @return the text with the colors of the theme
     */
    public static String getHtml(Context context, int textId) {
        String text = context.getString(textId);

        return isAmoledTheme(context) ? text.replaceAll("#FF(0000|2727|4747)", AMOLED_RED) : text;
    }

    /**
     * Set another theme only if the AMOLED one is chosen (for the screens that are the same in the
     * other themes)
     *
     * @param context the Context of the current activity
     * @param themeId the theme of the screen when the AMOLED one is chosen
     */
    public static void selectAmoledTheme(Activity context, int themeId) {
        if (isAmoledTheme(context)) {
            context.setTheme(themeId);
        }
    }

    /**
     * Get a color from the theme of the current activity
     *
     * @param context   the Context of the current activity
     * @param attribute the attribute of the theme (from "attrs.xml")
     * @return the color
     */
    public static int getColor(Context context, int attribute) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attribute, value, true);

        return value.data;
    }

    /**
     * Get a resource (for example a drawable) from the theme of the current activity
     *
     * @param context   the Context of the current activity
     * @param attribute the attribute of the theme (from "attrs.xml")
     * @return the id of the resource
     */
    public static int getResourceId(Context context, int attribute) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attribute, value, true);

        return value.resourceId;
    }

    /**
     * Get the tint of the icons that are dark images
     *
     * @param context the Context of the current activity
     * @return the tint or null, if the icons keep their own colors in the theme
     */
    public static ColorStateList getIconTint(Context context) {
        TypedArray values = context.obtainStyledAttributes(new int[]{R.attr.appThemeIconTint});
        ColorStateList iconTint = values.getColorStateList(0);
        values.recycle();

        return iconTint;
    }
}
