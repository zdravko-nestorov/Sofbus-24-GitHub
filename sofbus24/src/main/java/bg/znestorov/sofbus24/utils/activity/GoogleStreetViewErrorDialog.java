package bg.znestorov.sofbus24.utils.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.os.Bundle;

import androidx.fragment.app.DialogFragment;

import bg.znestorov.sofbus24.main.R;

/**
 * Class used to show the user an alert dialog, because the Google Street View
 * can't be opened on its device (for example there is no Google Maps on it)
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class GoogleStreetViewErrorDialog extends DialogFragment {

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Activity context = getActivity();
        String title = getString(R.string.app_google_street_view_title);
        String message = getString(R.string.app_google_street_view_msg);
        String positiveBtn = getString(R.string.app_button_ok);

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(title).setMessage(message)
                .setPositiveButton(positiveBtn, null);

        return builder.create();
    }
}