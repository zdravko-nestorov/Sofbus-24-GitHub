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
     * Create the {@link Spannable} text interface with the provided text and images attached.
     *
     * @param context the Android context
     * @param text    the provided text to be shown to the user
     * @param height  the desired height of the image icon in pixels. Use the lineHeight
     *                of the TextView to make the image inline with the surrounding text
     * @param colour  the colour (careful: NOT a resource Id) to apply to the image
     * @return the {@link Spannable} text interface with the provided text and images attached
     */
    private static Spannable getTextWithImages(Context context, CharSequence text, int height, int colour) {
        final Spannable spannable = Spannable.Factory.getInstance().newSpannable(text);
        addImages(context, spannable, height, colour);
        return spannable;
    }

    /**
     * Add images to the {@link Spannable} text interface.
     *
     * @param context   the Android context
     * @param spannable the text interface to which markup objects can be attached and detached
     * @param height    the desired height of the image icon in pixels. Use the lineHeight
     *                  of the TextView to make the image inline with the surrounding text
     * @param colour    the colour (careful: NOT a resource Id) to apply to the image
     * @return if the images are successfully added
     */
    private static boolean addImages(Context context, Spannable spannable, int height, int colour) {
        final Pattern refImg = Pattern.compile(PATTERN);
        boolean hasChanges = false;

        final Matcher matcher = refImg.matcher(spannable);
        while (matcher.find()) {
            boolean set = true;
            for (ImageSpan span : spannable.getSpans(matcher.start(), matcher.end(), ImageSpan.class)) {
                if (spannable.getSpanStart(span) >= matcher.start()
                        && spannable.getSpanEnd(span) <= matcher.end()) {
                    spannable.removeSpan(span);
                } else {
                    set = false;
                    break;
                }
            }
            final String resName = spannable.subSequence(matcher.start(1), matcher.end(1)).toString().trim();
            final String resDescription = spannable.subSequence(matcher.start(2), matcher.end(2)).toString().trim();
            final int id = context.getResources().getIdentifier(resName, DRAWABLE, context.getPackageName());
            final int descriptionId = context.getResources().getIdentifier(resDescription, STRING, context.getPackageName());
            if (set) {
                hasChanges = true;
                ImageSpan imageSpan = makeImageSpan(context, id, height, colour);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    imageSpan.setContentDescription(context.getResources().getString(descriptionId));
                }
                spannable.setSpan(imageSpan,
                        matcher.start(),
                        matcher.end(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                );
            }
        }
        return hasChanges;
    }

    /**
     * Remove the code of the images that don't exist (with the space before it), otherwise the user
     * sees it.
     *
     * @param context the Android context
     * @param text    the provided text to be shown to the user
     * @return the text only with the existing images
     */
    private static CharSequence removeMissingImages(Context context, CharSequence text) {
        final SpannableStringBuilder existing = new SpannableStringBuilder(text);
        final Matcher matcher = Pattern.compile(" ?" + PATTERN).matcher(text);
        while (matcher.find()) {
            if (context.getResources().getIdentifier(matcher.group(1), DRAWABLE, context.getPackageName()) == 0) {
                final int removed = text.length() - existing.length();
                existing.delete(matcher.start() - removed, matcher.end() - removed);
            }
        }
        return existing;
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
        return matcher.appendTail(words).toString();
    }

    /**
     * Create an ImageSpan for the given icon drawable. This also sets the image size and colour.
     * Works best with a white, square icon because of the colouring and resizing.
     *
     * @param context            the Android context
     * @param drawableResourceId a drawable resourceId
     * @param height             the desired height of the image icon in pixels. Use the lineHeight
     *                           of the TextView to make the image inline with the surrounding text
     * @param colour             the colour (careful: NOT a resource Id) to apply to the image
     * @return an {@link ImageSpan}, aligned with the bottom of the text
     */
    private static ImageSpan makeImageSpan(Context context, int drawableResourceId, int height, int colour) {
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
        final Spannable spannable = getTextWithImages(getContext(),
                removeMissingImages(getContext(), text), getLineHeight(), getCurrentTextColor());
        super.setText(spannable, BufferType.SPANNABLE);
        setContentDescription(getTextWithWords(getContext(), text));
    }
}