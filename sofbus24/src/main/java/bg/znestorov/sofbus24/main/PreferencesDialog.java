package bg.znestorov.sofbus24.main;

import android.os.Bundle;

import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

public class PreferencesDialog extends Preferences {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ActivityUtils.showAsPopup(this, false);
        super.onCreate(savedInstanceState);

        // A tap outside the popup must not lose the changes
        ActivityUtils.setFinishOnTouchOutside(this, false);
    }

}