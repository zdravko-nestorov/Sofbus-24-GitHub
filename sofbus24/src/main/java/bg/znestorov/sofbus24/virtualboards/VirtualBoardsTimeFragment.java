package bg.znestorov.sofbus24.virtualboards;

import android.app.Activity;
import android.app.ProgressDialog;
import android.os.Bundle;
import android.text.Html;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;

import androidx.fragment.app.ListFragment;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import bg.znestorov.sofbus24.entity.HtmlRequestCodesEnum;
import bg.znestorov.sofbus24.entity.RefreshableListFragment;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VirtualBoardsStationEntity;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.publictransport.RetrievePublicTransportDirectionApi;
import bg.znestorov.sofbus24.utils.Constants;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Virtual Boards Time Fragment containing information about the vehicles in
 * real time for a chosen station
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class VirtualBoardsTimeFragment extends ListFragment implements
        RefreshableListFragment {

    private static final String BUNDLE_VB_TIME_EMPTY_TEXT = "BUNDLE VB TIME EMPTY TEXT";
    // The time in ms, in which a second tap on a line is a part of the first one
    private static final int TAP_PAUSE = 500;
    private Activity context;
    private SwipeRefreshLayout vbListSwipeRefresh;
    private VirtualBoardsStationEntity vbTimeStation;
    private VehicleEntity vbTimeVehicle;
    private String vbTimeEmptyText;
    private TextView vbListEmptyTextView;
    private boolean isLineOpened;

    public static VirtualBoardsTimeFragment newInstance(
            VirtualBoardsStationEntity vbTimeStation, VehicleEntity vbTimeVehicle,
            String vbTimeEmptyText) {
        VirtualBoardsTimeFragment vbTimeFragment = new VirtualBoardsTimeFragment();

        Bundle bundle = new Bundle();
        bundle.putSerializable(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION,
                vbTimeStation);
        bundle.putSerializable(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_VEHICLE,
                vbTimeVehicle);
        bundle.putString(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_EMPTY_LIST,
                vbTimeEmptyText);
        vbTimeFragment.setArguments(bundle);

        return vbTimeFragment;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View myFragmentView = inflater.inflate(
                R.layout.activity_virtual_boards_time_fragment, container,
                false);

        // Set the context (activity) associated with this fragment
        context = getActivity();

        // Configure the SwipeRefresh layout
        vbListSwipeRefresh = myFragmentView.findViewById(R.id.vb_list_swipe_refresh);
        vbListSwipeRefresh.setOnRefreshListener(() -> {
            // Retrieve the refreshed information from SKGT site
            RetrieveVirtualBoardsApi retrieveVirtualBoards = new RetrieveVirtualBoardsApi(
                    context, context, vbTimeStation, vbTimeVehicle, HtmlRequestCodesEnum.REFRESH);
            retrieveVirtualBoards.getSumcInformation();
        });

        // Get the empty list TextView
        vbListEmptyTextView = (TextView) myFragmentView
                .findViewById(R.id.vb_list_empty_text);

        // Get the VirtualBoardsStation object and the empty list text from the Bundle
        vbTimeStation = (VirtualBoardsStationEntity) getArguments()
                .getSerializable(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_STATION);
        vbTimeStation.sortVehicles();

        // Get the VehicleEntity object
        vbTimeVehicle = (VehicleEntity) getArguments()
                .getSerializable(Constants.BUNDLE_VIRTUAL_BOARDS_TIME_VEHICLE);

        if (savedInstanceState == null) {
            vbTimeEmptyText = getArguments().getString(
                    Constants.BUNDLE_VIRTUAL_BOARDS_TIME_EMPTY_LIST);
        } else {
            vbTimeEmptyText = savedInstanceState
                    .getString(BUNDLE_VB_TIME_EMPTY_TEXT);
        }

        // Set the ListAdapter
        setListAdapter(vbTimeEmptyText);

        return myFragmentView;
    }

    @Override
    public void onSaveInstanceState(Bundle savedInstanceState) {
        super.onSaveInstanceState(savedInstanceState);

        savedInstanceState
                .putString(BUNDLE_VB_TIME_EMPTY_TEXT, vbTimeEmptyText);
    }

    @Override
    public void onListItemClick(ListView l, View v, int position, long id) {
        // A second tap comes before the new screen is shown
        if (isLineOpened) {
            return;
        }
        isLineOpened = true;

        VehicleEntity vehicle = (VehicleEntity) getListAdapter().getItem(position);
        ProgressDialog progressDialog = new ProgressDialog(context);
        progressDialog.setMessage(Html.fromHtml(String.format(
                getString(R.string.pt_item_loading_schedule),
                ActivityUtils.getVehicleTitle(context, vehicle))));
        // The loading always ends with closing its dialog, also when there is no new screen after it
        progressDialog.setOnDismissListener(dialog -> l.postDelayed(() -> isLineOpened = false, TAP_PAUSE));
        new RetrievePublicTransportDirectionApi(context, this, progressDialog, vehicle,
                vbTimeStation.getNumber()).execute();
    }

    @Override
    public void onFragmentRefresh(Object obj, String vbTimeEmptyText) {
        VirtualBoardsStationEntity newVBTimeStation = (VirtualBoardsStationEntity) obj;
        vbTimeStation.setVirtualBoardsTimeStation(newVBTimeStation);
        vbTimeStation.sortVehicles();

        setListAdapter(vbTimeEmptyText);

        // Notify the widget that refresh has stopped
        if (vbListSwipeRefresh != null) {
            vbListSwipeRefresh.setRefreshing(false);
        }
    }

    /**
     * Trigger the {@link SwipeRefreshLayout} programmatically.
     */
    public void refreshFragment() {
        if (vbListSwipeRefresh != null) {
            vbListSwipeRefresh.post(() -> vbListSwipeRefresh.setRefreshing(true));
        }
    }

    /**
     * Set list adapter and the appropriate text message to it
     */
    private void setListAdapter(String vbTimeEmptyText) {

        VirtualBoardsTimeAdapter vbTimeAdapter = (VirtualBoardsTimeAdapter) getListAdapter();
        if (vbTimeAdapter == null) {
            vbTimeAdapter = new VirtualBoardsTimeAdapter(context, vbTimeStation);
            setListAdapter(vbTimeAdapter);
        } else {
            vbTimeAdapter.notifyDataSetChanged();

            if (vbTimeStation.getVehiclesList().size() > 0) {
                getListView().setSelectionFromTop(0, 0);
            }
        }

        // Check if the list adapter is empty, so show a text message with the
        // problem
        if (vbTimeAdapter.isEmpty()) {
            vbTimeEmptyText = Utils.isEmpty(vbTimeEmptyText)
                    ? context.getString(R.string.app_internet_or_info_error)
                    : vbTimeEmptyText;
            vbListEmptyTextView.setText(Html.fromHtml(vbTimeEmptyText));
        }

        this.vbTimeEmptyText = vbTimeEmptyText;
    }
}