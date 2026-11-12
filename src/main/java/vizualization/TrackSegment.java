package vizualization;

public class TrackSegment {
    // Track segment properties and methods
    // one road piece (length, curve, slope, speed limit)
        public String trackName;    //name of the piece, e.g. sharp left
        public double trackLength;  //length in meters
        public String segmentType;  //straight, curve, gradient, station, tunnel, powergap
        public double gradient;     //slope in percent 4 = rises 4 m every 100 m, -4 = down 4 m (downhill)
        public double curveRadius;  //radius of the curve in meters 0 = no curve, Positive = turns one way, negative = the other way
        public double maxSpeed;     //maximum speed limit in km/h
        public double stopSeconds;  //how long to stop at a station, in seconds. 0 = no stop

}
