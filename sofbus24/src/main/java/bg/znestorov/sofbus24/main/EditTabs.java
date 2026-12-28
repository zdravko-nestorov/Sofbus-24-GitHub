package bg.znestorov.sofbus24.main;

import android.app.ActionBar;
import android.app.Activity;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.Button;

import androidx.activity.OnBackPressedCallback;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import bg.znestorov.sofbus24.about.Configuration;
import bg.znestorov.sofbus24.edit.tabs.EditTabsFragment;
import bg.znestorov.sofbus24.entity.ConfigEntity;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.utils.EdgeToEdgeUtils;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

public class EditTabs extends FragmentActivity {

    private static final String FRAGMENT_TAG_NAME = "EditTabs Fragment";
    private Activity context;
    private GlobalEntity globalContext;
    private Bundle savedInstanceState;
    private Button cancelChanges;
    private Button saveChanges;
    private Fragment editTabsFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeChange.selectTheme(this);
        super.onCreate(savedInstanceState);

        LanguageChange.selectLocale(this);
        setContentView(R.layout.activity_sofbus24_edit_tabs);

        // Get the application and current activity context and create a
        // SavedInstanceState object
        context = EditTabs.this;
        globalContext = ActivityUtils.getGlobalContext(this);
        this.savedInstanceState = savedInstanceState;

        initLayoutFields();
        startFragment(false);

        // Resolve the issue of the action bar overlapping on Android 16+
        EdgeToEdgeUtils.fixActionBar(context);

        // Note that you shouldn't override the onBackPressed() as that will make the
        // "onBackPressedDispatcher" callback not to fire
        // https://stackoverflow.com/a/72634975/7794942
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (editTabsFragment != null) {
                    EditTabsFragment currentFragment = (EditTabsFragment) editTabsFragment;

                    if (!currentFragment.isSameConfig()) {
                        currentFragment.onBackPressed();
                        return;
                    }
                }

                finish();
            }
        });
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present
        getMenuInflater().inflate(R.menu.activity_edit_tabs_actions, menu);

        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                onBackPressed();
                return true;
            case R.id.action_edit_tabs_reset:
                startFragment(true);
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    /**
     * Initialize the layout fields (ActionBar, ImageViews and TextVies)
     */
    private void initLayoutFields() {
        // Get the Action Bar
        ActionBar actionBar = getActionBar();
        actionBar.setNavigationMode(ActionBar.NAVIGATION_MODE_STANDARD);
        actionBar.setDisplayHomeAsUpEnabled(true);
        actionBar.setTitle(getString(R.string.edit_tabs_title));

        // Get the Cancel and Save Buttons
        cancelChanges = (Button) findViewById(R.id.sofbus_24_edit_tabs_cancel);
        saveChanges = (Button) findViewById(R.id.sofbus_24_edit_tabs_save);
        actionsOverButtons();
    }

    /**
     * Set onClickListeners over the ImageButtons
     */
    private void actionsOverButtons() {
        // Set onClickListener over the Cancel Button
        cancelChanges.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });

        // Set onClickListener over the Cancel Button
        saveChanges.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                ConfigEntity newConfig = ((EditTabsFragment) editTabsFragment)
                        .getNewConfig();
                Configuration.editTabConfigurationFields(context, newConfig);

                globalContext.setHomeScreenChanged(true);
                finish();
            }
        });
    }

    /**
     * Create and start/restart a new EditTabsFragment with all needed
     * information
     *
     * @param isReset if true - create new Fragment, otherwise act by default
     */
    private void startFragment(boolean isReset) {
        if (savedInstanceState == null || isReset) {
            editTabsFragment = EditTabsFragment.newInstance(new ConfigEntity(
                    context), isReset);
        } else {
            editTabsFragment = getSupportFragmentManager().findFragmentByTag(
                    FRAGMENT_TAG_NAME);
        }

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.metro_schedule_fragment, editTabsFragment,
                        FRAGMENT_TAG_NAME).commit();
    }
}
