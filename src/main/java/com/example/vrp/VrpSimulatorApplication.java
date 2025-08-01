package com.example.vrp;

import ai.timefold.solver.core.api.solver.Solver;
import ai.timefold.solver.core.api.solver.SolverFactory;
import com.example.vrp.domain.*;
import com.example.vrp.service.GoogleMapsDistanceMatrixService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class VrpSimulatorApplication {

    private static final Logger logger = LoggerFactory.getLogger(VrpSimulatorApplication.class);

    public static void main(String[] args) throws IOException, InterruptedException, ExecutionException {
        // --- 1. Initialize Google Maps Service ---
        GoogleMapsDistanceMatrixService googleMapsService = new GoogleMapsDistanceMatrixService();

        // --- 2. Define Problem Data (Example Data) ---
// Central London Postcodes and their approximate coordinates
        Location depotLocation = new Location("depot1", 51.5074, -0.1278); // Central London (Trafalgar Square)
        Location cust1Loc = new Location("cust1", 51.5208, -0.0985); // Islington, North London (Angel)
        Location cust2Loc = new Location("cust2", 51.5034, -0.1989); // Kensington, West London
        Location cust3Loc = new Location("cust3", 51.5078, -0.0768); // Tower of London, East London
        Location cust4Loc = new Location("cust4", 51.5305, -0.0450); // Hackney, East London
        Location cust5Loc = new Location("cust5", 51.4646, -0.1085); // Brixton, South London
        Depot depot = new Depot("D1", depotLocation);

        // Customers (demand in units, readyTime/dueTime in minutes from some arbitrary start, e.g., 8 AM)
        // Assume service duration is 5 minutes per customer for simplicity
        List<Customer> customers = List.of(
                new Customer("C1", cust1Loc, 10, 480, 600, 5), // 8:00 - 10:00
                new Customer("C2", cust2Loc, 15, 540, 660, 5), // 9:00 - 11:00
                new Customer("C3", cust3Loc, 8, 600, 720, 5),  // 10:00 - 12:00
                new Customer("C4", cust4Loc, 20, 510, 690, 5), // 8:30 - 11:30
                new Customer("C5", cust5Loc, 12, 450, 570, 5)  // 7:30 - 9:30
        );

        // Vehicles
        List<Vehicle> vehicles = List.of(
                new Vehicle("V1", 30, depot),
                new Vehicle("V2", 25, depot)
        );

        // --- 3. Pre-calculate Travel Times (Distance Matrix) ---
        // Get all unique locations for matrix calculation
        List<Location> allLocations = Stream.concat(
                Stream.of(depot.getLocation()),
                customers.stream().map(Customer::getLocation)
        ).distinct().collect(Collectors.toList());

        logger.info("Calculating travel times for {} locations using Google Maps API...", allLocations.size());
        Map<String, Map<String, Long>> travelTimeMatrix = new ConcurrentHashMap<>();
        List<CompletableFuture<Void>> futures = new ArrayList<>();

        for (Location origin : allLocations) {
            travelTimeMatrix.putIfAbsent(origin.getId(), new ConcurrentHashMap<>());
            for (Location destination : allLocations) {
                if (!origin.equals(destination)) {
                    futures.add(googleMapsService.getTravelTimeInSecondsAsync(origin, destination)
                            .thenAccept(time -> travelTimeMatrix.get(origin.getId()).put(destination.getId(), time))
                            .exceptionally(ex -> {
                                logger.error("Failed to get travel time from {} to {}: {}", origin.getId(), destination.getId(), ex.getMessage());
                                travelTimeMatrix.get(origin.getId()).put(destination.getId(), 0L); // Default to 0 or handle as needed
                                return null;
                            })
                    );
                } else {
                    travelTimeMatrix.get(origin.getId()).put(destination.getId(), 0L); // Time from A to A is 0
                }
            }
        }

        // Wait for all API calls to complete
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        logger.info("Travel time matrix calculation complete.");

        // --- 4. Create the Problem Solution Object ---
        VehicleRoutingSolution problem = new VehicleRoutingSolution(
                List.of(depot), customers, vehicles, travelTimeMatrix);

        // --- 5. Build and Run the Timefold Solver ---
        SolverFactory<VehicleRoutingSolution> solverFactory = SolverFactory.createFromXmlResource("solverConfig.xml");
        Solver<VehicleRoutingSolution> solver = solverFactory.buildSolver();

        logger.info("Starting Timefold Solver for VRP...");
        long startTime = System.currentTimeMillis();
        VehicleRoutingSolution solvedSolution = solver.solve(problem);
        long endTime = System.currentTimeMillis();
        logger.info("Timefold Solver finished in {} ms.", (endTime - startTime));

        // --- 6. Process and Display Results ---
        logger.info("\n--- Solved VRP Route Plan ---");
        if (solvedSolution.getScore().isFeasible()) {
            logger.info("Score: {}", solvedSolution.getScore());
            for (Vehicle vehicle : solvedSolution.getVehicleList()) {
                if (!vehicle.getCustomers().isEmpty()) {
                    logger.info("Vehicle {}: Depot ({}) ->", vehicle.getId(), vehicle.getDepot().getId());
                    Standstill previous = vehicle.getDepot();
                    for (Customer customer : vehicle.getCustomers()) {
                        long travelTimeFromPrevious = travelTimeMatrix.getOrDefault(previous.getId(), Map.of())
                                .getOrDefault(customer.getId(), -1L); // -1 if not found
                        logger.info("  -> Customer {} (Demand: {}, Arr: {} min, Dep: {} min, Travel from previous: {} sec) at {}",
                                customer.getId(), customer.getDemand(),
                                customer.getArrivalTime(), customer.getDepartureTime(), travelTimeFromPrevious, customer.getLocation());
                        previous = customer;
                    }
                    // Optionally calculate return to depot time
                    Long returnTime = travelTimeMatrix.getOrDefault(previous.getId(), Map.of())
                            .getOrDefault(vehicle.getDepot().getId(), -1L);
                    logger.info("  -> Depot ({}) (Return Travel: {} sec)", vehicle.getDepot().getId(), returnTime);
                    logger.info("  Total route duration for {}: {} min", vehicle.getId(),
                            (previous.getDepartureTime() != null ? previous.getDepartureTime() : 0) + (returnTime != -1 ? returnTime : 0) );
                } else {
                    logger.info("Vehicle {}: Not used.", vehicle.getId());
                }
            }

            // Check unassigned customers
            long unassignedCount = solvedSolution.getCustomerList().stream()
                    .filter(c -> c.getVehicle() == null)
                    .count();
            if (unassignedCount > 0) {
                logger.warn("{} customers remain unassigned (Hard constraint violation if penalty is hard).", unassignedCount);
            }
        } else {
            logger.error("No feasible solution found. Score: {}", solvedSolution.getScore());
            logger.warn("Unassigned customers (if any):");
            solvedSolution.getCustomerList().stream()
                    .filter(c -> c.getVehicle() == null)
                    .forEach(c -> logger.warn("- Customer {}", c.getId()));
        }

        // --- 7. Prepare output for frontend visualization (JSON format) ---
        // In a real application, you would serialize 'solvedSolution' to JSON
        // and expose it via a REST endpoint for a web frontend to consume.
        // For this example, we'll just log a conceptual JSON structure.

        logger.info("\n--- JSON Output for Visualization (Conceptual) ---");
        // Example:
        // {
        //   "depot": { "id": "D1", "latitude": 6.5244, "longitude": 3.3792 },
        //   "vehicles": [
        //     {
        //       "id": "V1",
        //       "route": [
        //         { "id": "D1", "type": "depot", "latitude": 6.5244, "longitude": 3.3792, "arrivalTime": 0, "departureTime": 0 },
        //         { "id": "C1", "type": "customer", "latitude": 6.605874, "longitude": 3.349187, "arrivalTime": 480, "departureTime": 485 },
        //         // ... other customers ...
        //       ]
        //     }
        //   ],
        //   "unassignedCustomers": [
        //      { "id": "CX", "latitude": ..., "longitude": ... }
        //   ]
        // }
        // You'd use Jackson ObjectMapper to convert `solvedSolution` to JSON.
        // A simple way to get raw path coordinates:
        List<Map<String, Object>> vizRoutes = new ArrayList<>();
        for (Vehicle vehicle : solvedSolution.getVehicleList()) {
            if (!vehicle.getCustomers().isEmpty()) {
                Map<String, Object> vehicleRoute = new HashMap<>();
                vehicleRoute.put("vehicleId", vehicle.getId());
                List<Map<String, Object>> path = new ArrayList<>();

                // Add depot as start
                path.add(Map.of("id", vehicle.getDepot().getId(),
                        "type", "depot",
                        "latitude", vehicle.getDepot().getLocation().getLatitude(),
                        "longitude", vehicle.getDepot().getLocation().getLongitude(),
                        "arrivalTime", 0,
                        "departureTime", 0));

                for (Customer customer : vehicle.getCustomers()) {
                    path.add(Map.of("id", customer.getId(),
                            "type", "customer",
                            "latitude", customer.getLocation().getLatitude(),
                            "longitude", customer.getLocation().getLongitude(),
                            "arrivalTime", customer.getArrivalTime(),
                            "departureTime", customer.getDepartureTime(),
                            "demand", customer.getDemand(),
                            "readyTime", customer.getReadyTime(),
                            "dueTime", customer.getDueTime()));
                }
                vehicleRoute.put("path", path);
                vizRoutes.add(vehicleRoute);
            }
        }
        logger.info("Example JSON structure for visualization: {}", vizRoutes); // This will log the map, pretty print with Jackson.
    }
}
