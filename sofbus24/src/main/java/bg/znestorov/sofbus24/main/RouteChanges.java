package bg.znestorov.sofbus24.main;

import android.app.ActionBar;
import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.util.ArrayList;

import bg.znestorov.sofbus24.entity.LoadTypeEnum;
import bg.znestorov.sofbus24.entity.RouteChangesEntity;
import bg.znestorov.sofbus24.route.changes.RetrieveRouteChangesApi;
import bg.znestorov.sofbus24.route.changes.RouteChangesAdapter;
import bg.znestorov.sofbus24.utils.EdgeToEdgeUtils;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.Utils;
import bg.znestorov.sofbus24.utils.activity.ListActivity;

/**
 * RouteChanges activity containing information about the changes in the public
 * transport routes
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class RouteChanges extends ListActivity {

    public static final String BUNDLE_ROUTE_CHANGES_NEWS_LIST = "ROUTE CHANGES NEWS LIST";
    private static final String BUNDLE_LOAD_TIME = "LOAD TIME";
    private Activity context;
    private SwipeRefreshLayout routeChangesSwipeRefresh;
    private RouteChangesAdapter routeChangesAdapter;
    private String loadTime;
    private ArrayList<RouteChangesEntity> routeChangesList = new ArrayList<RouteChangesEntity>();

    @Override
    @SuppressWarnings("unchecked")
    protected void onCreate(final Bundle savedInstanceState) {
        ThemeChange.selectTheme(this);
        super.onCreate(savedInstanceState);

        LanguageChange.selectLocale(this);
        setContentView(R.layout.activity_route_changes);

        // Get the current context
        context = RouteChanges.this;

        // Check the bundle state of the activity
        if (savedInstanceState == null) {
            routeChangesList = (ArrayList<RouteChangesEntity>) getIntent()
                    .getExtras()
                    .getSerializable(BUNDLE_ROUTE_CHANGES_NEWS_LIST);
            loadTime = Utils.getCurrentDateTime();
        } else {
            routeChangesList.clear();
            routeChangesList
                    .addAll((ArrayList<RouteChangesEntity>) savedInstanceState
                            .getSerializable(BUNDLE_ROUTE_CHANGES_NEWS_LIST));
            loadTime = savedInstanceState.getString(BUNDLE_LOAD_TIME);
        }

        // Initialize the ActionBar and the Layout fields
        initActionBar();
        initLayoutFields();
        setListAdapter();

        // Resolve the issue of the action bar overlapping on Android 16+
        EdgeToEdgeUtils.fixActionBar(context);
    }

    @Override
    public void onSaveInstanceState(Bundle savedInstanceState) {
        super.onSaveInstanceState(savedInstanceState);

        savedInstanceState.putSerializable(BUNDLE_ROUTE_CHANGES_NEWS_LIST,
                routeChangesList);
        savedInstanceState.putString(BUNDLE_LOAD_TIME, loadTime);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.activity_route_changes_actions, menu);

        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {

        switch (item.getItemId()) {
            case android.R.id.home:
                finish();
                return true;
            case R.id.action_route_changes_refresh:
                routeChangesSwipeRefresh.post(() -> {
                    routeChangesSwipeRefresh.setRefreshing(true);
                    actionsOnRefresh(); // call the method directly (not automatically triggered)
                });
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    @Override
    public void onListItemClick(ListView l, View v, int position, long id) {

        // The last row shows where the information is from
        if (position < routeChangesList.size()) {
            Intent routeChangesNewsIntent = new Intent(context, RouteChangesNews.class);
            routeChangesNewsIntent.putExtra(RouteChangesNews.BUNDLE_ROUTE_CHANGES_NEWS,
                    routeChangesList.get(position));
            startActivity(routeChangesNewsIntent);
        }
    }

    /**
     * Initialize the ActionBar
     */
    private void initActionBar() {
        ActionBar actionBar = getActionBar();
        actionBar.setNavigationMode(ActionBar.NAVIGATION_MODE_STANDARD);
        actionBar.setDisplayHomeAsUpEnabled(true);
        actionBar.setTitle(getString(R.string.route_changes_title));
        showLoadTime(loadTime);
    }

    /**
     * Initialize the Layout fields
     */
    private void initLayoutFields() {
        // Configure the SwipeRefresh layout
        routeChangesSwipeRefresh = findViewById(R.id.route_changes_swipe_refresh);
        routeChangesSwipeRefresh.setOnRefreshListener(this::actionsOnRefresh);
    }

    /**
     * Set the list adapter
     */
    private void setListAdapter() {
        TextView credit = (TextView) getLayoutInflater().inflate(
                R.layout.activity_route_changes_credit, getListView(), false);
        showCredit(credit);
        getListView().addFooterView(credit, null, false);

        routeChangesAdapter = new RouteChangesAdapter(context, routeChangesList);
        setListAdapter(routeChangesAdapter);
    }

    /**
     * Actions on refresh the route changes news
     */
    private void actionsOnRefresh() {

        ProgressDialog progressDialog = new ProgressDialog(context);
        progressDialog.setMessage(getString(R.string.route_changes_loading));

        RetrieveRouteChangesApi retrieveRouteChangesApi = new RetrieveRouteChangesApi(
                context, progressDialog, LoadTypeEnum.REFRESH);
        retrieveRouteChangesApi.execute();
    }

    /**
     * Refresh the content of the route changes list
     *
     * @param newRouteChangesList the list with the new route changes entities (null if they are not
     *                            loaded, then the old ones stay)
     */
    public void refreshRouteChangesList(
            ArrayList<RouteChangesEntity> newRouteChangesList) {

        if (newRouteChangesList != null) {
            routeChangesList.clear();
            routeChangesList.addAll(newRouteChangesList);
            routeChangesAdapter.notifyDataSetChanged();

            getListView().setSelectionFromTop(0, 0);
            showLoadTime(Utils.getCurrentDateTime());
        }

        // Notify the widget that refresh has stopped
        routeChangesSwipeRefresh.setRefreshing(false);
    }

    /**
     * Show when the information is loaded
     */
    private void showLoadTime(String time) {
        loadTime = time;
        getActionBar().setSubtitle(time);
    }

    /**
     * Show where the information is from, with a link to the licence
     *
     * @param credit the view for the text
     */
    static void showCredit(TextView credit) {
        credit.setText(Html.fromHtml(credit.getContext().getString(R.string.route_changes_credit)));
        credit.setMovementMethod(LinkMovementMethod.getInstance());
    }
}
