package bg.znestorov.sofbus24.entity;

import java.io.Serializable;

/**
 * Class representing each station of the public transport (add direction and
 * schedule)
 *
 * @author Zdravko Nestorov
 */
public class PublicTransportStationEntity extends StationEntity implements
        Serializable {

    private static final long serialVersionUID = 1L;

    private String id;
    private String direction;

    public PublicTransportStationEntity() {
        super();
    }

    public PublicTransportStationEntity(StationEntity station) {
        super(station.getSkgtId(), station.getNumber(), station.getName(), station.getLat(),
                station.getLon(), station.getType(), station.getCustomField());

        setOriginalName(station.getOriginalName());
    }

    public PublicTransportStationEntity(StationEntity station, String id) {
        super(station.getSkgtId(), station.getNumber(), station.getName(), station.getLat(),
                station.getLon(), station.getType(), station.getCustomField());

        setOriginalName(station.getOriginalName());
        this.id = id;
    }

    /**
     * Constructor used from the VirtualBoardsTimeFragment to create a
     * PublicTransportStation object from the current station and the selected
     * vehicle
     *
     * @param station the current station
     * @param vehicle the selected vehicle
     */
    public PublicTransportStationEntity(StationEntity station,
                                        VehicleEntity vehicle) {
        super(station.getSkgtId(), station.getNumber(), station.getName(), station.getLat(),
                station.getLon(), station.getType(), station.getCustomField());

        setOriginalName(station.getOriginalName());
        this.id = String.valueOf(vehicle.getStop());
        this.direction = vehicle.getDirection();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getDirection() {
        return direction;
    }

    public void setDirection(String direction) {
        this.direction = direction;
    }

    @Override
    public String toString() {
        return getClass().getName() + " {\n\tid: " + id + "\n\tdirection: "
                + direction + "\n}";
    }

}