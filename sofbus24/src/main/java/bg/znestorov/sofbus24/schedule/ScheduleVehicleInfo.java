package bg.znestorov.sofbus24.schedule;

import android.app.Activity;
import android.app.ProgressDialog;
import android.text.Html;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import java.util.ArrayList;

import bg.znestorov.sofbus24.databases.StationsDataSource;
import bg.znestorov.sofbus24.entity.DirectionsEntity;
import bg.znestorov.sofbus24.entity.PublicTransportStationEntity;
import bg.znestorov.sofbus24.entity.StationEntity;
import bg.znestorov.sofbus24.entity.VehicleEntity;
import bg.znestorov.sofbus24.entity.VehicleTypeEnum;
import bg.znestorov.sofbus24.main.History;
import bg.znestorov.sofbus24.main.R;
import bg.znestorov.sofbus24.publictransport.ChooseDirectionDialog;
import bg.znestorov.sofbus24.publictransport.RetrievePublicTransportDirectionApi;
import bg.znestorov.sofbus24.utils.LanguageChange;
import bg.znestorov.sofbus24.utils.TranslatorCyrillicToLatin;
import bg.znestorov.sofbus24.utils.activity.ActivityUtils;

/**
 * Class used to retrieve info for a SKGT vehicle (used in Schedule tab (home
 * screen) and History activity)
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class ScheduleVehicleInfo {

    private final Activity context;
    private final Object callerInstance;

    private final StationsDataSource stationsDatasource;
    private final String language;

    public ScheduleVehicleInfo(Activity context, Object callerInstance) {

        this.context = context;
        this.callerInstance = callerInstance;

        this.stationsDatasource = new StationsDataSource(context);
        this.language = LanguageChange.getUserLocale(context);
    }

    /**
     * Retrieve an information about the selected vehicle
     *
     * @param vehicle      the selected vehicle
     * @param vehicleTitle the vehicle title in format: "xxxxx xxx"
     */
    public void onListItemClick(VehicleEntity vehicle, String vehicleTitle) {

        ActivityUtils.hideKeyboard(context);
        proceedStandardCase(vehicle, vehicleTitle);

        /* Disable the special processing of the vehicles numbers. Using the API,
         * everything is available directly through the API service
        String vehicleNumber = vehicle.getNumber();
        if ("1-ТБ".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity1TB(vehicle));
        } else if ("6-А".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity6A(vehicle));
        } else if ("4-ТМ".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity4TM(vehicle));
        } else if ("6Т1".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity6T1(vehicle));
        } else if ("6Т2".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity6T2(vehicle));
        } else if ("10-ТМ".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity10TM(vehicle));
        } else if ("11-А".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity11A(vehicle));
        } else if ("11-ТМ".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity11TM(vehicle));
        } else if ("12-А".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity12A(vehicle));
        } else if ("44-Б".equals(vehicleNumber)) {
            proceedSpecialCase(createDirectionEntity44B(vehicle));
        } else {
            proceedStandardCase(vehicle, vehicleTitle);
        }
        */
    }

    /**
     * Retrieve an information about the selected vehicle
     *
     * @param scheduleStationAdapter the ScheduleVehicleAdapter
     * @param position               the position of the selected vehicle
     */
    public void onListItemClick(ScheduleVehicleAdapter scheduleStationAdapter,
                                int position) {

        VehicleEntity vehicle = scheduleStationAdapter
                .getItem(position);
        String rowCaption = scheduleStationAdapter.getVehicleCaption(context,
                vehicle);

        onListItemClick(vehicle, rowCaption);
    }

    /**
     * Create a direction entity in case the vehicle is a bus with number 1-TB
     *
     * @param vehicle the selected vehicle with number 1-TB
     * @return a direction entity for this tram
     */
    private DirectionsEntity createDirectionEntity1TB(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("1");
        lid.add("190");
        rid.add("2509");
        directionsNames
                .add(translateString("ж.к. Левски Г - ж.к. Хаджи Димитър"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0646", "Ж.к. Левски Г", "27987"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0180", "Бл. 28 ж.к.Левски Г", "27988"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0127", "Бл. 10 ж.к.Левски Г", "15178"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2124", "Ул. Поп Груйо", "15166"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1754", "Ул. Витиня", "15144"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1613", "Стадион Г. Аспарухов", "15126"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1862", "Ул. Васил Кънчев", "1029"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2100", "Ул. Острово", "21771"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2040", "Ул. Макгахан", "16758"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1597", "Балкан стар", "21780"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("1");
        lid.add("190");
        rid.add("2538");
        directionsNames
                .add(translateString("ж.к. Хаджи Димитър - ж.к. Левски Г"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1597", "Балкан стар", "21780"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2155", "Ул. Резбарска", "1017"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1947", "Ул. Златица", "16779"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2481", "Ул. Макгахан", "27332"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2107", "Хипермаркет Била", "1030"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1863", "Ул. Васил Кънчев", "15121"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1615", "Стадион Г. Аспарухов", "15133"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1753", "Ул. Витиня", "15145"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2125", "Ж.к. Левски В", "15163"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2128", "Ул. Поп Груйо", "27992"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2182", "Ул. Ст. Доспевски", "4425"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0646", "Ж.к. Левски Г", "27987"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Create a direction entity in case the vehicle is a bus with number 4-TM
     *
     * @param vehicle the selected vehicle with number 4-TM
     * @return a direction entity for this tram
     */
    private DirectionsEntity createDirectionEntity4TM(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("1");
        lid.add("214");
        rid.add("2511");
        directionsNames
                .add(translateString("Автостанция Орландовци - Пл. Централна гара"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0062", "Автостанция Орландовци", "25880"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "6281", "Католически гробищен парк", "26938"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2332", "Централен гробищен парк", "26924"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2311", "Хладилен завод", "26881"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1318", "Пл. Сточна гара", "15263"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1311", "Пл. Сточна гара", "2810"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1275", "Пл. Лъвов мост", "2828"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2002", "Ул. Козлодуй", "3516"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1327", "Пл. Централна гара", "3523"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("1");
        lid.add("214");
        rid.add("2512");
        directionsNames
                .add(translateString("Пл. Централна гара - Автостанция Орландовци"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1327", "Пл. Централна гара", "3523"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2003", "Ул. Козлодуй", "11838"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1278", "Пл. Лъвов мост", "2825"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1321", "Пл. Сточна гара", "2809"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1312", "Пл. Сточна гара", "15264"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2309", "Хладилен завод", "15282"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2333", "Централен гробищен парк", "26925"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "6283", "Католически гробищен парк", "7156"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0062", "Автостанция Орландовци", "25880"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Create a direction entity in case the vehicle is a bus with number 6T1
     *
     * @param vehicle the selected vehicle with number 6T1
     * @return a direction entity for this tram
     */
    private DirectionsEntity createDirectionEntity6T1(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("1");
        lid.add("212");
        rid.add("2516");
        directionsNames
                .add(translateString("Бул. П. Славейков - Хотел Хемус"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "6230", "Бул. П. Славейков", "26128"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "6231", "14-ти ДКЦ", "26136"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "6232", "Бул. П. Славейков", "26148"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2380", "Южен парк", "20994"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1345", "ПК Спартак", "21012"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2330", "Хотел Хемус", "18120"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("1");
        lid.add("212");
        rid.add("2517");
        directionsNames
                .add(translateString("Хотел Хемус - Бул. П. Славейков"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2330", "Хотел Хемус", "18120"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0395", "Бул. Черни връх", "339"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "6230", "Бул. П. Славейков", "26128"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Create a direction entity in case the vehicle is a bus with number 6T1
     *
     * @param vehicle the selected vehicle with number 6T2
     * @return a direction entity for this tram
     */
    private DirectionsEntity createDirectionEntity6T2(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("1");
        lid.add("213");
        rid.add("2518");
        directionsNames
                .add(translateString("ПК Спартак - Хотел Хилтън"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1344", "ПК Спартак", "21011"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "6227", "Ж.к. Иван Вазов", "26147"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "6228", "14-ти ДКЦ", "26137"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "6229", "Бул. П. Славейков-временна", "26123"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0397", "Хотел Хилтън", "18115"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("1");
        lid.add("213");
        rid.add("2519");
        directionsNames
                .add(translateString("Хотел Хилтън - ПК Спартак"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0397", "Хотел Хилтън", "18115"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2328", "Хотел Хемус", "21025"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1344", "ПК Спартак", "21011"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Create a direction entity in case the vehicle is a tram with number 6-A
     *
     * @param vehicle the selected vehicle with number 6-A
     * @return a direction entity for this tram
     */
    private DirectionsEntity createDirectionEntity6A(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("0");
        lid.add("49");
        rid.add("1316");
        directionsNames
                .add(translateString("ж. к. Обеля-2 - Гара София север"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0679", "ж. к. Обеля-2", "4405"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0013", "140 СОУ", "4479"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0872", "кв. Обеля", "4467"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0059", "Автостанция Обеля", "4902"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1710", "Търговски к-с Обеля", "4447"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0593", "ж. к. Връбница-1", "4356"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1838", "ул. Бели Дунав", "4346"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0334", "Бул. Ломско шосе", "5379"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0222", "Бул. 458 ж.к. Надежда 4", "5397"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0019", "24-ти ДКЦ", "5385"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0002", "102-ро ОУ", "5398"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1901", "Ул. Ген. Никола Жеков", "5391"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "2575", "бул. Рожен", "5400"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0540", "Модна къща Агресия", "3996"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0374", "Модна къща Агресия", "3993"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0477", "Гара София север", "3982"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("0");
        lid.add("49");
        rid.add("1317");
        directionsNames.add(translateString("Гара София север - Ж.к.Обеля 2"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0476", "Гара София север", "3986"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0375", "Модна къща Агресия", "4088"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0547", "Бул.Рожен", "4005"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "2574", "Бул.ген.Никола Жеков", "5358"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "2578", "102-ро ОУ", "5399"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0018", "24-ти ДКЦ", "5364"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0221", "Бл. 458 ж.к. Надежда 4", "5396"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "2576", "Бул.Ломско шосе", "5371"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "2577", "Ул.Бели Дунав", "4349"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0592", "ж.к. Връбница", "4416"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1709", "Търговски комплекс Обеля", "4448"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0060", "Автостанция Обеля", "4458"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0873", "Кв.Обеля", "4468"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0012", "140 СОУ", "4478"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0680", "Ж.к.Обеля 2", "4403"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Create a direction entity in case the vehicle is a bus with number 10-TM
     *
     * @param vehicle the selected vehicle with number 10-TM
     * @return a direction entity for this bus
     */
    private DirectionsEntity createDirectionEntity10TM(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("1");
        lid.add("145");
        rid.add("2346");
        directionsNames.add(translateString("Зоопарка - Хотел Хилтън"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2764", "Зоопарка", "16353"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0977", "КП Бенакс", "16343"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2314", "Хлебозавода", "16335"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2654", "Кв.Хладилника", "17308"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0342", "Бул.Никола Вапцаров", "17294"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2039", "Ул.Люботрън", "25748"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0923", "Кемпински хотел Зографски", "26999"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2330", "Хотел Хемус", "18120"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0397", "Хотел Хилтън", "18115"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("1");
        lid.add("145");
        rid.add("2345");
        directionsNames.add(translateString("Хотел Хилтън - Зоопарка"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0397", "Хотел Хилтън", "18115"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1322", "Хотел Хемус", "25739"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0922", "Кемпински хотел Зографски", "25756"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2038", "Ул.Люботрън", "25747"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0343", "Бул.Никола Вапцаров", "25751"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2655", "Кв.Хладилника", "17305"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0912", "Кв.Хладилника", "13084"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2313", "Хлебозавода", "16336"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0976", "КП Бенакс", "16352"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0749", "Зоопарка", "16359"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Create a direction entity in case the vehicle is a trolley with number
     * 11-A
     *
     * @param vehicle the selected vehicle with number 11-A
     * @return a direction entity for this tram
     */
    private DirectionsEntity createDirectionEntity11A(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("2");
        lid.add("22");
        rid.add("638");
        directionsNames
                .add(translateString("Площад Сточна гара - ж.к. Дружба 1"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1319", "пл. Сточна Гара", "1038"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1964", "ул. Искър", "1030"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1242", "пл. Васил Левски", "483"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1698", "СУ Св. Климент Охридски", "469"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1287", "пл. Орлов Мост", "1765"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1394", "Полиграфически Комбинат", "1771"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0074", "бул. Пейо Яворов", "2177"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1820", "ул. Александър Жендов", "1999"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "2326", "Хотел Плиска", "2179"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1696", "ж.к. Изток", "1992"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1257", "Площад на Авиацията", "1929"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1260", "Площад на Авиацията", "1687"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "2615", "Спортна Зала Арена Армеец", "1688"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1152", "СК ЦСКА", "2026"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0370", "бул. проф. Цв.Лазаров", "1793"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1986", "ул. кап. Д.Списаревски", "2197"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0256", "бл.98 ж.к. Дружба-1", "2207"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0578", "бул. Христофор Колумб", "1837"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0235", "Метростанция Дружба", "1841"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0142", "бл.155 ж.к. Дружба-1", "1845"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0144", "бл.162 ж.к. Дружба-1", "2291"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0146", "бл.170 ж.к. Дружба-1", "2292"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0516", "Депо Искър", "1829"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0605", "ж.к. Дружба-1", "1834"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "2424", "ж.к. Дружба-1", "2928"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("2");
        lid.add("22");
        rid.add("613");
        directionsNames
                .add(translateString("ж.к. Дружба 1 - Площад Сточна гара"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0517", "Депо Искър", "1828"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0147", "бл.170 ж.к. Дружба-1", "2293"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0143", "бл.162 ж.к. Дружба-1", "2290"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0141", "бл.155 ж.к. Дружба-1", "1844"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0236", "Метростанция Дружба", "1840"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0577", "бул. Христофор Колумб", "2218"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0257", "бл.98 ж.к. Дружба-1", "2206"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0255", "бл.89 ж.к. Дружба-1", "2198"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1983", "ул. кап. Д.Списаревски", "1794"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0371", "бул. проф. Цв.Лазаров", "2180"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1151", "СК ЦСКА", "2020"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "2616", "Спортна Зала Арена Армеец", "2019"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1695", "ж.к. Изток", "1990"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "2397", "Хотел Плиска", "1995"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1819", "ул. Александър Жендов", "2178"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "0073", "бул. Пейо Яворов", "2002"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1395", "Полиграфически Комбинат", "1770"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1288", "пл. Орлов Мост", "1764"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1699", "СУ Св. Климент Охридски", "470"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1241", "пл. Васил Левски", "2166"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1965", "ул. Искър", "1031"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TROLLEY,
                "1313", "пл. Сточна Гара", "1039"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Create a direction entity in case the vehicle is a bus with number 11-TM
     *
     * @param vehicle the selected vehicle with number 11-TM
     * @return a direction entity for this bus
     */
    private DirectionsEntity createDirectionEntity11TM(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("1");
        lid.add("208");
        rid.add("1149");
        directionsNames
                .add(translateString("Площад Централна гара - Автостанция Илиянци"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1328", "Площад Централна гара", "15026"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1326", "Ул.Клокотница", "15029"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0382", "Бул.Христо Ботев", "2844"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2081", "Ул. Опълченска", "2854"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2101", "Ул. Охрид", "16896"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0323", "Бул. Княгиня Мария Луиза", "16899"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1114", "Надлез Надежда", "6463"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0539", "Модна къща Агресия", "16545"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2674", "Бул.Рожен", "16110"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0727", "ЗАГ Динамик", "16104"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0745", "Софарма АД", "16098"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0754", "Стоков базар Илиянци", "16090"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1634", "Хюндай България", "16993"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0938", "Центъра кв. Илиянци", "17011"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0058", "Автостанция Илиянци", "7868"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("1");
        lid.add("208");
        rid.add("1150");
        directionsNames
                .add(translateString("Автостанция Илиянци - Площад Централна гара"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0058", "Автостанция Илиянци", "7868"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0939", "Автостанция Илиянци", "17008"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1633", "Хюндай България", "16992"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0755", "Стоков базар Илиянци", "16091"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0744", "Софарма АД", "16099"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0728", "ЗАГ Динамик", "16105"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0546", "Бул.Рожен", "28841"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0542", "Модна къща Агресия", "16542"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2079", "Ул. Опълченска", "6608"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1328", "Площад Централна гара", "15026"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Create a direction entity in case the vehicle is a bus with number 12-A
     *
     * @param vehicle the selected vehicle with number 12-A
     * @return a direction entity for this bus
     */
    private DirectionsEntity createDirectionEntity12A(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("0");
        lid.add("52");
        rid.add("607");
        directionsNames.add(translateString("Кв.Илиянци - Гара София север"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0848", "Кв.Илиянци", "4145"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1988", "Ул.Кирил Благоев", "4135"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1916", "Ул.Грозден", "4123"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1635", "Хюндай България", "4101"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0755", "Стоков базар Илиянци", "4036"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0744", "Софарма АД", "4030"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0728", "ЗАГ Динамик", "4022"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0546", "Бул.Рожен", "4008"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0540", "Модна къща Агресия", "3996"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0374", "Модна къща Агресия", "3993"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0477", "Гара София север", "3982"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("0");
        lid.add("52");
        rid.add("608");
        directionsNames.add(translateString("Гара София север - Кв.Илиянци"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0476", "Гара София север", "3986"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0375", "Модна къща Агресия", "4088"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0547", "Бул.Рожен", "4005"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0727", "ЗАГ Динамик", "4025"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0745", "Софарма АД", "4031"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0754", "Стоков базар Илиянци", "4039"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1636", "Хюндай България", "4104"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1915", "Ул.Грозден", "4124"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "1987", "Ул.Кирил Благоев", "4136"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.TRAM,
                "0847", "Кв.Илиянци", "4150"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Create a direction entity in case the vehicle is a bus with number 44-B
     *
     * @param vehicle the selected vehicle with number 44-B
     * @return a direction entity for this bus
     */
    private DirectionsEntity createDirectionEntity44B(VehicleEntity vehicle) {
        ArrayList<String> vt = new ArrayList<String>();
        ArrayList<String> lid = new ArrayList<String>();
        ArrayList<String> rid = new ArrayList<String>();

        ArrayList<String> directionsNames = new ArrayList<String>();
        ArrayList<StationEntity> stationsList;
        ArrayList<ArrayList<StationEntity>> directionsList = new ArrayList<ArrayList<StationEntity>>();

        // Direction 1
        vt.add("1");
        lid.add("204");
        rid.add("1698");
        directionsNames
                .add(translateString("Автостанция Банкя - Метростанция Сливница"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0050", "Автостанция Банкя", "22111"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1618", "Стадиона Банкя", "21910"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0107", "Гробищен парк Банкя", "19928"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0454", "Гара Иваняне", "19942"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0996", "Къмпинга", "21945"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1024", "Махала Иваняне", "21949"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0790", "Кантона", "21957"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2307", "Хиподрума Банкя", "21928"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1430", "Разклона за с. Гурмазово", "21973"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2520", "Екобулсорт", "21981"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1685", "Промишлена зона", "21985"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0771", "Институт Пушкаров", "21993"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0895", "Кв. Република", "10864"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1751", "ПП Успех", "10583"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1140", "НЕСТЛЕ София", "10595"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1061", "Метростанция Сливница", "21873"));
        directionsList.add(stationsList);

        // Direction 2
        vt.add("1");
        lid.add("204");
        rid.add("1705");
        directionsNames
                .add(translateString("Метростанция Сливница - Автостанция Банкя"));
        stationsList = new ArrayList<StationEntity>();
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1063", "Метростанция Сливница", "10770"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1141", "Нестле София", "10590"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1752", "ПП Успех", "10580"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0896", "Кв. Република", "22002"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0772", "Институт Пушкаров", "21992"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1686", "Промишлена зона", "21984"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2521", "Екобулсорт", "21980"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1431", "Разклона за с. Гурмазово", "21972"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "2308", "Хиподрума Банкя", "21874"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0789", "Кантона", "21956"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1027", "Махала Иваняне", "21948"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0997", "Къмпинга", "21944"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0453", "Гара Иваняне", "19939"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0106", "Гробищен парк Банкя", "19925"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1617", "Стадиона Банкя", "21911"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "1403", "Ул. Хисаря", "21908"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0503", "Центъра Банкя", "21906"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0502", "Центъра Банкя", "21907"));
        stationsList.add(createPublicTransportStation(VehicleTypeEnum.BUS,
                "0051", "Автостанция Банкя", "22109"));
        directionsList.add(stationsList);

        return new DirectionsEntity(vehicle, 0, null, vt, lid, rid,
                directionsNames, directionsList);
    }

    /**
     * Translate the string if needed
     *
     * @param input the input string
     * @return the translated string (if needed)
     */
    private String translateString(String input) {
        String output;
        if (!"bg".equals(language)) {
            output = TranslatorCyrillicToLatin.translate(context, input);
        } else {
            output = input;
        }

        return output;
    }

    /**
     * Create a PublicTransportStationEntity using the given number, name and id
     *
     * @param number the station number
     * @param name   the station name in Bulgarian
     * @param id     the station id
     * @return the PublicTransportStation entity
     */
    private PublicTransportStationEntity createPublicTransportStation(
            VehicleTypeEnum type, String number, String name, String id) {
        stationsDatasource.open();

        StationEntity station = stationsDatasource.getStation(number);
        if (station == null) {
            station = new StationEntity();
        }
        station.setNumber(number);
        station.setName(translateString(name));
        station.setOriginalName(name);
        station.setType(type);

        stationsDatasource.close();

        return new PublicTransportStationEntity(station, id);
    }

    /**
     * Retrieve information about the selected vehicle in the special cases
     *
     * @param ptDirectionsEntity the DirectionEntity in the special case
     */
    private void proceedSpecialCase(DirectionsEntity ptDirectionsEntity) {
        // Get the fragment manager to start the dialog fragment
        FragmentManager fragmentManager;
        if (callerInstance instanceof ScheduleVehicleFragment) {
            fragmentManager = ((ScheduleVehicleFragment) callerInstance)
                    .getChildFragmentManager();
        } else {
            fragmentManager = ((History) callerInstance)
                    .getSupportFragmentManager();
        }

        DialogFragment dialogFragment = ChooseDirectionDialog
                .newInstance(ptDirectionsEntity);
        dialogFragment.show(fragmentManager, "dialog");
    }

    /**
     * Retrieve information about the selected vehicle in the standard cases
     *
     * @param vehicle    the selected vehicle
     * @param rowCaption the selected row caption
     */
    private void proceedStandardCase(VehicleEntity vehicle, String rowCaption) {
        ProgressDialog progressDialog = new ProgressDialog(context);
        progressDialog.setMessage(Html.fromHtml(String.format(
                context.getString(R.string.pt_item_loading_schedule),
                rowCaption)));
        RetrievePublicTransportDirectionApi retrievePublicTransportDirection =
                new RetrievePublicTransportDirectionApi(context, callerInstance, progressDialog, vehicle);
        retrievePublicTransportDirection.execute();
    }

}