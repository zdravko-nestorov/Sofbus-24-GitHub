package bg.znestorov.sofbus24.utils.activity;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.StaticLayout;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import bg.znestorov.sofbus24.main.R;

/**
 * Shows the whole name of a stop or a direction on up to "maxLines" lines. When they are not enough,
 * the middle is left out, because the end of a direction is the important part. With a large font the
 * lines are as many as the name needs
 */
@SuppressLint("AppCompatCustomView")
public class NameTextView extends TextView {

    private static final String DOTS = "\u2026";
    private static final float LARGE_FONT = 1.3f;

    // Without an initial value, because the constructor of the parent already sets the text
    private CharSequence name;

    public NameTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
        // The tabs of a line have a fixed height, so they keep their lines
        if (getResources().getConfiguration().fontScale >= LARGE_FONT && getId() != R.id.pt_tab_direction) {
            setMaxLines(Integer.MAX_VALUE);
        }
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        name = text;
        super.setText(text, type);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && !TextUtils.isEmpty(name)) {
            CharSequence shown = getShownName(MeasureSpec.getSize(widthMeasureSpec)
                    - getCompoundPaddingLeft() - getCompoundPaddingRight());
            if (!TextUtils.equals(shown, getText())) {
                super.setText(shown, BufferType.NORMAL);
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);

        // TalkBack reads the whole name
        info.setText(name);
    }

    private CharSequence getShownName(int width) {
        if (width <= 0 || isFitting(name, width)) {
            return name;
        }

        int fitting = 0;
        int tooLong = name.length();
        while (tooLong - fitting > 1) {
            int length = (fitting + tooLong) / 2;
            if (isFitting(leaveOutMiddle(length), width)) {
                fitting = length;
            } else {
                tooLong = length;
            }
        }
        return leaveOutMiddle(fitting);
    }

    private CharSequence leaveOutMiddle(int length) {
        int start = length / 2;
        return TextUtils.concat(name.subSequence(0, start), DOTS,
                name.subSequence(name.length() - (length - start), name.length()));
    }

    private boolean isFitting(CharSequence text, int width) {
        return getPaint().measureText(text, 0, text.length()) <= width
                || createLayout(text, width).getLineCount() <= getMaxLines();
    }

    private StaticLayout createLayout(CharSequence text, int width) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), getPaint(), width)
                .setBreakStrategy(getBreakStrategy())
                .setHyphenationFrequency(getHyphenationFrequency())
                .setIncludePad(getIncludeFontPadding())
                .build();
    }

    /**
     * Check if the whole name has a place there, without a word that continues on the next line
     */
    public boolean isWhole(int width, int height) {
        StaticLayout layout = createLayout(name, width);
        for (int line = 0; line < layout.getLineCount() - 1; line++) {
            if (Character.isLetterOrDigit(name.charAt(layout.getLineEnd(line) - 1))) {
                return false;
            }
        }
        return layout.getLineCount() <= getMaxLines() && layout.getHeight() <= height;
    }
}
