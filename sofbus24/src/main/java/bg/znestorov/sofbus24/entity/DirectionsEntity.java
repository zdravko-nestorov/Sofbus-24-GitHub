package bg.znestorov.sofbus24.entity;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Used for transferring information from ScheduleFragment (HomeScreen) to the
 * PublicTransport activity
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class DirectionsEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    private VehicleEntity vehicle;
    private int activeDirection;
    // The number of the stop, from which the line is opened, null if it is opened from another place.
    // The old versions saved a number in "activeStation", so this one has another name
    private String currentStation;

    private ArrayList<String> vt;
    private ArrayList<String> lid;
    private ArrayList<String> rid;

    private ArrayList<String> directionsNames;
    private ArrayList<ArrayList<StationEntity>> directionsList;


    public DirectionsEntity() {

        this.vt = new ArrayList<String>();
        this.lid = new ArrayList<String>();
        this.rid = new ArrayList<String>();

        this.directionsNames = new ArrayList<String>();
        this.directionsList = new ArrayList<ArrayList<StationEntity>>();
    }

    /**
     * Constructor used to create a DirectionEntity object to retrieve the
     * schedule from the VirtualBoardsTime activity
     *
     * @param vehicle the vehicle on the current row in the VirtualBoardsTime list
     *                activity
     */
    public DirectionsEntity(VehicleEntity vehicle) {

        this.vehicle = vehicle;

        this.vt = new ArrayList<String>();
        this.vt.add(String.valueOf(vehicle.getVt()));

        this.lid = new ArrayList<String>();
        this.lid.add(String.valueOf(vehicle.getLid()));

        this.rid = new ArrayList<String>();
        this.rid.add(String.valueOf(vehicle.getRid()));

        this.directionsNames = new ArrayList<String>();
        this.directionsList = new ArrayList<ArrayList<StationEntity>>();
    }

    public DirectionsEntity(DirectionsEntity directionsEntity,
                            int activeDirection) {

        this.vehicle = directionsEntity.getVehicle();
        this.activeDirection = activeDirection;
        this.currentStation = directionsEntity.getCurrentStation();

        this.vt = directionsEntity.getVt();
        this.lid = directionsEntity.getLid();
        this.rid = directionsEntity.getRid();

        this.directionsNames = directionsEntity.getDirectionsNames();
        this.directionsList = directionsEntity.getDirectionsList();
    }

    public DirectionsEntity(VehicleEntity vehicle, int activeDirection,
                            ArrayList<String> directionsNames,
                            ArrayList<ArrayList<StationEntity>> directionsList) {

        this.vehicle = vehicle;
        this.activeDirection = activeDirection;

        this.directionsNames = directionsNames;
        this.directionsList = directionsList;
    }

    public DirectionsEntity(VehicleEntity vehicle, int activeDirection,
                            String currentStation, ArrayList<String> vt, ArrayList<String> lid,
                            ArrayList<String> rid, ArrayList<String> directionsNames,
                            ArrayList<ArrayList<StationEntity>> directionsList) {

        this.vehicle = vehicle;
        this.activeDirection = activeDirection;
        this.currentStation = currentStation;

        this.vt = vt;
        this.lid = lid;
        this.rid = rid;

        this.directionsNames = directionsNames;
        this.directionsList = directionsList;
    }

    public VehicleEntity getVehicle() {
        return vehicle;
    }

    public void setVehicle(VehicleEntity vehicle) {
        this.vehicle = vehicle;
    }

    public int getActiveDirection() {
        return activeDirection;
    }

    public void setActiveDirection(int activeDirection) {
        this.activeDirection = activeDirection;
    }

    public String getCurrentStation() {
        return currentStation;
    }

    public void setCurrentStation(String currentStation) {
        this.currentStation = currentStation;
    }

    public ArrayList<String> getDirectionsNames() {
        return directionsNames;
    }

    public void setDirectionsNames(ArrayList<String> directionsNames) {
        this.directionsNames = directionsNames;
    }

    public ArrayList<ArrayList<StationEntity>> getDirectionsList() {
        return directionsList;
    }

    public void setDirectionsList(
            ArrayList<ArrayList<StationEntity>> directionsList) {
        this.directionsList = directionsList;
    }

    public ArrayList<String> getVt() {
        return vt;
    }

    public void setVt(ArrayList<String> vt) {
        this.vt = vt;
    }

    public ArrayList<String> getLid() {
        return lid;
    }

    public void setLid(ArrayList<String> lid) {
        this.lid = lid;
    }

    public ArrayList<String> getRid() {
        return rid;
    }

    public void setRid(ArrayList<String> rid) {
        this.rid = rid;
    }

    /**
     * Find the direction of a vehicle that comes to a stop. A line can have more than two directions,
     * and some stops are in more than one of them
     *
     * @param station     the number of the stop
     * @param lastStation the number of the last stop of the vehicle, null if it is not known
     * @return the position of the direction, or -1 when it is not sure
     */
    public int findDirection(String station, String lastStation) {
        List<Integer> withStation = new ArrayList<>();
        List<Integer> withLastStation = new ArrayList<>();
        List<Integer> withLastStationAfter = new ArrayList<>();
        for (int i = 0; i < directionsList.size(); i++) {
            List<String> numbers = new ArrayList<>();
            for (StationEntity directionStation : directionsList.get(i)) {
                numbers.add(directionStation.getNumber());
            }

            int position = numbers.indexOf(station);
            if (position == -1) {
                continue;
            }
            withStation.add(i);
            if (numbers.get(numbers.size() - 1).equals(lastStation)) {
                withLastStation.add(i);
            }
            // A short run ends before the end of the direction
            if (numbers.lastIndexOf(lastStation) > position) {
                withLastStationAfter.add(i);
            }
        }

        for (List<Integer> found : Arrays.asList(withStation, withLastStation, withLastStationAfter)) {
            if (found.size() == 1) {
                return found.get(0);
            }
        }
        return -1;
    }

    /**
     * Check if the direction entity is set correctly
     *
     * @return if the directions' names and stations are set
     */
    public boolean isDirectionSet() {
        return directionsNames != null && directionsList != null
                && directionsNames.size() > 0 && directionsList.size() > 0
                && directionsNames.size() == directionsList.size();
    }

    @Override
    public String toString() {
        return getClass().getName() + " {\n\tvehicle: " + vehicle
                + "\n\tactiveDirection: " + activeDirection
                + "\n\tcurrentStation: " + currentStation + "\n\tvt: " + vt
                + "\n\tlid: " + lid + "\n\trid: " + rid
                + "\n\tdirectionsNames: " + directionsNames
                + "\n\tdirectionsList: " + directionsList
                + "\n}";
    }

}