package bg.znestorov.sofbus24.main;

import com.google.android.gms.maps.CameraUpdate;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.UiSettings;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;

import java.util.ArrayList;
import java.util.List;

/**
 * A map that needs no services on the device. It only remembers the titles of the markers and how
 * many times it is moved
 */
@Implements(value = GoogleMap.class, callThroughByDefault = false)
public class FakeGoogleMap {

    static final List<String> TITLES = new ArrayList<>();
    static int moves;

    static GoogleMap create() {
        TITLES.clear();
        moves = 0;
        return Shadow.newInstanceOf(GoogleMap.class);
    }

    @Implementation
    protected Marker addMarker(MarkerOptions options) {
        TITLES.add(options.getTitle());
        return Shadow.newInstanceOf(Marker.class);
    }

    @Implementation
    protected void animateCamera(CameraUpdate update) {
        moves++;
    }

    @Implementation
    protected UiSettings getUiSettings() {
        return Shadow.newInstanceOf(UiSettings.class);
    }

    @Implements(value = Marker.class, callThroughByDefault = false)
    public static class FakeMarker {
    }

    @Implements(value = UiSettings.class, callThroughByDefault = false)
    public static class FakeUiSettings {
    }

    @Implements(value = BitmapDescriptorFactory.class, callThroughByDefault = false)
    public static class FakeIcons {
    }

    @Implements(value = CameraUpdateFactory.class, callThroughByDefault = false)
    public static class FakeCamera {
    }
}
