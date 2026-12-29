package bg.znestorov.sofbus24.utils.activity;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ImageSpan;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.content.ContextCompat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@SuppressLint("DiscouragedApi")
public class TextViewWithImages extends AppCompatTextView {

    // Image source template
    public static final String IMAGE_SOURCE_TEMPLATE = " [img src=%s alt=%s/]";

    // Regex pattern that looks for embedded images of the format: [img src=imageName/]
    public static final String PATTERN = "\\Q[img src=\\E([a-zA-Z0-9_]+?)\\Q alt=\\E([a-zA-Z0-9_]+?)\\Q/]\\E";
    public static final String NO_BREAK_SPACE = "\u00a0";
    private static final String IMAGE = "\ufffc";
    private static final String DRAWABLE = "drawable";
    private static final String STRING = "string";

    public TextViewWithImages(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    public TextViewWithImages(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public TextViewWithImages(Context context) {
        super(context);
    }

    /**
     * Put the images in the text. An image that doesn't exist is left out (with the space before it),
     * otherwise the user sees its code. An image stays on the same line as the word before it.
     *
     * @param context the Android context
     * @param text    the provided text to be shown to the user
     * @param height  the desired height of the image icon in pixels. Use the lineHeight
     *                of the TextView to make the image inline with the surrounding text
     * @return the text with its images
     */
    private static Spannable getTextWithImages(Context context, CharSequence text, int height) {
        final SpannableStringBuilder shown = new SpannableStringBuilder(text);
        final Matcher matcher = Pattern.compile("( ?)" + PATTERN).matcher(text);
        while (matcher.find()) {
            final int removed = text.length() - shown.length();
            final int start = matcher.start() - removed;
            final int end = matcher.end() - removed;
            final int id = context.getResources().getIdentifier(matcher.group(2), DRAWABLE, context.getPackageName());
            if (id == 0) {
                shown.delete(start, end);
                continue;
            }

            final ImageSpan image = makeImageSpan(context, id, height);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                final int nameId = context.getResources().getIdentifier(matcher.group(3), STRING, context.getPackageName());
                image.setContentDescription(context.getString(nameId));
            }

            // One character for the image, because a line can end inside of its longer code
            final boolean isAfterWord = matcher.end(1) > matcher.start(1) && start > 0 && shown.charAt(start - 1) != ',';
            final String space = isAfterWord ? NO_BREAK_SPACE : matcher.group(1);
            shown.replace(start, end, space + IMAGE);
            shown.setSpan(image, start + space.length(), start + space.length() + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return shown;
    }

    /**
     * Replace the code of the images with their names, because TalkBack reads the text aloud.
     *
     * @param context the Android context
     * @param text    the provided text to be shown to the user
     * @return the text with the names of the images, or null when the text has no images
     */
    private static CharSequence getTextWithWords(Context context, CharSequence text) {
        final Matcher matcher = Pattern.compile(PATTERN).matcher(text);
        if (!matcher.find()) {
            return null;
        }

        final StringBuffer words = new StringBuffer();
        do {
            final int nameId = context.getResources().getIdentifier(matcher.group(2), STRING, context.getPackageName());
            matcher.appendReplacement(words, Matcher.quoteReplacement(context.getString(nameId)));
        } while (matcher.find());
        return matcher.appendTail(words).toString().replace(NO_BREAK_SPACE, " ");
    }

    /**
     * Create an ImageSpan for the given icon drawable. This also sets the image size.
     *
     * @param context            the Android context
     * @param drawableResourceId a drawable resourceId
     * @param height             the desired height of the image icon in pixels. Use the lineHeight
     *                           of the TextView to make the image inline with the surrounding text
     * @return an {@link ImageSpan}, aligned with the bottom of the text
     */
    private static ImageSpan makeImageSpan(Context context, int drawableResourceId, int height) {
        Drawable drawable = ContextCompat.getDrawable(context, drawableResourceId);
        drawable.mutate();
        drawable.setBounds(0, 0, getImageWidth(drawable, height), height);
        return new ImageSpan(drawable, ImageSpan.ALIGN_BOTTOM);
    }

    /**
     * Get the current drawable resource width, based on the desired height, respecting the ratio.
     *
     * @param drawable drawable resources
     * @param height   the desired height of the image icon in pixels. Use the lineHeight
     *                 of the TextView to make the image inline with the surrounding text
     * @return the current drawable resource width
     */
    private static int getImageWidth(Drawable drawable, int height) {
        return (int) (height * (double) drawable.getIntrinsicWidth() / drawable.getIntrinsicHeight());
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        super.setText(getTextWithImages(getContext(), text, getLineHeight()), BufferType.SPANNABLE);
        setContentDescription(getTextWithWords(getContext(), text));
    }
}