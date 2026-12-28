package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import bg.znestorov.sofbus24.entity.GlobalEntity;

/**
 * Tests with the manifest of the application, together with the manifests of the libraries
 */
@RunWith(RobolectricTestRunner.class)
public class ManifestTest {

    @Test
    public void application_starts() {
        assertTrue(RuntimeEnvironment.getApplication() instanceof GlobalEntity);
    }

    /**
     * Android stops the application, when it starts a screen, a service or a receiver without a class
     */
    @Test
    public void everyComponent_hasItsClass() throws Exception {
        Application application = RuntimeEnvironment.getApplication();
        PackageInfo info = application.getPackageManager().getPackageInfo(application.getPackageName(),
                PackageManager.GET_ACTIVITIES | PackageManager.GET_RECEIVERS
                        | PackageManager.GET_SERVICES | PackageManager.GET_PROVIDERS);

        List<ComponentInfo> components = new ArrayList<>();
        for (ComponentInfo[] group : new ComponentInfo[][]{info.activities, info.receivers, info.services, info.providers}) {
            if (group != null) {
                Collections.addAll(components, group);
            }
        }
        assertTrue("Components: " + components.size(), components.size() > 20);

        List<String> missing = new ArrayList<>();
        for (ComponentInfo component : components) {
            try {
                Class.forName(component.name);
            } catch (ClassNotFoundException e) {
                missing.add(component.name);
            }
        }
        assertEquals(Collections.emptyList(), missing);
    }
}
