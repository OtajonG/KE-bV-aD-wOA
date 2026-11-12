package data;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Arrays;
import java.util.TreeSet;
import mechanicalside.TrainType;

import vizualization.TrackSegment;

// Stores the road pieces in PostgreSQL, hands them out as TrackSegment objects
// All the database work lives here. Every method is static,
// so you call it like Database.init() without creating an object.

public class Database {

    // where the database is: Postgresql on this computer, port 5432, database "machine"
    private static final String URL  = "jdbc:postgresql://localhost:5432/machine";
    private static final String USER = "postgres";
    //Password is read from a Windows environment variable called DB_PASSWORD,
    //so it is not written inside the code.
    private static final String PASS = System.getenv("DB_PASSWORD"); // don't hardcode it

    
    //opens a connection to the database, Used by every method below.
    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }
    private static final boolean RESET = true;   // true = wipe and rebuild all tables on every start (use while editing the data below)
    private static double[] pTab, hTab;   // sorted pressures, sorted heights
    private static double[][] aTab;       // aTab[i][j] = Aeff at pTab[i], hTab[j]
    // Runs once at program start. It DELETES the old tables and creates new ones
    // with fresh data. (Development only, because it wipes data on every run.)
    public static void init() throws SQLException {
        
        //try(...) closes the connection automatically when finished
        try (Connection c = connect(); Statement s = c.createStatement()) {

            // dev only: wipe old tables so the new definitions apply (remove later)
            if (RESET) s.execute("DROP TABLE IF EXISTS airPressureLookupTable, PgaugePressureTable, airHeightTable, trainTrackTable, airSpringTable, trainTypeTable");

            // ---- Train types and their air-spring values ----
            s.execute("""
                CREATE TABLE IF NOT EXISTS trainTypeTable (
                    name          TEXT PRIMARY KEY,
                    cars          INT NOT NULL,
                    springsPerCar INT NOT NULL,
                    unsprungMass  DOUBLE PRECISION NOT NULL,
                    wheelRadius   DOUBLE PRECISION NOT NULL,
                    gearRatio     DOUBLE PRECISION NOT NULL,
                    motorK        DOUBLE PRECISION NOT NULL,
                    motorR        DOUBLE PRECISION NOT NULL,
                    maxCurrent    DOUBLE PRECISION NOT NULL
                )""");
            s.execute("""
                INSERT INTO trainTypeTable VALUES
                    ('metro_train', 4, 4, 8000, 0.43, 5.0, 2.0, 0.1, 2000) ON CONFLICT DO NOTHING""");

            
            // ---- THE ROAD: one row = one piece of road, in order of id ----
            s.execute("""
                CREATE TABLE IF NOT EXISTS trainTrackTable  (
                    id SERIAL PRIMARY KEY,
                    trackName   TEXT NOT NULL UNIQUE,
                    trackLength DOUBLE PRECISION NOT NULL,
                    segmentType TEXT NOT NULL,
                    gradient    DOUBLE PRECISION NOT NULL,
                    curveRadius DOUBLE PRECISION NOT NULL,
                    maxSpeed    DOUBLE PRECISION NOT NULL,
                    stopSeconds DOUBLE PRECISION NOT NULL DEFAULT 0
                    )""");
            s.execute("""
                INSERT INTO trainTrackTable (trackName, trackLength, segmentType, gradient, curveRadius, maxSpeed, stopSeconds) VALUES
                    ('station A',   200, 'station',   0,    0,  40, 15),
                    ('straight 1', 1500, 'straight',  0,    0, 100,  0),
                    ('station C',   200, 'station',   0,    0,  40, 10),
                    ('sharp left',  315, 'curve',     0,  300,  45,  0),
                    ('steep climb', 800, 'gradient',  4,    0,  60,  0),
                    ('tunnel',      600, 'tunnel',    0,    0,  50,  0),
                    ('station D',   200, 'station',   0,    0,  40, 10),
                    ('steep drop',  700, 'gradient', -4,    0,  70,  0),
                    ('station E',   200, 'station',   0,    0,  40, 10),
                    ('wide right',  400, 'curve',     0,  400,  55,  0),
                    ('station F',   200, 'station',   0,    0,  40, 10),
                    ('river bridge', 500, 'bridge', 0, 0, 70, 0),
                    ('straight 2',  600, 'straight',  0,    0,  80,  0),
                    ('station B',   200, 'station',   0,    0,  40, 10)
                ON CONFLICT DO NOTHING""");
            
            // ---- Air spring lookup (pressure + height -> effective area) ----
            s.execute("""
                CREATE TABLE IF NOT EXISTS airSpringTable (
                    pressure DOUBLE PRECISION NOT NULL,
                    height   DOUBLE PRECISION NOT NULL,
                    aeff     DOUBLE PRECISION NOT NULL,
                    PRIMARY KEY (pressure, height)
                )""");
            s.execute("""
                INSERT INTO airSpringTable (pressure, height, aeff) VALUES
                    (200, 0.25, 0.120), (200, 0.30, 0.130), (200, 0.35, 0.140),
                    (400, 0.25, 0.130), (400, 0.30, 0.140), (400, 0.35, 0.150),
                    (600, 0.25, 0.140), (600, 0.30, 0.150), (600, 0.35, 0.160) ON CONFLICT DO NOTHING""");
            }
            loadAirSprings();
        }
    
    // Reads the WHOLE road from the database, in order, as a list of TrackSegment objects.
    public static List<TrackSegment> getAllSegments() throws SQLException {
        String sql = "SELECT * FROM trainTrackTable ORDER BY id";
        List<TrackSegment> list = new ArrayList<>();
        try (Connection c = connect();
            PreparedStatement ps = c.prepareStatement(sql);
            ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                TrackSegment seg = new TrackSegment();
                seg.trackName = rs.getString("trackName");
                seg.trackLength = rs.getDouble("trackLength");
                seg.segmentType = rs.getString("segmentType");
                seg.gradient = rs.getDouble("gradient");
                seg.curveRadius = rs.getDouble("curveRadius");
                seg.maxSpeed = rs.getDouble("maxSpeed");
                seg.stopSeconds = rs.getDouble("stopSeconds");
                list.add(seg);
            }
        }
        return list;
    }
    public static void loadAirSprings() throws SQLException {
        TreeSet<Double> ps = new TreeSet<>(), hs = new TreeSet<>();   // TreeSet = sorted, no duplicates
        List<double[]> rows = new ArrayList<>();
        try (Connection c = connect(); Statement s = c.createStatement();
            ResultSet rs = s.executeQuery("SELECT pressure, height, aeff FROM airSpringTable")) {
            while (rs.next()) {
                double[] r = {rs.getDouble(1), rs.getDouble(2), rs.getDouble(3)};
                rows.add(r); ps.add(r[0]); hs.add(r[1]);
            }
        }
        pTab = ps.stream().mapToDouble(Double::doubleValue).toArray();
        hTab = hs.stream().mapToDouble(Double::doubleValue).toArray();
        aTab = new double[pTab.length][hTab.length];
        for (double[] r : rows)
            aTab[Arrays.binarySearch(pTab, r[0])][Arrays.binarySearch(hTab, r[1])] = r[2];
    }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    // index i such that tab[i] <= v <= tab[i+1] (stays inside the table)
    private static int lower(double[] tab, double v) {
        int i = 0;
        while (i < tab.length - 2 && v >= tab[i + 1]) i++;
        return i;
    }

    // how far v is between tab[i] and tab[i+1]: 0 at the lower end, 1 at the upper end
    private static double frac(double[] tab, int i, double v) {
        double t = (v - tab[i]) / (tab[i + 1] - tab[i]);
        return Math.max(0, Math.min(1, t));   // clamp: no guessing outside the table
    }

    public static double getAeff(double pressure, double height) {
        int i = lower(pTab, pressure), j = lower(hTab, height);
        double tp = frac(pTab, i, pressure), th = frac(hTab, j, height);
        double atLowH  = lerp(aTab[i][j],     aTab[i + 1][j],     tp);  // along pressure, lower height
        double atHighH = lerp(aTab[i][j + 1], aTab[i + 1][j + 1], tp);  // along pressure, upper height
        return lerp(atLowH, atHighH, th);                               // then along height
    }
    public static TrainType getTrainType(String name) throws SQLException {
        String sql = "SELECT * FROM trainTypeTable WHERE name = ?";
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("No train type: " + name);
                TrainType t = new TrainType();
                t.name          = rs.getString("name");
                t.cars          = rs.getInt("cars");
                t.springsPerCar = rs.getInt("springsPerCar");
                t.unsprungMass  = rs.getDouble("unsprungMass");
                t.wheelRadius   = rs.getDouble("wheelRadius");
                t.gearRatio     = rs.getDouble("gearRatio");
                t.motorK        = rs.getDouble("motorK");
                t.motorR        = rs.getDouble("motorR");
                t.maxCurrent    = rs.getDouble("maxCurrent");
                return t;
            }
        }
    }
}
