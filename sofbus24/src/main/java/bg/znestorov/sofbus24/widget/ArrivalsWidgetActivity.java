package bg.znestorov.sofbus24.widget;

import android.app.ActionBar;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.SQLException;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import bg.znestorov.sofbus24.databases.Sofbus24DatabaseUtils;
import bg.znestorov.sofbus24.databases.Sofbus24SQLite;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.EdgeToEdgeUtils;
import bg.znestorov.sofbus24.utils.StopName;
import bg.znestorov.sofbus24.utils.ThemeChange;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * The settings of the arrivals widget. The user chooses a station from the favourite ones or
 * searches for it, and then may choose some of its lines.
 */
public class ArrivalsWidgetActivity extends Activity {

    private static final String BUNDLE_CHOICE = "ARRIVALS WIDGET CHOICE";
    private static final long SEARCH_DELAY_MS = 200;

    private int widgetId;
    private ArrivalsWidgetStation chosen;
    /**
     * The chosen lines. It is empty for all lines.
     */
    private final List<VehicleEntity> lines = new ArrayList<>();

    private View searchView;
    private EditText queryView;
    private ListView stationsView;
    private View chosenView;
    private GridLayout linesView;
    private View orderView;
    private RadioButton byTimeView;
    private Switch liveView;

    private final Runnable searchTask = this::search;

    /**
     * The colors of the widget follow the system, but here they should follow the theme that is
     * chosen in the application
     */
    @Override
    protected void attachBaseContext(Context context) {
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (ThemeChange.isLightTheme(context)
                ? Configuration.UI_MODE_NIGHT_NO : Configuration.UI_MODE_NIGHT_YES);

        super.attachBaseContext(ArrivalsWidget.createLocalizedContext(
                context.createConfigurationContext(configuration)));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeChange.selectTheme(this);
        super.onCreate(savedInstanceState);

        widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish();
            return;
        }

        // The application may have never been opened
        if (!getDatabasePath(Sofbus24SQLite.DB_NAME).exists()) {
            Sofbus24DatabaseUtils.createOrUpgradeSofbus24Database(this);
        }

        setContentView(R.layout.activity_arrivals_widget);
        ActionBar actionBar = getActionBar();
        actionBar.setDisplayHomeAsUpEnabled(true);
        actionBar.setTitle(getString(R.string.arrivals_widget_title));

        initViews();

        // Resolve the issue of the action bar overlapping on Android 16+
        EdgeToEdgeUtils.fixActionBar(this);
        fixKeyboard();

        // The settings of an existing widget can be changed on Android 9+
        String savedChoice = ArrivalsWidget.getSettings(this).getString(String.valueOf(widgetId), null);
        ((TextView) findViewById(R.id.arrivals_widget_setup_save)).setText(
                savedChoice == null ? R.string.arrivals_widget_add : R.string.app_button_save);

        // Android keeps the state of the buttons and of the switch when the screen is rotated
        boolean isByTime = savedChoice != null && ArrivalsWidgetData.fromJson(savedChoice).isByTime;
        ((RadioButton) findViewById(isByTime ? R.id.arrivals_widget_setup_by_time
                : R.id.arrivals_widget_setup_by_number)).setChecked(true);
        liveView.setChecked(savedChoice != null && ArrivalsWidgetLive.getTimeLeft(
                this, widgetId, ArrivalsWidgetData.fromJson(savedChoice)) > 0);

        String choice = savedInstanceState == null
                ? savedChoice : savedInstanceState.getString(BUNDLE_CHOICE);
        if (choice != null) {
            ArrivalsWidgetData data = ArrivalsWidgetData.fromJson(choice);
            try {
                ArrivalsWidgetStation station = ArrivalsWidgetStation.create(
                        this, Collections.singletonList(data.station)).get(0);
                for (ArrivalsWidgetData.Line line : data.lines) {
                    // The line may not go through the station anymore
                    VehicleEntity vehicle = station.findLine(line.number, line.type);
                    if (vehicle != null) {
                        lines.add(vehicle);
                    }
                }
                showStation(station);
            } catch (SQLException e) {
                // The database is damaged, so only the search is shown
            }
        }
        search();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (chosen != null) {
            state.putString(BUNDLE_CHOICE, new ArrivalsWidgetData(chosen.station, lines).toJson());
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void initViews() {
        searchView = findViewById(R.id.arrivals_widget_setup_search);
        queryView = (EditText) findViewById(R.id.arrivals_widget_setup_query);
        stationsView = (ListView) findViewById(R.id.arrivals_widget_setup_stations);
        chosenView = findViewById(R.id.arrivals_widget_setup_chosen);
        linesView = (GridLayout) findViewById(R.id.arrivals_widget_setup_station_lines);
        liveView = (Switch) findViewById(R.id.arrivals_widget_setup_live);
        liveView.setText(createText(R.string.arrivals_widget_live_switch, R.string.arrivals_widget_live_switch_info));
        orderView = findViewById(R.id.arrivals_widget_setup_order);
        ((TextView) findViewById(R.id.arrivals_widget_setup_by_number)).setText(
                createText(R.string.arrivals_widget_by_number, R.string.arrivals_widget_by_number_info));
        byTimeView = (RadioButton) findViewById(R.id.arrivals_widget_setup_by_time);
        byTimeView.setText(createText(R.string.arrivals_widget_by_time, R.string.arrivals_widget_by_time_info));

        findViewById(R.id.arrivals_widget_setup_field).setBackground(
                createBackground(this, R.color.arrivals_widget_tile, 0, 26, 26));
        View clearView = findViewById(R.id.arrivals_widget_setup_clear);
        clearView.setOnClickListener(view -> queryView.setText(""));
        queryView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                clearView.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
                queryView.removeCallbacks(searchTask);
                queryView.postDelayed(searchTask, SEARCH_DELAY_MS);
            }
        });
        stationsView.setOnItemClickListener((parent, view, position, id) -> {
            lines.clear();
            showStation((ArrivalsWidgetStation) parent.getItemAtPosition(position));
        });

        findViewById(R.id.arrivals_widget_setup_change).setOnClickListener(view -> {
            chosen = null;
            chosenView.setVisibility(View.GONE);
            searchView.setVisibility(View.VISIBLE);
        });
        View saveView = findViewById(R.id.arrivals_widget_setup_save);
        saveView.setBackground(createBackground(this, R.color.arrivals_widget_trolley, 0, 26, 26));
        saveView.setOnClickListener(view -> save());
    }

    /**
     * The name of a setting and a smaller text under it. A screen reader says both together.
     */
    private CharSequence createText(int nameId, int infoId) {
        SpannableStringBuilder text = new SpannableStringBuilder(getString(nameId)).append('\n');
        int start = text.length();
        text.append(getString(infoId));
        text.setSpan(new RelativeSizeSpan(0.875f), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new ForegroundColorSpan(getColor(R.color.arrivals_widget_secondary_text)), start,
                text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /**
     * On Android 15+ the application is behind the keyboard, so the last stations would be hidden
     */
    private void fixKeyboard() {
        findViewById(R.id.arrivals_widget_setup).setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                int keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
                int systemBars = insets.getInsets(WindowInsets.Type.systemBars()).bottom;
                view.setPadding(0, 0, 0, Math.max(0, keyboard - systemBars));
            }
            return insets;
        });
    }

    /**
     * Find the stations in the background. The favourite ones are shown if nothing is searched.
     */
    private void search() {
        String query = getQuery();
        new Thread(() -> {
            List<ArrivalsWidgetStation> stations = ArrivalsWidgetStation.find(this, query);
            runOnUiThread(() -> {
                // The text may be changed meanwhile
                if (!isDestroyed() && query.equals(getQuery())) {
                    showStations(query, stations);
                }
            });
        }).start();
    }

    private String getQuery() {
        return queryView.getText().toString().trim();
    }

    private void showStations(String query, List<ArrivalsWidgetStation> stations) {
        stationsView.setAdapter(new ArrivalsWidgetStationAdapter(this, stations, query.isEmpty()));

        TextView emptyView = (TextView) findViewById(R.id.arrivals_widget_setup_empty);
        emptyView.setVisibility(stations.isEmpty() ? View.VISIBLE : View.GONE);
        emptyView.setText(query.isEmpty() ? getString(R.string.arrivals_widget_search_info)
                : getString(R.string.arrivals_widget_not_found, query));

        // There is nothing to choose without a search
        if (stations.isEmpty() && query.isEmpty() && chosen == null) {
            ActivityUtils.showKeyboard(this, queryView);
        }
    }

    private void showStation(ArrivalsWidgetStation chosenStation) {
        chosen = chosenStation;
        ActivityUtils.hideKeyboard(this, queryView);
        searchView.setVisibility(View.GONE);
        chosenView.setVisibility(View.VISIBLE);

        StationEntity station = chosen.station;
        String nameOfStop = StopName.getNameOfStop(this, station);
        ((TextView) findViewById(R.id.arrivals_widget_setup_station_name)).setText(
                StopName.getName(this, nameOfStop, station.getName()));
        ((TextView) findViewById(R.id.arrivals_widget_setup_station_number)).setText(
                station.isMetroStationByType() ? getString(R.string.sch_search_tab_metro)
                        : StopName.getSmallLine(this, nameOfStop, station.getFormattedNumber(),
                        chosen.direction.isEmpty() ? ""
                                : getString(R.string.arrivals_widget_to, chosen.direction)));
        showLines();
    }

    /**
     * Show all lines of the station as buttons. There is nothing to choose if it has a single line.
     */
    private void showLines() {
        List<VehicleEntity> stationLines = chosen.lines;
        View allLinesView = findViewById(R.id.arrivals_widget_setup_all_lines);
        allLinesView.setVisibility(stationLines.size() > 1 ? View.VISIBLE : View.GONE);
        initLineView(allLinesView, null);

        linesView.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; stationLines.size() > 1
                && (i < stationLines.size() || i % linesView.getColumnCount() != 0); i++) {
            // The empty views keep the size of the buttons on the last row
            View view = i < stationLines.size() ? createLineView(stationLines.get(i)) : new View(this);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            int margin = Math.round(4 * density);
            params.width = 0;
            params.height = Math.round(48 * density);
            params.setMargins(margin, margin, margin, margin);
            linesView.addView(view, params);
        }
        showChoice();
    }

    /**
     * Mark the chosen lines. The buttons stay the same, so a screen reader stays on the tapped one.
     */
    private void showChoice() {
        // The metro has no live mode
        liveView.setVisibility(ArrivalsWidgetLive.isMetroOnly(new ArrivalsWidgetData(chosen.station, lines))
                ? View.GONE : View.VISIBLE);
        // A single line has no order
        orderView.setVisibility(chosen.lines.size() > 1 && lines.size() != 1 ? View.VISIBLE : View.GONE);

        markLineView(findViewById(R.id.arrivals_widget_setup_all_lines), lines.isEmpty(),
                R.color.arrivals_widget_trolley_tint, R.color.arrivals_widget_trolley);
        for (int i = 0; i < linesView.getChildCount() && i < chosen.lines.size(); i++) {
            VehicleEntity vehicle = chosen.lines.get(i);
            markLineView(linesView.getChildAt(i), lines.contains(vehicle),
                    ArrivalsWidgetRenderer.getTintId(vehicle.getType()),
                    ArrivalsWidgetRenderer.getColorId(vehicle.getType()));
        }
    }

    private View createLineView(VehicleEntity vehicle) {
        VehicleTypeEnum type = vehicle.getType();
        int colorId = ArrivalsWidgetRenderer.getColorId(type);
        int iconId = ArrivalsWidgetRenderer.getIconId(type);

        View view = getLayoutInflater().inflate(R.layout.activity_arrivals_widget_line, linesView, false);
        TextView numberView = (TextView) view.findViewById(R.id.arrivals_widget_setup_line_number);
        numberView.setText(vehicle.getNumber());
        numberView.setTextColor(getColor(colorId));
        ImageView iconView = (ImageView) view.findViewById(R.id.arrivals_widget_setup_line_icon);
        iconView.setVisibility(iconId == 0 ? View.GONE : View.VISIBLE);
        if (iconId != 0) {
            iconView.setImageResource(iconId);
            iconView.setColorFilter(getColor(colorId));
            view.setContentDescription(getString(ArrivalsWidgetRenderer.getNameId(type))
                    + " " + vehicle.getNumber());
        }

        initLineView(view, vehicle);
        return view;
    }

    /**
     * Set the action of the button of a line (null for all lines). A tap adds the line or removes it.
     * Without the last one all lines are chosen.
     */
    private void initLineView(View view, VehicleEntity vehicle) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setCheckable(true);
                info.setChecked(host.isActivated());
            }

            @Override
            public void onInitializeAccessibilityEvent(View host, AccessibilityEvent event) {
                super.onInitializeAccessibilityEvent(host, event);
                event.setChecked(host.isActivated());
            }
        });
        view.setOnClickListener(clickedView -> {
            if (vehicle == null) {
                lines.clear();
            } else if (!lines.remove(vehicle)) {
                lines.add(vehicle);
            }
            showChoice();
        });
    }

    private void markLineView(View view, boolean isChosen, int tintId, int colorId) {
        view.setActivated(isChosen);
        view.setBackground(createBackground(this, isChosen ? tintId : R.color.arrivals_widget_tile,
                isChosen ? colorId : 0, 14, 14));
    }

    /**
     * Create a rounded background, which shows when it is touched
     *
     * @param strokeId     the color of the border or 0 if there isn't one
     * @param topRadius    the radius of the top corners in dp
     * @param bottomRadius the radius of the bottom corners in dp
     */
    static Drawable createBackground(Context context, int colorId, int strokeId, int topRadius,
                                     int bottomRadius) {
        float density = context.getResources().getDisplayMetrics().density;
        float top = topRadius * density;
        float bottom = bottomRadius * density;

        GradientDrawable shape = new GradientDrawable();
        shape.setColor(context.getColor(colorId));
        shape.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
        if (strokeId != 0) {
            shape.setStroke(Math.round(2 * density), context.getColor(strokeId));
        }

        return new RippleDrawable(ColorStateList.valueOf(0x22808080), shape, null);
    }

    /**
     * Get the chosen lines in the order of the buttons, because a message of the widget names them
     */
    private List<VehicleEntity> getOrderedLines() {
        List<VehicleEntity> ordered = new ArrayList<>(chosen.lines);
        ordered.retainAll(lines);
        return ordered;
    }

    private void save() {
        // Otherwise its data would stay saved and it would be loaded all the time
        if (!ArrivalsWidget.isAdded(this, widgetId)) {
            finish();
            return;
        }

        // The arrivals of the same choice stay, because there may be no internet for new ones
        String json = ArrivalsWidget.getSettings(this).getString(String.valueOf(widgetId), null);
        ArrivalsWidgetData data = json == null ? null : ArrivalsWidgetData.fromJson(json);
        if (data == null || !data.isFor(chosen.station, lines)) {
            data = new ArrivalsWidgetData(chosen.station, getOrderedLines());
        }
        data.hasSameNumbers = chosen.hasSameNumbers();
        data.isByTime = byTimeView.isChecked();
        ArrivalsWidget.save(this, widgetId, data);
        // The hour of a widget that is already on does not start again
        if (liveView.getVisibility() == View.VISIBLE && liveView.isChecked()) {
            ArrivalsWidgetLive.turnOn(this, widgetId);
        } else {
            ArrivalsWidgetLive.turnOff(this, widgetId);
        }
        sendBroadcast(ArrivalsWidget.createUpdateIntent(this, widgetId));
        ArrivalsWidget.drawSameName(this, widgetId, json, data.toJson());

        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        finish();
    }

}
