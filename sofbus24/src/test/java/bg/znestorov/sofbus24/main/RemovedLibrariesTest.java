package bg.znestorov.sofbus24.main;

import static org.junit.Assert.assertThrows;

import org.junit.Test;

/**
 * The libraries that the application does not use any more make it bigger, also when another library
 * brings them back
 */
public class RemovedLibrariesTest {

    @Test
    public void removedLibraries_areNotBack() {
        for (String className : new String[]{
                "androidx.multidex.MultiDex",
                "com.google.android.gms.gcm.GoogleCloudMessaging",
                "com.google.android.material.snackbar.Snackbar"}) {
            assertThrows(className, ClassNotFoundException.class, () -> Class.forName(className));
        }
    }
}
