import android.location.Location;
import android.os.IBinder;
import android.os.SystemClock;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * A test provider of Android for the location, for Android 7 to 11. They have no command for it in adb, and the GPS of the emulator repeats its last
 * place every second. Run as the user "shell" with the right to give test places: appops set com.android.shell android:mock_location allow
 *
 * CLASSPATH=/data/local/tmp/places.dex app_process / Places add gps | set gps LATITUDE,LONGITUDE ACCURACY | off gps | remove gps
 *
 * places.dex is made from this file. After a change here make it again, and write the new SHA-256 of this file in ci/test_ci.py:
 * javac --release 8 -cp $ANDROID_HOME/platforms/android-36/android.jar -d /tmp/places Places.java
 * $ANDROID_HOME/build-tools/36.0.0/d8 --min-api 24 --release --output /tmp/places /tmp/places/Places.class && mv /tmp/places/classes.dex places.dex
 */
public class Places {
    static Object service;

    static void call(String name, Object... values) throws Exception {
        for (Method method : service.getClass().getMethods()) {
            if (method.getName().equals(name)) {
                Object[] all = new Object[method.getParameterTypes().length];
                for (int i = 0; i < all.length; i++) {
                    // After the values comes the name of the package, and from Android 11 on sometimes a tag that can be empty
                    all[i] = i < values.length ? values[i] : i == values.length ? "com.android.shell" : null;
                }
                method.invoke(service, all);
                return;
            }
        }
        throw new NoSuchMethodException(name);
    }

    public static void main(String[] words) throws Exception {
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "location");
        service = Class.forName("android.location.ILocationManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, binder);
        String provider = words[1];
        try {
            if (words[0].equals("add")) {
                boolean gps = provider.equals("gps");
                Object properties = Class.forName("com.android.internal.location.ProviderProperties")
                        .getConstructor(boolean.class, boolean.class, boolean.class, boolean.class, boolean.class, boolean.class, boolean.class, int.class, int.class)
                        .newInstance(!gps, gps, !gps, false, gps, gps, gps, 1, gps ? 1 : 2);
                call("addTestProvider", provider, properties);
                call("setTestProviderEnabled", provider, true);
            } else if (words[0].equals("set")) {
                String[] place = words[2].split(",");
                Location location = new Location(provider);
                location.setLatitude(Double.parseDouble(place[0]));
                location.setLongitude(Double.parseDouble(place[1]));
                location.setAccuracy(Float.parseFloat(words[3]));
                location.setTime(System.currentTimeMillis());
                location.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
                call("setTestProviderLocation", provider, location);
            } else if (words[0].equals("off")) {
                call("setTestProviderEnabled", provider, false);
            } else {
                call("removeTestProvider", provider);
            }
            System.out.println("done");
        } catch (InvocationTargetException refused) {
            System.out.println("refused: " + refused.getCause());
        }
    }
}
