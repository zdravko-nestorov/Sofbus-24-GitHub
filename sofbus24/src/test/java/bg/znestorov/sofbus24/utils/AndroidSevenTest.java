package bg.znestorov.sofbus24.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.R;

/**
 * The defects that only Android 7 has
 */
@RunWith(RobolectricTestRunner.class)
public class AndroidSevenTest {

    @Test
    @Config(sdk = 24)
    public void longList_hasNoFastScroller() {
        assertFalse("the fast scroller of Android 7 takes all taps", isFastScrollEnabled());
    }

    @Test
    public void longList_hasFastScrollerOnNewerVersions() {
        assertTrue(isFastScrollEnabled());
    }

    @Test
    public void everyLayout_asksTheVersion() throws IOException {
        int lists = 0;
        for (File folder : new File("src/main/res").listFiles((dir, name) -> name.startsWith("layout"))) {
            for (File layout : folder.listFiles()) {
                String text = new String(Files.readAllBytes(layout.toPath()), StandardCharsets.UTF_8);
                assertFalse(layout.getPath(), text.contains("fastScrollEnabled=\"true\""));
                lists += text.contains("fastScrollEnabled=\"@bool/fast_scroll\"") ? 1 : 0;
            }
        }
        assertTrue("no list was found", lists > 0);
    }

    /**
     * Android 7.0 crashes while it compiles a method that calls Map.computeIfAbsent()
     */
    @Test
    public void computeIfAbsent_isNotUsed() throws IOException {
        List<Path> files;
        try (Stream<Path> paths = Files.walk(Paths.get("src/main/java"))) {
            files = paths.filter(path -> path.toString().endsWith(".java")).collect(Collectors.toList());
        }
        assertTrue("no code was found", files.size() > 100);
        for (Path file : files) {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                boolean isComment = line.trim().startsWith("*") || line.trim().startsWith("//");
                assertFalse(file + ": " + line.trim(), !isComment && line.contains("computeIfAbsent"));
            }
        }
    }

    @Test
    @Config(sdk = 24)
    public void language_keepsTheFontSize() {
        Activity activity = TestSupport.createActivity();
        setFontScale(activity, 1.3f);
        setFontScale(activity.getBaseContext(), 1.3f);

        LanguageChange.selectLocale(activity);

        assertEquals(1.3f, activity.getBaseContext().getResources().getConfiguration().fontScale, 0.01f);
    }

    private boolean isFastScrollEnabled() {
        return TestSupport.createActivity().getResources().getBoolean(R.bool.fast_scroll);
    }

    private void setFontScale(Context context, float fontScale) {
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.fontScale = fontScale;
        context.getResources().updateConfiguration(configuration, context.getResources().getDisplayMetrics());
    }
}
