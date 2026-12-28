package bg.znestorov.sofbus24.closest.stations.map;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.DialogInterface.OnClickListener;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Html;
import android.text.Spanned;

import androidx.fragment.app.DialogFragment;

import bg.znestorov.sofbus24.main.HomeScreenSelect;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.MapUtils;

/**
 * Dialog informing the user that he/she should allow the Google Terms, so can
 * retrieve his/her current location (or the location permission, if it is
 * refused)
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class LocationSourceDialog extends DialogFragment {

    private Activity context;

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        context = getActivity();
        boolean isLocationAllowed = MapUtils.isLocationAllowed(context);
        int icon = R.drawable.ic_menu_mylocation;
        String title = getString(R.string.app_dialog_title_error);
        Spanned message = Html.fromHtml(getString(isLocationAllowed
                ? R.string.app_location_access_error
                : R.string.app_location_permission_error));
        String negativeBtn = getString(R.string.app_button_later);
        String positiveBtn = getString(isLocationAllowed
                ? R.string.app_button_activate
                : R.string.app_button_settings);

        OnClickListener negativeOnClickListener = new OnClickListener() {
            public void onClick(DialogInterface dialog, int i) {
                if (context instanceof HomeScreenSelect) {
                    context.finish();
                }
            }
        };

        OnClickListener positiveOnClickListener = new OnClickListener() {
            public void onClick(DialogInterface dialog, int i) {
                Intent intent;
                if (isLocationAllowed) {
                    intent = new Intent(
                            Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                } else {
                    intent = new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.getPackageName(), null));
                }
                context.startActivity(intent);
                dismiss();
            }
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setIcon(icon).setTitle(title).setMessage(message)
                .setNegativeButton(negativeBtn, negativeOnClickListener)
                .setPositiveButton(positiveBtn, positiveOnClickListener);

        return builder.create();
    }
}