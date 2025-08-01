package com.example.vrp.solver;

import com.example.vrp.domain.Customer;
import com.example.vrp.domain.Depot;
import com.example.vrp.domain.Standstill;
import com.example.vrp.domain.Vehicle;
import com.example.vrp.domain.VehicleRoutingSolution;
import ai.timefold.solver.core.api.domain.variable.VariableListener;
import ai.timefold.solver.core.api.score.director.ScoreDirector;

import java.util.Objects;
import java.util.Map;

// This listener updates the arrivalTime, departureTime, vehicle, and vehicleIndex for Customers
// whenever a Vehicle's customer list (planning variable) changes.
public class VehicleReadyTimeUpdatingVariableListener implements VariableListener<VehicleRoutingSolution, Vehicle> {

    @Override
    public void beforeEntityAdded(ScoreDirector<VehicleRoutingSolution> scoreDirector, Vehicle vehicle) {
        // Not used with PlanningListVariable
    }

    @Override
    public void afterEntityAdded(ScoreDirector<VehicleRoutingSolution> scoreDirector, Vehicle vehicle) {
        // Not used with PlanningListVariable
    }

    @Override
    public void beforeVariableChanged(ScoreDirector<VehicleRoutingSolution> scoreDirector, Vehicle vehicle) {
        // For PlanningListVariable, we are interested in changes to the list itself.
        // Timefold calls this before a list variable is changed.
        // We need to nullify dependent shadow variables before the change.
        updateCustomers(scoreDirector, vehicle, true);
    }

    @Override
    public void afterVariableChanged(ScoreDirector<VehicleRoutingSolution> scoreDirector, Vehicle vehicle) {
        // For PlanningListVariable, this is called after the list variable (customers) is changed.
        // We now update dependent shadow variables based on the new list.
        updateCustomers(scoreDirector, vehicle, false);
    }

    @Override
    public void beforeEntityRemoved(ScoreDirector<VehicleRoutingSolution> scoreDirector, Vehicle vehicle) {
        // Not typically used for VRP where vehicles are fixed.
        // If vehicles could be removed, you'd nullify customers in their list.
    }

    @Override
    public void afterEntityRemoved(ScoreDirector<VehicleRoutingSolution> scoreDirector, Vehicle vehicle) {
        // Not typically used for VRP where vehicles are fixed.
    }

    protected void updateCustomers(ScoreDirector<VehicleRoutingSolution> scoreDirector, Vehicle vehicle, boolean before) {
        Map<String, Map<String, Long>> travelTimeMatrix = scoreDirector.getWorkingSolution().getTravelTimeMatrix();

        Standstill previousStandstill = vehicle.getDepot();
        long currentLoad = 0;
        long currentTime = vehicle.getDepot().getDepartureTime(); // Start time from depot

        int customerIndex = 0;
        for (Customer customer : vehicle.getCustomers()) {
            if (before) {
                // Before change: nullify shadow variables
                scoreDirector.beforeVariableChanged(customer, "vehicle");
                customer.setVehicle(null);
                scoreDirector.afterVariableChanged(customer, "vehicle");

                scoreDirector.beforeVariableChanged(customer, "arrivalTime");
                customer.setArrivalTime(null);
                scoreDirector.afterVariableChanged(customer, "arrivalTime");

                scoreDirector.beforeVariableChanged(customer, "departureTime");
                customer.setDepartureTime(null);
                scoreDirector.afterVariableChanged(customer, "departureTime");

                scoreDirector.beforeVariableChanged(customer, "vehicleIndex");
                customer.setVehicleIndex(null);
                scoreDirector.afterVariableChanged(customer, "vehicleIndex");

            } else {
                // After change: calculate and update shadow variables
                scoreDirector.beforeVariableChanged(customer, "vehicle");
                customer.setVehicle(vehicle);
                scoreDirector.afterVariableChanged(customer, "vehicle");

                scoreDirector.beforeVariableChanged(customer, "vehicleIndex");
                customer.setVehicleIndex(customerIndex);
                scoreDirector.afterVariableChanged(customer, "vehicleIndex");

                // Get travel time from previous standstill to current customer
                Long travelTime = travelTimeMatrix.getOrDefault(previousStandstill.getId(), Map.of())
                        .getOrDefault(customer.getId(), 0L); // Default to 0 if not found (should be pre-calculated)

                long arrivalTime = currentTime + travelTime;
                long actualArrivalTime = Math.max(arrivalTime, customer.getReadyTime()); // Wait if too early
                long departureTime = actualArrivalTime + customer.getServiceDuration();

                scoreDirector.beforeVariableChanged(customer, "arrivalTime");
                customer.setArrivalTime(arrivalTime);
                scoreDirector.afterVariableChanged(customer, "arrivalTime");

                scoreDirector.beforeVariableChanged(customer, "departureTime");
                customer.setDepartureTime(departureTime);
                scoreDirector.afterVariableChanged(customer, "departureTime");

                currentTime = departureTime;
                previousStandstill = customer;
                currentLoad += customer.getDemand();
            }
            customerIndex++;
        }
    }
}