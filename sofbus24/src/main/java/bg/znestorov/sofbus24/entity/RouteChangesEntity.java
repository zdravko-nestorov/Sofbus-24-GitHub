package bg.znestorov.sofbus24.entity;

import java.io.Serializable;

/**
 * Representing the information about a route change
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
public class RouteChangesEntity implements Serializable {

    private static final long serialVersionUID = 2L;

    private final String title;
    private final String validFromDate;
    private final String articleBody;
    private final VehicleTypeEnum type;

    /**
     * @param title         the lines
     * @param validFromDate the first day (empty if it is not known)
     * @param articleBody   the text of the notice in HTML
     * @param type          the type of the lines (BTT if they are of several types or not known)
     */
    public RouteChangesEntity(String title, String validFromDate, String articleBody, VehicleTypeEnum type) {
        this.title = title;
        this.validFromDate = validFromDate;
        this.articleBody = articleBody;
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public String getValidFromDate() {
        return validFromDate;
    }

    public String getArticleBody() {
        return articleBody;
    }

    public VehicleTypeEnum getType() {
        return type;
    }

    @Override
    public String toString() {
        return "RouteChangesEntity{" +
                "title='" + title + '\'' +
                ", validFromDate='" + validFromDate + '\'' +
                ", articleBody='" + articleBody + '\'' +
                ", type=" + type +
                '}';
    }
}
