package bg.znestorov.sofbus24.utils.activity;

import android.app.Activity;
import android.content.res.Resources;
import android.text.Layout;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;

/**
 * Makes the title and the subtitle of the action bar larger for a large font. The bar has a fixed height,
 * and the buttons take a part of its width, so the texts are as large as there is a place for the whole of them
 */
public class ActionBarTitle implements ViewTreeObserver.OnPreDrawListener {

    /**
     * How many times the texts in the action bar can be larger than the normal ones
     */
    public static final float MAX_SCALE = 1.3f;
    private static final float STEP = 0.05f;

    private final View window;
    private final float maxScale;

    private TextView title;
    private TextView subtitle;
    private float titleSize;
    private float subtitleSize;
    private float scale = 1;
    private String shownTexts;

    private ActionBarTitle(View window, float maxScale) {
        this.window = window;
        this.maxScale = maxScale;
    }

    public static void enlarge(Activity activity) {
        float fontScale = activity.getResources().getConfiguration().fontScale;
        if (fontScale > 1) {
            View window = activity.getWindow().getDecorView();
            window.getViewTreeObserver().addOnPreDrawListener(
                    new ActionBarTitle(window, Math.min(fontScale, MAX_SCALE)));
        }
    }

    @Override
    public boolean onPreDraw() {
        if (title == null && !findTexts()) {
            return true;
        }

        // Another text may have a place for larger letters
        String texts = title.getText() + "\n" + (subtitle.getVisibility() == View.VISIBLE ? subtitle.getText() : "");
        if (!texts.equals(shownTexts)) {
            shownTexts = texts;
            if (setScale(maxScale)) {
                return false;
            }
        }

        boolean isFitting = !isCut(title) && !isCut(subtitle);
        return isFitting || !setScale(Math.max(1, scale - STEP));
    }

    private boolean findTexts() {
        title = window.findViewById(Resources.getSystem().getIdentifier("action_bar_title", "id", "android"));
        subtitle = window.findViewById(Resources.getSystem().getIdentifier("action_bar_subtitle", "id", "android"));
        if (title == null || subtitle == null) {
            title = null;
            return false;
        }

        titleSize = title.getTextSize();
        subtitleSize = subtitle.getTextSize();

        // The bar in landscape is low, and Android keeps an empty space over and under each text
        title.setIncludeFontPadding(false);
        subtitle.setIncludeFontPadding(false);
        return true;
    }

    /**
     * @return if the size is changed, so the bar has to be measured again before it is drawn
     */
    private boolean setScale(float newScale) {
        if (newScale == scale) {
            return false;
        }

        scale = newScale;
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, titleSize * scale);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, subtitleSize * scale);
        return true;
    }

    private static boolean isCut(TextView view) {
        Layout layout = view.getLayout();
        return view.getVisibility() == View.VISIBLE && layout != null && layout.getLineCount() > 0
                && (layout.getEllipsisCount(0) > 0 || layout.getHeight() > view.getHeight());
    }
}
