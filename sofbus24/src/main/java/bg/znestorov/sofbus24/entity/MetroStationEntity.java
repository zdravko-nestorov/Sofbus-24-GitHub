package bg.znestorov.sofbus24.entity;

import android.app.Activity;

import java.io.Serializable;

import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.TranslatorCyrillicToLatin;

/**
 * Class representing each station of the metro (add direction)
 *
 * @author Zdravko Nestorov
 */
public class MetroStationEntity extends StationEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    private String direction;

    public MetroStationEntity(StationEntity station) {
        this(station, null);
    }

    public MetroStationEntity(StationEntity station, String direction) {
        super(station.getSkgtId(), station.getNumber(), station.getName(), station.getLat(),
                station.getLon(), station.getType(), station.getCustomField());

        setOriginalName(station.getOriginalName());
        this.direction = direction;
    }

    public String getDirection(Activity context) {
        String language = LanguageChange.getUserLocale(context);
        if (!"bg".equals(language)) {
            direction = TranslatorCyrillicToLatin.translate(context, direction);
        }

        return direction;
    }

    @Override
    public String toString() {
        return getClass().getName() + " {\n\tdirection: " + direction + "\n}";
    }
}
