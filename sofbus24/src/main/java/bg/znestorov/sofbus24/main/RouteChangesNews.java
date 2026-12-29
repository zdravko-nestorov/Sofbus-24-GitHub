package bg.znestorov.sofbus24.main;

import android.app.ActionBar;
import android.app.Activity;
import android.os.Bundle;
import android.text.Html;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import bg.znestorov.sofbus24.entity.RouteChangesEntity;
import bg.znestorov.sofbus24.utils.EdgeToEdgeUtils;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.ThemeChange;

/**
 * Activity that shows a single route change news
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class RouteChangesNews extends FragmentActivity {

    public static final String BUNDLE_ROUTE_CHANGES_NEWS = "ROUTE CHANGES NEWS";
    private Activity context;
    private RouteChangesEntity routeChanges;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        ThemeChange.selectTheme(this);
        super.onCreate(savedInstanceState);

        LanguageChange.selectLocale(this);
        setContentView(R.layout.activity_route_changes_news);

        // Get the activity context
        context = RouteChangesNews.this;

        // Check the bundle state of the activity
        routeChanges = (RouteChangesEntity) getIntent().getExtras()
                .getSerializable(BUNDLE_ROUTE_CHANGES_NEWS);

        // Initialize the ActionBar and the Layout fields
        initActionBar();
        initLayoutFields();

        // Resolve the issue of the action bar overlapping on Android 16+
        EdgeToEdgeUtils.fixActionBar(context);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    /**
     * Initialize the ActionBar
     */
    private void initActionBar() {
        ActionBar actionBar = getActionBar();
        actionBar.setNavigationMode(ActionBar.NAVIGATION_MODE_STANDARD);
        actionBar.setDisplayHomeAsUpEnabled(true);
        actionBar.setTitle(getString(R.string.route_changes_title));
    }

    /**
     * Initialize the Layout fields
     */
    private void initLayoutFields() {

        TextView routeChangesNewsTitle = (TextView) findViewById(R.id.route_changes_news_title);
        routeChangesNewsTitle.setText(routeChanges.getTitle());

        if (routeChanges.getValidFromDate().isEmpty()) {
            findViewById(R.id.route_changes_news_valid_from).setVisibility(View.GONE);
        }
        TextView routeChangesNewsValidFromDate = (TextView) findViewById(R.id.route_changes_news_valid_from_date);
        routeChangesNewsValidFromDate.setText(getString(
                R.string.route_changes_label_valid_from,
                routeChanges.getValidFromDate()));

        // It has no source of images, so nothing is loaded from other addresses
        TextView routeChangesNewsArticleBody = (TextView) findViewById(R.id.route_changes_news_article_body);
        routeChangesNewsArticleBody.setText(Html.fromHtml(routeChanges.getArticleBody()));

        RouteChanges.showCredit((TextView) findViewById(R.id.route_changes_credit));
    }
}
