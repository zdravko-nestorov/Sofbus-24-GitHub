package bg.znestorov.sofbus24.edit.tabs;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.CheckBox;

import androidx.fragment.app.FragmentActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;
import java.util.List;

import bg.znestorov.sofbus24.entity.HomeTabEntity;
import bg.znestorov.sofbus24.main.EditTabs;
import bg.znestorov.sofbus24.main.R;

/**
 * Tests with the list of the tabs that are shown on the home screen
 */
@RunWith(RobolectricTestRunner.class)
public class EditTabsAdapterTest {

    @Test
    public void reusedRow_doesNotChangeTheOldTab() {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).get();
        activity.setTheme(R.style.AppThemeLight);
        List<HomeTabEntity> tabs = Arrays.asList(
                new HomeTabEntity(true, "Shown", 0), new HomeTabEntity(false, "Hidden", 1));
        EditTabsAdapter adapter = new EditTabsAdapter(activity, tabs);

        View row = adapter.getView(1, adapter.getView(0, null, null), null);

        assertTrue(tabs.get(0).isTabVisible());
        assertFalse(((CheckBox) row.findViewById(R.id.edit_tabs_visible)).isChecked());

        row.findViewById(R.id.edit_tabs_visible).performClick();
        assertTrue(tabs.get(1).isTabVisible());
    }

    @Test
    @Config(qualifiers = "bg-w360dp-h320dp-xhdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void largestFont_theButtonsDoNotCoverTheList() {
        EditTabs activity = Robolectric.buildActivity(EditTabs.class).setup().get();

        View list = activity.findViewById(R.id.metro_schedule_fragment);
        View buttons = (View) activity.findViewById(R.id.sofbus_24_edit_tabs_save).getParent();
        assertTrue("The list has no height", list.getHeight() > 0);
        assertTrue(list.getBottom() + " is above " + buttons.getTop(), list.getBottom() <= buttons.getTop());
    }
}
