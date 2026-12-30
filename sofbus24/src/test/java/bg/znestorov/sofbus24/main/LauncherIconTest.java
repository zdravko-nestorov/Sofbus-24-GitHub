package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.ContextThemeWrapper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Only Android 13 and newer can color the icon, so only they get the new format of it. Who doesn't use the
 * themed icons has to see the known icon.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LauncherIconTest {

    /**
     * The 108dp of an adaptive icon in pixels. A home screen shows an old picture in 0.7 of the 72dp that are seen.
     */
    private static final int SIZE = 432;
    private static final float PICTURE_SIZE = SIZE * 0.7f * 72 / 108;

    private final Context context = RuntimeEnvironment.getApplication();

    @Test
    @Config(sdk = {24, 31}, qualifiers = "xxhdpi")
    public void icon_isTheKnownPictureBeforeAndroid13() {
        Drawable icon = getIcon();
        assertTrue(icon.getClass().getName(), icon instanceof BitmapDrawable);
        assertEquals(144, ((BitmapDrawable) icon).getBitmap().getWidth());

        // A home screen can ask for the picture of another density
        String[] names = {"mdpi", "hdpi", "xhdpi", "xxhdpi"};
        int[] densities = {160, 240, 320, 480};
        for (int i = 0; i < names.length; i++) {
            Drawable picture = context.getResources().getDrawableForDensity(context.getApplicationInfo().icon, densities[i], null);
            assertTrue(names[i], ((BitmapDrawable) picture).getBitmap().sameAs(
                    BitmapFactory.decodeFile("src/main/res/drawable-" + names[i] + "/ic_launcher.png")));
        }
    }

    @Test
    @Config(sdk = {34, 35}, qualifiers = "xxhdpi")
    public void icon_looksAsTheKnownPictureSinceAndroid13() {
        AdaptiveIconDrawable icon = (AdaptiveIconDrawable) getIcon();
        assertEquals(Color.WHITE, ((ColorDrawable) icon.getBackground()).getColor());

        Bitmap picture = BitmapFactory.decodeFile("src/main/res/drawable-xxhdpi/ic_launcher.png");
        assertNotNull(picture);
        Bitmap expected = createWhite();
        float start = (SIZE - PICTURE_SIZE) / 2;
        new Canvas(expected).drawBitmap(picture, null, new RectF(start, start, start + PICTURE_SIZE,
                start + PICTURE_SIZE), new Paint(Paint.FILTER_BITMAP_FLAG));
        Bitmap actual = createWhite();
        draw(icon.getForeground(), actual);

        // Only the thin edges are different, about 0.04. An icon that is 5% larger has 0.19.
        assertTrue("Difference: " + getDifference(expected, actual), getDifference(expected, actual) < 0.06f);
    }

    /**
     * Android takes only the shape of this layer. Its middle 66dp are seen in every shape of an icon.
     */
    @Test
    @Config(sdk = {34, 35}, qualifiers = "xxhdpi")
    public void icon_hasAOneColorLayerSinceAndroid13() {
        Drawable layer = ((AdaptiveIconDrawable) getIcon()).getMonochrome();
        assertNotNull(layer);
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        draw(layer, bitmap);

        int drawn = 0;
        for (int x = 0; x < SIZE; x++) {
            for (int y = 0; y < SIZE; y++) {
                if (Color.alpha(bitmap.getPixel(x, y)) > 0) {
                    drawn++;
                    assertTrue(x + ", " + y, Math.hypot(x + 0.5 - SIZE / 2f, y + 0.5 - SIZE / 2f) <= SIZE * 33f / 108);
                }
            }
        }
        assertTrue("Drawn: " + drawn, drawn > SIZE * SIZE / 20 && drawn < SIZE * SIZE / 4);
        // The line of the oval at the left, and the empty place between it and the bus
        assertEquals(255, Color.alpha(bitmap.getPixel(Math.round(SIZE * 26.6f / 108), SIZE / 2)));
        assertEquals(0, Color.alpha(bitmap.getPixel(Math.round(SIZE * 31f / 108), SIZE / 2)));
    }

    /**
     * Without it Android leaves out the white circle of the start window and draws the icon larger. Android draws it
     * in 288dp. For a picture the circle was 141dp, and the oval was 0.7 of it.
     */
    @Test
    @Config(sdk = {31, 34, 35})
    public void startWindow_hasTheKnownIconSinceAndroid13() {
        for (int theme : new int[]{R.style.AppThemeLauncher, R.style.AppThemeLauncherAmoled}) {
            TypedArray values = new ContextThemeWrapper(context, theme).obtainStyledAttributes(new int[]{
                    android.R.attr.windowSplashScreenAnimatedIcon, android.R.attr.windowSplashScreenIconBackgroundColor});
            Drawable icon = values.getDrawable(0);
            // This color would draw a circle of 160dp
            assertEquals(Color.TRANSPARENT, values.getColor(1, Color.TRANSPARENT));
            values.recycle();
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                assertNull(icon);
                continue;
            }

            Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
            draw(icon, bitmap);
            int circle = 0;
            int ovalStart = SIZE;
            int ovalEnd = 0;
            for (int x = 0; x < SIZE; x++) {
                int color = bitmap.getPixel(x, SIZE / 2);
                if (Color.alpha(color) > 127) {
                    circle++;
                    if (Color.blue(color) < 127) {
                        ovalStart = Math.min(ovalStart, x);
                        ovalEnd = x + 1;
                    }
                }
            }
            assertEquals(SIZE * 141 / 288f, circle, 3);
            assertEquals(circle * 0.7f, ovalEnd - ovalStart, 2);
        }
    }

    private Drawable getIcon() {
        return context.getDrawable(context.getApplicationInfo().icon);
    }

    private static Bitmap createWhite() {
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.WHITE);
        return bitmap;
    }

    private static void draw(Drawable drawable, Bitmap bitmap) {
        drawable.setBounds(0, 0, SIZE, SIZE);
        drawable.draw(new Canvas(bitmap));
    }

    /**
     * Get the part of the pixels in the area of the picture whose color is clearly different
     */
    private static float getDifference(Bitmap expected, Bitmap actual) {
        int different = 0;
        for (int x = 0; x < SIZE; x++) {
            for (int y = 0; y < SIZE; y++) {
                int first = expected.getPixel(x, y);
                int second = actual.getPixel(x, y);
                int difference = Math.max(Math.abs(Color.red(first) - Color.red(second)), Math.max(
                        Math.abs(Color.green(first) - Color.green(second)),
                        Math.abs(Color.blue(first) - Color.blue(second))));
                if (difference > 64) {
                    different++;
                }
            }
        }
        return different / (PICTURE_SIZE * PICTURE_SIZE);
    }
}
