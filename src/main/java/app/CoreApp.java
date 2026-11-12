package app;
import data.Database;
import javafx.application.Application;

import javafx.stage.Stage;
import vizualization.TrailRoad;
import vizualization.Train;
import javafx.animation.AnimationTimer;
import mechanicalside.Car;
import mechanicalside.ElectricityPower;
import mechanicalside.Engine;
import mechanicalside.TrainType;

import java.util.ArrayList;
import java.util.List;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Translate;
import javafx.scene.Node;
import javafx.scene.transform.Scale;
import javafx.scene.layout.StackPane;
import javafx.geometry.Pos;
import javafx.scene.text.Text;
import javafx.scene.Scene;
import javafx.scene.paint.Color;
import vizualization.SideView;

// the main program: connects everything, runs the animation loop



public class CoreApp extends Application{

    static final boolean VERBOSE = false;    // true = also print every car, for debugging

    @Override
    public void start(Stage primaryStage) throws Exception {

        // ---------- 1. LOAD DATA ----------
       Database.init();                         // rebuild the tables with the road data
       
       TrailRoad road = new TrailRoad();        // read the road from the database
       Train trainViz = new Train();            // create the empty drawing board

       // ---------- 2. DRAW THE ROAD ----------
       // inside start() after creating road and trainViz
        double step = 10;                 // metres between points
        double scale = 1;              // pixels per metre (smaller = whole road fits)
        double ox = 0, oy = 0;         // where the road starts on screen
        List<double[]> pts = road.buildPoints(step);    // the dots {x, y, heading}
        SideView side = new SideView(road.buildProfile(step), step, road);

        // road calls trainViz.addRailTrack(pts) to draw the road on the canvas
        trainViz.addRailTrack(pts);


        // ---------- STATION MARKERS ----------
        double approachSpeed = 80 / 3.6;                // assumed arrival speed, m/s
        double brakeDist = approachSpeed * approachSpeed / (2 * Engine.PLAN_DECEL);     // v² = 2*a*d  ->  d = v²/(2a)

        for (double[] st : road.getStationRanges()) {       // st = {platform start, platform end}
            double mid = (st[0] + st[1]) / 2;               // exact stop point = middle

            for (double dist : new double[]{st[0], st[1]}) {        // red dots: platform start and end
                double[] p = pointAt(pts, step, dist);              // distance along road -> x, y on screen
                trainViz.addMarker(ox + p[0] * scale, oy + p[1] * scale, 5, Color.RED);
            }

            double[] s = pointAt(pts, step, mid);       // white dot: where the FRONT of the train halts
            trainViz.addMarker(ox + s[0] * scale, oy + s[1] * scale, 3, Color.WHITE);

            double[] b = pointAt(pts, step, Math.max(0, mid - brakeDist));          // gold dot: where braking starts (at 80 km/h)
            trainViz.addMarker(ox + b[0] * scale, oy + b[1] * scale, 4, Color.GOLD);
        }
        
        // ---------- 3. CREATE THE TRAIN AND ITS PHYSICS ----------

        TrainType type = Database.getTrainType("metro_train");   // all constants come from the database
        trainViz.addCarriages(type.cars);
        List<javafx.scene.Group> cars = trainViz.getCars();
        List<Car> trainCars = new ArrayList<>();
        for (int i = 0; i < type.cars; i++) trainCars.add(new Car(type));
        ElectricityPower ep = new ElectricityPower(750.0);
        Engine engine = new Engine(ep, trainCars, road);
        

        // ---------- 4. BUILD THE WINDOW CONTENT ----------
        Node world = trainViz.getMap();     // the road + cars (this gets zoomed and moved)
        world.setManaged(false);     // stops the StackPane from re-centring it
        Text hud = trainViz.getHud();       // the speed text (NOT zoomed, stays readable)
        hud.setStyle("-fx-font-size: 16px;");

        // StackPane layers things: world at the bottom, hud on top
        StackPane root = new StackPane(world, side.getWorld(), hud);
        StackPane.setAlignment(hud, Pos.TOP_LEFT);      // hud sits in the top-left corner
        Scene scene = new Scene(root, 1200, 800);       // window content 1200 x 800
        scene.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.V){
                boolean sideOn = !side.getWorld().isVisible();
                side.getWorld().setVisible(sideOn);
                world.setVisible(!sideOn);
            }
        });
        

        // ---------- 5. THE CAMERA ----------
        // A world point appears on screen at:  pan + zoom * worldPoint
        Scale zoom = new Scale(3.0, 3.0, 0, 0);   // 3 pixels per metre: a car is now 54 x 24 px
        Translate pan = new Translate(50, 300);     // start position on screen
        world.getTransforms().addAll(pan, zoom);

        // zoom with the mouse wheel, around the mouse pointer
        scene.setOnScroll(e -> {
            double factor = e.getDeltaY() > 0 ? 1.1 : 1 / 1.1;      // wheel up = bigger, down = smaller
            double newZoom = Math.max(0.02, Math.min(5, zoom.getX() * factor));      // keep between 0.02 and 5

            // world point currently under the mouse
            double wx = (e.getX() - pan.getX()) / zoom.getX();
            double wy = (e.getY() - pan.getY()) / zoom.getY();

            zoom.setX(newZoom);
            zoom.setY(newZoom);
            // (the follow-camera below re-centres the train every frame)

            

            // move pan so that same world point stays under the mouse
            pan.setX(e.getX() - wx * newZoom);
            pan.setY(e.getY() - wy * newZoom);
        });
        // ---------- 6. SHOW THE WINDOW ----------
        primaryStage.setTitle("Train Simulation");
        primaryStage.setScene(scene);
        primaryStage.show();
        
        // ---------- 7. THE ANIMATION LOOP ----------
        // AnimationTimer calls handle() about 60 times per second
        new AnimationTimer() {
            
            long last = 0;
            Engine eng = engine;                      // the engine currently driving
            TrailRoad rd = road;                      // the road that engine uses
            boolean back = false;                     // false = outbound, true = returning
            final double total = road.getTotalLength();
            int frame = 0;   // counts frames so we print twice a second, not 60 times
            @Override
            
            public void handle(long now) {

                double dt = (last == 0) ? 0.016 : Math.min((now - last) / 1e9, 0.05);   // real seconds since the last frame
                last = now;
                for (int k = 0; k < 5; k++) {
                    eng.step(dt, rd);
                }

                if (eng.isFinished()) {                               // reached the last station and waited
                    back = !back;
                    System.out.println("--- turning around ---");
                    rd = back ? road.reversed() : road;
                    eng = new Engine(ep, trainCars, rd);
                }

                double dir = back ? -1 : 1;
                double pos = back ? total - eng.getPosition() : eng.getPosition();
                side.update(pos, scene.getWidth(), scene.getHeight());
                side.placeCars(pos, dir);

                // b) Place each car on the road
                double carSpacing = Car.LENGTH;   // same constant the Engine uses
                for (int i = 0; i < cars.size(); i++) {
                    // Car i sits "i * spacing" metres behind the front of the train
                    double[] p = pointAt(pts, step, pos - dir * i * carSpacing);
                    javafx.scene.Group car = cars.get(i);
                    car.setTranslateX(ox + p[0] * scale - (Car.LENGTH - 2) / 2);       // minus half width = centre it
                    car.setTranslateY(oy + p[1] * scale - 2.8 / 2);
                    car.setRotate(p[2] + (back ? 180 : 0));
                }

                // c) Follow camera: keep the front of the train in the middle of the window
                double[] head = pointAt(pts, step, pos);
                pan.setX(scene.getWidth() / 2 - head[0] * zoom.getX());
                pan.setY(scene.getHeight() / 2 - head[1] * zoom.getY());

                StringBuilder h = new StringBuilder(String.format(
                    "v=%.1f km/h  a=%.2f m/s^2  F=%.1f kN  P=%.2f MW  V=%.0f V%n",
                    eng.getVelocity() * 3.6, eng.getAcceleration(), eng.getForce() / 1000,
                    eng.getPower() / 1e6, ep.getVoltage()));
                int n = 1;
                for (Car c : eng.getCars())
                    h.append(String.format("Car %d: m=%.1f t  p=%.0f kPa  I=%.0f A  T=%.0f Nm%n",
                        n++, c.trueMass / 1000, c.pressureKpa, c.current, c.torque));
                trainViz.setHud(h.toString());
                if (!eng.isFinished() && frame++ % 300 == 0) {
                    System.out.printf("pos=%.0f m  v=%.0f km/h  I=%.0f A  P=%.2f MW%n",
                        eng.getPosition(), eng.getVelocity() * 3.6, eng.getCurrent(), eng.getPower() / 1e6);
                    if (VERBOSE) {
                        int k = 1;
                        for (Car c : eng.getCars())
                            System.out.printf("    car %d: true=%.1f t  est=%.1f t  p=%.0f kPa  I=%.0f A  T=%.0f Nm  F=%.1f kN%n",
                                k++, c.trueMass / 1000, c.estimatedMass / 1000, c.pressureKpa,
                                c.current, c.torque, c.force / 1000);
                    }
                }
            }
        
        }.start();      // start() turns the timer on
    }

    // Finds the x, y and angle at a given distance along the road.
    // The dots are every "step" metres, so distance / step tells us which two dots we are between.
    static double[] pointAt(List<double[]> pts, double step, double dist) {
        double idx = Math.max(0, dist) / step;      // position in "dot units", never negative
        int i = (int) Math.min(idx, pts.size() - 2);        // dot just before us (kept inside the list)
        double f = Math.min(idx - i, 1);        // how far (0..1) we are towards the next dot
        double[] a = pts.get(i), b = pts.get(i + 1);        // the two surrounding dots
        double x = a[0] + (b[0] - a[0]) * f;        // blend between them
        double y = a[1] + (b[1] - a[1]) * f;
        double angle = Math.toDegrees(Math.atan2(b[1] - a[1], b[0] - a[0]));        // direction of travel, in degrees
        return new double[]{x, y, angle};
    }

    // Normal Java entry point; launch() starts JavaFX, which calls start() above
    public static void main(String[] args) {
        launch(args);
    }

}
