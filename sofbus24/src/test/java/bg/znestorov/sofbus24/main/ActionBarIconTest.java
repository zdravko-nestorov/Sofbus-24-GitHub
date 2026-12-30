package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.widget.ImageView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPausedAsyncTask;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.permissions.AppPermissions;

/**
 * The bar at the top of a screen shows the known icon. Since Android 13 the icon of the application has a white
 * background, so without an own icon the bar would show a white circle.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {24, 35})
public class ActionBarIconTest {

    @Test
    public void phone_hasTheKnownIcon() {
        checkScreens(true, "bg-w411dp-h891dp-port-xxhdpi");
    }

    @Test
    public void tablet_hasTheKnownIcon() {
        checkScreens(false, "bg-sw800dp-w800dp-h1280dp-xlarge-port-xxhdpi");
    }

    /**
     * The bar has a copy of the pictures, as the name of the first ones is used again since Android 13
     */
    @Test
    @Config(sdk = 35)
    public void bothPictures_areTheSame() throws IOException {
        for (String density : new String[]{"mdpi", "hdpi", "xhdpi", "xxhdpi"}) {
            Path folder = Paths.get("src/main/res/drawable-" + density);
            assertArrayEquals(density, Files.readAllBytes(folder.resolve("ic_launcher.png")),
                    Files.readAllBytes(folder.resolve("ic_sofbus24.png")));
        }
    }

    private void checkScreens(boolean isPhone, String qualifiers) {
        ShadowPausedAsyncTask.overrideExecutor(task -> {
        });
        RuntimeEnvironment.setQualifiers(qualifiers);
        GlobalEntity application = (GlobalEntity) RuntimeEnvironment.getApplication();
        application.setPhoneDevice(isPhone);
        application.setServicesAvailable(true);
        shadowOf((Application) application).grantPermissions(AppPermissions.MAP.getPermissions());
        Bitmap known = BitmapFactory.decodeFile("src/main/res/drawable-xxhdpi/ic_sofbus24.png");
        assertNotNull(known);

        int found = 0;
        StringBuilder wrong = new StringBuilder();
        for (String theme : new String[]{"Light", "Dark", "Amoled"}) {
            ThemeScreens.prepare(TestSupport.createActivityWithStationsDb(), theme);
            Set<Class<?>> opened = new HashSet<>();
            for (ThemeScreens.Screen screen : ThemeScreens.create(isPhone)) {
                if (!opened.add(screen.activity)) {
                    continue;
                }
                Activity activity = Robolectric.buildActivity(screen.activity, screen.open(application)).setup().get();
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
                ImageView view = activity.getWindow().getDecorView().findViewById(android.R.id.home);
                if (view == null) {
                    continue;
                }
                found++;
                Drawable icon = view.getDrawable();
                if (!(icon instanceof BitmapDrawable) || !((BitmapDrawable) icon).getBitmap().sameAs(known)) {
                    wrong.append(theme).append(' ').append(screen.name).append(": ").append(icon).append('\n');
                }
            }
        }
        assertTrue("Icons: " + found, found >= 30);
        assertTrue(wrong.toString(), wrong.length() == 0);
    }
}
