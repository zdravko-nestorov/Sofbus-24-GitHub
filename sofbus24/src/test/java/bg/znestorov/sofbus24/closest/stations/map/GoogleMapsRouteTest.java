package bg.znestorov.sofbus24.closest.stations.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.location.Location;

import com.google.android.gms.maps.model.LatLng;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowToast;

import bg.znestorov.sofbus24.TestSupport;
import bg.znestorov.sofbus24.main.R;

@RunWith(RobolectricTestRunner.class)
public class GoogleMapsRouteTest {

    private Activity activity;

    @Before
    public void setUp() {
        activity = TestSupport.createActivity();
    }

    /**
     * Android 11+ does not tell which other applications are installed
     */
    @Test
    public void directions_areOpenedWhenTheOtherApplicationsAreHidden() {
        openDirections();

        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertNotNull("Nothing is opened", intent);
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=42.69,23.34&travelmode=walking",
                intent.getDataString());
    }

    @Test
    public void directions_noApplicationForThem() {
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        openDirections();

        assertNull(shadowOf(activity).getNextStartedActivity());
        assertEquals(activity.getString(R.string.cs_map_fetch_route_error),
                ShadowToast.getTextOfLatestToast());
    }

    private void openDirections() {
        Location location = new Location("test");
        location.setLatitude(42.7);
        location.setLongitude(23.3);

        new GoogleMapsRoute(activity, null, location, new LatLng(42.69, 23.34)).onPostExecute("");
    }
}
