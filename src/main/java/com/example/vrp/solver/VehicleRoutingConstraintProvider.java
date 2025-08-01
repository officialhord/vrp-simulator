package com.example.vrp.solver;

import com.example.vrp.domain.Customer;
import com.example.vrp.domain.Depot;
import com.example.vrp.domain.Standstill;
import com.example.vrp.domain.Vehicle;
import ai.timefold.solver.core.api.score.buildin.hardsoftlong.HardSoftLongScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.ConstraintProvider;

import java.util.Collections; // Import the Collections utility class
import java.util.Map;

import static ai.timefold.solver.core.api.score.stream.ConstraintCollectors.sum;
import static ai.timefold.solver.core.api.score.stream.ConstraintCollectors.sumLong;
import static ai.timefold.solver.core.api.score.stream.Joiners.equal;
import static ai.timefold.solver.core.api.score.stream.Joiners.filtering;

public class VehicleRoutingConstraintProvider implements ConstraintProvider {

    private final Map<String, Map<String, Long>> travelTimeMatrix;

    public VehicleRoutingConstraintProvider(Map<String, Map<String, Long>> travelTimeMatrix) {
        this.travelTimeMatrix = travelTimeMatrix;
    }

    @Override
    public Constraint[] defineConstraints(ConstraintFactory constraintFactory) {
        return new Constraint[]{
                vehicleCapacity(constraintFactory),
                arrivalTimeMustBeWithinTimeWindow(constraintFactory),
                unassignedCustomerPenalty(constraintFactory),
                minimizeTravelTime(constraintFactory),
                minimizeVehiclesUsed(constraintFactory),
                penalizeWaitTime(constraintFactory)
        };
    }

    // --- Hard Constraints ---

    // A vehicle's total demand must not exceed its capacity.
    private Constraint vehicleCapacity(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(Vehicle.class)
                .join(Customer.class,
                        equal(customer -> customer.getVehicle(), vehicle -> vehicle))
                .groupBy((vehicle, customer) -> vehicle, // Group by vehicle
                        sum(Customer::getDemand))        // Sum demands for each vehicle
                .filter((vehicle, totalDemand) -> totalDemand > vehicle.getCapacity())
                .penalize(HardSoftLongScore.ONE_HARD,
                        (vehicle, totalDemand) -> totalDemand - vehicle.getCapacity())
                .asConstraint("vehicleCapacity");
    }

    // A vehicle's arrival time at a customer must be within the customer's time window.
    private Constraint arrivalTimeMustBeWithinTimeWindow(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(Customer.class)
                .filter(customer -> customer.getVehicle() != null // Only for assigned customers
                        && (customer.getArrivalTime() < customer.getReadyTime()
                        || customer.getDepartureTime() > customer.getDueTime()))
                .penalize(HardSoftLongScore.ONE_HARD,
                        customer -> {
                            long penalty = 0;
                            if (customer.getArrivalTime() < customer.getReadyTime()) {
                                penalty += customer.getReadyTime() - customer.getArrivalTime(); // Early arrival penalty
                            }
                            if (customer.getDepartureTime() > customer.getDueTime()) {
                                penalty += customer.getDepartureTime() - customer.getDueTime(); // Late departure penalty
                            }
                            return Math.toIntExact(penalty);
                        })
                .asConstraint("arrivalTimeMustBeWithinTimeWindow");
    }

    // Penalize unassigned customers.
    private Constraint unassignedCustomerPenalty(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(Customer.class)
                .filter(customer -> customer.getVehicle() == null)
                .penalize(HardSoftLongScore.ONE_HARD) // Each unassigned customer is a hard penalty
                .asConstraint("unassignedCustomerPenalty");
    }

    // --- Soft Constraints ---

    // Minimize the total travel time across all vehicles.
    private Constraint minimizeTravelTime(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(Customer.class)
                // Join with the previous standstill (Depot or another Customer)
                .filter(customer -> customer.getVehicle() != null) // Only for assigned customers
                .penalize(HardSoftLongScore.ONE_SOFT,
                        customer -> {
                            Standstill previousStandstill = customer.getPreviousStandstill();
                            if (previousStandstill == null) {
                                return 0;
                            }
                            // Replace Map.of() with Collections.emptyMap() for Java 8 compatibility
                            return travelTimeMatrix.getOrDefault(previousStandstill.getId(), Collections.emptyMap())
                                    .getOrDefault(customer.getId(), 0L);
                        })
                .asConstraint("minimizeTravelTime");
    }

    // Minimize the number of vehicles used.
    private Constraint minimizeVehiclesUsed(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(Vehicle.class)
                .filter(vehicle -> !vehicle.getCustomers().isEmpty()) // Only count vehicles that visit at least one customer
                .penalize(HardSoftLongScore.ONE_SOFT)
                .asConstraint("minimizeVehiclesUsed");
    }

    // Example of another soft constraint: penalize large wait times (e.g., arriving early and waiting for time window)
    private Constraint penalizeWaitTime(ConstraintFactory constraintFactory) {
        return constraintFactory.forEach(Customer.class)
                .filter(customer -> customer.getVehicle() != null
                        && customer.getArrivalTime() < customer.getReadyTime())
                .penalize(HardSoftLongScore.ONE_SOFT,
                        customer -> Math.toIntExact(customer.getReadyTime() - customer.getArrivalTime()))
                .asConstraint("penalizeWaitTime");
    }
}