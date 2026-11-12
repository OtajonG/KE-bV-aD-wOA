package mechanicalside;

import data.Database;
import java.util.Random;

// Motor model for ONE car.
// fDemand: force the controller wants at the wheels, in newtons (+ pull, - brake)
// v:       train speed, m/s
// supply:  line voltage, volts
// Returns: force the motor can really deliver. The limits below are what make it realistic.

public class Car {
    static final double G = 9.81;
    static final double BODY_MASS = 15400;     // empty car body, kg (held up by the air springs)
    static final double PASSENGER_MASS = 70;   // kg per passenger
    static final double HEIGHT = 0.30;         // spring height, m (levelling valve keeps it constant)
    static final double ETA = 0.9;             // drivetrain efficiency
    static final double MU = 0.25;             // wheel-rail adhesion
    public static final double LENGTH = 20;   // metres. The ONLY place the car length is defined

    private final TrainType t;
    private final Random rnd = new Random();

    public double trueMass;        // what the real world has
    public double pressureKpa;     // what the sensor reads
    public double estimatedMass;   // what the controller thinks
    public double current, torque, force;   // this car's motor state

    public Car(TrainType t) { this.t = t; loadPassengers(0); }

    public void randomLoad() { loadPassengers(30 + rnd.nextInt(221)); }   // 30..250 people

    public void loadPassengers(int n) {
        // REAL WORLD: mass is decided by the passengers
        trueMass = t.unsprungMass + BODY_MASS + n * PASSENGER_MASS;
        double sprung = trueMass - t.unsprungMass;    // only this part sits on the springs

        // REAL WORLD: the spring settles at the pressure that holds that weight.
        // P depends on Aeff and Aeff depends on P, so guess, look up, repeat.
        double p = 300;
        for (int i = 0; i < 6; i++) {
            double aeff = Database.getAeff(p, HEIGHT);
            p = sprung * G / (t.springsPerCar * 1000 * aeff);   // N / (n * m2 * 1000) = kPa
        }
        pressureKpa = p * (1 + 0.01 * rnd.nextGaussian());      // sensor noise, about 1%

        // CONTROLLER: sees only the pressure, estimates the mass from it
        double aeff = Database.getAeff(pressureKpa, HEIGHT);
        estimatedMass = t.unsprungMass + pressureKpa * 1000 * aeff * t.springsPerCar / G;
    }

    // The motor model. fDemand = force wanted at the wheels (+ pull, - brake).
    public double drive(double fDemand, double v, double supply) {

        // Motor shaft speed: wheels turn at v/r, the gearbox multiplies it by the gear ratio.
        double omega   = t.gearRatio * v / t.wheelRadius;   // motor shaft speed, rad/s

        // Back-EMF: a spinning motor acts like a generator and pushes AGAINST the supply.
        // The faster the train, the bigger this is, so less voltage is left to drive current.
        double backEmf = t.motorK * omega;                  // the faster it spins, the more voltage it "eats"

        // Conversion factor: how many newtons of rail force each ampere gives.
        // current -> torque (k) -> through the gear (gearRatio) -> divide by wheel radius -> times efficiency
        double perAmp  = t.gearRatio * t.motorK * ETA / t.wheelRadius;   // newtons per ampere

        // current needed for the requested force
        double iWanted   = fDemand / perAmp;                            // from T = k*I

        // Limit 1, voltage: supply = I*R + backEmf, so I can't exceed (supply - backEmf) / R.
        double iVoltage  = Math.max(0, (supply - backEmf) / t.motorR);  // V = I*R + k*w

        // Limit 2, wheel grip: the rail can only push back with mu * weight, otherwise the wheels slip.
        double iAdhesion = MU * trueMass * G / perAmp;                  // above this the wheels slip

        // Limit 3, the motor's own rating (from the database). The smallest of the three wins.
        double iMax = Math.min(t.maxCurrent, Math.min(iVoltage, iAdhesion));
        double iMin = -Math.min(t.maxCurrent, iAdhesion);               // braking (regen) side

        // What we ask for, squeezed between the limits. This line is where "the motor can't keep up" shows up.
        current = Math.max(iMin, Math.min(iWanted, iMax));
        
        torque  = t.motorK * current;      // motor torque, Nm
        force   = current * perAmp;        // force actually delivered
        return force;
    }
}