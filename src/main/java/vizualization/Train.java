package vizualization;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.text.Text;
import javafx.scene.shape.Rectangle;
import java.util.List;
import java.util.ArrayList;
import mechanicalside.Car;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

// the javafx drawing board (road lines, train cars, hud text)




public class Train {

    // "map" is the canvas. Everything we draw (road, cars) is added to it.
    private final Pane map = new Pane();
    private final int cell = 50; // size of each cell in pixels
    private final List<javafx.scene.Group> cars = new ArrayList<>();     // the train cars

    // Text for speed/current etc. It sits at x=20, y=30.
    // It is NOT added to "map", so zooming the map does not shrink it.
    private final Text hud = new Text(20, 30, "");
    

    public Train(){
        map.setPrefSize(800, 600);   
    }
    public Text getHud() { return hud; }        //coreapp needs the the hud text
    public Pane getMap() {
        return map;                             //coreapp needs the canvas
    }

    // Changes the HUD text (called every frame)
    public void setHud(String s){hud.setText(s);}
    
    // Creates "count" blue rectangles and adds them to the canvas.
    // 200 x 60 are WORLD units (metres); the zoom shrinks them on screen.
    public void addCarriages(int count){
        for(int i = 0; i < count; i++){
            Rectangle body = new Rectangle(Car.LENGTH - 2, 2.8, Color.DODGERBLUE);
            body.setArcWidth(1.5);  // rounded corners
            body.setArcHeight(1.5);
            javafx.scene.Group car = new javafx.scene.Group(body);
            
            cars.add(car);
            map.getChildren().add(car);
        }
    }
    public List<javafx.scene.Group> getCars() {return cars;}

    // Old grid-style helper: red dot with a name (not used by the new road)
    public void addStation(int col, int row, String stationName){
        double x = col * cell;  //column = 1,2,3
        double y = row * cell;  //row = 1,2,3

        Circle station = new Circle(x, y, 12); // center x,y, radius 12
        station.setFill(Color.RED);
        Text label = new Text(x + 15, y + 5, stationName);
        map.getChildren().addAll(station, label);

    }
    
    // Old grid-style track (not used by the new road)
    public void addTrack(int col1, int row1, int col2, int row2){
        Line track = new Line(col1 * cell, row1 * cell, col2 * cell, row2 * cell);
        track.setStroke(Color.GRAY);
        track.setStrokeWidth(40);
        map.getChildren().add(track);
    }

    // THIS draws the real road: one short grey line between two dots.
    // CoreApp calls it once per pair of dots; together they look like a smooth road.
    public void addTrackLine(double x1, double y1, double x2, double y2) {
        Line track = new Line(x1, y1, x2, y2);
        track.setStroke(Color.GRAY);
        track.setStrokeWidth(2);       // thick, because the zoom is small (screen size = size x zoom)
        map.getChildren().add(track);
    }
    // One coloured dot on the map. x, y and radius are in world units (metres).
    public void addMarker(double x, double y, double radius, Color color) {
        map.getChildren().add(new Circle(x, y, radius, color));   // Circle(centreX, centreY, radius, fill)
    }

    // ---------- HELPER: which way is "sideways" at road point i? ----------
    // Returns a unit arrow (length exactly 1) pointing 90° to the road direction.
    // Rails, sleepers and ballast are all "centre point +/- sideways distance".
    private double[] normalAt(List<double[]> pts, int i) {
        double[] p = pts.get(Math.max(i - 1, 0));               // point before (max: don't go below index 0)
        double[] q = pts.get(Math.min(i + 1, pts.size() - 1));      // point after  (min: don't go past the last point)
        // Calculate the normal vector at point p
        double dx = q[0] - p[0];                                    // road direction, x part
        double dy = q[1] - p[1];                                    // road direction, y part

        // Return the normalized normal vector
        double len = Math.hypot(dx, dy);            // arrow length = sqrt(dx² + dy²)
        return new double[]{-dy / len, dx / len};   // rotate 90°, divide by len so length = 1
    }

    // ---------- DRAWS THE REAL TRACK: ballast + sleepers + 2 rails ----------
    // Order matters: things added later are drawn ON TOP.
    public void addRailTrack(List<double[]> pts){
        final double halfGauge = 1.435 / 2;     // rails sit this far (m) left/right of the centre; 1.435 m = standard gauge
        Polyline ballast = new Polyline();      // gravel bed (one smooth shape, not hundreds of lines)
        Polyline left = new Polyline(), right = new Polyline();
        
        // One pass over the road dots: add one point to each of the three shapes
        for (int i = 0; i < pts.size(); i++){
            double[] p = pts.get(i);            // centre point of the road
            double[] n = normalAt(pts, i);      // sideways direction here
            ballast.getPoints().addAll(p[0], p[1]);         // gravel follows the centre
            left.getPoints().addAll(p[0] + n[0] * halfGauge, p[1] + n[1] * halfGauge);       // centre + sideways
            right.getPoints().addAll(p[0] - n[0] * halfGauge, p[1] - n[1] * halfGauge);         // centre - sideways
        }
        ballast.setStroke(Color.web("#8a8378")); // brownish color for ballast
        ballast.setStrokeWidth(4.0);                // 4 m wide: sticks out past the sleeper ends
        ballast.setStrokeLineCap(StrokeLineCap.ROUND);       // round ends and corners: no notches on curves
        ballast.setStrokeLineJoin(StrokeLineJoin.ROUND);
        map.getChildren().add(ballast);                     // first = bottom layer
        

        // Sleepers: ONE Path holding all of them (2,400 separate Lines crashed Windows)
        javafx.scene.shape.Path sleepers = new javafx.scene.shape.Path();
        for (int i = 0; i < pts.size() - 1; i++) {          // size()-1: each pass needs a point AND its next point
            double[] a = pts.get(i), b = pts.get(i + 1);        // the two ends of this 10 m piece
            double[] n = normalAt(pts, i);
            for (int k = 0; k < 5; k++) {                   // 5 sleepers per 10 m piece = one every 2 m
                double f = k / 5.0;                         // how far along the piece (0, 0.2 ... 0.8). 5.0 not 5: integer maths would give 0
                double cx = a[0] + (b[0] - a[0]) * f;       // blend between a and b (same trick as pointAt)
                double cy = a[1] + (b[1] - a[1]) * f;

                // a sleeper = line from 1.3 m one side to 1.3 m the other side (2.6 m long)
                sleepers.getElements().add(new javafx.scene.shape.MoveTo(cx - n[0] * 1.3, cy - n[1] * 1.3));        // pen up, go to start
                sleepers.getElements().add(new javafx.scene.shape.LineTo(cx + n[0] * 1.3, cy + n[1] * 1.3));        // pen down, draw to end
            }
        }
        sleepers.setStroke(Color.SADDLEBROWN);
        sleepers.setStrokeWidth(0.45);      // thickness along the road
        map.getChildren().add(sleepers);            // on top of the gravel
        for (Polyline rail : new Polyline[]{left, right}) {     // loop so we don't repeat the same 3 lines
            rail.setStroke(Color.SILVER);
            rail.setStrokeWidth(0.3);       // thin steel line
            map.getChildren().add(rail);             // last = top layer, above the sleepers
        }
    }

}
