package vizualization;

import java.util.List;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.transform.Scale;
import javafx.scene.transform.Translate;
import javafx.scene.Group;
import javafx.scene.shape.Rectangle;
import mechanicalside.Car;
import javafx.scene.shape.Path;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.LineTo;
import javafx.scene.Group;
import javafx.scene.shape.Line;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import mechanicalside.Engine;


// The side view: road profile (up and down) seen from the side.
public class SideView {
    private final Pane world = new Pane();                 // the side drawing board
    private final List<double[]> prof;                     // {distance, height} points
    private final double step;                             // metres between points
    private final Scale zoom = new Scale(6, 6, 0, 0);      // 6 px per metre
    private final Translate pan = new Translate();         // moves the camera
    private final Circle head = new Circle(0, 0, 2, Color.RED);   // stand-in for the train
    private final Group[] cars;
    private final Group scenery = new Group();   // bridge, tunnel, platforms: drawn BEHIND the train
    private final Group labels  = new Group();   // station names and markers
    private static final double EXAG = 8;   // heights drawn 8x taller than real, so slopes are visible

    public SideView(List<double[]> prof, double step, TrailRoad road) {
        this.prof = prof;
        this.step = step;
        world.setManaged(false);                           // no automatic centring
        world.setVisible(false);                           // hidden until press V

        Polygon ground = new Polygon();                    // the filled ground under the rails
        Polyline rail = new Polyline();                    // the rail line on top
        double minH = 0;
        for (double[] p : prof) {
            ground.getPoints().addAll(p[0], -p[1] * EXAG);        // y = -height (explained below)
            rail.getPoints().addAll(p[0], -p[1] * EXAG);
            minH = Math.min(minH, p[1]);                   // lowest point, to size the ground
        }
        double last = prof.get(prof.size() - 1)[0];        // x of the last point
        double bottom = 30 - minH * EXAG;                         // 30 m of ground below the lowest point
        ground.getPoints().addAll(last, bottom, 0.0, bottom);   // close the shape along the bottom

        ground.setFill(Color.web("#2f9921"));
        rail.setStroke(Color.web("#2a2a2a"));   // dark steel: visible against white sky AND ground
        rail.setStrokeWidth(0.8);               // 0.8 m x zoom 3 = about 2.4 px
        Polyline ballast = new Polyline();                        // gravel strip under the rail
        for (double[] p : prof) ballast.getPoints().addAll(p[0], -p[1] * EXAG + 1.2);   // +1.2 = slightly below the rail (down = positive y)
        ballast.setStroke(Color.web("#5e584f"));                  // darker than the ground so it stands out
        ballast.setStrokeWidth(1.2);                              // 1.2 m thick

        Path sleepers = new Path();                               // ONE node for all sleepers (many Lines crashed us before)
        for (double d = 0; d < last; d += 3) {                    // one sleeper every 3 m, like the top view
            double y = -heightAt(d) * EXAG;                       // rail height at this distance
            sleepers.getElements().add(new MoveTo(d, y));         // start at the rail
            sleepers.getElements().add(new LineTo(d, y + 0.5));   // short vertical tick going down
        }
        sleepers.setStroke(Color.SADDLEBROWN);
        sleepers.setStrokeWidth(0.35);


        buildScenery(road);
        world.getChildren().addAll(ground, scenery, ballast, sleepers, rail, labels);   // cars are added after this, so they stay on top
        
        world.getTransforms().addAll(pan, zoom);           // same pan + zoom idea as the top view
        cars = new Group[4];                                        // 4 cars (match type.cars later)
        for (int i = 0; i < cars.length; i++) {
            Rectangle body = new Rectangle(Car.LENGTH - 2, 2.6, Color.DODGERBLUE);   // shorter body: the last 0.6 m is for the wheels
            body.setArcWidth(1.5);
            body.setArcHeight(1.5);
            Group car = new Group(body);
            for (int w = 0; w < 4; w++) {                           // windows now sit on the SIDE, where they belong
                Rectangle win = new Rectangle(2.2, 1.2, Color.LIGHTCYAN);
                win.setX(1.4 + w * 4.2);
                win.setY(0.5);                                      // near the top of the body
                car.getChildren().add(win);
            }
            double[] wheelX = {2.0, 3.8, 14.2, 16.0};               // two bogies, two wheels each
            for (double wx : wheelX) {
                Circle wheel = new Circle(wx, 2.6, 0.6, Color.DIMGRAY);   // centre on the body's bottom edge, radius 0.6
                car.getChildren().add(wheel);
            }
            cars[i] = car;
            world.getChildren().add(car);
        }
    }
    

    public Pane getWorld() { return world; }

    // Height at any distance: blend between the two nearest points (same trick as pointAt)
    public double heightAt(double dist) {
        double idx = Math.max(0, dist) / step;
        int i = (int) Math.min(idx, prof.size() - 2);
        double f = Math.min(idx - i, 1);
        return prof.get(i)[1] + (prof.get(i + 1)[1] - prof.get(i)[1]) * f;
    }

    // dist = front of the train. dir = +1 outbound, -1 returning
    public void placeCars(double dist, double dir) {
        final double len = Car.LENGTH - 2, H = 3.2;               // body length and height, metres
        for (int i = 0; i < cars.length; i++) {
            double d  = dist - dir * i * Car.LENGTH;              // this car's centre
            double x1 = d - len / 2, x2 = d + len / 2;            // where its rear and front touch the rail
            double y1 = -heightAt(x1) * EXAG, y2 = -heightAt(x2) * EXAG;   // rail height there (up = negative)
            double ang = Math.atan2(y2 - y1, x2 - x1);            // slope angle between the two points
            double cx = (x1 + x2) / 2 + Math.sin(ang) * H / 2;    // car centre = rail midpoint pushed "up"
            double cy = (y1 + y2) / 2 - Math.cos(ang) * H / 2;    // along the road's normal
            cars[i].setRotate(Math.toDegrees(ang));               // tilt
            cars[i].setTranslateX(cx - len / 2);                  // translate puts the body centre at (cx, cy)
            cars[i].setTranslateY(cy - H / 2);
        }
    }

    // Called every frame: move the dot and keep it centred on screen
    public void update(double dist, double screenW, double screenH) {
        double h = heightAt(dist);
        head.setCenterX(dist);
        head.setCenterY(-h * EXAG);
        pan.setX(screenW / 2 - dist * zoom.getX());
        pan.setY(screenH / 2 + h * EXAG * zoom.getX());
    }

    private void buildScenery(TrailRoad road) {

        // ---- BRIDGES: a gap under the track, a deck, pillars, and a river ----
        for (double[] r : road.getRanges("bridge")) {
            double railY = -heightAt(r[0]) * EXAG;      // rail height here (up = negative y)
            double w = r[1] - r[0];

            Rectangle valley = new Rectangle(r[0], railY + 2.4, w, 25);   // 25 m deep gap cut out of the ground
            valley.setFill(Color.WHITE);                                  // same colour as the sky, so it looks empty
            Rectangle water = new Rectangle(r[0], railY + 2.4 + 20, w, 5);
            water.setFill(Color.web("#6fb3d9"));
            scenery.getChildren().addAll(valley, water);

            for (double x = r[0] + 10; x < r[1]; x += 25) {               // a pillar every 25 m
                Rectangle pillar = new Rectangle(x, railY + 2.4, 1.5, 20);
                pillar.setFill(Color.GRAY);
                scenery.getChildren().add(pillar);
            }
            Rectangle deck = new Rectangle(r[0], railY, w, 2.4);          // the concrete deck the ballast sits on
            deck.setFill(Color.DARKGRAY);
            scenery.getChildren().add(deck);
        }

        // ---- TUNNELS: a see-through tube (a "cutaway") so you can still watch the train inside ----
        for (double[] r : road.getRanges("tunnel")) {
            Polygon tube = new Polygon();
            for (double d = r[0]; d <= r[1]; d += step)                   // walk forward along the ROOF
                tube.getPoints().addAll(d, -heightAt(d) * EXAG - 7);
            for (double d = r[1]; d >= r[0]; d -= step)                   // walk back along the FLOOR
                tube.getPoints().addAll(d, -heightAt(d) * EXAG);
            tube.setFill(Color.rgb(40, 40, 40, 0.35));                    // 0.35 = see-through
            tube.setStroke(Color.web("#333333"));
            tube.setStrokeWidth(0.8);
            scenery.getChildren().add(tube);
        }

        // ---- STATIONS: platform, roof, red end posts, stop line, braking line, name ----
        List<double[]> ranges = road.getStationRanges();
        List<String> names = road.getStationNames();
        double brakeDist = (80 / 3.6) * (80 / 3.6) / (2 * Engine.PLAN_DECEL);   // same formula as the top view

        for (int i = 0; i < ranges.size(); i++) {
            double a = ranges.get(i)[0], b = ranges.get(i)[1], mid = (a + b) / 2;
            double railY = -heightAt(mid) * EXAG;

            Rectangle platform = new Rectangle(a, railY - 1.2, b - a, 1.2);   // platform top sits 1.2 m above the rail
            platform.setFill(Color.LIGHTGRAY);
            Rectangle roof = new Rectangle(a, railY - 8, b - a, 0.7);          // canopy, 8 m up (cars are 3.2 m tall)
            roof.setFill(Color.DARKSLATEGRAY);
            scenery.getChildren().addAll(platform, roof);

            for (double x : new double[]{a, b}) {                              // red posts = platform start and end
                Line post = new Line(x, railY - 8, x, railY);
                post.setStroke(Color.RED);
                post.setStrokeWidth(0.6);
                scenery.getChildren().add(post);
            }

            Line stop = new Line(mid, railY - 6, mid, railY);                  // where the FRONT of the train stops
            stop.setStroke(Color.BLACK);
            stop.setStrokeWidth(0.5);
            double bx = Math.max(0, mid - brakeDist);                          // where braking begins (at 80 km/h)
            Line brake = new Line(bx, -heightAt(bx) * EXAG - 5, bx, -heightAt(bx) * EXAG);
            brake.setStroke(Color.GOLD);
            brake.setStrokeWidth(0.8);

            Text name = new Text(a + 3, railY - 10, names.get(i));             // baseline of the text
            name.setFont(Font.font(3.5));                                      // 3.5 m x zoom 6 = about 21 px
            Text stopTag = new Text(mid + 0.8, railY - 6.5, "STOP");
            stopTag.setFont(Font.font(1.8));
            labels.getChildren().addAll(stop, brake, name, stopTag);
        }
    }
}