package bg.znestorov.sofbus24.publictransport;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.widget.ArrayAdapter;

import androidx.fragment.app.DialogFragment;

import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.GlobalEntity;
import bg.znestorov.sofbus24.main.PublicTransport;
import bg.znestorov.sofbus24.main.PublicTransportDialog;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;
import bg.znestorov.sofbus24.utils.Direction;

/**
 * Dialog informing the user about the public transport directions
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class ChooseDirectionDialog extends DialogFragment {

    private static final String BUNDLE_PT_DIRECTION_ENTITY = "PT DIRECTION ENTITY";
    private Activity context;
    private DirectionsEntity ptDirectionsEntity;

    public static ChooseDirectionDialog newInstance(
            DirectionsEntity ptDirectionsEntity) {
        Bundle bundle = new Bundle();
        bundle.putSerializable(BUNDLE_PT_DIRECTION_ENTITY, ptDirectionsEntity);

        ChooseDirectionDialog updateApplicationDialog = new ChooseDirectionDialog();
        updateApplicationDialog.setArguments(bundle);

        return updateApplicationDialog;
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        context = getActivity();

        ptDirectionsEntity = (DirectionsEntity) getArguments().getSerializable(
                BUNDLE_PT_DIRECTION_ENTITY);
        String title = getString(R.string.sch_item_direction_choice,
                ActivityUtils.getVehicleTitle(context, ptDirectionsEntity.getVehicle()));

        ArrayAdapter<String> ptDirectionsAdapter = new ArrayAdapter<String>(
                context, R.layout.activity_public_transport_directions_item,
                Direction.getNames(ptDirectionsEntity.getDirectionsNames()));

        DialogInterface.OnClickListener onListItemClickListener = new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialoginterface, int i) {
                openDirection(context, ptDirectionsEntity, i);
            }
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(title).setAdapter(ptDirectionsAdapter,
                onListItemClickListener);

        return builder.create();
    }

    /**
     * Open the screen with the stops of a line
     *
     * @param context            the current activity
     * @param ptDirectionsEntity the directions of the line
     * @param direction          the position of the direction that is shown first
     */
    static void openDirection(Activity context, DirectionsEntity ptDirectionsEntity, int direction) {
        GlobalEntity globalContext = ActivityUtils.getGlobalContext(context);

        ptDirectionsEntity.setActiveDirection(direction);
        Intent publicTransport = new Intent(context,
                globalContext.isPhoneDevice() ? PublicTransport.class : PublicTransportDialog.class);
        publicTransport.putExtra(Constants.BUNDLE_PUBLIC_TRANSPORT_SCHEDULE, ptDirectionsEntity);
        context.startActivity(publicTransport);
    }
}