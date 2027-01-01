package bg.znestorov.sofbus24.main;

import android.app.ActionBar;
import android.app.ProgressDialog;
import android.content.pm.PackageManager.NameNotFoundException;
import android.os.Bundle;
import android.text.Html;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.URLSpan;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import bg.znestorov.sofbus24.about.RetrieveAppConfiguration;
import bg.znestorov.sofbus24.utils.EdgeToEdgeUtils;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

public class About extends FragmentActivity {

    private FragmentActivity context;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeChange.selectTheme(this);
        super.onCreate(savedInstanceState);

        LanguageChange.selectLocale(this);
        setContentView(R.layout.activity_about);

        // Get the current context
        context = About.this;

        // Find the TextViews over the layout
        TextView aboutInformation = (TextView) findViewById(R.id.about_information);

        // Set the TextViews a formatted text
        String appVersion = "0.0";
        try {
            appVersion = getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
        } catch (NameNotFoundException e) {
            // This should never be reached (the package exists)
        }
        aboutInformation.setText(Html.fromHtml(String.format(
                ThemeChange.getHtml(this, R.string.about_information),
                getString(R.string.app_name), appVersion)));
        // The links in the text open when they are touched
        aboutInformation.setMovementMethod(LinkMovementMethod.getInstance());

        // The other links are rows of their own, so a finger can touch them easily
        setLinkRow(R.id.about_terms_maps, R.string.about_terms_maps);
        setLinkRow(R.id.about_privacy_google, R.string.about_privacy_google);
        setLinkRow(R.id.about_privacy, R.string.about_privacy);

        // Set up the action bar
        ActionBar actionBar = getActionBar();
        actionBar.setDisplayHomeAsUpEnabled(true);
        actionBar.setTitle(getString(R.string.app_sofbus24));
        actionBar.setSubtitle(String.format(getString(R.string.about_subtitle),
                appVersion));

        // Resolve the issue of the action bar overlapping on Android 16+
        EdgeToEdgeUtils.fixActionBar(context);
    }

    /**
     * Show a link in a row of its own. The whole row opens it, not only its letters
     *
     * @param rowId  the id of the row
     * @param textId the id of the string with the link
     */
    private void setLinkRow(int rowId, int textId) {
        Spanned text = Html.fromHtml(getString(textId));
        URLSpan link = text.getSpans(0, text.length(), URLSpan.class)[0];

        TextView row = (TextView) findViewById(rowId);
        row.setText(text);
        row.setOnClickListener(link::onClick);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present
        getMenuInflater().inflate(R.menu.activity_about_actions, menu);

        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        RetrieveAppConfiguration retrieveAppConfiguration;
        ProgressDialog progressDialog = new ProgressDialog(context);

        switch (item.getItemId()) {
            case android.R.id.home:
                finish();
                return true;
            case R.id.action_about_update_db:
                if (ActivityUtils.haveNetworkConnection(context)) {
                    progressDialog.setMessage(getString(R.string.about_update_db));
                    retrieveAppConfiguration = new RetrieveAppConfiguration(
                            context, null, progressDialog, false);
                    retrieveAppConfiguration.execute();
                } else {
                    ActivityUtils.showNoInternetToast(context);
                }
                return true;
            case R.id.action_about_update_app:
                if (ActivityUtils.haveNetworkConnection(context)) {
                    progressDialog.setMessage(getString(R.string.about_update_app));
                    retrieveAppConfiguration = new RetrieveAppConfiguration(
                            context, null, progressDialog, true);
                    retrieveAppConfiguration.execute();
                } else {
                    ActivityUtils.showNoInternetToast(context);
                }
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

}