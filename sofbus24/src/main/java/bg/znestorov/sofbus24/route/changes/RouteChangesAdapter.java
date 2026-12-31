package bg.znestorov.sofbus24.route.changes;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Filterable;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

import bg.znestorov.sofbus24.entity.RouteChangesEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.utils.ThemeChange;

/**
 * Array Adapter used to show the route changes news in a list view
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class RouteChangesAdapter extends ArrayAdapter<RouteChangesEntity>
        implements Filterable {

    private final Activity context;
    private final List<RouteChangesEntity> roadChangesList;
    private final ColorStateList iconTint;

    public RouteChangesAdapter(Activity context,
                               List<RouteChangesEntity> roadChangesList) {
        super(context, R.layout.activity_route_changes_list_item,
                roadChangesList);

        this.context = context;
        this.roadChangesList = roadChangesList;
        this.iconTint = ThemeChange.getIconTint(context);
    }

    /**
     * Creating the elements of the ListView
     */
    @Override
    @SuppressLint("InflateParams")
    public View getView(int position, View convertView, ViewGroup parent) {
        View rowView = convertView;
        ViewHolder viewHolder;

        // Reuse views
        if (rowView == null) {
            LayoutInflater inflater = context.getLayoutInflater();
            rowView = inflater.inflate(
                    R.layout.activity_route_changes_list_item, null);

            // Configure view holder
            viewHolder = new ViewHolder();
            viewHolder.roadChangesImage = (ImageView) rowView
                    .findViewById(R.id.route_changes_item_image);
            viewHolder.roadChangesTitle = (TextView) rowView
                    .findViewById(R.id.route_changes_item_title);
            viewHolder.roadChangesValidFromDate = (TextView) rowView
                    .findViewById(R.id.route_changes_item_valid_from_date);
            rowView.setTag(viewHolder);
        } else {
            viewHolder = (ViewHolder) rowView.getTag();
        }

        // Fill the data
        RouteChangesEntity routeChanges = roadChangesList.get(position);

        viewHolder.roadChangesImage.setImageResource(getImage(routeChanges.getType()));
        viewHolder.roadChangesImage.setImageTintList(iconTint);
        viewHolder.roadChangesTitle.setText(routeChanges.getTitle());
        viewHolder.roadChangesValidFromDate.setVisibility(
                routeChanges.getValidFromDate().isEmpty() ? View.GONE : View.VISIBLE);
        viewHolder.roadChangesValidFromDate.setText(context.getString(
                R.string.route_changes_label_valid_from,
                routeChanges.getValidFromDate()));

        return rowView;
    }

    /**
     * Get the icon of the lines, the same as in the history
     */
    private static int getImage(VehicleTypeEnum type) {
        switch (type) {
            case BUS:
                return R.drawable.ic_history_bus;
            case TROLLEY:
                return R.drawable.ic_history_trolley;
            case TRAM:
                return R.drawable.ic_history_tram;
            case METRO:
                return R.drawable.ic_history_metro;
            default:
                return R.drawable.ic_history_station;
        }
    }

    // Used for optimize performance of the ListView
    static class ViewHolder {
        ImageView roadChangesImage;
        TextView roadChangesTitle;
        TextView roadChangesValidFromDate;
    }

}