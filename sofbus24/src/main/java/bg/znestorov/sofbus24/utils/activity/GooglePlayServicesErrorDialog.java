package bg.znestorov.sofbus24.utils.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface.OnClickListener;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.Html;
import android.text.Spanned;

import androidx.fragment.app.DialogFragment;

import bg.znestorov.sofbus24.main.HomeScreenSelect;
import bg.znestorov.sofbus24.main.R;

/**
 * Class used to show the user an alert dialog, because no Google Play services
 * are installed on its device
 * <p/>
 * https://code.google.com/p/android/issues/detail?id=42543
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class GooglePlayServicesErrorDialog extends DialogFragment {

    private static final String BUNDLE_GOOGLE_PLAY_SERVICES_MESSAGE = "GOOGLE PLAY SERVICES MESSAGE";

    public static GooglePlayServicesErrorDialog newInstance(String message) {

        Bundle bundle = new Bundle();
        bundle.putString(BUNDLE_GOOGLE_PLAY_SERVICES_MESSAGE, message);

        GooglePlayServicesErrorDialog googlePlayServicesErrorDialog = new GooglePlayServicesErrorDialog();
        googlePlayServicesErrorDialog.setArguments(bundle);

        return googlePlayServicesErrorDialog;
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {

        Activity context = getActivity();
        String title = getString(R.string.app_google_play_title);
        Spanned message = Html.fromHtml(getArguments().getString(
                BUNDLE_GOOGLE_PLAY_SERVICES_MESSAGE));
        String negativeBtn = getString(R.string.app_button_later);
        String positiveBtn = getString(R.string.app_button_install);

        OnClickListener positiveOnClickListener = new OnClickListener() {
            public void onClick(DialogInterface dialog, int i) {
                ActivityUtils.openStorePage(getActivity(), "com.google.android.gms");
            }
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(title).setMessage(message)
                .setNegativeButton(negativeBtn, (dialog, i) -> continueWithoutMap())
                .setPositiveButton(positiveBtn, positiveOnClickListener);

        return builder.create();
    }

    @Override
    public void onCancel(DialogInterface dialog) {
        super.onCancel(dialog);
        continueWithoutMap();
    }

    /**
     * The map is the home screen, so there is nothing behind this message
     */
    private void continueWithoutMap() {
        if (getActivity() instanceof HomeScreenSelect && ActivityUtils.TAG_GOOGLE_PLAY_DIALOG.equals(getTag())) {
            ((HomeScreenSelect) getActivity()).startWithoutMap();
        }
    }
}