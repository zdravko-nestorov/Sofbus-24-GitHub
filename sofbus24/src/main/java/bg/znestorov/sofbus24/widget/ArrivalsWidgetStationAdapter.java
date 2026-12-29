package bg.znestorov.sofbus24.widget;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import java.util.List;

import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.StopName;

/**
 * Shows the stations in the settings of the arrivals widget. The found stations are in groups with the
 * same name and the favourite ones are in a single group.
 */
class ArrivalsWidgetStationAdapter extends ArrayAdapter<ArrivalsWidgetStation> {

    private static final int GROUP_RADIUS = 20;
    private static final int ROW_RADIUS = 4;

    private final Activity context;
    private final boolean areFavourites;

    ArrivalsWidgetStationAdapter(Activity context, List<ArrivalsWidgetStation> stations, boolean areFavourites) {
        super(context, 0, stations);
        this.context = context;
        this.areFavourites = areFavourites;
    }

    @Override
    public View getView(int position, View convertView, final ViewGroup parent) {
        View view = convertView != null ? convertView : LayoutInflater.from(context)
                .inflate(R.layout.activity_arrivals_widget_station, parent, false);
        ArrivalsWidgetStation item = getItem(position);
        boolean isFirst = !isSameGroup(position, position - 1);
        boolean isLast = !isSameGroup(position, position + 1);

        String nameOfStop = StopName.getNameOfStop(context, item.station);
        String name = StopName.getName(context, nameOfStop, item.station.getName());

        TextView headerView = (TextView) view.findViewById(R.id.arrivals_widget_setup_header);
        headerView.setVisibility(isFirst ? View.VISIBLE : View.GONE);
        headerView.setText(areFavourites ? context.getString(R.string.edit_tabs_favourites) : name);

        view.findViewById(R.id.arrivals_widget_setup_row).setBackground(
                ArrivalsWidgetActivity.createBackground(context, R.color.arrivals_widget_tile, 0,
                        isFirst ? GROUP_RADIUS : ROW_RADIUS, isLast ? GROUP_RADIUS : ROW_RADIUS));

        // The numbers of the metro stations are not shown at the stations
        ((TextView) view.findViewById(R.id.arrivals_widget_setup_number)).setText(
                item.station.isMetroStationByType() ? context.getString(R.string.sch_search_tab_metro)
                        : item.station.getFormattedNumber());
        setText(view, R.id.arrivals_widget_setup_name, areFavourites ? name : "");
        setText(view, R.id.arrivals_widget_setup_direction, StopName.getSmallLine(context, nameOfStop,
                item.direction.isEmpty() ? "" : context.getString(R.string.arrivals_widget_to, item.direction)));
        setText(view, R.id.arrivals_widget_setup_lines, createLinesText(item.lines));

        return view;
    }

    private boolean isSameGroup(int position, int otherPosition) {
        return otherPosition >= 0 && otherPosition < getCount() && (areFavourites
                || getItem(position).station.getName()
                .equalsIgnoreCase(getItem(otherPosition).station.getName()));
    }

    private static void setText(View view, int textId, CharSequence text) {
        TextView textView = (TextView) view.findViewById(textId);
        textView.setText(text);
        textView.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
    }

    /**
     * Create a text with the numbers of all lines and an icon before each type
     */
    private CharSequence createLinesText(List<VehicleEntity> lines) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        int size = Math.round(12 * context.getResources().getDisplayMetrics().density);
        VehicleTypeEnum previousType = null;
        for (VehicleEntity line : lines) {
            int color = context.getColor(ArrivalsWidgetRenderer.getColorId(line.getType()));
            int iconId = ArrivalsWidgetRenderer.getIconId(line.getType());

            text.append(text.length() == 0 ? "" : "  ");
            if (iconId != 0 && line.getType() != previousType) {
                Drawable icon = context.getDrawable(iconId).mutate();
                icon.setTint(color);
                icon.setBounds(0, 0, size, size);
                text.append("\u00A0\u00A0");
                text.setSpan(new ImageSpan(icon, ImageSpan.ALIGN_BASELINE),
                        text.length() - 2, text.length() - 1, 0);
            }
            text.append(line.getNumber());
            text.setSpan(new ForegroundColorSpan(color),
                    text.length() - line.getNumber().length(), text.length(), 0);
            previousType = line.getType();
        }

        return text;
    }

}
