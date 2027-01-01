package bg.znestorov.sofbus24.main;

import com.google.android.gms.maps.CameraUpdate;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.UiSettings;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;

import java.util.ArrayList;
import java.util.List;

/**
 * A map that needs no services on the device. It remembers the markers, the listeners over them and how
 * many times it is moved
 */
@Implements(value = GoogleMap.class, callThroughByDefault = false)
public class FakeGoogleMap {

    static final List<String> TITLES = new ArrayList<>();
    static final List<Marker> MARKERS = new ArrayList<>();
    static int cameraMoves;
    static GoogleMap.OnMarkerClickListener markerClickListener;
    static GoogleMap.OnInfoWindowClickListener infoWindowClickListener;
    static GoogleMap.InfoWindowAdapter infoWindowAdapter;
    static int moves;

    static GoogleMap create() {
        TITLES.clear();
        MARKERS.clear();
        cameraMoves = 0;
        markerClickListener = null;
        infoWindowClickListener = null;
        infoWindowAdapter = null;
        moves = 0;
        return Shadow.newInstanceOf(GoogleMap.class);
    }

    @Implementation
    protected Marker addMarker(MarkerOptions options) {
        TITLES.add(options.getTitle());
        Marker marker = Shadow.newInstanceOf(Marker.class);
        FakeMarker fake = Shadow.extract(marker);
        fake.id = "m" + MARKERS.size();
        fake.title = options.getTitle();
        fake.snippet = options.getSnippet();
        MARKERS.add(marker);
        return marker;
    }

    @Implementation
    protected void setOnMarkerClickListener(GoogleMap.OnMarkerClickListener listener) {
        markerClickListener = listener;
    }

    @Implementation
    protected void setOnInfoWindowClickListener(GoogleMap.OnInfoWindowClickListener listener) {
        infoWindowClickListener = listener;
    }

    @Implementation
    protected void setInfoWindowAdapter(GoogleMap.InfoWindowAdapter adapter) {
        infoWindowAdapter = adapter;
    }

    @Implementation
    protected void animateCamera(CameraUpdate update) {
        cameraMoves++;
        moves++;
    }

    @Implementation
    protected CameraPosition getCameraPosition() {
        return new CameraPosition.Builder().target(new LatLng(42.7, 23.3)).zoom(16).build();
    }

    @Implementation
    protected UiSettings getUiSettings() {
        return Shadow.newInstanceOf(UiSettings.class);
    }

    @Implements(value = Marker.class, callThroughByDefault = false)
    public static class FakeMarker {

        private String id;
        private String title;
        private String snippet;
        private Object tag;

        @Implementation
        protected String getId() {
            return id;
        }

        @Implementation
        protected String getTitle() {
            return title;
        }

        @Implementation
        protected String getSnippet() {
            return snippet;
        }

        @Implementation
        protected void setSnippet(String snippet) {
            this.snippet = snippet;
        }

        @Implementation
        protected Object getTag() {
            return tag;
        }

        @Implementation
        protected void setTag(Object tag) {
            this.tag = tag;
        }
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
