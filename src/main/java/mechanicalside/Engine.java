package mechanicalside;
import vizualization.TrackSegment;
import vizualization.TrailRoad;
import java.util.List;

public class Engine {
    //what engine needs?
    //this class responsible for motion of the train
    // so it needs the power to spin the poles of rotor and stator
    //that it calculates proper torque based on the current 
    //torque creates acceleration and velocity 


    //force, mass, acceleration, velocity, power, energy, work done, time taken
    //first degree variables
    
    //mass is on the electricity power side, so we can get the mass from there by measuring with air pressure sensors and other sensors to get the mass of the train

    //second degree variables
    

    private static final double G = 9.81, ROT = 1.08;       // ROT: wheels and motors spinning add ~8% inertia
    private static final double ACCEL_MAX = 1.2, BRAKE_MAX = 1.2;   // comfort limits, m/s2
    public static final double PLAN_DECEL = 0.9;           // braking we PLAN with (less than the max, so there is margin)
    private static final double KP = 1.0;                   // how hard the driver reacts to speed error
    private static final double CRR = 0.002, RHO = 1.2, CDA = 8.0;  // rolling, air density, drag area

    private final ElectricityPower supply;
    private final List<Car> cars;
    private final List<double[]> stops;
    private final double trainLength;
    private int nextStop = 1;      // index of the next stop to serve (0 = where we start)
    private double dwell;          // seconds left standing at a station
    private boolean finished = false;

    
    
    private double force;
    private double power;
    private double position = 0;
    private double velocity;
    private double torque;
    private double current;
    private double acceleration;

    

    public Engine(ElectricityPower supply, List<Car> cars, TrailRoad road) {
        this.supply = supply;
        this.cars = cars;
        this.stops = road.getStops();
        this.trainLength = cars.size() * 20.0;       // real length: 20 m per car
        position = stops.get(0)[0];                  // start standing at the first platform
        dwell = stops.get(0)[1];
        for (Car c : cars) c.randomLoad();
    }

    public void step(double dt, TrailRoad road) {
        if (finished) return;

        // 1. Standing at a station
        if (dwell > 0) {
            dwell -= dt;
            velocity = 0; acceleration = 0; force = 0; power = 0; current = 0; torque = 0;
            for (Car c : cars) { c.current = 0; c.torque = 0; c.force = 0; }
            return;
        }
        if (nextStop >= stops.size()) { finished = true; System.out.println("--- run complete ---"); return; }

        // 2. What speed may we have right now?
        double target = road.targetSpeed(position, trainLength, PLAN_DECEL);
        double d = stops.get(nextStop)[0] - position;                // distance to the next platform
        target = Math.min(target, Math.sqrt(2 * PLAN_DECEL * Math.max(d, 0)));

        if (d < 3 && velocity < 0.3) {                               // arrived
            position = stops.get(nextStop)[0];
            velocity = 0;
            dwell = stops.get(nextStop)[1];
            nextStop++;
            System.out.printf("--- arrived at stop %d, pos=%.0f m ---%n", nextStop - 1, position);
            for (Car c : cars) c.randomLoad();                       // passengers change at every station
            return;
        }

        // 3. The "driver": ask for acceleration in proportion to the speed error
        double aCmd = Math.max(-BRAKE_MAX, Math.min(ACCEL_MAX, KP * (target - velocity)));

        // 4. The CONTROLLER computes the force it needs, using the ESTIMATED masses
        TrackSegment seg = road.getSegmentAt(position).orElse(null);
        double mEst = 0, mTrue = 0;
        for (Car c : cars) { mEst += c.estimatedMass; mTrue += c.trueMass; }
        double fDemand = mEst * ROT * aCmd + resistance(mEst, seg);

        // 5. Each car gets a share of the demand proportional to its own mass, and its motor answers
        double fMotor = 0, iTotal = 0, tTotal = 0;
        for (Car c : cars) {
            fMotor += c.drive(fDemand * c.estimatedMass / mEst, velocity, supply.getVoltage());
            iTotal += c.current;
            tTotal += c.torque;
        }
        // If the motors can't brake hard enough (or regen is capped), friction brakes make up the rest
        double fFriction = (fDemand < 0) ? fDemand - fMotor : 0;

        // 6. REAL WORLD: the force that actually acts decides the acceleration, using the TRUE mass
        double v0 = velocity;
        double a = (fMotor + fFriction - resistance(mTrue, seg)) / (mTrue * ROT);
        velocity = Math.max(0, velocity + a * dt);
        position += velocity * dt;

        acceleration = (velocity - v0) / dt;
        force = fMotor;
        current = iTotal;
        torque = tTotal / cars.size();
        power = iTotal * supply.getVoltage();        // negative = regenerating back to the line
    }

    // All forces that resist motion for a train of mass m on segment seg
    private double resistance(double m, TrackSegment seg) {
        double grade  = (seg == null) ? 0 : seg.gradient / 100.0;
        double radius = (seg == null) ? 0 : Math.abs(seg.curveRadius);
        double rolling = m * G * CRR;
        double slope   = m * G * Math.sin(Math.atan(grade));              // negative downhill = pushes
        double drag    = 0.5 * RHO * CDA * velocity * velocity;           // grows with v squared
        double curve   = radius > 60 ? m * G * 0.65 / (radius - 55) : 0;  // Roeckl's formula
        return rolling + slope + drag + curve;
    }
    public boolean isFinished() { return finished; }
    public List<Car> getCars() { return cars; }
    public void onBeacon (double beaconPosition){
        position = beaconPosition;//correct the drift
    }
    public double getTorque(){return torque; }

    public double getForce() {
        return force;
    }
    public double getPower() {
        return power;
    }
    
    public double getVelocity() {
        return velocity;
    }
    
    
    public double getPosition(){
        return position;
    }
    public double getCurrent(){return current;}
    public double getAcceleration(){return acceleration;}
    
}
