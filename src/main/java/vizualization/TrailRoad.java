package vizualization;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import data.Database;
import vizualization.TrackSegment;

// Holds all pieces, turn them into x/y points for drawing

public class TrailRoad {

    // The road pieces, loaded once. "final" = this list never gets replaced.
    private final List<TrackSegment> segments;

    // Constructor: runs when you write new TrailRoad(). Loads the road from the database.
    public TrailRoad() throws SQLException {
        segments = Database.getAllSegments();   // one query, at startup
    }

    public List<TrackSegment> getAllSegments() {
        return segments;
    }

    // "Which road piece is the train on?"  Give a distance from the start (metres).
    // Walks through the pieces adding up lengths until it passes that distance.
    public Optional<TrackSegment> getSegmentAt(double positionInMeters) {
        double start = 0;                       // where the current piece begins
        for (TrackSegment seg : segments) {
            if (positionInMeters < start + seg.trackLength) {
                return Optional.of(seg);        // the distance falls inside this piece
            }
            start += seg.trackLength;           // otherwise move to the next piece
        }
        return Optional.empty();                // beyond the end of the road
    }

    // private constructor: build a road from a ready-made list (used by reversed())
    private TrailRoad(List<TrackSegment> segs) { this.segments = segs; }

    // The same road driven in the opposite direction
    public TrailRoad reversed() {
        List<TrackSegment> out = new ArrayList<>();
        for (int i = segments.size() - 1; i >= 0; i--) {      // walk the list from the end
            TrackSegment o = segments.get(i), c = new TrackSegment();
            c.trackName   = o.trackName;
            c.trackLength = o.trackLength;
            c.segmentType = o.segmentType;
            c.maxSpeed    = o.maxSpeed;
            c.stopSeconds = o.stopSeconds;
            c.gradient    = -o.gradient;       // uphill one way is downhill the other way
            c.curveRadius = -o.curveRadius;    // right turn becomes left turn
            out.add(c);
        }
        return new TrailRoad(out);
    }

    // Turns the road pieces into a list of dots (points) you can draw.
    // Idea: hold a pencil. Repeat: turn a little, move forward "step" metres, put a dot.
    // Each dot is {x, y, heading}.
    public List<double[]> buildPoints(double step) {
        List<double[]> pts = new ArrayList<>();
        double x = 0, y = 0;        // pencil position , start at (0,0)
        double heading = 0;         // direction pencil faces, in radians. 0 = facing right
        pts.add(new double[]{x, y, heading});   // first dot

        for (TrackSegment seg : segments) {     // go piece by piece

            // How much to turn per step:  angle = arc length / radius.
            // signum gives +1 or -1, so the sign of the radius picks left or right.
            // If radius is 0 there is no curve (and we avoid dividing by zero).
            double dTheta = seg.curveRadius != 0
                    ? (step / Math.abs(seg.curveRadius)) * Math.signum(seg.curveRadius) : 0;
            
            // Slope: 4% means 0.04 m of rise per metre. Minus because screen y grows DOWNWARD.
            double dy = -seg.gradient / 100.0;

            // Walk along this piece, one step at a time, until its length is covered
            for (double d = 0; d < seg.trackLength; d += step) {
                heading += dTheta;
                x += step * Math.cos(heading);
                y += step * Math.sin(heading) + step * dy;
                pts.add(new double[]{x, y, heading});
            }
        }
        return pts;
    }
    // Speed limit of one segment: table limit AND curve limit, whichever is lower
    public double speedLimit(TrackSegment s) {
        double v = s.maxSpeed / 3.6;                                  // km/h to m/s
        if (s.curveRadius != 0)                 // only curves have a curve limit
            v = Math.min(v, Math.sqrt(1.0 * Math.abs(s.curveRadius))); // v = sqrt(a_lat * R), a_lat = 1 m/s2
        return v;
    }

    // The highest speed allowed RIGHT NOW so that every limit ahead can still be met.
    public double targetSpeed(double pos, double trainLen, double decel) {
        // never run past the end of the road: v = sqrt(2 * a * distance left)
        double best = Math.sqrt(2 * decel * Math.max(getTotalLength() - pos, 0));
        double start = 0;
        for (TrackSegment s : segments) {
            double end = start + s.trackLength;
            if (end > pos - trainLen) {                  // the tail has not cleared this segment yet
                double dist = Math.max(start - pos, 0);  // 0 if the front is already inside
                // v^2 = vLimit^2 + 2*a*d  (we can still brake down to vLimit by the time we arrive)
                best = Math.min(best, Math.sqrt(Math.pow(speedLimit(s), 2) + 2 * decel * dist));
            }
            start = end;
        }
        return best;
    }

    // Where the train must stop: {position of platform centre, dwell seconds}
    public List<double[]> getStops() {
        List<double[]> stops = new ArrayList<>();
        double start = 0;
        for (TrackSegment s : segments) {
            if (s.stopSeconds > 0) stops.add(new double[]{start + s.trackLength / 2, s.stopSeconds});
            start += s.trackLength;
        }
        return stops;
    }

    // {startDistance, endDistance} in metres for every segment that has a stop
    public List<double[]> getStationRanges() {
        List<double[]> ranges = new ArrayList<>();
        double start = 0;                                    // where the current segment begins
        for (TrackSegment s : segments) {
            if (s.stopSeconds > 0)                           // same rule getStops() uses
                ranges.add(new double[]{start, start + s.trackLength});
            start += s.trackLength;                          // move to the next segment
        }
        return ranges;
    }
    // Total length of the road = sum of all piece lengths
    public double getTotalLength() {
        double sum = 0;
        for (TrackSegment s : segments) sum += s.trackLength;
        return sum;
    }

    // Height of the road (meters) every "step" metres: {distance, height}
    public List<double[]> buildProfile(double step){
        List<double[]> prof = new ArrayList<>();
        double dist = 0, h = 0; //start at distance 0, height 0
        prof.add(new double[]{dist, h});
        for (TrackSegment seg : segments){
            double rise = seg.gradient / 100.0; // 4 % means 0.04 m up per metre forward
            for (double d = 0; d < seg.trackLength; d += step){
                dist += step;  // move forward one step
                h += step * rise; //and go up (or down if rise is negative)
                prof.add(new double[]{dist, h});
            }
        }
        return prof;
    }

    // {start, end} in metres of every segment of one type, e.g. "tunnel" or "bridge"
    public List<double[]> getRanges(String type) {
        List<double[]> out = new ArrayList<>();
        double start = 0;
        for (TrackSegment s : segments) {
            if (s.segmentType.equals(type)) out.add(new double[]{start, start + s.trackLength});
            start += s.trackLength;
        }
        return out;
    }

    // Station names, in the same order as getStationRanges()
    public List<String> getStationNames() {
        List<String> out = new ArrayList<>();
        for (TrackSegment s : segments) if (s.stopSeconds > 0) out.add(s.trackName);
        return out;
    }
}