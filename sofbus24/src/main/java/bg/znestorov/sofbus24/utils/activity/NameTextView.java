package bg.znestorov.sofbus24.utils.activity;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.LineHeightSpan;
import android.text.style.RelativeSizeSpan;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Direction;

/**
 * Shows the whole name of a stop or a direction on up to "maxLines" lines. When they are not enough,
 * the middle is left out, because the end of a direction is the important part. A name with one line
 * gets smaller letters first. With a large font the lines are as many as the name needs
 */
@SuppressLint("AppCompatCustomView")
public class NameTextView extends TextView {

    private static final String DOTS = "\u2026";
    private static final float LARGE_FONT = 1.3f;
    private static final int SMALLEST_SIZE_SP = 13;

    // Without an initial value, because the constructor of the parent already sets the text
    private CharSequence name;
    // The size of the smaller letters, 0 when they have the size of the view
    private float smallSize;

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
        smallSize = 0;
        super.setText(text, type);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec) - getCompoundPaddingLeft() - getCompoundPaddingRight();
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && width > 0
                && !TextUtils.isEmpty(name)) {
            showName(width);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);

        // TalkBack reads the whole name, and the arrow of a direction in words
        info.setText(name == null ? null : getSpokenName());
    }

    private CharSequence getSpokenName() {
        return name.toString().contains(Direction.ARROW) ? Direction.getSpokenName(getContext(), name.toString()) : name;
    }

    private void showName(int width) {
        TextPaint paint = new TextPaint(getPaint());
        float size = 0;
        if (getMaxLines() == 1) {
            float smallest = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, SMALLEST_SIZE_SP,
                    getResources().getDisplayMetrics());
            while (paint.getTextSize() > smallest && getWidth(name, paint) > width) {
                size = Math.max(smallest, paint.getTextSize() - 1);
                paint.setTextSize(size);
            }
        }

        CharSequence shown = getShownName(width, paint);
        boolean isArrowDrawn = !(getText() instanceof String) || !shown.toString().contains(Direction.ARROW);
        if (size != smallSize || !TextUtils.equals(shown, getText()) || !isArrowDrawn) {
            smallSize = size;
            shown = Direction.draw(getContext(), shown, getPaint());
            super.setText(size == 0 ? shown : shrink(shown, size), BufferType.NORMAL);
        }
    }

    /**
     * Make the letters smaller, but keep the height of the line, so all rows of a list are equal. The top of
     * the capital letters stays too, so the texts of the row stay in its middle
     */
    private CharSequence shrink(CharSequence text, float size) {
        final Paint.FontMetricsInt full = getPaint().getFontMetricsInt();
        // The capital letters are measured big, so their height is not rounded. The baseline moves up by whole
        // pixels, never more than the letters got shorter
        Rect capital = new Rect();
        TextPaint paint = new TextPaint(getPaint());
        paint.setTextSize(1000);
        paint.getTextBounds("H", 0, 1, capital);
        final int up = (int) (capital.height() * (getTextSize() - size) / 1000);
        SpannableString small = new SpannableString(text);
        small.setSpan(new RelativeSizeSpan(size / getTextSize()), 0, small.length(),
                Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        small.setSpan((LineHeightSpan) (source, start, end, spanTop, lineHeight, metrics) -> {
            metrics.top = full.top + up;
            metrics.ascent = full.ascent + up;
            metrics.descent = full.descent + up;
            metrics.bottom = full.bottom + up;
        }, 0, small.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        return small;
    }

    private CharSequence getShownName(int width, TextPaint paint) {
        if (isFitting(name, width, paint)) {
            return name;
        }

        int fitting = 0;
        int tooLong = name.length();
        while (tooLong - fitting > 1) {
            int length = (fitting + tooLong) / 2;
            if (isFitting(leaveOutMiddle(length), width, paint)) {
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

    private boolean isFitting(CharSequence text, int width, TextPaint paint) {
        return getWidth(text, paint) <= width
                || createLayout(text, width, paint).getLineCount() <= getMaxLines();
    }

    private float getWidth(CharSequence text, TextPaint paint) {
        return Layout.getDesiredWidth(Direction.draw(getContext(), text, paint), paint);
    }

    private StaticLayout createLayout(CharSequence name, int width, TextPaint paint) {
        CharSequence text = Direction.draw(getContext(), name, paint);
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setBreakStrategy(getBreakStrategy())
                .setHyphenationFrequency(getHyphenationFrequency())
                .setIncludePad(getIncludeFontPadding())
                .build();
    }

    /**
     * Get the name as it is shown on a place with this width
     */
    public CharSequence getShownName(int width) {
        return Direction.draw(getContext(), getShownName(width, getPaint()), getPaint());
    }

    /**
     * Check if the whole name has a place there, without a word that continues on the next line
     */
    public boolean isWhole(int width, int height) {
        StaticLayout layout = createLayout(name, width, getPaint());
        for (int line = 0; line < layout.getLineCount() - 1; line++) {
            if (Character.isLetterOrDigit(name.charAt(layout.getLineEnd(line) - 1))) {
                return false;
            }
        }
        return layout.getLineCount() <= getMaxLines() && layout.getHeight() <= height;
    }
}
